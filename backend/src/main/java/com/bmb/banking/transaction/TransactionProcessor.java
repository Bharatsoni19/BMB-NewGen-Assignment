package com.bmb.banking.transaction;

import com.bmb.banking.api.ApiException;
import com.bmb.banking.auth.Authorization;
import com.bmb.banking.auth.SessionUser;
import com.bmb.banking.transaction.exception.AccountNotFoundException;
import com.bmb.banking.transaction.exception.DuplicateTransactionException;
import com.bmb.banking.transaction.exception.InsufficientBalanceException;
import com.bmb.banking.transaction.exception.InvalidTransactionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class TransactionProcessor {
    private static final Logger log = LoggerFactory.getLogger(TransactionProcessor.class);
    private static final BigDecimal MINIMUM_BALANCE = new BigDecimal("5000.00");
    private static final Set<String> CUSTOMER_CHANNELS = Set.of("INTERNET", "MOBILE");
    private static final Set<String> ALL_CHANNELS = Set.of("ATM", "INTERNET", "MOBILE", "BRANCH");

    private final JdbcTemplate jdbc;
    private final Authorization authorization;

    public TransactionProcessor(JdbcTemplate jdbc, Authorization authorization) {
        this.jdbc = jdbc;
        this.authorization = authorization;
    }

    @Transactional
    public TransactionDtos.Result process(TransactionDtos.Request input, SessionUser actor) {
        authorization.requireTransactionActor(actor);
        String transactionId = input.transactionId() == null || input.transactionId().isBlank()
                ? "TXN-" + UUID.randomUUID()
                : input.transactionId().trim();
        String type = input.type();
        String sourceId = blankToNull(input.sourceAccountId());
        String destinationId = blankToNull(input.destinationAccountId());
        String channel = resolveChannel(input.channel(), actor);
        BigDecimal amount = normalizeAmount(input.amount());
        String fingerprint = fingerprint(actor, new TransactionDtos.Request(
                transactionId, type, sourceId, destinationId, amount, channel));

        TransactionDtos.Result existing = findResult(transactionId);
        if (existing != null) {
            verifySameRequest(transactionId, fingerprint);
            log.info("txnId={} account={} thread={} operation={} result=IDEMPOTENT_REPLAY durationMs=0 errorCategory=NONE",
                    transactionId, primaryAccountMasked(sourceId, destinationId),
                    Thread.currentThread().getName(), type);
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

        try {
            validateRequest(type, sourceId, destinationId, channel, actor);
            Map<String, AccountRow> accounts = lockAccounts(sourceId, destinationId);
            validateAccountsAndBalances(type, sourceId, destinationId, amount, actor, accounts);

            AccountRow source = sourceId == null ? null : accounts.get(sourceId);
            AccountRow destination = destinationId == null ? null : accounts.get(destinationId);

            applyBalances(type, source, destination, amount);
            writeLedger(transactionId, type, sourceId, destinationId, amount);
            long durationMs = elapsedMillis(startNanos);
            jdbc.update("""
                    UPDATE bank_transactions
                    SET status = 'SUCCESS', duration_ms = ?, completed_at = CURRENT_TIMESTAMP
                    WHERE transaction_id = ?
                    """, durationMs, transactionId);
            writeAudit(transactionId, "COMPLETED", "SUCCESS", null, worker, durationMs);
            log.info("txnId={} account={} thread={} operation={} channel={} result=SUCCESS durationMs={} errorCategory=NONE",
                    transactionId, primaryAccountMasked(sourceId, destinationId), worker, type, channel, durationMs);
            return findResult(transactionId);
        } catch (InsufficientBalanceException | AccountNotFoundException | InvalidTransactionException domainRejection) {
            return reject(transactionId, domainRejection.errorCategory(), domainRejection.getMessage(),
                    primaryAccountRaw(sourceId, destinationId), actor.id(), type, worker, startNanos);
        }
    }

    public TransactionDtos.Result findResult(String transactionId) {
        List<TransactionDtos.Result> rows = jdbc.query("""
                SELECT t.transaction_id, t.transaction_type, t.source_account_id, t.destination_account_id,
                       u.name AS receiver_name, b.code AS receiver_branch_code,
                       t.amount, t.status, t.failure_reason, t.initiated_by, t.worker_name, t.duration_ms,
                       t.created_at, t.completed_at
                FROM bank_transactions t
                LEFT JOIN bank_accounts a ON a.account_id = t.destination_account_id
                LEFT JOIN app_users u ON u.user_id = a.customer_id
                LEFT JOIN branches b ON b.branch_id = a.branch_id
                WHERE t.transaction_id = ?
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
                rs.getString("receiver_name"),
                rs.getString("receiver_branch_code"),
                rs.getBigDecimal("amount"),
                rs.getString("status"),
                rs.getString("failure_reason"),
                rs.getString("initiated_by"),
                rs.getString("worker_name"),
                rs.getLong("duration_ms"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("completed_at") == null ? null : rs.getTimestamp("completed_at").toInstant());
    }

    private void validateRequest(String type, String sourceId, String destinationId, String channel, SessionUser actor) {
        String shapeError = shapeError(type, sourceId, destinationId);
        if (shapeError != null) {
            throw new InvalidTransactionException(shapeError, "INVALID_REQUEST_SHAPE");
        }
        if (!ALL_CHANNELS.contains(channel)) {
            throw new InvalidTransactionException("Unsupported transaction channel", "INVALID_CHANNEL");
        }
        if ("CUSTOMER".equals(actor.role()) && !CUSTOMER_CHANNELS.contains(channel)) {
            throw new InvalidTransactionException(
                    "Customers may only transact via INTERNET or MOBILE channels", "CHANNEL_POLICY_VIOLATION");
        }
    }

    private void validateAccountsAndBalances(
            String type,
            String sourceId,
            String destinationId,
            BigDecimal amount,
            SessionUser actor,
            Map<String, AccountRow> accounts) {
        if (sourceId != null && !accounts.containsKey(sourceId)) {
            throw new AccountNotFoundException("Source account was not found");
        }
        if (destinationId != null && !accounts.containsKey(destinationId)) {
            throw new AccountNotFoundException("Destination account was not found");
        }
        for (AccountRow account : accounts.values()) {
            if ("BLOCKED".equals(account.status()) || "INACTIVE".equals(account.status())) {
                throw new InvalidTransactionException(
                        "Account " + account.accountId() + " is blocked", "INACTIVE_ACCOUNT");
            }
            if (account.transactionsBlocked()) {
                throw new InvalidTransactionException(
                        "Transactions are blocked for account " + account.accountId(), "TRANSACTIONS_BLOCKED");
            }
            if ("RECEIVE_ONLY".equals(account.status())
                    && (!"DEPOSIT".equals(type) || !account.accountId().equals(destinationId))) {
                throw new InvalidTransactionException(
                        "Account " + account.accountId() + " is temporarily open for deposits only",
                        "RECEIVE_ONLY_ACCOUNT");
            }
            if ("MANAGER".equals(actor.role()) && !authorization.canAccessBranch(actor, account.branchId())) {
                throw new InvalidTransactionException(
                        "Your role cannot transact on this branch", "BRANCH_SCOPE_VIOLATION");
            }
        }
        AccountRow source = sourceId == null ? null : accounts.get(sourceId);
        AccountRow destination = destinationId == null ? null : accounts.get(destinationId);
        if ("CUSTOMER".equals(actor.role())) {
            if (source != null && !source.customerId().equals(actor.id())) {
                throw new InvalidTransactionException(
                        "Customers may only transact from their own account", "OWNERSHIP_VIOLATION");
            }
            if ("DEPOSIT".equals(type) && !destination.customerId().equals(actor.id())) {
                throw new InvalidTransactionException(
                        "Customers may only deposit into their own account", "OWNERSHIP_VIOLATION");
            }
        }
        if (source != null && ("WITHDRAWAL".equals(type) || "TRANSFER".equals(type))) {
            if (source.balance().compareTo(amount) < 0) {
                throw new InsufficientBalanceException("Insufficient funds");
            }
            if (source.balance().subtract(amount).compareTo(MINIMUM_BALANCE) <= 0) {
                throw new InvalidTransactionException(
                        "The balance must remain above ₹5,000; this account can only receive deposits",
                        "MINIMUM_BALANCE");
            }
        }
    }

    private Map<String, AccountRow> lockAccounts(String sourceId, String destinationId) {
        List<String> accountIds = new ArrayList<>();
        if (sourceId != null) accountIds.add(sourceId);
        if (destinationId != null && !destinationId.equals(sourceId)) accountIds.add(destinationId);
        accountIds.sort(Comparator.naturalOrder());

        Map<String, AccountRow> rows = new LinkedHashMap<>();
        for (String accountId : accountIds) {
            log.debug("Acquiring row lock FOR UPDATE on account={}",
                    TransactionFailureRecorder.maskAccount(accountId));
            List<AccountRow> matches = jdbc.query("""
                    SELECT account_id, customer_id, branch_id, balance, status, transactions_blocked
                    FROM bank_accounts WHERE account_id = ? FOR UPDATE
                    """, (rs, rowNum) -> new AccountRow(
                    rs.getString("account_id"),
                    rs.getString("customer_id"),
                    rs.getString("branch_id"),
                    rs.getBigDecimal("balance"),
                    rs.getString("status"),
                    rs.getBoolean("transactions_blocked")), accountId);
            if (!matches.isEmpty()) rows.put(accountId, matches.get(0));
        }
        return rows;
    }

    private void applyBalances(String type, AccountRow source, AccountRow destination, BigDecimal amount) {
        if ("DEPOSIT".equals(type)) {
            jdbc.update("UPDATE bank_accounts SET balance = balance + ? WHERE account_id = ?",
                    amount, destination.accountId());
            if ("RECEIVE_ONLY".equals(destination.status())
                    && destination.balance().add(amount).compareTo(MINIMUM_BALANCE) > 0) {
                jdbc.update("UPDATE bank_accounts SET status = 'ACTIVE' WHERE account_id = ?",
                        destination.accountId());
            }
        } else if ("WITHDRAWAL".equals(type)) {
            int updated = jdbc.update(
                    "UPDATE bank_accounts SET balance = balance - ? WHERE account_id = ? AND balance - ? > ?",
                    amount, source.accountId(), amount, MINIMUM_BALANCE);
            if (updated == 0) {
                throw new InsufficientBalanceException("Insufficient funds");
            }
        } else {
            int debited = jdbc.update(
                    "UPDATE bank_accounts SET balance = balance - ? WHERE account_id = ? AND balance - ? > ?",
                    amount, source.accountId(), amount, MINIMUM_BALANCE);
            if (debited == 0) {
                throw new InsufficientBalanceException("Insufficient funds");
            }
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

    private TransactionDtos.Result reject(
            String transactionId,
            String errorCategory,
            String reason,
            String accountId,
            String actorId,
            String operation,
            String worker,
            long startNanos) {
        long durationMs = elapsedMillis(startNanos);
        jdbc.update("""
                UPDATE bank_transactions
                SET status = 'REJECTED', failure_reason = ?, duration_ms = ?, completed_at = CURRENT_TIMESTAMP
                WHERE transaction_id = ?
                """, reason, durationMs, transactionId);
        writeAudit(transactionId, "COMPLETED", "REJECTED", reason, worker, durationMs);
        jdbc.update("""
                INSERT INTO failed_transactions
                  (transaction_id, error_category, reason, account_id, initiated_by, worker_name)
                VALUES (?, ?, ?, ?, ?, ?)
                """, transactionId, errorCategory, reason, accountId, actorId, worker);
        log.warn("txnId={} account={} thread={} operation={} result=REJECTED durationMs={} errorCategory={} reason={}",
                transactionId, TransactionFailureRecorder.maskAccount(accountId), worker, operation,
                durationMs, errorCategory, reason);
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
            throw new DuplicateTransactionException("This transaction ID was already used for a different request");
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
        BigDecimal normalizedAmount = normalizeAmount(request.amount());
        String type = request.type().trim();
        String sourceId = request.sourceAccountId() == null || request.sourceAccountId().isBlank()
                ? null : request.sourceAccountId().trim();
        String destinationId = request.destinationAccountId() == null || request.destinationAccountId().isBlank()
                ? null : request.destinationAccountId().trim();
        String channel = resolveChannel(request.channel(), actor);
        String value = String.join("|", actor.id(), type, String.valueOf(sourceId),
                String.valueOf(destinationId), normalizedAmount.toPlainString(), channel);
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static BigDecimal normalizeAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidTransactionException("Amount must be greater than 0.00", "INVALID_AMOUNT");
        }
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new InvalidTransactionException("Amount cannot have more than 2 decimal places", "INVALID_AMOUNT");
        }
    }

    private static String resolveChannel(String channel, SessionUser actor) {
        if (channel == null || channel.isBlank()) {
            return actor != null && "CUSTOMER".equals(actor.role()) ? "INTERNET" : "BRANCH";
        }
        return channel.trim();
    }

    private String primaryAccountRaw(String sourceId, String destinationId) {
        return sourceId != null ? sourceId : destinationId;
    }

    private String primaryAccountMasked(String sourceId, String destinationId) {
        return TransactionFailureRecorder.maskAccount(primaryAccountRaw(sourceId, destinationId));
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    private record AccountRow(
            String accountId,
            String customerId,
            String branchId,
            BigDecimal balance,
            String status,
            boolean transactionsBlocked) {
    }
}
