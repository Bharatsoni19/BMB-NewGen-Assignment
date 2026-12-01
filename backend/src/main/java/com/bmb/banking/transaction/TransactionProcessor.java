package com.bmb.banking.transaction;

import com.bmb.banking.api.ApiException;
import com.bmb.banking.auth.Authorization;
import com.bmb.banking.auth.SessionUser;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class TransactionProcessor {
    private final JdbcTemplate jdbc;
    private final Authorization authorization;

    public TransactionProcessor(JdbcTemplate jdbc, Authorization authorization) {
        this.jdbc = jdbc;
        this.authorization = authorization;
    }

    @Transactional
    public TransactionDtos.Result process(TransactionDtos.Request input, SessionUser actor) {
        authorization.requireEngine(actor);
        String transactionId = input.transactionId() == null || input.transactionId().isBlank()
                ? "TXN-" + UUID.randomUUID()
                : input.transactionId().trim();
        String type = input.type();
        String sourceId = blankToNull(input.sourceAccountId());
        String destinationId = blankToNull(input.destinationAccountId());
        String channel = input.channel() == null || input.channel().isBlank() ? "BRANCH" : input.channel();
        BigDecimal amount = input.amount().setScale(2, java.math.RoundingMode.UNNECESSARY);
        String fingerprint = fingerprint(actor, new TransactionDtos.Request(
                transactionId, type, sourceId, destinationId, amount, channel));

        TransactionDtos.Result existing = findResult(transactionId);
        if (existing != null) {
            verifySameRequest(transactionId, fingerprint);
            return existing;
        }

        long startNanos = System.nanoTime();
        String worker = Thread.currentThread().getName();
        jdbc.update("""
                INSERT INTO bank_transactions
                  (transaction_id, request_fingerprint, transaction_type, source_account_id,
                   destination_account_id, amount, status, initiated_by, channel, worker_name)
                VALUES (?, ?, ?, ?, ?, ?, 'PROCESSING', ?, ?, ?)
                """, transactionId, fingerprint, type, sourceId, destinationId, amount, actor.id(), channel, worker);

        String shapeError = shapeError(type, sourceId, destinationId);
        if (shapeError != null) {
            return reject(transactionId, shapeError, worker, startNanos);
        }

        Map<String, AccountRow> accounts = lockAccounts(sourceId, destinationId);
        if (sourceId != null && !accounts.containsKey(sourceId)) {
            return reject(transactionId, "Source account was not found", worker, startNanos);
        }
        if (destinationId != null && !accounts.containsKey(destinationId)) {
            return reject(transactionId, "Destination account was not found", worker, startNanos);
        }
        for (AccountRow account : accounts.values()) {
            if (!"ACTIVE".equals(account.status())) {
                return reject(transactionId, "Account " + account.accountId() + " is inactive", worker, startNanos);
            }
            if (!authorization.canAccessBranch(actor, account.branchId())) {
                return reject(transactionId, "Your role cannot transact on this branch", worker, startNanos);
            }
        }

        AccountRow source = sourceId == null ? null : accounts.get(sourceId);
        AccountRow destination = destinationId == null ? null : accounts.get(destinationId);
        if (source != null && "CUSTOMER".equals(actor.role()) && !source.customerId().equals(actor.id())) {
            return reject(transactionId, "Customers may only transact from their own account", worker, startNanos);
        }
        if (source != null && source.balance().compareTo(amount) < 0
                && ("WITHDRAWAL".equals(type) || "TRANSFER".equals(type))) {
            return reject(transactionId, "Insufficient funds", worker, startNanos);
        }

        applyBalances(type, source, destination, amount);
        writeLedger(transactionId, type, sourceId, destinationId, amount);
        long durationMs = elapsedMillis(startNanos);
        jdbc.update("""
                UPDATE bank_transactions
                SET status = 'SUCCESS', duration_ms = ?, completed_at = CURRENT_TIMESTAMP
                WHERE transaction_id = ?
                """, durationMs, transactionId);
        writeAudit(transactionId, "COMPLETED", "SUCCESS", null, worker, durationMs);
        return findResult(transactionId);
    }

    public TransactionDtos.Result findResult(String transactionId) {
        List<TransactionDtos.Result> rows = jdbc.query("""
                SELECT transaction_id, transaction_type, source_account_id, destination_account_id,
                       amount, status, failure_reason, initiated_by, worker_name, duration_ms,
                       created_at, completed_at
                FROM bank_transactions WHERE transaction_id = ?
                """, TransactionProcessor::mapResult,
                transactionId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public String fingerprintFor(String transactionId) {
        return jdbc.queryForObject("""
                SELECT request_fingerprint FROM bank_transactions WHERE transaction_id = ?
                """, String.class, transactionId);
    }

    public static TransactionDtos.Result mapResult(java.sql.ResultSet rs, int rowNum)
            throws java.sql.SQLException {
        return new TransactionDtos.Result(
                rs.getString("transaction_id"),
                rs.getString("transaction_type"),
                rs.getString("source_account_id"),
                rs.getString("destination_account_id"),
                rs.getBigDecimal("amount"),
                rs.getString("status"),
                rs.getString("failure_reason"),
                rs.getString("initiated_by"),
                rs.getString("worker_name"),
                rs.getLong("duration_ms"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("completed_at") == null ? null : rs.getTimestamp("completed_at").toInstant());
    }

    private Map<String, AccountRow> lockAccounts(String sourceId, String destinationId) {
        List<String> accountIds = new ArrayList<>();
        if (sourceId != null) accountIds.add(sourceId);
        if (destinationId != null && !destinationId.equals(sourceId)) accountIds.add(destinationId);
        accountIds.sort(Comparator.naturalOrder());

        Map<String, AccountRow> rows = new LinkedHashMap<>();
        for (String accountId : accountIds) {
            List<AccountRow> matches = jdbc.query("""
                    SELECT account_id, customer_id, branch_id, balance, status
                    FROM bank_accounts WHERE account_id = ? FOR UPDATE
                    """, (rs, rowNum) -> new AccountRow(
                    rs.getString("account_id"),
                    rs.getString("customer_id"),
                    rs.getString("branch_id"),
                    rs.getBigDecimal("balance"),
                    rs.getString("status")), accountId);
            if (!matches.isEmpty()) rows.put(accountId, matches.get(0));
        }
        return rows;
    }

    private void applyBalances(String type, AccountRow source, AccountRow destination, BigDecimal amount) {
        if ("DEPOSIT".equals(type)) {
            jdbc.update("UPDATE bank_accounts SET balance = balance + ? WHERE account_id = ?",
                    amount, destination.accountId());
        } else if ("WITHDRAWAL".equals(type)) {
            jdbc.update("UPDATE bank_accounts SET balance = balance - ? WHERE account_id = ?",
                    amount, source.accountId());
        } else {
            jdbc.update("UPDATE bank_accounts SET balance = balance - ? WHERE account_id = ?",
                    amount, source.accountId());
            jdbc.update("UPDATE bank_accounts SET balance = balance + ? WHERE account_id = ?",
                    amount, destination.accountId());
        }
    }

    private void writeLedger(
            String transactionId, String type, String sourceId, String destinationId, BigDecimal amount) {
        if ("DEPOSIT".equals(type)) {
            insertLedger(transactionId, destinationId, "CREDIT", amount);
        } else if ("WITHDRAWAL".equals(type)) {
            insertLedger(transactionId, sourceId, "DEBIT", amount);
        } else {
            insertLedger(transactionId, sourceId, "DEBIT", amount);
            insertLedger(transactionId, destinationId, "CREDIT", amount);
        }
    }

    private void insertLedger(String transactionId, String accountId, String entryType, BigDecimal amount) {
        jdbc.update("""
                INSERT INTO ledger_entries (transaction_id, account_id, entry_type, amount)
                VALUES (?, ?, ?, ?)
                """, transactionId, accountId, entryType, amount);
    }

    private TransactionDtos.Result reject(String transactionId, String reason, String worker, long startNanos) {
        long durationMs = elapsedMillis(startNanos);
        jdbc.update("""
                UPDATE bank_transactions
                SET status = 'REJECTED', failure_reason = ?, duration_ms = ?, completed_at = CURRENT_TIMESTAMP
                WHERE transaction_id = ?
                """, reason, durationMs, transactionId);
        writeAudit(transactionId, "COMPLETED", "REJECTED", reason, worker, durationMs);
        return findResult(transactionId);
    }

    private void writeAudit(
            String transactionId, String eventType, String outcome, String reason, String worker, long durationMs) {
        jdbc.update("""
                INSERT INTO transaction_audit
                  (transaction_id, event_type, outcome, reason, worker_name, duration_ms)
                VALUES (?, ?, ?, ?, ?, ?)
                """, transactionId, eventType, outcome, reason, worker, durationMs);
    }

    private void verifySameRequest(String transactionId, String fingerprint) {
        String stored = jdbc.queryForObject("""
                SELECT request_fingerprint FROM bank_transactions WHERE transaction_id = ?
                """, String.class, transactionId);
        if (!fingerprint.equals(stored)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "This transaction ID was already used for a different request");
        }
    }

    private String shapeError(String type, String sourceId, String destinationId) {
        return switch (type) {
            case "DEPOSIT" -> destinationId == null || sourceId != null
                    ? "A deposit requires only a destination account" : null;
            case "WITHDRAWAL" -> sourceId == null || destinationId != null
                    ? "A withdrawal requires only a source account" : null;
            case "TRANSFER" -> sourceId == null || destinationId == null
                    ? "A transfer requires source and destination accounts"
                    : sourceId.equals(destinationId) ? "Transfer accounts must be different" : null;
            default -> "Unsupported transaction type";
        };
    }

    public static String fingerprint(SessionUser actor, TransactionDtos.Request request) {
        BigDecimal normalizedAmount = request.amount().setScale(2, java.math.RoundingMode.UNNECESSARY);
        String type = request.type().trim();
        String sourceId = request.sourceAccountId() == null || request.sourceAccountId().isBlank()
                ? null : request.sourceAccountId().trim();
        String destinationId = request.destinationAccountId() == null || request.destinationAccountId().isBlank()
                ? null : request.destinationAccountId().trim();
        String channel = request.channel() == null || request.channel().isBlank()
                ? "BRANCH" : request.channel().trim();
        String value = String.join("|", actor.id(), type, String.valueOf(sourceId),
                String.valueOf(destinationId), normalizedAmount.toPlainString(), channel);
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    private record AccountRow(
            String accountId, String customerId, String branchId, BigDecimal balance, String status) {
    }
}
