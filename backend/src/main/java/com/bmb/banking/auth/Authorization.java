package com.bmb.banking.auth;

import com.bmb.banking.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class Authorization {
    private static final Set<String> ENGINE_ROLES = Set.of("LEADER", "ADMIN_HEAD", "MANAGER");

    public void requireEngine(SessionUser actor) {
        if (actor == null || !ENGINE_ROLES.contains(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This account cannot access the engine console");
        }
    }

    public void requireLeader(SessionUser actor) {
        if (actor == null || !"LEADER".equals(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Leader access is required");
        }
    }

    public void requireInvestigator(SessionUser actor) {
        if (actor == null || !Set.of("LEADER", "ADMIN_HEAD").contains(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Leader or Admin Head access is required");
        }
    }

    public boolean canAccessBranch(SessionUser actor, String branchId) {
        return "LEADER".equals(actor.role()) || "ADMIN_HEAD".equals(actor.role())
                || ("MANAGER".equals(actor.role()) && branchId != null && branchId.equals(actor.branchId()));
    }
}
