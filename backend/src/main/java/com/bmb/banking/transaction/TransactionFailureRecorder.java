package com.bmb.banking.transaction;

import com.bmb.banking.auth.SessionUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;

@Service
public class TransactionFailureRecorder {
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
            String reason,
            long durationMs) {
        String worker = Thread.currentThread().getName();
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
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordDuplicate(String transactionId, String reason, long durationMs) {
        jdbc.update("""
                INSERT INTO transaction_audit
                  (transaction_id, event_type, outcome, reason, worker_name, duration_ms)
                VALUES (?, 'DUPLICATE_REQUEST', 'REJECTED', ?, ?, ?)
                """, transactionId, reason, Thread.currentThread().getName(), durationMs);
    }
}
