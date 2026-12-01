package com.bmb.banking.auth;

public record SessionUser(String id, String name, String email, String role, String branchId) {
}
