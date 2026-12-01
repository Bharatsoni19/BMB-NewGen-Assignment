package com.bmb.banking.security;

import com.bmb.banking.auth.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class SecurityController {
    private final SecurityCheckService securityChecks;

    public SecurityController(SecurityCheckService securityChecks) {
        this.securityChecks = securityChecks;
    }

    @PostMapping("/security/checks")
    public SecurityCheckService.SecurityReport runChecks(HttpServletRequest request) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        return securityChecks.runAllChecks(actor, RateLimitFilter.clientIp(request));
    }

    @GetMapping("/security/events")
    public List<SecurityCheckService.SecurityEventRow> events(
            HttpServletRequest request, @RequestParam(defaultValue = "40") int limit) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        return securityChecks.recentEvents(limit, actor);
    }

    @GetMapping("/audit/failures")
    public List<SecurityCheckService.FailedTransactionRow> failures(
            HttpServletRequest request, @RequestParam(defaultValue = "40") int limit) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        return securityChecks.recentFailures(limit, actor);
    }

    @GetMapping("/audit/trail")
    public List<SecurityCheckService.AuditRow> trail(
            HttpServletRequest request, @RequestParam(defaultValue = "40") int limit) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        return securityChecks.recentAudits(limit, actor);
    }
}
