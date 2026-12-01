package com.bmb.banking.transaction;

import com.bmb.banking.auth.SessionUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;

@Service
public class TransactionFailureRecorder {
    private static final Logger log = LoggerFactory.getLogger(TransactionFailureRecorder.class);
    private final JdbcTemplate jdbc;

    public TransactionFailureRecorder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(
            String transactionId,
            String fingerprint,
            TransactionDtos.Request request,
            SessionUser actor,
            String errorCategory,
            String reason,
            long durationMs) {
        String worker = Thread.currentThread().getName();
        String accountId = request.sourceAccountId() != null && !request.sourceAccountId().isBlank()
                ? request.sourceAccountId().trim()
                : request.destinationAccountId();
        jdbc.update("""
                INSERT INTO bank_transactions
                  (transaction_id, request_fingerprint, transaction_type, source_account_id,
                   destination_account_id, amount, status, failure_reason, initiated_by,
                   channel, worker_name, duration_ms, completed_at)
                VALUES (?, ?, ?, ?, ?, ?, 'FAILED', ?, ?, ?, ?, ?, ?)
                """, transactionId, fingerprint, request.type(), request.sourceAccountId(),
                request.destinationAccountId(), request.amount() == null ? BigDecimal.ZERO : request.amount(),
                reason, actor.id(), request.channel() == null ? "BRANCH" : request.channel(),
                worker, durationMs, Instant.now());
        jdbc.update("""
                INSERT INTO transaction_audit
                  (transaction_id, event_type, outcome, reason, worker_name, duration_ms)
                VALUES (?, 'COMPLETED', 'FAILED', ?, ?, ?)
                """, transactionId, reason, worker, durationMs);
        jdbc.update("""
                INSERT INTO failed_transactions
                  (transaction_id, error_category, reason, account_id, initiated_by, worker_name)
                VALUES (?, ?, ?, ?, ?, ?)
                """, transactionId, errorCategory, reason, accountId, actor.id(), worker);
        log.error("txnId={} account={} thread={} operation={} result=FAILED durationMs={} errorCategory={} reason={}",
                transactionId, maskAccount(accountId), worker, request.type(), durationMs, errorCategory, reason);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordDuplicate(String transactionId, String actorId, String reason, long durationMs) {
        String worker = Thread.currentThread().getName();
        jdbc.update("""
                INSERT INTO transaction_audit
                  (transaction_id, event_type, outcome, reason, worker_name, duration_ms)
                VALUES (?, 'DUPLICATE_REQUEST', 'REJECTED', ?, ?, ?)
                """, transactionId, reason, worker, durationMs);
        jdbc.update("""
                INSERT INTO failed_transactions
                  (transaction_id, error_category, reason, account_id, initiated_by, worker_name)
                VALUES (?, 'DUPLICATE_TRANSACTION', ?, NULL, ?, ?)
                """, transactionId, reason, actorId, worker);
        log.warn("txnId={} account=N/A thread={} operation=IDEMPOTENCY_CHECK result=REJECTED durationMs={} errorCategory=DUPLICATE_TRANSACTION",
                transactionId, worker, durationMs);
    }

    public static String maskAccount(String accountId) {
        if (accountId == null || accountId.isBlank()) {
            return "NONE";
        }
        String trimmed = accountId.trim();
        if (trimmed.length() <= 4) {
            return "****";
        }
        return trimmed.substring(0, 3) + "***" + trimmed.substring(trimmed.length() - 2);
    }
}
