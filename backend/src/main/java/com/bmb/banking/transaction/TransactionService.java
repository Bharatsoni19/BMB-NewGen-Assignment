package com.bmb.banking.transaction;

import com.bmb.banking.api.ApiException;
import com.bmb.banking.auth.SessionUser;
import com.bmb.banking.transaction.exception.DuplicateTransactionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

@Service
public class TransactionService {
    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);
    private static final int MAX_LOCK_RETRIES = 4;

    private final TransactionProcessor processor;
    private final TransactionFailureRecorder failureRecorder;

    public TransactionService(TransactionProcessor processor, TransactionFailureRecorder failureRecorder) {
        this.processor = processor;
        this.failureRecorder = failureRecorder;
    }

    public TransactionDtos.Result execute(TransactionDtos.Request input, SessionUser actor) {
        String transactionId = input.transactionId() == null || input.transactionId().isBlank()
                ? "TXN-" + UUID.randomUUID()
                : input.transactionId().trim();
        TransactionDtos.Request request = new TransactionDtos.Request(
                transactionId, input.type(), input.sourceAccountId(), input.destinationAccountId(),
                input.amount(), input.channel());
        String fingerprint = TransactionProcessor.fingerprint(actor, request);
        long startNanos = System.nanoTime();

        for (int attempt = 1; attempt <= MAX_LOCK_RETRIES; attempt++) {
            try {
                return processor.process(request, actor);
            } catch (TransientDataAccessException transientException) {
                if (attempt == MAX_LOCK_RETRIES) {
                    if (processor.findResult(transactionId) == null) {
                        failureRecorder.record(transactionId, fingerprint, request, actor,
                                "LOCK_CONTENTION_TIMEOUT", "Database lock contention exceeded retries",
                                elapsedMillis(startNanos));
                    }
                    throw transientException;
                }
                log.warn("txnId={} attempt={}/{} transient lock contention; retrying",
                        transactionId, attempt, MAX_LOCK_RETRIES);
                backoff(attempt);
            } catch (ApiException exception) {
                if (exception.status() == HttpStatus.CONFLICT && processor.findResult(transactionId) != null) {
                    failureRecorder.recordDuplicate(
                            transactionId, actor.id(), exception.getMessage(), elapsedMillis(startNanos));
                }
                throw exception;
            } catch (DuplicateKeyException exception) {
                TransactionDtos.Result existing = processor.findResult(transactionId);
                if (existing != null) {
                    try {
                        verifySameRequest(transactionId, fingerprint);
                        return existing;
                    } catch (ApiException conflict) {
                        failureRecorder.recordDuplicate(
                                transactionId, actor.id(), conflict.getMessage(), elapsedMillis(startNanos));
                        throw conflict;
                    }
                }
                failureRecorder.record(transactionId, fingerprint, request, actor,
                        "UNEXPECTED_DUPLICATE_KEY", "Unexpected processing failure", elapsedMillis(startNanos));
                throw exception;
            } catch (RuntimeException exception) {
                if (processor.findResult(transactionId) == null) {
                    failureRecorder.record(transactionId, fingerprint, request, actor,
                            "SYSTEM_ERROR", "Unexpected processing failure", elapsedMillis(startNanos));
                }
                throw exception;
            }
        }
        throw new IllegalStateException("Unreachable retry state for transaction " + transactionId);
    }

    private void backoff(int attempt) {
        try {
            long delayMs = 10L * attempt + ThreadLocalRandom.current().nextLong(5L, 25L);
            Thread.sleep(delayMs);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void verifySameRequest(String transactionId, String fingerprint) {
        String stored = processor.fingerprintFor(transactionId);
        if (!fingerprint.equals(stored)) {
            throw new DuplicateTransactionException("This transaction ID was already used for a different request");
        }
    }

    private long elapsedMillis(long startNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }
}
