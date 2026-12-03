package com.bmb.banking.transaction;

import com.bmb.banking.auth.SessionUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:bmbtest;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "BMB_BOOTSTRAP_PASSWORD=Integration-Test-Password"
})
@EnabledIfSystemProperty(named = "bmb.loadTests", matches = "true")
class TransactionLoadIntegrationTest {
    private static final String CUSTOMER_ID = "LOADCUS01";
    private static final String ACCOUNT_ID = "LOADACC01";
    private static final int TRANSACTIONS_PER_WORKER_COUNT = 50_000;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private TransactionService transactions;

    @Test
    void recordsFiftyThousandTransactionsAtEachWorkerCount() throws Exception {
        ensureLoadAccount();
        String runId = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        SessionUser actor = new SessionUser(
                "MGR001", "Neha Gupta", "manager@bmb.bank", "MANAGER", "BR01");
        List<String> outcomes = new ArrayList<>();
        Path resultsFile = Path.of("target", "assignment-validation", "performance-50k.csv");
        Files.createDirectories(resultsFile.getParent());
        Files.writeString(resultsFile,
                "worker_count,transactions,successes,failures,elapsed_ms,transactions_per_second,avg_db_duration_ms,max_db_duration_ms,final_balance\n");

        try {
            for (int workers : List.of(1, 5, 10, 20)) {
                String prefix = "LOAD-" + runId + "-W" + workers + "-";
                jdbc.update("UPDATE bank_accounts SET balance = 0.00, status = 'RECEIVE_ONLY' WHERE account_id = ?", ACCOUNT_ID);
                long[] durations = new long[TRANSACTIONS_PER_WORKER_COUNT];
                int successes = 0;
                int failures = 0;
                int submitted = 0;
                int completed = 0;
                int maxInFlight = Math.max(workers, workers * 8);
                long startedAt = System.nanoTime();
                ExecutorService executor = Executors.newFixedThreadPool(workers);
                CompletionService<TransactionDtos.Result> completion =
                        new ExecutorCompletionService<>(executor);

                try {
                    while (completed < TRANSACTIONS_PER_WORKER_COUNT) {
                        while (submitted < TRANSACTIONS_PER_WORKER_COUNT
                                && submitted - completed < maxInFlight) {
                            String transactionId = prefix + submitted;
                            Callable<TransactionDtos.Result> task = () -> transactions.execute(
                                    new TransactionDtos.Request(transactionId, "DEPOSIT", null,
                                            ACCOUNT_ID, new BigDecimal("0.01"), "BRANCH"),
                                    actor);
                            completion.submit(task);
                            submitted++;
                        }
                        try {
                            TransactionDtos.Result result = completion.take().get();
                            if ("SUCCESS".equals(result.status())) {
                                successes++;
                                durations[completed] = result.durationMs();
                            } else {
                                failures++;
                            }
                        } catch (ExecutionException exception) {
                            failures++;
                        }
                        completed++;
                    }
                } finally {
                    executor.shutdownNow();
                }

                long elapsedMillis = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
                long durationTotal = 0;
                long maximumDuration = 0;
                for (long duration : durations) {
                    durationTotal += duration;
                    maximumDuration = Math.max(maximumDuration, duration);
                }
                BigDecimal finalBalance = jdbc.queryForObject(
                        "SELECT balance FROM bank_accounts WHERE account_id = ?", BigDecimal.class, ACCOUNT_ID);
                long transactionsPerSecond = elapsedMillis == 0
                        ? 0
                        : (long) TRANSACTIONS_PER_WORKER_COUNT * 1000 / elapsedMillis;
                String row = "%d,%d,%d,%d,%d,%d,%.2f,%d,%s%n".formatted(
                        workers,
                        TRANSACTIONS_PER_WORKER_COUNT,
                        successes,
                        failures,
                        elapsedMillis,
                        transactionsPerSecond,
                        (double) durationTotal / TRANSACTIONS_PER_WORKER_COUNT,
                        maximumDuration,
                        finalBalance.toPlainString());
                Files.writeString(resultsFile, row, java.nio.file.StandardOpenOption.APPEND);
                outcomes.add(row.trim());

                assertTrue(failures == 0 && successes == TRANSACTIONS_PER_WORKER_COUNT
                                && finalBalance.compareTo(new BigDecimal("500.00")) == 0,
                        "Invalid load result for " + workers + " workers: " + row.trim());
                cleanup(prefix);
            }
        } finally {
            cleanup("LOAD-" + runId + "-");
            jdbc.update("DELETE FROM bank_accounts WHERE account_id = ?", ACCOUNT_ID);
            jdbc.update("DELETE FROM app_users WHERE user_id = ?", CUSTOMER_ID);
        }

        assertTrue(outcomes.size() == 4, "Expected results for 1, 5, 10, and 20 workers");
    }

    private void ensureLoadAccount() {
        Integer userCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_users WHERE user_id = ?", Integer.class, CUSTOMER_ID);
        if (userCount == null || userCount == 0) {
            jdbc.update("""
                    INSERT INTO app_users (user_id, name, email, password_hash, role, branch_id, status)
                    VALUES (?, 'Load Test Account', 'load-test@bmb.invalid', ?, 'CUSTOMER', 'BR01', 'ACTIVE')
                    """, CUSTOMER_ID, passwordEncoder.encode(UUID.randomUUID().toString()));
        }
        Integer accountCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM bank_accounts WHERE account_id = ?", Integer.class, ACCOUNT_ID);
        if (accountCount == null || accountCount == 0) {
            jdbc.update("""
                    INSERT INTO bank_accounts (account_id, customer_id, branch_id, balance, status)
                    VALUES (?, ?, 'BR01', 0.00, 'RECEIVE_ONLY')
                    """, ACCOUNT_ID, CUSTOMER_ID);
        }
    }

    private void cleanup(String prefix) {
        String pattern = prefix + "%";
        jdbc.update("DELETE FROM failed_transactions WHERE transaction_id LIKE ?", pattern);
        jdbc.update("DELETE FROM transaction_audit WHERE transaction_id LIKE ?", pattern);
        jdbc.update("DELETE FROM ledger_entries WHERE transaction_id LIKE ?", pattern);
        jdbc.update("DELETE FROM bank_transactions WHERE transaction_id LIKE ?", pattern);
        jdbc.update("UPDATE bank_accounts SET balance = 0.00, status = 'RECEIVE_ONLY' WHERE account_id = ?", ACCOUNT_ID);
    }
}
