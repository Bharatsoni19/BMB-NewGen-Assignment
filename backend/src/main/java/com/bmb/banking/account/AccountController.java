package com.bmb.banking.account;

import com.bmb.banking.api.ApiException;
import com.bmb.banking.auth.Authorization;
import com.bmb.banking.auth.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {
    private final JdbcTemplate jdbc;
    private final Authorization authorization;

    public AccountController(JdbcTemplate jdbc, Authorization authorization) {
        this.jdbc = jdbc;
        this.authorization = authorization;
    }

    @GetMapping
    public List<Account> list(
            HttpServletRequest request,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(required = false) String branchId) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        authorization.requireDashboard(actor);
        int safeLimit = Math.max(1, Math.min(limit, 200));

        if ("CUSTOMER".equals(actor.role())) {
            return jdbc.query("""
                    SELECT a.account_id, a.customer_id, u.name AS customer_name, u.email AS customer_email, a.branch_id,
                           b.code AS branch_code, a.balance, a.status, a.transactions_blocked
                    FROM bank_accounts a
                    JOIN app_users u ON u.user_id = a.customer_id
                    JOIN branches b ON b.branch_id = a.branch_id
                    WHERE a.customer_id = ? AND a.account_id NOT LIKE 'TST%' AND a.account_id NOT LIKE 'LOAD%'
                    ORDER BY a.account_id
                    LIMIT ?
                    """, this::mapAccount, actor.id(), safeLimit);
        }

        if ("IT".equals(actor.role()) || ("MANAGER".equals(actor.role()) && branchId != null && !branchId.isBlank())) {
            if ("ALL".equalsIgnoreCase(branchId)) {
                return jdbc.query("""
                        SELECT a.account_id, a.customer_id, u.name AS customer_name, u.email AS customer_email, a.branch_id,
                               b.code AS branch_code, a.balance, a.status, a.transactions_blocked
                        FROM bank_accounts a
                        JOIN app_users u ON u.user_id = a.customer_id
                        JOIN branches b ON b.branch_id = a.branch_id
                        WHERE a.branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
                          AND a.account_id NOT LIKE 'TST%' AND a.account_id NOT LIKE 'LOAD%'
                          AND u.status = 'ACTIVE'
                        ORDER BY a.branch_id, a.account_id
                        LIMIT ?
                        """, this::mapAccount, safeLimit);
            }
            if (branchId != null && !branchId.isBlank()) {
                String normalizedBranch = branchId.trim().toUpperCase();
                if (!authorization.canAccessBranch(actor, normalizedBranch)) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "Branch outside coordination scope");
                }
                return jdbc.query("""
                        SELECT a.account_id, a.customer_id, u.name AS customer_name, u.email AS customer_email, a.branch_id,
                               b.code AS branch_code, a.balance, a.status, a.transactions_blocked
                        FROM bank_accounts a
                        JOIN app_users u ON u.user_id = a.customer_id
                        JOIN branches b ON b.branch_id = a.branch_id
                        WHERE a.branch_id = ? AND a.account_id NOT LIKE 'TST%' AND a.account_id NOT LIKE 'LOAD%'
                          AND u.status = 'ACTIVE'
                        ORDER BY a.account_id
                        LIMIT ?
                        """, this::mapAccount, normalizedBranch, safeLimit);
            }
            return jdbc.query("""
                    SELECT a.account_id, a.customer_id, u.name AS customer_name, u.email AS customer_email, a.branch_id,
                           b.code AS branch_code, a.balance, a.status, a.transactions_blocked
                    FROM bank_accounts a
                    JOIN app_users u ON u.user_id = a.customer_id
                    JOIN branches b ON b.branch_id = a.branch_id
                    WHERE a.branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
                      AND a.account_id NOT LIKE 'TST%' AND a.account_id NOT LIKE 'LOAD%'
                      AND u.status = 'ACTIVE'
                    ORDER BY a.branch_id, a.account_id
                    LIMIT ?
                    """, this::mapAccount, safeLimit);
        }

        return jdbc.query("""
                SELECT a.account_id, a.customer_id, u.name AS customer_name, u.email AS customer_email, a.branch_id,
                       b.code AS branch_code, a.balance, a.status, a.transactions_blocked
                FROM bank_accounts a
                JOIN app_users u ON u.user_id = a.customer_id
                JOIN branches b ON b.branch_id = a.branch_id
                WHERE a.branch_id = ? AND a.account_id NOT LIKE 'TST%' AND a.account_id NOT LIKE 'LOAD%'
                  AND u.status = 'ACTIVE'
                ORDER BY a.account_id
                LIMIT ?
                """, this::mapAccount, actor.branchId(), safeLimit);
    }

    private Account mapAccount(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new Account(
                rs.getString("account_id"),
                rs.getString("customer_id"),
                rs.getString("customer_name"),
                rs.getString("customer_email"),
                rs.getString("branch_id"),
                rs.getString("branch_code"),
                rs.getBigDecimal("balance"),
                rs.getString("status"),
                rs.getBoolean("transactions_blocked"));
    }

    public record Account(
            String accountId,
            String customerId,
            String customerName,
            String customerEmail,
            String branchId,
            String branchCode,
            BigDecimal balance,
            String status,
            boolean transactionsBlocked) {
    }
}
