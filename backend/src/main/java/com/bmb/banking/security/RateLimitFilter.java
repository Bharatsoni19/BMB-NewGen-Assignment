package com.bmb.banking.security;

import com.bmb.banking.api.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class RateLimitFilter extends OncePerRequestFilter {
    private static final long WINDOW_MILLIS = 60_000L;
    private final Map<String, Deque<Long>> buckets = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper;
    private final SecurityEventRecorder securityEvents;
    private final int loginLimit;
    private final int profileLimit;

    public RateLimitFilter(
            ObjectMapper objectMapper,
            SecurityEventRecorder securityEvents,
            @Value("${bmb.security.login-rate-limit:30}") int loginLimit,
            @Value("${bmb.security.profile-rate-limit:20}") int profileLimit) {
        this.objectMapper = objectMapper;
        this.securityEvents = securityEvents;
        this.loginLimit = loginLimit;
        this.profileLimit = profileLimit;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        return !"/api/v1/auth/login".equals(path) && !"/api/v1/profiles".equals(path);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        String ip = clientIp(request);
        int limit = "/api/v1/auth/login".equals(path) ? loginLimit : profileLimit;
        String key = path + "|" + ip;

        if (!allow(key, limit)) {
            securityEvents.record("RATE_LIMIT_BLOCK", null, ip, "BLOCKED",
                    "Exceeded limit of " + limit + " requests/min on " + path);
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType("application/json");
            objectMapper.writeValue(response.getOutputStream(),
                    new ApiError(Instant.now(), HttpStatus.TOO_MANY_REQUESTS.value(),
                            HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase(),
                            "Too many requests. Please wait a moment and try again."));
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean allow(String key, int limit) {
        long now = System.currentTimeMillis();
        long cutoff = now - WINDOW_MILLIS;
        Deque<Long> timestamps = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() < cutoff) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= limit) {
                return false;
            }
            timestamps.addLast(now);
            return true;
        }
    }

    public static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
