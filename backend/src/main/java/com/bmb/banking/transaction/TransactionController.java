package com.bmb.banking.transaction;

import com.bmb.banking.api.ApiException;
import com.bmb.banking.auth.Authorization;
import com.bmb.banking.auth.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@RestController
@RequestMapping("/api/v1")
public class TransactionController {
    private final TransactionService transactionService;
    private final JdbcTemplate jdbc;
    private final Authorization authorization;

    public TransactionController(
            TransactionService transactionService, JdbcTemplate jdbc, Authorization authorization) {
        this.transactionService = transactionService;
        this.jdbc = jdbc;
        this.authorization = authorization;
    }

    @PostMapping("/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionDtos.Result create(
            @Valid @RequestBody TransactionDtos.Request request,
            HttpServletRequest servletRequest) {
        SessionUser actor = (SessionUser) servletRequest.getAttribute("actor");
        authorization.requireTransactionActor(actor);
        return transactionService.execute(request, actor);
    }

    @GetMapping("/transactions")
    public List<TransactionDtos.Result> list(
            HttpServletRequest request,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String scope) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        authorization.requireDashboard(actor);
        int safeLimit = Math.max(1, Math.min(limit, 200));
        String normalizedType = normalizeFilter(type, Set.of("DEPOSIT", "WITHDRAWAL", "TRANSFER"), "type");
        String normalizedStatus = normalizeFilter(
                status, Set.of("PROCESSING", "SUCCESS", "FAILED", "REJECTED"), "status");
        StringBuilder sql = new StringBuilder("""
                SELECT t.transaction_id, t.transaction_type, t.source_account_id, t.destination_account_id,
                       u.name AS receiver_name, b.code AS receiver_branch_code,
                       t.amount, t.status, t.failure_reason, t.initiated_by, t.worker_name, t.duration_ms,
                       t.created_at, t.completed_at
                FROM bank_transactions t
                LEFT JOIN bank_accounts a ON a.account_id = t.destination_account_id
                LEFT JOIN app_users u ON u.user_id = a.customer_id
                LEFT JOIN branches b ON b.branch_id = a.branch_id
                WHERE t.transaction_id NOT LIKE 'TEST-%'
                  AND t.transaction_id NOT LIKE 'LOAD-%'
                  AND t.transaction_id NOT LIKE 'SIM-%'
                """);
        List<Object> parameters = new ArrayList<>();
        boolean networkScope = "IT".equals(actor.role())
                || ("MANAGER".equals(actor.role()) && "coordination".equalsIgnoreCase(scope));
        if (networkScope) {
            sql.append("""
                    AND EXISTS (
                      SELECT 1 FROM bank_accounts a
                      WHERE a.branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
                        AND a.account_id IN (t.source_account_id, t.destination_account_id)
                    )
                    """);
        } else if ("MANAGER".equals(actor.role())) {
            sql.append("""
                    AND EXISTS (
                      SELECT 1 FROM bank_accounts a
                      WHERE a.branch_id = ?
                        AND a.account_id IN (t.source_account_id, t.destination_account_id)
                    )
                    """);
            parameters.add(actor.branchId());
        } else {
            sql.append("""
                    AND EXISTS (
                      SELECT 1 FROM bank_accounts a
                      WHERE a.customer_id = ?
                        AND a.account_id IN (t.source_account_id, t.destination_account_id)
                    )
                    """);
            parameters.add(actor.id());
        }
        if (search != null && !search.isBlank()) {
            String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
            sql.append("""
                    AND (LOWER(t.transaction_id) LIKE ?
                         OR LOWER(COALESCE(t.source_account_id, '')) LIKE ?
                         OR LOWER(COALESCE(t.destination_account_id, '')) LIKE ?)
                    """);
            parameters.add(pattern);
            parameters.add(pattern);
            parameters.add(pattern);
        }
        if (normalizedType != null) {
            sql.append("AND t.transaction_type = ? ");
            parameters.add(normalizedType);
        }
        if (normalizedStatus != null) {
            sql.append("AND t.status = ? ");
            parameters.add(normalizedStatus);
        }
        sql.append("ORDER BY t.created_at DESC LIMIT ?");
        parameters.add(safeLimit);
        return jdbc.query(sql.toString(), TransactionProcessor::mapResult, parameters.toArray());
    }

    @GetMapping("/dashboard/summary")
    public TransactionDtos.Summary summary(
            HttpServletRequest request,
            @RequestParam(required = false) String scope) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        authorization.requireDashboard(actor);
        boolean networkScope = "IT".equals(actor.role())
                || ("MANAGER".equals(actor.role()) && "coordination".equalsIgnoreCase(scope));
        boolean manager = "MANAGER".equals(actor.role()) && !networkScope;

        String sql;
        if (networkScope) {
            sql = """
                    SELECT COUNT(DISTINCT t.transaction_id) AS total,
                           SUM(CASE WHEN t.status = 'SUCCESS' THEN 1 ELSE 0 END) AS successful,
                           SUM(CASE WHEN t.status = 'FAILED' THEN 1 ELSE 0 END) AS failed,
                           SUM(CASE WHEN t.status = 'REJECTED' THEN 1 ELSE 0 END) AS rejected,
                           SUM(CASE WHEN t.created_at >= ? THEN 1 ELSE 0 END) AS throughput
                    FROM bank_transactions t
                    WHERE t.transaction_id NOT LIKE 'TEST-%'
                      AND t.transaction_id NOT LIKE 'LOAD-%'
                      AND t.transaction_id NOT LIKE 'SIM-%'
                      AND EXISTS (
                        SELECT 1 FROM bank_accounts a
                        WHERE a.branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
                          AND a.account_id IN (t.source_account_id, t.destination_account_id)
                      )
                    """;
        } else if (manager) {
            sql = """
                    SELECT COUNT(*) AS total,
                           SUM(CASE WHEN t.status = 'SUCCESS' THEN 1 ELSE 0 END) AS successful,
                           SUM(CASE WHEN t.status = 'FAILED' THEN 1 ELSE 0 END) AS failed,
                           SUM(CASE WHEN t.status = 'REJECTED' THEN 1 ELSE 0 END) AS rejected,
                           SUM(CASE WHEN t.created_at >= ? THEN 1 ELSE 0 END) AS throughput
                    FROM bank_transactions t
                    WHERE t.transaction_id NOT LIKE 'TEST-%'
                      AND t.transaction_id NOT LIKE 'LOAD-%'
                      AND t.transaction_id NOT LIKE 'SIM-%'
                      AND EXISTS (
                        SELECT 1 FROM bank_accounts a
                        WHERE a.branch_id = ?
                          AND a.account_id IN (t.source_account_id, t.destination_account_id)
                      )
                    """;
        } else {
            sql = """
                    SELECT COUNT(DISTINCT t.transaction_id) AS total,
                           SUM(CASE WHEN t.status = 'SUCCESS' THEN 1 ELSE 0 END) AS successful,
                           SUM(CASE WHEN t.status = 'FAILED' THEN 1 ELSE 0 END) AS failed,
                           SUM(CASE WHEN t.status = 'REJECTED' THEN 1 ELSE 0 END) AS rejected,
                           SUM(CASE WHEN t.created_at >= ? THEN 1 ELSE 0 END) AS throughput
                    FROM bank_transactions t
                    WHERE t.transaction_id NOT LIKE 'TEST-%'
                      AND t.transaction_id NOT LIKE 'LOAD-%'
                      AND t.transaction_id NOT LIKE 'SIM-%'
                      AND EXISTS (
                        SELECT 1 FROM bank_accounts a
                        WHERE a.customer_id = ?
                          AND a.account_id IN (t.source_account_id, t.destination_account_id)
                      )
                    """;
        }
        Timestamp oneMinuteAgo = Timestamp.from(Instant.now().minusSeconds(60));
        var rows = networkScope
                ? jdbc.queryForMap(sql, oneMinuteAgo)
                : manager
                ? jdbc.queryForMap(sql, oneMinuteAgo, actor.branchId())
                : jdbc.queryForMap(sql, oneMinuteAgo, actor.id());
        return new TransactionDtos.Summary(
                number(rows.get("total")),
                number(rows.get("successful")),
                number(rows.get("failed")),
                number(rows.get("rejected")),
                number(rows.get("throughput")));
    }

    @GetMapping("/dashboard/cashflow")
    public TransactionDtos.Cashflow cashflow(
            HttpServletRequest request,
            @RequestParam(required = false) String scope) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        authorization.requireEngine(actor);
        boolean networkScope = "IT".equals(actor.role()) || "coordination".equalsIgnoreCase(scope);
        var totals = networkScope
                ? jdbc.queryForMap("""
                        SELECT COALESCE(SUM(CASE WHEN t.transaction_type = 'DEPOSIT' THEN t.amount ELSE 0 END), 0)
                                 AS deposits,
                               COALESCE(SUM(CASE WHEN t.transaction_type = 'WITHDRAWAL' THEN t.amount ELSE 0 END), 0)
                                 AS withdrawals
                        FROM bank_transactions t
                        WHERE t.status = 'SUCCESS'
                          AND t.transaction_id NOT LIKE 'TEST-%'
                          AND t.transaction_id NOT LIKE 'LOAD-%'
                          AND t.transaction_id NOT LIKE 'SIM-%'
                          AND t.transaction_type IN ('DEPOSIT', 'WITHDRAWAL')
                          AND ((t.transaction_type = 'DEPOSIT' AND EXISTS (
                                  SELECT 1 FROM bank_accounts a
                                  WHERE a.account_id = t.destination_account_id
                                    AND a.branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
                               ))
                            OR (t.transaction_type = 'WITHDRAWAL' AND EXISTS (
                                  SELECT 1 FROM bank_accounts a
                                  WHERE a.account_id = t.source_account_id
                                    AND a.branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
                               )))
                        """)
                : jdbc.queryForMap("""
                        SELECT COALESCE(SUM(CASE WHEN t.transaction_type = 'DEPOSIT' THEN t.amount ELSE 0 END), 0)
                                 AS deposits,
                               COALESCE(SUM(CASE WHEN t.transaction_type = 'WITHDRAWAL' THEN t.amount ELSE 0 END), 0)
                                 AS withdrawals
                        FROM bank_transactions t
                        WHERE t.status = 'SUCCESS'
                          AND t.transaction_id NOT LIKE 'TEST-%'
                          AND t.transaction_id NOT LIKE 'LOAD-%'
                          AND t.transaction_id NOT LIKE 'SIM-%'
                          AND t.transaction_type IN ('DEPOSIT', 'WITHDRAWAL')
                          AND ((t.transaction_type = 'DEPOSIT' AND EXISTS (
                                  SELECT 1 FROM bank_accounts a
                                  WHERE a.account_id = t.destination_account_id AND a.branch_id = ?
                               ))
                            OR (t.transaction_type = 'WITHDRAWAL' AND EXISTS (
                                  SELECT 1 FROM bank_accounts a
                                  WHERE a.account_id = t.source_account_id AND a.branch_id = ?
                               )))
                        """, actor.branchId(), actor.branchId());
        java.math.BigDecimal deposits = decimal(totals.get("deposits"));
        java.math.BigDecimal withdrawals = decimal(totals.get("withdrawals"));
        return new TransactionDtos.Cashflow(deposits, withdrawals, deposits.subtract(withdrawals));
    }

    private static String normalizeFilter(String value, Set<String> allowed, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Unsupported transaction " + field);
        }
        return normalized;
    }

    private static long number(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private static java.math.BigDecimal decimal(Object value) {
        return value instanceof java.math.BigDecimal amount ? amount : new java.math.BigDecimal(value.toString());
    }
}
