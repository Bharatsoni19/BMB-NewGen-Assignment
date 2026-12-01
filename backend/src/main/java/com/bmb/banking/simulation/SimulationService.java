package com.bmb.banking.simulation;

import com.bmb.banking.api.ApiException;
import com.bmb.banking.auth.Authorization;
import com.bmb.banking.auth.SessionUser;
import com.bmb.banking.security.SecurityCheckService;
import com.bmb.banking.transaction.TransactionDtos;
import com.bmb.banking.transaction.TransactionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@Service
public class SimulationService {
    private static final Logger log = LoggerFactory.getLogger(SimulationService.class);
    private static final List<Integer> THREAD_LEVELS = List.of(1, 5, 10, 20);
    private static final List<String> BRANCH_IDS = List.of("BR01", "BR02", "BR03", "BR04", "BR05");
    private static final String[] CHANNELS = {"ATM", "INTERNET", "MOBILE", "BRANCH"};

    private final JdbcTemplate jdbc;
    private final Authorization authorization;
    private final TransactionService transactionService;
    private final SecurityCheckService securityChecks;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper objectMapper;

    public SimulationService(
            JdbcTemplate jdbc,
            Authorization authorization,
            TransactionService transactionService,
            SecurityCheckService securityChecks,
            PasswordEncoder passwordEncoder,
            ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.authorization = authorization;
        this.transactionService = transactionService;
        this.securityChecks = securityChecks;
        this.passwordEncoder = passwordEncoder;
        this.objectMapper = objectMapper;
    }

