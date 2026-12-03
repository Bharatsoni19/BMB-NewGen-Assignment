package com.bmb.banking.account;

import com.bmb.banking.api.ApiException;
import com.bmb.banking.auth.Authorization;
import com.bmb.banking.auth.SessionUser;
import com.bmb.banking.security.SecurityEventRecorder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/accounts")
public class AccountControlController {
    private static final BigDecimal MINIMUM_BALANCE = new BigDecimal("5000.00");

    private final JdbcTemplate jdbc;
    private final Authorization authorization;
    private final SecurityEventRecorder securityEvents;

    public AccountControlController(
            JdbcTemplate jdbc, Authorization authorization, SecurityEventRecorder securityEvents) {
        this.jdbc = jdbc;
        this.authorization = authorization;
        this.securityEvents = securityEvents;
    }

    @PostMapping("/{accountId}/status")
    @Transactional
    public AccountStatus updateStatus(
            @PathVariable String accountId,
            @Valid @RequestBody StatusRequest input,
            HttpServletRequest request) {
        SessionUser actor = actor(request);
        authorization.requireInvestigator(actor);
        AccountRow account = findAccount(accountId);
        requireBranchAccess(actor, account.branchId());

        String status = input.status().trim().toUpperCase(Locale.ROOT);
        if (!List.of("ACTIVE", "BLOCKED", "RECEIVE_ONLY").contains(status)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Status must be ACTIVE, BLOCKED, or RECEIVE_ONLY");
        }
        if ("RECEIVE_ONLY".equals(status)) {
            authorization.requireManager(actor);
        }
        if ("ACTIVE".equals(status) && account.balance().compareTo(MINIMUM_BALANCE) <= 0) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Accounts must have a balance above ₹5,000 before full access can be restored");
        }
        jdbc.update("UPDATE bank_accounts SET status = ? WHERE account_id = ?", status, accountId);
        securityEvents.record("ACCOUNT_STATUS_CHANGED", actor.id(), request.getRemoteAddr(), "ALLOWED",
                "account=" + accountId + " status=" + status);
        return new AccountStatus(accountId, status, account.balance(), account.transactionsBlocked());
    }

    @PostMapping("/{accountId}/requests")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public ControlRequest submitRequest(
            @PathVariable String accountId,
            @Valid @RequestBody CustomerRequest input,
            HttpServletRequest request) {
        SessionUser actor = actor(request);
        if (!"CUSTOMER".equals(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only customers can submit account control requests");
        }
        AccountRow account = findAccount(accountId);
        if (!actor.id().equals(account.customerId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Customers may only request changes to their own account");
        }
        String type = input.requestType().trim().toUpperCase(Locale.ROOT);
        Integer pending = jdbc.queryForObject("""
                SELECT COUNT(*) FROM account_control_requests
                WHERE account_id = ? AND request_type = ? AND status = 'PENDING'
                """, Integer.class, accountId, type);
        if (pending != null && pending > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "A matching request is already awaiting review");
        }
        String id = "ACR-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO account_control_requests
                  (request_id, account_id, customer_id, request_type, reason)
                VALUES (?, ?, ?, ?, ?)
                """, id, accountId, actor.id(), type, input.reason().trim());
        securityEvents.record("ACCOUNT_CONTROL_REQUESTED", actor.id(), request.getRemoteAddr(), "ALLOWED",
                "request=" + id + " account=" + accountId + " type=" + type);
        return getRequest(id);
    }

    @GetMapping("/requests")
    public List<ControlRequest> listRequests(
            HttpServletRequest request,
            @RequestParam(defaultValue = "PENDING") String status) {
        SessionUser actor = actor(request);
        authorization.requireInvestigator(actor);
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!List.of("PENDING", "APPROVED", "REJECTED", "ALL").contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Status must be PENDING, APPROVED, REJECTED, or ALL");
        }
        StringBuilder sql = new StringBuilder("""
                SELECT r.request_id, r.account_id, r.customer_id, u.name AS customer_name,
                       r.request_type, r.reason, r.status, r.requested_at, r.reviewed_by, r.reviewed_at
                FROM account_control_requests r
                JOIN app_users u ON u.user_id = r.customer_id
                JOIN bank_accounts a ON a.account_id = r.account_id
                WHERE a.branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
                """);
        if (!"ALL".equals(normalized)) {
            sql.append("AND r.status = ? ");
        }
        sql.append("ORDER BY r.requested_at DESC");
        return "ALL".equals(normalized)
                ? jdbc.query(sql.toString(), this::mapRequest)
                : jdbc.query(sql.toString(), this::mapRequest, normalized);
    }

    @PostMapping("/requests/{requestId}/decision")
    @Transactional
    public ControlRequest decide(
            @PathVariable String requestId,
            @Valid @RequestBody DecisionRequest input,
            HttpServletRequest request) {
        SessionUser actor = actor(request);
        authorization.requireInvestigator(actor);
        List<ControlRequest> requests = jdbc.query("""
                SELECT r.request_id, r.account_id, r.customer_id, u.name AS customer_name,
                       r.request_type, r.reason, r.status, r.requested_at, r.reviewed_by, r.reviewed_at
                FROM account_control_requests r
                JOIN app_users u ON u.user_id = r.customer_id
                WHERE r.request_id = ? FOR UPDATE
                """, this::mapRequest, requestId);
        if (requests.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Account control request was not found");
        }
        ControlRequest controlRequest = requests.get(0);
        AccountRow account = findAccount(controlRequest.accountId());
        requireBranchAccess(actor, account.branchId());
        if (!"PENDING".equals(controlRequest.status())) {
            throw new ApiException(HttpStatus.CONFLICT, "This request has already been reviewed");
        }
        String decision = input.decision().trim().toUpperCase(Locale.ROOT);
        if (!List.of("APPROVE", "REJECT").contains(decision)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Decision must be APPROVE or REJECT");
        }
        String status = "APPROVE".equals(decision) ? "APPROVED" : "REJECTED";
        if ("APPROVED".equals(status)) {
            if ("UNBLOCK_ACCOUNT".equals(controlRequest.requestType())
                    && account.balance().compareTo(MINIMUM_BALANCE) <= 0) {
                authorization.requireManager(actor);
            }
            applyRequestedChange(controlRequest.requestType(), account);
        }
        jdbc.update("""
                UPDATE account_control_requests
                SET status = ?, reviewed_by = ?, reviewed_at = CURRENT_TIMESTAMP
                WHERE request_id = ?
                """, status, actor.id(), requestId);
        securityEvents.record("ACCOUNT_CONTROL_REVIEWED", actor.id(), request.getRemoteAddr(), "ALLOWED",
                "request=" + requestId + " decision=" + decision);
        return getRequest(requestId);
    }

    private void applyRequestedChange(String type, AccountRow account) {
        switch (type) {
            case "BLOCK_ACCOUNT" ->
                    jdbc.update("UPDATE bank_accounts SET status = 'BLOCKED' WHERE account_id = ?", account.accountId());
            case "UNBLOCK_ACCOUNT" -> {
                String status = account.balance().compareTo(MINIMUM_BALANCE) > 0 ? "ACTIVE" : "RECEIVE_ONLY";
                jdbc.update("UPDATE bank_accounts SET status = ? WHERE account_id = ?", status, account.accountId());
            }
            case "BLOCK_TRANSACTIONS" ->
                    jdbc.update("UPDATE bank_accounts SET transactions_blocked = TRUE WHERE account_id = ?",
                            account.accountId());
            case "UNBLOCK_TRANSACTIONS" ->
                    jdbc.update("UPDATE bank_accounts SET transactions_blocked = FALSE WHERE account_id = ?",
                            account.accountId());
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "Unsupported account control request");
        }
    }

    private AccountRow findAccount(String accountId) {
        List<AccountRow> rows = jdbc.query("""
                SELECT account_id, customer_id, branch_id, balance, transactions_blocked
                FROM bank_accounts WHERE account_id = ? FOR UPDATE
                """, (rs, rowNum) -> new AccountRow(
                rs.getString("account_id"),
                rs.getString("customer_id"),
                rs.getString("branch_id"),
                rs.getBigDecimal("balance"),
                rs.getBoolean("transactions_blocked")), accountId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Account was not found");
        }
        return rows.get(0);
    }

    private ControlRequest getRequest(String id) {
        return jdbc.queryForObject("""
                SELECT r.request_id, r.account_id, r.customer_id, u.name AS customer_name,
                       r.request_type, r.reason, r.status, r.requested_at, r.reviewed_by, r.reviewed_at
                FROM account_control_requests r
                JOIN app_users u ON u.user_id = r.customer_id
                WHERE r.request_id = ?
                """, this::mapRequest, id);
    }

    private ControlRequest mapRequest(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new ControlRequest(
                rs.getString("request_id"),
                rs.getString("account_id"),
                rs.getString("customer_id"),
                rs.getString("customer_name"),
                rs.getString("request_type"),
                rs.getString("reason"),
                rs.getString("status"),
                rs.getTimestamp("requested_at").toInstant(),
                rs.getString("reviewed_by"),
                rs.getTimestamp("reviewed_at") == null ? null : rs.getTimestamp("reviewed_at").toInstant());
    }

    private void requireBranchAccess(SessionUser actor, String branchId) {
        if (!authorization.canAccessBranch(actor, branchId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Account is outside your branch access");
        }
    }

    private static SessionUser actor(HttpServletRequest request) {
        return (SessionUser) request.getAttribute("actor");
    }

    public record StatusRequest(@NotBlank @Size(max = 16) String status) {
    }

    public record CustomerRequest(
            @NotBlank @Pattern(regexp = "BLOCK_ACCOUNT|UNBLOCK_ACCOUNT|BLOCK_TRANSACTIONS|UNBLOCK_TRANSACTIONS")
            String requestType,
            @NotBlank @Size(max = 240) String reason) {
    }

    public record DecisionRequest(@NotBlank @Size(max = 12) String decision) {
    }

    public record AccountStatus(String accountId, String status, BigDecimal balance, boolean transactionsBlocked) {
    }

    public record ControlRequest(
            String requestId,
            String accountId,
            String customerId,
            String customerName,
            String requestType,
            String reason,
            String status,
            Instant requestedAt,
            String reviewedBy,
            Instant reviewedAt) {
    }

    private record AccountRow(
            String accountId, String customerId, String branchId, BigDecimal balance, boolean transactionsBlocked) {
    }
}
