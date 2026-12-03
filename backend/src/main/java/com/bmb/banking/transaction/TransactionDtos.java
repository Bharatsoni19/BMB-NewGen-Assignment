package com.bmb.banking.transaction;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;

public final class TransactionDtos {
    private TransactionDtos() {
    }

    public record Request(
            @Size(max = 64) String transactionId,
            @NotBlank @Pattern(regexp = "DEPOSIT|WITHDRAWAL|TRANSFER") String type,
            @Size(max = 24) String sourceAccountId,
            @Size(max = 24) String destinationAccountId,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 17, fraction = 2) BigDecimal amount,
            @Pattern(regexp = "ATM|INTERNET|MOBILE|BRANCH") String channel) {
    }

    public record Result(
            String transactionId,
            String type,
            String sourceAccountId,
            String destinationAccountId,
            String receiverName,
            String receiverBranchCode,
            BigDecimal amount,
            String status,
            String reason,
            String initiatedBy,
            String workerName,
            long durationMs,
            Instant createdAt,
            Instant completedAt) {
    }

    public record Summary(long total, long successful, long failed, long rejected, long throughputPerMinute) {
    }

    public record Cashflow(BigDecimal deposits, BigDecimal withdrawals, BigDecimal net) {
    }
}
