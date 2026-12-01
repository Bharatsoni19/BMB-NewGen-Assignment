package com.bmb.banking.profile;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class ProfileDtos {
    private ProfileDtos() {
    }

    public record Request(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Email @Size(max = 190) String email,
            @jakarta.validation.constraints.NotBlank @Pattern(regexp = "CUSTOMER") String requestedRole,
            @NotBlank String branchId) {
    }

    public record Decision(@jakarta.validation.constraints.NotBlank @Pattern(regexp = "APPROVE|REJECT") String decision) {
    }

    public record ProfileResponse(
            String requestId,
            String name,
            String email,
            String requestedRole,
            String branchId,
            String branchName,
            String status,
            java.time.Instant createdAt,
            String reviewedBy,
            java.time.Instant reviewedAt) {
    }

    public record DecisionResponse(
            String requestId,
            String status,
            String userId,
            String temporaryPassword,
            String accountId) {
    }
}
