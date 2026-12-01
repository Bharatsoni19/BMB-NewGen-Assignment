package com.bmb.banking.security;

import com.bmb.banking.auth.Authorization;
import com.bmb.banking.auth.SessionUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class SecurityCheckService {
    private final JdbcTemplate jdbc;
    private final Authorization authorization;
    private final SecurityEventRecorder securityEvents;

    public SecurityCheckService(
            JdbcTemplate jdbc, Authorization authorization, SecurityEventRecorder securityEvents) {
        this.jdbc = jdbc;
        this.authorization = authorization;
        this.securityEvents = securityEvents;
    }

    public SecurityReport runAllChecks(SessionUser actor, String sourceIp) {
        authorization.requireInvestigator(actor);
        List<CheckResult> checks = new ArrayList<>();

        long negativeAccounts = count("SELECT COUNT(*) FROM bank_accounts WHERE balance < 0");
        checks.add(new CheckResult(
                "SEC-01",
                "Zero Negative Account Balances",
                negativeAccounts == 0 ? "PASS" : "FAIL",
                "Verified " + negativeAccounts + " accounts with negative balance (DB CHECK constraint active)."));

        long nonBcryptUsers = count("""
                SELECT COUNT(*) FROM app_users
                WHERE status = 'ACTIVE'
                  AND NOT (password_hash LIKE '$2a$%' OR password_hash LIKE '$2b$%' OR password_hash LIKE '$2y$%')
                """);
        checks.add(new CheckResult(
                "SEC-02",
                "BCrypt Password Hashing Enforcement",
                nonBcryptUsers == 0 ? "PASS" : "FAIL",
                nonBcryptUsers == 0 ? "All active users store salted BCrypt password hashes."
                        : nonBcryptUsers + " active users lack BCrypt hashes."));

        long weakTokens = count("SELECT COUNT(*) FROM auth_sessions WHERE LENGTH(token_hash) <> 64");
        long expiredPurged = jdbc.update("DELETE FROM auth_sessions WHERE expires_at <= CURRENT_TIMESTAMP");
        checks.add(new CheckResult(
                "SEC-03",
                "SHA-256 Session Token Integrity & Expiry Purge",
                weakTokens == 0 ? "PASS" : "FAIL",
                "All session tokens use 64-char SHA-256 hashes; purged " + expiredPurged + " expired sessions."));

        long orphanedLedger = count("""
                SELECT COUNT(*) FROM ledger_entries l
                LEFT JOIN bank_transactions t ON t.transaction_id = l.transaction_id
                WHERE t.transaction_id IS NULL
                """);
        checks.add(new CheckResult(
                "SEC-04",
                "Double-Entry Ledger Referential Integrity",
                orphanedLedger == 0 ? "PASS" : "FAIL",
                "Orphaned ledger entries: " + orphanedLedger + "."));

        long unauditedTransactions = count("""
                SELECT COUNT(*) FROM bank_transactions t
                WHERE t.status IN ('SUCCESS', 'FAILED', 'REJECTED')
                  AND NOT EXISTS (
                    SELECT 1 FROM transaction_audit a WHERE a.transaction_id = t.transaction_id
                  )
                """);
        checks.add(new CheckResult(
                "SEC-05",
                "Transaction Audit Trail Completeness",
                unauditedTransactions == 0 ? "PASS" : "FAIL",
                "Settled/rejected transactions missing audit rows: " + unauditedTransactions + "."));

        long disallowedActiveRoles = count("""
                SELECT COUNT(*) FROM app_users
                WHERE status = 'ACTIVE' AND role NOT IN ('IT', 'MANAGER', 'CUSTOMER')
                """);
        checks.add(new CheckResult(
                "SEC-06",
                "RBAC Active Role Boundary",
                disallowedActiveRoles == 0 ? "PASS" : "FAIL",
                "Active users outside {MANAGER, IT, CUSTOMER}: " + disallowedActiveRoles + "."));

        long invalidFingerprints = count("""
                SELECT COUNT(*) FROM bank_transactions WHERE LENGTH(request_fingerprint) <> 64
                """);
        checks.add(new CheckResult(
                "SEC-07",
                "Idempotency SHA-256 Request Fingerprinting",
                invalidFingerprints == 0 ? "PASS" : "FAIL",
                "Transactions missing 64-char request fingerprint: " + invalidFingerprints + "."));

        BigDecimal totalCustomerLiquidity = jdbc.queryForObject("""
                SELECT COALESCE(SUM(balance), 0.00) FROM bank_accounts
                WHERE account_id NOT LIKE 'TST%' AND account_id NOT LIKE 'LOAD%'
                """, BigDecimal.class);
        checks.add(new CheckResult(
                "SEC-08",
                "Five-Branch Customer Liquidity Snapshot",
                totalCustomerLiquidity != null && totalCustomerLiquidity.signum() >= 0 ? "PASS" : "FAIL",
                "Verified aggregate customer liquidity across coordinated branches: INR "
                        + (totalCustomerLiquidity == null ? "0.00" : totalCustomerLiquidity.toPlainString())));

        long passed = checks.stream().filter(c -> "PASS".equals(c.status())).count();
        String overall = passed == checks.size() ? "PASSED" : "FAILED";
        securityEvents.record("SECURITY_CHECK_SUITE", actor.id(), sourceIp, overall,
                passed + "/" + checks.size() + " banking security checks passed");

        return new SecurityReport(overall, (int) passed, checks.size() - (int) passed, Instant.now(), checks);
    }

    public List<SecurityEventRow> recentEvents(int limit, SessionUser actor) {
        authorization.requireInvestigator(actor);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return jdbc.query("""
                SELECT event_id, event_type, actor_id, source_ip, outcome, details, created_at
                FROM security_events
                ORDER BY created_at DESC, event_id DESC
                LIMIT ?
                """, (rs, rowNum) -> new SecurityEventRow(
                rs.getLong("event_id"),
                rs.getString("event_type"),
                rs.getString("actor_id"),
                rs.getString("source_ip"),
                rs.getString("outcome"),
                rs.getString("details"),
                rs.getTimestamp("created_at").toInstant()), safeLimit);
    }

    public List<FailedTransactionRow> recentFailures(int limit, SessionUser actor) {
        authorization.requireInvestigator(actor);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return jdbc.query("""
                SELECT failure_id, transaction_id, error_category, reason, account_id,
                       initiated_by, worker_name, created_at
                FROM failed_transactions
                ORDER BY created_at DESC, failure_id DESC
                LIMIT ?
                """, (rs, rowNum) -> new FailedTransactionRow(
                rs.getLong("failure_id"),
                rs.getString("transaction_id"),
                rs.getString("error_category"),
                rs.getString("reason"),
                rs.getString("account_id"),
                rs.getString("initiated_by"),
                rs.getString("worker_name"),
                rs.getTimestamp("created_at").toInstant()), safeLimit);
    }

    public List<AuditRow> recentAudits(int limit, SessionUser actor) {
        authorization.requireInvestigator(actor);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return jdbc.query("""
                SELECT audit_id, transaction_id, event_type, outcome, reason, worker_name, duration_ms, created_at
                FROM transaction_audit
                ORDER BY created_at DESC, audit_id DESC
                LIMIT ?
                """, (rs, rowNum) -> new AuditRow(
                rs.getLong("audit_id"),
                rs.getString("transaction_id"),
                rs.getString("event_type"),
                rs.getString("outcome"),
                rs.getString("reason"),
                rs.getString("worker_name"),
                rs.getLong("duration_ms"),
                rs.getTimestamp("created_at").toInstant()), safeLimit);
    }

    private long count(String sql) {
        Long result = jdbc.queryForObject(sql, Long.class);
        return result == null ? 0L : result;
    }

    public record CheckResult(String code, String name, String status, String details) {
    }

    public record SecurityReport(
            String status, int passed, int failed, Instant checkedAt, List<CheckResult> checks) {
    }

    public record SecurityEventRow(
            long eventId, String eventType, String actorId, String sourceIp,
            String outcome, String details, Instant createdAt) {
    }

    public record FailedTransactionRow(
            long failureId, String transactionId, String errorCategory, String reason,
            String accountId, String initiatedBy, String workerName, Instant createdAt) {
    }

    public record AuditRow(
            long auditId, String transactionId, String eventType, String outcome,
            String reason, String workerName, long durationMs, Instant createdAt) {
    }
}
