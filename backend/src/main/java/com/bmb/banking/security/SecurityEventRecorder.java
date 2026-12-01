package com.bmb.banking.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SecurityEventRecorder {
    private static final Logger log = LoggerFactory.getLogger(SecurityEventRecorder.class);
    private final JdbcTemplate jdbc;

    public SecurityEventRecorder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String eventType, String actorId, String sourceIp, String outcome, String details) {
        String safeActor = actorId == null || actorId.isBlank() ? "ANONYMOUS"
                : actorId.trim().substring(0, Math.min(24, actorId.trim().length()));
        String safeIp = sourceIp == null || sourceIp.isBlank() ? "unknown"
                : sourceIp.trim().substring(0, Math.min(64, sourceIp.trim().length()));
        String safeDetails = details == null ? "" : details.substring(0, Math.min(500, details.length()));
        jdbc.update("""
                INSERT INTO security_events (event_type, actor_id, source_ip, outcome, details)
                VALUES (?, ?, ?, ?, ?)
                """, eventType, safeActor, safeIp, outcome, safeDetails);
        if ("DENIED".equals(outcome) || "BLOCKED".equals(outcome) || "FAILED".equals(outcome)) {
            log.warn("securityEvent={} actor={} ip={} outcome={} details={}",
                    eventType, safeActor, safeIp, outcome, safeDetails);
        } else {
            log.info("securityEvent={} actor={} ip={} outcome={} details={}",
                    eventType, safeActor, safeIp, outcome, safeDetails);
        }
    }
}
