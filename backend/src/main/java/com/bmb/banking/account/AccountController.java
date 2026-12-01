package com.bmb.banking.account;

import com.bmb.banking.auth.Authorization;
import com.bmb.banking.auth.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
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
            @RequestParam(defaultValue = "20") int limit) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        authorization.requireEngine(actor);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        if ("MANAGER".equals(actor.role())) {
            return jdbc.query("""
                    SELECT a.account_id, a.customer_id, u.name AS customer_name, a.branch_id,
                           b.code AS branch_code, a.balance, a.status
                    FROM bank_accounts a
                    JOIN app_users u ON u.user_id = a.customer_id
                    JOIN branches b ON b.branch_id = a.branch_id
                    WHERE a.branch_id = ? AND a.account_id NOT LIKE 'TST%'
                    WHERE a.account_id NOT LIKE 'TST%'
                    ORDER BY a.account_id
                    LIMIT ?
                    """, this::mapAccount, actor.branchId(), safeLimit);
        }
        return jdbc.query("""
                SELECT a.account_id, a.customer_id, u.name AS customer_name, a.branch_id,
                       b.code AS branch_code, a.balance, a.status
                FROM bank_accounts a
                JOIN app_users u ON u.user_id = a.customer_id
                JOIN branches b ON b.branch_id = a.branch_id
                ORDER BY a.account_id
                LIMIT ?
                """, this::mapAccount, safeLimit);
    }

    private Account mapAccount(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new Account(
                rs.getString("account_id"),
                rs.getString("customer_id"),
                rs.getString("customer_name"),
                rs.getString("branch_id"),
                rs.getString("branch_code"),
                rs.getBigDecimal("balance"),
                rs.getString("status"));
    }

    public record Account(
            String accountId,
            String customerId,
            String customerName,
            String branchId,
            String branchCode,
            BigDecimal balance,
            String status) {
    }
}
