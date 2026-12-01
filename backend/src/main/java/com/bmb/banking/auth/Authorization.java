package com.bmb.banking.auth;

import com.bmb.banking.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class Authorization {
    public static final Set<String> COORDINATED_BRANCHES = Set.of("BR01", "BR02", "BR03", "BR04", "BR05");

    public void requireEngine(SessionUser actor) {
        if (actor == null || !("MANAGER".equals(actor.role()) || "IT".equals(actor.role()))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This account cannot access the engine console", "FORBIDDEN");
        }
    }

    public void requireDashboard(SessionUser actor) {
        if (actor == null || !("MANAGER".equals(actor.role())
                || "IT".equals(actor.role())
                || "CUSTOMER".equals(actor.role()))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This account cannot access the dashboard", "FORBIDDEN");
        }
    }

    public void requireTransactionActor(SessionUser actor) {
        if (actor == null || !("MANAGER".equals(actor.role()) || "CUSTOMER".equals(actor.role()))) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "IT accounts have read-only audit access and cannot post financial transactions",
                    "FORBIDDEN");
        }
    }

    public void requireInvestigator(SessionUser actor) {
        if (actor == null || !("MANAGER".equals(actor.role()) || "IT".equals(actor.role()))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Manager or IT access is required", "FORBIDDEN");
        }
    }

    public void requireManager(SessionUser actor) {
        if (actor == null || !"MANAGER".equals(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Manager access is required", "FORBIDDEN");
        }
    }

    public boolean canAccessBranch(SessionUser actor, String branchId) {
        if (actor == null || branchId == null) {
            return false;
        }
        if ("MANAGER".equals(actor.role())) {
            return branchId.equals(actor.branchId()) || COORDINATED_BRANCHES.contains(branchId);
        }
        if ("IT".equals(actor.role())) {
            return COORDINATED_BRANCHES.contains(branchId);
        }
        return false;
    }
}
