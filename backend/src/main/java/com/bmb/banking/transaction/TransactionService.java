package com.bmb.banking.transaction;

import com.bmb.banking.api.ApiException;
import com.bmb.banking.auth.SessionUser;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;
import java.util.UUID;

@Service
public class TransactionService {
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

        try {
            return processor.process(request, actor);
        } catch (ApiException exception) {
            if (exception.status() == HttpStatus.CONFLICT && processor.findResult(transactionId) != null) {
                failureRecorder.recordDuplicate(transactionId, exception.getMessage(), elapsedMillis(startNanos));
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
                            transactionId, conflict.getMessage(), elapsedMillis(startNanos));
                    throw conflict;
                }
            }
            failureRecorder.record(transactionId, fingerprint, request, actor,
                    "Unexpected processing failure", elapsedMillis(startNanos));
            throw exception;
        } catch (RuntimeException exception) {
            if (processor.findResult(transactionId) == null) {
                failureRecorder.record(transactionId, fingerprint, request, actor,
                        "Unexpected processing failure", elapsedMillis(startNanos));
            }
            throw exception;
        }
    }

    private void verifySameRequest(String transactionId, String fingerprint) {
        String stored = processor.fingerprintFor(transactionId);
        if (!fingerprint.equals(stored)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "This transaction ID was already used for a different request");
        }
    }

    private long elapsedMillis(long startNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }
}
