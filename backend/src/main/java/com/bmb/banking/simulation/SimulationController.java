package com.bmb.banking.simulation;

import com.bmb.banking.auth.SessionUser;
import com.bmb.banking.security.RateLimitFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class SimulationController {
    private final SimulationService simulationService;

    public SimulationController(SimulationService simulationService) {
        this.simulationService = simulationService;
    }

    @GetMapping("/coordination/overview")
    public SimulationService.CoordinationOverview overview(HttpServletRequest request) {
        return simulationService.overview((SessionUser) request.getAttribute("actor"));
    }

    @PostMapping("/simulations/threads-benchmark")
    public SimulationService.ThreadBenchmarkReport runThreadsBenchmark(
            @RequestParam(defaultValue = "2000") int txPerLevel,
            HttpServletRequest request) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        return simulationService.runThreadsBenchmark(txPerLevel, actor, RateLimitFilter.clientIp(request));
    }

    @PostMapping("/simulations/branch-coordination")
    public SimulationService.CoordinationSimulationReport runBranchCoordination(
            @RequestParam(defaultValue = "4") int workers,
            @RequestParam(defaultValue = "500") int transactions,
            HttpServletRequest request) {
        SessionUser actor = (SessionUser) request.getAttribute("actor");
        return simulationService.runFiveBranchCoordination(
                workers, transactions, actor, RateLimitFilter.clientIp(request));
    }
}
