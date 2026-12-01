package com.bmb.banking.transaction;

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

import java.util.List;
import java.sql.Timestamp;
import java.time.Instant;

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
        authorization.requireEngine(actor);
        return transactionService.execute(request, actor);
    }

    @GetMapping("/transactions")
    public List<TransactionDtos.Result> list(
            HttpServletRequest request,
            @RequestParam(defaultValue = "20") int limit) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        authorization.requireEngine(actor);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        if ("MANAGER".equals(actor.role())) {
            return jdbc.query("""
                    SELECT DISTINCT t.transaction_id, t.transaction_type, t.source_account_id,
                           t.destination_account_id, t.amount, t.status, t.failure_reason,
                           t.initiated_by, t.worker_name, t.duration_ms, t.created_at, t.completed_at
                    FROM bank_transactions t
                    LEFT JOIN bank_accounts s ON s.account_id = t.source_account_id
                    LEFT JOIN bank_accounts d ON d.account_id = t.destination_account_id
                    WHERE s.branch_id = ? OR d.branch_id = ?
                    ORDER BY t.created_at DESC
                    LIMIT ?
                    """, TransactionProcessor::mapResult, actor.branchId(), actor.branchId(), safeLimit);
        }
        return jdbc.query("""
                SELECT transaction_id, transaction_type, source_account_id, destination_account_id,
                       amount, status, failure_reason, initiated_by, worker_name, duration_ms,
                       created_at, completed_at
                FROM bank_transactions
                ORDER BY created_at DESC
                LIMIT ?
                """, TransactionProcessor::mapResult, safeLimit);
    }

    @GetMapping("/dashboard/summary")
    public TransactionDtos.Summary summary(HttpServletRequest request) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        authorization.requireEngine(actor);
        boolean manager = "MANAGER".equals(actor.role());
        String sql = manager ? """
                SELECT COUNT(*) AS total,
                       SUM(CASE WHEN t.status = 'SUCCESS' THEN 1 ELSE 0 END) AS successful,
                       SUM(CASE WHEN t.status = 'FAILED' THEN 1 ELSE 0 END) AS failed,
                       SUM(CASE WHEN t.status = 'REJECTED' THEN 1 ELSE 0 END) AS rejected,
                       SUM(CASE WHEN t.created_at >= ? THEN 1 ELSE 0 END)
                         AS throughput
                FROM bank_transactions t
                WHERE t.transaction_id NOT LIKE 'TEST-%'
                  AND EXISTS (
                    SELECT 1 FROM bank_accounts a
                    WHERE a.branch_id = ?
                      AND a.account_id IN (t.source_account_id, t.destination_account_id)
                  )
                """ : """
                SELECT COUNT(DISTINCT t.transaction_id) AS total,
                       SUM(CASE WHEN t.status = 'SUCCESS' THEN 1 ELSE 0 END) AS successful,
                       SUM(CASE WHEN t.status = 'FAILED' THEN 1 ELSE 0 END) AS failed,
                       SUM(CASE WHEN t.status = 'REJECTED' THEN 1 ELSE 0 END) AS rejected,
                       SUM(CASE WHEN t.created_at >= ? THEN 1 ELSE 0 END)
                         AS throughput
                FROM bank_transactions t
                WHERE t.transaction_id NOT LIKE 'TEST-%'
                """;
        Timestamp oneMinuteAgo = Timestamp.from(Instant.now().minusSeconds(60));
        var rows = manager
                ? jdbc.queryForMap(sql, oneMinuteAgo, actor.branchId())
                : jdbc.queryForMap(sql, oneMinuteAgo);
        return new TransactionDtos.Summary(
                number(rows.get("total")),
                number(rows.get("successful")),
                number(rows.get("failed")),
                number(rows.get("rejected")),
                number(rows.get("throughput")));
    }

    private static long number(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }
}
