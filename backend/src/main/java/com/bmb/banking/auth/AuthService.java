package com.bmb.banking.auth;

import com.bmb.banking.api.ApiException;
import com.bmb.banking.security.SecurityEventRecorder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;

@Service
public class AuthService {
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final Set<String> ALLOWED_ROLES = Set.of("IT", "MANAGER", "CUSTOMER");
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final SecurityEventRecorder securityEvents;
    private final Duration sessionLifetime;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(
            JdbcTemplate jdbc,
            PasswordEncoder passwordEncoder,
            SecurityEventRecorder securityEvents,
            @Value("${bmb.session.lifetime:PT30M}") Duration sessionLifetime) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.securityEvents = securityEvents;
        this.sessionLifetime = sessionLifetime;
    }

    @Transactional
    public AuthDtos.LoginResponse login(AuthDtos.LoginRequest request, String clientIp) {
        String identity = request.identity().trim();
        var users = jdbc.query("""
                SELECT user_id, name, email, password_hash, role, branch_id, status
                FROM app_users
                WHERE LOWER(email) = LOWER(?) OR LOWER(user_id) = LOWER(?)
                """, (rs, rowNum) -> new LoginRow(
                rs.getString("user_id"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getString("password_hash"),
                rs.getString("role"),
                rs.getString("branch_id"),
                rs.getString("status")), identity, identity);

        if (users.isEmpty()) {
            securityEvents.record("LOGIN_FAILED", identity, clientIp, "DENIED", "Unknown user identity");
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid identity or password");
        }
        LoginRow row = users.get(0);
        if (!"ACTIVE".equals(row.status()) || !ALLOWED_ROLES.contains(row.role())
                || !passwordEncoder.matches(request.password(), row.passwordHash())) {
            securityEvents.record("LOGIN_FAILED", row.id(), clientIp, "DENIED",
                    "Invalid credentials or inactive/disallowed account");
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid identity or password");
        }

        jdbc.update("DELETE FROM auth_sessions WHERE expires_at <= CURRENT_TIMESTAMP(6)");

        byte[] rawToken = new byte[32];
        secureRandom.nextBytes(rawToken);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(rawToken);
        String tokenHash = TokenHash.sha256(token);
        jdbc.update("""
                INSERT INTO auth_sessions (token_hash, user_id, expires_at)
                VALUES (?, ?, TIMESTAMPADD(SECOND, ?, CURRENT_TIMESTAMP(6)))
                """, tokenHash, row.id(), sessionLifetime.toSeconds());
        Instant expiresAt = jdbc.queryForObject(
                "SELECT expires_at FROM auth_sessions WHERE token_hash = ?",
                (rs, rowNum) -> rs.getTimestamp("expires_at").toInstant(), tokenHash);

        securityEvents.record("LOGIN_SUCCESS", row.id(), clientIp, "ALLOWED",
                "Role " + row.role() + " authenticated");
        log.info("Authenticated user={} role={} branch={}", row.id(), row.role(), row.branchId());
        return new AuthDtos.LoginResponse(token,
                new SessionUser(row.id(), row.name(), row.email(), row.role(), row.branchId()), expiresAt);
    }

    @Transactional
    public void logout(String token) {
        if (token != null && !token.isBlank()) {
            jdbc.update("DELETE FROM auth_sessions WHERE token_hash = ?", TokenHash.sha256(token));
        }
    }

    private record LoginRow(
            String id, String name, String email, String passwordHash, String role, String branchId, String status) {
    }
}
