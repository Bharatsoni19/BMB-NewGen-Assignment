package com.bmb.banking.auth;

import com.bmb.banking.api.ApiException;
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

@Service
public class AuthService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final Duration sessionLifetime;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(
            JdbcTemplate jdbc,
            PasswordEncoder passwordEncoder,
            @Value("${bmb.session.lifetime:PT12H}") Duration sessionLifetime) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.sessionLifetime = sessionLifetime;
    }

    @Transactional
    public AuthDtos.LoginResponse login(AuthDtos.LoginRequest request) {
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
                rs.getString("status")), request.identity().trim(), request.identity().trim());

        if (users.isEmpty()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid identity or password");
        }
        LoginRow row = users.get(0);
        if (!"ACTIVE".equals(row.status()) || !passwordEncoder.matches(request.password(), row.passwordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid identity or password");
        }

        byte[] rawToken = new byte[32];
        secureRandom.nextBytes(rawToken);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(rawToken);
        jdbc.update("""
                INSERT INTO auth_sessions (token_hash, user_id, expires_at)
                VALUES (?, ?, ?)
                """, TokenHash.sha256(token), row.id(), Instant.now().plus(sessionLifetime));

        return new AuthDtos.LoginResponse(token,
                new SessionUser(row.id(), row.name(), row.email(), row.role(), row.branchId()));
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
