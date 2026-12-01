package com.bmb.banking.test;

public final class TestDtos {
    private TestDtos() {
    }

    public record Result(String id, String status, String message, long durationMs) {
    }
}
