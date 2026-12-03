package com.bmb.banking.profile;

import com.bmb.banking.api.ApiException;
import com.bmb.banking.auth.Authorization;
import com.bmb.banking.auth.SessionUser;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ProfileService {
    private static final char[] PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%".toCharArray();
    private final JdbcTemplate jdbc;
    private final Authorization authorization;
    private final PasswordEncoder passwordEncoder;
    private final SecureRandom secureRandom = new SecureRandom();

    public ProfileService(JdbcTemplate jdbc, Authorization authorization, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.authorization = authorization;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public ProfileDtos.ProfileResponse submit(ProfileDtos.Request request) {
        Integer branchExists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM branches WHERE branch_id = ?", Integer.class, request.branchId());
        if (branchExists == null || branchExists == 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Choose a valid branch");
        }
        Integer emailExists = jdbc.queryForObject("""
                SELECT COUNT(*) FROM app_users WHERE LOWER(email) = LOWER(?)
                """, Integer.class, request.email().trim());
        if (emailExists != null && emailExists > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "An account already uses this email");
        }
        Integer pendingRequestExists = jdbc.queryForObject("""
                SELECT COUNT(*) FROM profile_requests
                WHERE LOWER(email) = LOWER(?) AND status = 'PENDING'
                """, Integer.class, request.email().trim());
        if (pendingRequestExists != null && pendingRequestExists > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "A request for this email is already pending");
        }

        String requestId = "REQ" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        jdbc.update("""
                INSERT INTO profile_requests (request_id, name, email, requested_role, branch_id)
                VALUES (?, ?, ?, ?, ?)
                """, requestId, request.name().trim(), request.email().trim().toLowerCase(),
                request.requestedRole(), request.branchId());
        return getProfile(requestId);
    }

    public List<ProfileDtos.ProfileResponse> list(String requestedStatus, SessionUser actor) {
        authorization.requireManager(actor);
        String status = requestedStatus.toUpperCase(Locale.ROOT);
        if (!List.of("PENDING", "APPROVED", "REJECTED", "ALL").contains(status)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Status must be PENDING, APPROVED, REJECTED, or ALL");
        }
        String statusFilter = "ALL".equals(status) ? "" : "AND p.status = ? ";
        String sql = """
                SELECT p.request_id, p.name, p.email, p.requested_role, p.branch_id,
                       b.name AS branch_name, p.status, p.created_at, p.reviewed_by, p.reviewed_at
                FROM profile_requests p
                JOIN branches b ON b.branch_id = p.branch_id
                WHERE p.requested_role = 'CUSTOMER'
                """ + statusFilter + """
                ORDER BY p.created_at DESC
                """;
        return "ALL".equals(status) ? jdbc.query(sql, this::mapProfile)
                : jdbc.query(sql, this::mapProfile, status);
    }

    private ProfileDtos.ProfileResponse mapProfile(java.sql.ResultSet rs, int rowNum)
            throws java.sql.SQLException {
        return new ProfileDtos.ProfileResponse(
                rs.getString("request_id"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getString("requested_role"),
                rs.getString("branch_id"),
                rs.getString("branch_name"),
                rs.getString("status"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getString("reviewed_by"),
                rs.getTimestamp("reviewed_at") == null ? null : rs.getTimestamp("reviewed_at").toInstant());
    }

    @Transactional
    public ProfileDtos.DecisionResponse decide(String requestId, ProfileDtos.Decision decision, SessionUser actor) {
        authorization.requireManager(actor);
        var profiles = jdbc.query("""
                SELECT request_id, name, email, requested_role, branch_id, status
                FROM profile_requests WHERE request_id = ? FOR UPDATE
                """, (rs, rowNum) -> new PendingProfile(
                rs.getString("request_id"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getString("requested_role"),
                rs.getString("branch_id"),
                rs.getString("status")), requestId);
        if (profiles.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Profile request was not found");
        }
        PendingProfile profile = profiles.get(0);
        if (!"PENDING".equals(profile.status())) {
            throw new ApiException(HttpStatus.CONFLICT, "This profile request has already been reviewed");
        }
        if (!"CUSTOMER".equals(profile.requestedRole())) {
            throw new ApiException(HttpStatus.CONFLICT, "Only customer ID requests can be approved");
        }

        String status = "APPROVE".equals(decision.decision()) ? "APPROVED" : "REJECTED";
        jdbc.update("""
                UPDATE profile_requests
                SET status = ?, reviewed_by = ?, reviewed_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, status, actor.id(), requestId);

        if ("REJECTED".equals(status)) {
            return new ProfileDtos.DecisionResponse(requestId, status, null, null, null);
        }

        String userId = "CUS" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        String accountId = "ACC" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        String temporaryPassword = generatePassword();
        jdbc.update("""
                INSERT INTO app_users (user_id, name, email, password_hash, role, branch_id, status)
                VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE')
                """, userId, profile.name(), profile.email(), passwordEncoder.encode(temporaryPassword),
                "CUSTOMER", profile.branchId());
        jdbc.update("""
                INSERT INTO bank_accounts (account_id, customer_id, branch_id, balance, status)
                VALUES (?, ?, ?, 0.00, 'RECEIVE_ONLY')
                """, accountId, userId, profile.branchId());
        return new ProfileDtos.DecisionResponse(requestId, status, userId, temporaryPassword, accountId);
    }

    private ProfileDtos.ProfileResponse getProfile(String requestId) {
        return jdbc.queryForObject("""
                SELECT p.request_id, p.name, p.email, p.requested_role, p.branch_id,
                       b.name AS branch_name, p.status, p.created_at, p.reviewed_by, p.reviewed_at
                FROM profile_requests p
                JOIN branches b ON b.branch_id = p.branch_id
                WHERE p.request_id = ?
                """, this::mapProfile, requestId);
    }

    private String generatePassword() {
        StringBuilder password = new StringBuilder(20);
        for (int i = 0; i < 20; i++) {
            password.append(PASSWORD_CHARS[secureRandom.nextInt(PASSWORD_CHARS.length)]);
        }
        return password.toString();
    }

    private record PendingProfile(
            String requestId, String name, String email, String requestedRole, String branchId, String status) {
    }
}
