package com.bmb.banking.test;

import java.time.Instant;
import java.util.List;

public final class TestDtos {
    private TestDtos() {
    }

    public record Result(
            String id,
            String status,
            String message,
            long durationMs,
            String runId,
            String batchId,
            String initiatedBy,
            Instant createdAt) {
    }

    public record BatchResult(
            String batchId,
            String status,
            int passed,
            int failed,
            long durationMs,
            List<Result> results) {
    }
}
