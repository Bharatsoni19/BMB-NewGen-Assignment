package com.bmb.banking.auth;

import com.bmb.banking.api.ApiError;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;

@Component
public class AuthFilter extends OncePerRequestFilter {
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public AuthFilter(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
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
                WHERE s.token_hash = ? AND s.expires_at > CURRENT_TIMESTAMP AND u.status = 'ACTIVE'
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