    public CoordinationOverview overview(SessionUser actor) {
        authorization.requireInvestigator(actor);
        List<BranchSnapshot> branches = jdbc.query("""
                SELECT b.branch_id, b.name, b.city, b.code,
                       COUNT(DISTINCT a.account_id) AS customer_accounts,
                       COALESCE(SUM(a.balance), 0.00) AS total_balance,
                       (SELECT COUNT(*)
                        FROM bank_transactions t
                        WHERE t.transaction_id NOT LIKE 'TEST-%'
                          AND t.transaction_id NOT LIKE 'LOAD-%'
                          AND EXISTS (
                            SELECT 1 FROM bank_accounts ba
                            WHERE ba.branch_id = b.branch_id
                              AND ba.account_id IN (t.source_account_id, t.destination_account_id)
                          )) AS tx_count
                FROM branches b
                LEFT JOIN bank_accounts a
                  ON a.branch_id = b.branch_id
                 AND a.status = 'ACTIVE'
                 AND a.account_id NOT LIKE 'TST%'
                 AND a.account_id NOT LIKE 'LOAD%'
                 AND a.account_id NOT LIKE 'SIM%'
                WHERE b.branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
                GROUP BY b.branch_id, b.name, b.city, b.code
                ORDER BY b.branch_id
                """, (rs, rowNum) -> new BranchSnapshot(
                rs.getString("branch_id"),
                rs.getString("name"),
                rs.getString("city"),
                rs.getString("code"),
                rs.getInt("customer_accounts"),
                rs.getBigDecimal("total_balance"),
                rs.getLong("tx_count")));

        List<StaffNode> staff = jdbc.query("""
                SELECT user_id, name, email, role, branch_id, status
                FROM app_users
                WHERE role IN ('MANAGER', 'IT') AND status = 'ACTIVE'
                ORDER BY CASE WHEN role = 'MANAGER' THEN 0 ELSE 1 END, user_id
                """, (rs, rowNum) -> new StaffNode(
                rs.getString("user_id"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getString("role"),
                rs.getString("branch_id"),
                rs.getString("status")));

        List<ThreadMetric> threadMetrics = recentMetrics("THREADS_BENCHMARK", 20);
        List<ThreadMetric> coordinationMetrics = recentMetrics("FIVE_BRANCH_COORDINATION", 12);

        return new CoordinationOverview(
                branches,
                staff,
                countActiveCustomers(),
                threadMetrics,
                coordinationMetrics);
    }

    public synchronized ThreadBenchmarkReport runThreadsBenchmark(
            int requestedTxPerLevel, SessionUser actor, String sourceIp) {
        authorization.requireInvestigator(actor);
        int txPerLevel = Math.max(100, Math.min(requestedTxPerLevel, 50_000));
        SessionUser coordinator = coordinatorActor();
        ensureSimulationBenchAccounts();

        String batchId = UUID.randomUUID().toString();
        String runKey = batchId.replace("-", "").substring(0, 8).toUpperCase();
        List<ThreadMetric> results = new ArrayList<>();

        try {
            for (int workers : THREAD_LEVELS) {
                resetSimulationBenchAccounts(new BigDecimal("100000.00"));
                String prefix = "SIM-THR-" + runKey + "-W" + workers + "-";
                long startedAt = System.nanoTime();
                long[] durations = new long[txPerLevel];
                int successes = 0;
                int rejected = 0;
                int failed = 0;
                int submitted = 0;
                int completed = 0;
                int maxInFlight = Math.max(workers, workers * 8);

                ExecutorService pool = Executors.newFixedThreadPool(workers);
                CompletionService<TransactionDtos.Result> completion = new ExecutorCompletionService<>(pool);
                try {
                    while (completed < txPerLevel) {
                        while (submitted < txPerLevel && submitted - completed < maxInFlight) {
                            final int idx = submitted;
                            String txnId = prefix + idx;
                            String src = "SIMB0" + ((idx % 5) + 1);
                            String dst = "SIMB0" + (((idx + 1) % 5) + 1);
                            Callable<TransactionDtos.Result> task = () -> transactionService.execute(
                                    new TransactionDtos.Request(
                                            txnId, "TRANSFER", src, dst, new BigDecimal("1.00"),
                                            CHANNELS[idx % CHANNELS.length]),
                                    coordinator);
                            completion.submit(task);
                            submitted++;
                        }
                        try {
                            TransactionDtos.Result outcome = completion.take().get();
                            durations[completed] = outcome.durationMs();
                            if ("SUCCESS".equals(outcome.status())) {
                                successes++;
                            } else if ("REJECTED".equals(outcome.status())) {
                                rejected++;
                            } else {
                                failed++;
                            }
                        } catch (ExecutionException exception) {
                            failed++;
                        }
                        completed++;
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Thread benchmark interrupted");
                } finally {
                    pool.shutdownNow();
                }

                long elapsedMs = Math.max(1L, Duration.ofNanos(System.nanoTime() - startedAt).toMillis());
                double tps = BigDecimal.valueOf(txPerLevel * 1000.0 / elapsedMs)
                        .setScale(2, RoundingMode.HALF_UP).doubleValue();
                long totalDur = 0L;
                long maxDur = 0L;
                for (long d : durations) {
                    totalDur += d;
                    maxDur = Math.max(maxDur, d);
                }
                double avgDur = BigDecimal.valueOf((double) totalDur / txPerLevel)
                        .setScale(2, RoundingMode.HALF_UP).doubleValue();

                BigDecimal totalAfter = jdbc.queryForObject(
                        "SELECT COALESCE(SUM(balance), 0.00) FROM bank_accounts WHERE account_id LIKE 'SIMB0%'",
                        BigDecimal.class);
                if (totalAfter == null || totalAfter.compareTo(new BigDecimal("500000.00")) != 0) {
                    throw new IllegalStateException("Five-branch benchmark violated balance conservation invariant");
                }

                ThreadMetric metric = new ThreadMetric(
                        batchId, "THREADS_BENCHMARK", workers, txPerLevel,
                        successes, rejected, failed, elapsedMs, tps, avgDur, maxDur,
                        "{\"conservedBalance\":\"500000.00\"}", actor.id(), Instant.now());
                persistMetric(metric);
                results.add(metric);
                cleanupSimulationTransactions(prefix);
            }
        } finally {
            cleanupSimulationTransactions("SIM-THR-" + runKey + "-");
        }

        SecurityCheckService.SecurityReport securityReport = securityChecks.runAllChecks(actor, sourceIp);
        log.info("Completed 4-thread benchmark batchId={} txPerLevel={} actor={} securityStatus={}",
                batchId, txPerLevel, actor.id(), securityReport.status());
        return new ThreadBenchmarkReport(batchId, txPerLevel, results, securityReport);
    }

    public synchronized CoordinationSimulationReport runFiveBranchCoordination(
            int requestedWorkers, int requestedTransactions, SessionUser actor, String sourceIp) {
        authorization.requireInvestigator(actor);
        int workers = Math.max(1, Math.min(requestedWorkers, 20));
        int txCount = Math.max(100, Math.min(requestedTransactions, 5000));
        SessionUser coordinator = coordinatorActor();

        List<String> customerAccounts = jdbc.queryForList("""
                SELECT account_id FROM bank_accounts
                WHERE status = 'ACTIVE'
                  AND branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
                  AND account_id LIKE 'ACC1%'
                ORDER BY account_id
                LIMIT 100
                """, String.class);
        if (customerAccounts.size() < 10) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Insufficient active customer accounts across BR01-BR05 for simulation");
        }

        BigDecimal totalBefore = totalCustomerBalance();
        String batchId = UUID.randomUUID().toString();
        String runKey = batchId.replace("-", "").substring(0, 8).toUpperCase();
        String prefix = "COORD-" + runKey + "-";

        long startedAt = System.nanoTime();
        long[] durations = new long[txCount];
        int successes = 0;
        int rejected = 0;
        int failed = 0;
        BigDecimal totalDeposited = BigDecimal.ZERO;
        BigDecimal totalWithdrawn = BigDecimal.ZERO;
        Map<String, Integer> branchActivity = new LinkedHashMap<>();
        for (String branch : BRANCH_IDS) {
            branchActivity.put(branch, 0);
        }

        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CompletionService<TransactionDtos.Result> completion = new ExecutorCompletionService<>(pool);
        int submitted = 0;
        int completed = 0;
        int maxInFlight = Math.max(workers, workers * 6);

        try {
            while (completed < txCount) {
                while (submitted < txCount && submitted - completed < maxInFlight) {
                    final int i = submitted;
                    String txnId = prefix + i;
                    String srcAccount = customerAccounts.get(i % customerAccounts.size());
                    String dstAccount = customerAccounts.get((i * 7 + 23) % customerAccounts.size());
                    if (srcAccount.equals(dstAccount)) {
                        dstAccount = customerAccounts.get((i + 1) % customerAccounts.size());
                    }
                    final String targetDst = dstAccount;

                    Callable<TransactionDtos.Result> task;
                    int mod = i % 10;
                    if (mod == 0) {
                        task = () -> transactionService.execute(
                                new TransactionDtos.Request(txnId, "DEPOSIT", null, srcAccount,
                                        new BigDecimal("25.00"), "BRANCH"),
                                coordinator);
                    } else if (mod == 1) {
                        task = () -> transactionService.execute(
                                new TransactionDtos.Request(txnId, "WITHDRAWAL", srcAccount, null,
                                        new BigDecimal("10.00"), "ATM"),
                                coordinator);
                    } else if (mod == 9 && i % 50 == 9) {
                        // Intentional overdraw probe to verify rejection & failed_transactions audit trail
                        task = () -> transactionService.execute(
                                new TransactionDtos.Request(txnId, "WITHDRAWAL", srcAccount, null,
                                        new BigDecimal("9999999.00"), "ATM"),
                                coordinator);
                    } else {
                        task = () -> transactionService.execute(
                                new TransactionDtos.Request(txnId, "TRANSFER", srcAccount, targetDst,
                                        new BigDecimal("15.00"), CHANNELS[i % CHANNELS.length]),
                                coordinator);
                    }
                    completion.submit(task);
                    submitted++;
                }
                try {
                    TransactionDtos.Result result = completion.take().get();
                    durations[completed] = result.durationMs();
                    if ("SUCCESS".equals(result.status())) {
                        successes++;
                        if ("DEPOSIT".equals(result.type())) {
                            totalDeposited = totalDeposited.add(result.amount());
                        } else if ("WITHDRAWAL".equals(result.type())) {
                            totalWithdrawn = totalWithdrawn.add(result.amount());
                        }
                    } else if ("REJECTED".equals(result.status())) {
                        rejected++;
                    } else {
                        failed++;
                    }
                } catch (ExecutionException exception) {
                    failed++;
                }
                completed++;
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Coordination simulation interrupted");
        } finally {
            pool.shutdownNow();
        }

        // Probe idempotency across 5-branch coordinator
        String idemId = prefix + "IDEM";
        TransactionDtos.Request idemReq = new TransactionDtos.Request(
                idemId, "DEPOSIT", null, customerAccounts.get(0), new BigDecimal("5.00"), "BRANCH");
        transactionService.execute(idemReq, coordinator);
        TransactionDtos.Result replay = transactionService.execute(idemReq, coordinator);
        if (!"SUCCESS".equals(replay.status())) {
            throw new IllegalStateException("Idempotent replay failed during coordination simulation");
        }
        totalDeposited = totalDeposited.add(new BigDecimal("5.00"));

        long elapsedMs = Math.max(1L, Duration.ofNanos(System.nanoTime() - startedAt).toMillis());
        double tps = BigDecimal.valueOf(txCount * 1000.0 / elapsedMs)
                .setScale(2, RoundingMode.HALF_UP).doubleValue();
        long totalDur = 0L;
        long maxDur = 0L;
        for (long d : durations) {
            totalDur += d;
            maxDur = Math.max(maxDur, d);
        }
        double avgDur = BigDecimal.valueOf((double) totalDur / txCount)
                .setScale(2, RoundingMode.HALF_UP).doubleValue();

        BigDecimal totalAfter = totalCustomerBalance();
        BigDecimal expectedAfter = totalBefore.add(totalDeposited).subtract(totalWithdrawn);
        boolean balanceConserved = totalAfter.compareTo(expectedAfter) == 0;
        if (!balanceConserved) {
            throw new IllegalStateException("Conservation of funds failed: expected "
                    + expectedAfter + " but found " + totalAfter);
        }

        String summaryJson;
        try {
            summaryJson = objectMapper.writeValueAsString(Map.of(
                    "customers", customerAccounts.size(),
                    "branches", 5,
                    "itNodes", 3,
                    "manager", coordinator.id(),
                    "balanceConserved", balanceConserved,
                    "totalAfter", totalAfter));
        } catch (Exception ignored) {
            summaryJson = "{}";
        }

        ThreadMetric metric = new ThreadMetric(
                batchId, "FIVE_BRANCH_COORDINATION", workers, txCount,
                successes, rejected, failed, elapsedMs, tps, avgDur, maxDur,
                summaryJson, actor.id(), Instant.now());
        persistMetric(metric);

        SecurityCheckService.SecurityReport securityReport = securityChecks.runAllChecks(actor, sourceIp);
        CoordinationOverview overview = overview(actor);
        log.info("Five-branch coordination complete batchId={} customers={} workers={} tx={} tps={} conserved={}",
                batchId, customerAccounts.size(), workers, txCount, tps, balanceConserved);

        return new CoordinationSimulationReport(
                batchId,
                customerAccounts.size(),
                3,
                1,
                5,
                balanceConserved,
                totalBefore,
                totalAfter,
                metric,
                overview.branches(),
                securityReport);
    }

    private List<ThreadMetric> recentMetrics(String type, int limit) {
        return jdbc.query("""
                SELECT batch_id, simulation_type, worker_count, transaction_count,
                       success_count, rejected_count, failed_count, elapsed_ms,
                       tps, avg_duration_ms, max_duration_ms, summary_json, initiated_by, created_at
                FROM simulation_metrics
                WHERE simulation_type = ?
                ORDER BY created_at DESC, metric_id DESC
                LIMIT ?
                """, (rs, rowNum) -> new ThreadMetric(
                rs.getString("batch_id"),
                rs.getString("simulation_type"),
                rs.getInt("worker_count"),
                rs.getInt("transaction_count"),
                rs.getInt("success_count"),
                rs.getInt("rejected_count"),
                rs.getInt("failed_count"),
                rs.getLong("elapsed_ms"),
                rs.getDouble("tps"),
                rs.getDouble("avg_duration_ms"),
                rs.getLong("max_duration_ms"),
                rs.getString("summary_json"),
                rs.getString("initiated_by"),
                rs.getTimestamp("created_at").toInstant()), type, limit);
    }

    private void persistMetric(ThreadMetric metric) {
        jdbc.update("""
                INSERT INTO simulation_metrics
                  (batch_id, simulation_type, worker_count, transaction_count, success_count,
                   rejected_count, failed_count, elapsed_ms, tps, avg_duration_ms,
                   max_duration_ms, summary_json, initiated_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, metric.batchId(), metric.simulationType(), metric.workerCount(), metric.transactionCount(),
                metric.successCount(), metric.rejectedCount(), metric.failedCount(), metric.elapsedMs(),
                metric.tps(), metric.avgDurationMs(), metric.maxDurationMs(), metric.summaryJson(),
                metric.initiatedBy(), metric.createdAt());
    }

    private int countActiveCustomers() {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM bank_accounts
                WHERE status = 'ACTIVE'
                  AND branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
                  AND account_id NOT LIKE 'TST%' AND account_id NOT LIKE 'LOAD%' AND account_id NOT LIKE 'SIM%'
                """, Integer.class);
        return count == null ? 0 : count;
    }

    private BigDecimal totalCustomerBalance() {
        BigDecimal total = jdbc.queryForObject("""
                SELECT COALESCE(SUM(balance), 0.00) FROM bank_accounts
                WHERE status = 'ACTIVE'
                  AND branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
                  AND account_id NOT LIKE 'TST%' AND account_id NOT LIKE 'LOAD%' AND account_id NOT LIKE 'SIM%'
                """, BigDecimal.class);
        return total == null ? BigDecimal.ZERO : total;
    }

    private SessionUser coordinatorActor() {
        return jdbc.query("""
                SELECT user_id, name, email, role, branch_id
                FROM app_users WHERE user_id = 'MGR001' AND status = 'ACTIVE'
                """, (rs, rowNum) -> new SessionUser(
                rs.getString("user_id"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getString("role"),
                rs.getString("branch_id"))).stream().findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "Coordinator MGR001 is unavailable"));
    }

    private void ensureSimulationBenchAccounts() {
        String hash = passwordEncoder.encode(UUID.randomUUID().toString());
        for (int i = 1; i <= 5; i++) {
            String custId = "SIMU0" + i;
            String accId = "SIMB0" + i;
            String branchId = "BR0" + i;
            Integer uCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM app_users WHERE user_id = ?", Integer.class, custId);
            if (uCount == null || uCount == 0) {
                jdbc.update("""
                        INSERT INTO app_users (user_id, name, email, password_hash, role, branch_id, status)
                        VALUES (?, ?, ?, ?, 'CUSTOMER', ?, 'ACTIVE')
                        """, custId, "Sim Bench " + i, "sim-bench-" + i + "@bmb.invalid", hash, branchId);
            }
            Integer aCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM bank_accounts WHERE account_id = ?", Integer.class, accId);
            if (aCount == null || aCount == 0) {
                jdbc.update("""
                        INSERT INTO bank_accounts (account_id, customer_id, branch_id, balance, status)
                        VALUES (?, ?, ?, 100000.00, 'ACTIVE')
                        """, accId, custId, branchId);
            }
        }
    }

    private void resetSimulationBenchAccounts(BigDecimal balance) {
        jdbc.update("UPDATE bank_accounts SET balance = ?, status = 'ACTIVE' WHERE account_id LIKE 'SIMB0%'",
                balance);
    }

    private void cleanupSimulationTransactions(String prefix) {
        String pattern = prefix + "%";
        jdbc.update("DELETE FROM failed_transactions WHERE transaction_id LIKE ?", pattern);
        jdbc.update("DELETE FROM transaction_audit WHERE transaction_id LIKE ?", pattern);
        jdbc.update("DELETE FROM ledger_entries WHERE transaction_id LIKE ?", pattern);
        jdbc.update("DELETE FROM bank_transactions WHERE transaction_id LIKE ?", pattern);
    }

    public record BranchSnapshot(
            String branchId, String name, String city, String code,
            int customerAccounts, BigDecimal totalBalance, long transactionCount) {
    }

    public record StaffNode(
            String userId, String name, String email, String role, String branchId, String status) {
    }

    public record ThreadMetric(
            String batchId, String simulationType, int workerCount, int transactionCount,
            int successCount, int rejectedCount, int failedCount, long elapsedMs,
            double tps, double avgDurationMs, long maxDurationMs, String summaryJson,
            String initiatedBy, Instant createdAt) {
    }

    public record CoordinationOverview(
            List<BranchSnapshot> branches,
            List<StaffNode> staff,
            int activeCustomers,
            List<ThreadMetric> threadBenchmarks,
            List<ThreadMetric> coordinationRuns) {
    }

    public record ThreadBenchmarkReport(
            String batchId,
            int transactionsPerLevel,
            List<ThreadMetric> levels,
            SecurityCheckService.SecurityReport securityReport) {
    }

    public record CoordinationSimulationReport(
            String batchId,
            int customersSimulated,
            int itNodes,
            int managers,
            int branchesCount,
            boolean balanceConserved,
            BigDecimal totalBalanceBefore,
            BigDecimal totalBalanceAfter,
            ThreadMetric metric,
            List<BranchSnapshot> branches,
            SecurityCheckService.SecurityReport securityReport) {
    }
}
