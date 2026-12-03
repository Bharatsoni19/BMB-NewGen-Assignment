package com.bmb.banking.auth;

import com.bmb.banking.api.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;

@Component
public class AuthFilter extends OncePerRequestFilter {
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final Duration sessionLifetime;

    public AuthFilter(
            JdbcTemplate jdbc,
            ObjectMapper objectMapper,
            @Value("${bmb.session.lifetime:PT30M}") Duration sessionLifetime) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.sessionLifetime = sessionLifetime;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/api/v1/")
                || "OPTIONS".equalsIgnoreCase(request.getMethod())
                || "/api/v1/auth/login".equals(path)
                || "/api/v1/branches".equals(path)
                || ("/api/v1/profiles".equals(path) && "POST".equalsIgnoreCase(request.getMethod()))
                || "/api/v1/health".equals(path);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            unauthorized(response);
            return;
        }

        String tokenHash = TokenHash.sha256(authorization.substring(7).trim());
        var users = jdbc.query("""
                SELECT u.user_id, u.name, u.email, u.role, u.branch_id
                FROM auth_sessions s
                JOIN app_users u ON u.user_id = s.user_id
                WHERE s.token_hash = ? AND s.expires_at > CURRENT_TIMESTAMP(6) AND u.status = 'ACTIVE'
                """, (rs, rowNum) -> new SessionUser(
                rs.getString("user_id"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getString("role"),
                rs.getString("branch_id")), tokenHash);

        if (users.isEmpty()) {
            unauthorized(response);
            return;
        }
        int extended = jdbc.update("""
                UPDATE auth_sessions SET expires_at = TIMESTAMPADD(SECOND, ?, CURRENT_TIMESTAMP(6))
                WHERE token_hash = ? AND expires_at > CURRENT_TIMESTAMP(6)
                """, sessionLifetime.toSeconds(), tokenHash);
        if (extended != 1) {
            unauthorized(response);
            return;
        }
        Instant expiresAt = jdbc.queryForObject(
                "SELECT expires_at FROM auth_sessions WHERE token_hash = ?",
                (rs, rowNum) -> rs.getTimestamp("expires_at").toInstant(), tokenHash);
        response.setHeader("X-Session-Expires-At", expiresAt.toString());
        request.setAttribute("actor", users.get(0));
        filterChain.doFilter(request, response);
    }

    private void unauthorized(HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType("application/json");
        objectMapper.writeValue(response.getOutputStream(),
                new ApiError(Instant.now(), HttpStatus.UNAUTHORIZED.value(),
                        HttpStatus.UNAUTHORIZED.getReasonPhrase(), "Sign in to continue"));
    }
}
