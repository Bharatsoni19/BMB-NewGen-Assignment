package com.bmb.banking.test;

import com.bmb.banking.api.ApiException;
import com.bmb.banking.auth.Authorization;
import com.bmb.banking.auth.SessionUser;
import com.bmb.banking.transaction.TransactionDtos;
import com.bmb.banking.transaction.TransactionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@Service
public class TestService {
    private static final Logger log = LoggerFactory.getLogger(TestService.class);
    private static final String ACCOUNT_ONE = "TSTACC01";
    private static final String ACCOUNT_TWO = "TSTACC02";
    private final JdbcTemplate jdbc;
    private final Authorization authorization;
    private final PasswordEncoder passwordEncoder;
    private final TransactionService transactions;
    private final TransactionTemplate transactionTemplate;

    public TestService(
            JdbcTemplate jdbc,
            Authorization authorization,
            PasswordEncoder passwordEncoder,
            TransactionService transactions,
            PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.authorization = authorization;
        this.passwordEncoder = passwordEncoder;
        this.transactions = transactions;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public synchronized TestDtos.Result run(String id, SessionUser actor) {
        return runCase(id, actor, null);
    }

    public synchronized TestDtos.BatchResult runAll(SessionUser actor) {
        authorization.requireInvestigator(actor);
        String batchId = UUID.randomUUID().toString();
        long start = System.nanoTime();
        List<TestDtos.Result> results = new ArrayList<>();
        for (String id : List.of("TC01", "TC02", "TC03", "TC04", "TC05", "TC06", "TC07", "TC08", "TC09", "TC10")) {
            results.add(runCase(id, actor, batchId));
        }
        int passed = (int) results.stream().filter(result -> "PASSED".equals(result.status())).count();
        int failed = results.size() - passed;
        TestDtos.Result summary = new TestDtos.Result(
                "RUN_ALL",
                failed == 0 ? "PASSED" : "FAILED",
                passed + " passed, " + failed + " failed",
                elapsedMillis(start),
                batchId,
                batchId,
                actor.id(),
                Instant.now());
        persist(summary);
        return new TestDtos.BatchResult(batchId, summary.status(), passed, failed, summary.durationMs(), results);
    }

    public List<TestDtos.Result> runs(int limit, SessionUser actor) {
        authorization.requireInvestigator(actor);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return jdbc.query("""
                SELECT test_id, status, message, duration_ms, run_id, batch_id, initiated_by, created_at
                FROM simulation_runs
                ORDER BY created_at DESC
                LIMIT ?
                """, (rs, rowNum) -> new TestDtos.Result(
                rs.getString("test_id"),
                rs.getString("status"),
                rs.getString("message"),
                rs.getLong("duration_ms"),
                rs.getString("run_id"),
                rs.getString("batch_id"),
                rs.getString("initiated_by"),
                rs.getTimestamp("created_at").toInstant()), safeLimit);
    }

    private TestDtos.Result runCase(String id, SessionUser actor, String batchId) {
        authorization.requireInvestigator(actor);
        ensureTestAccounts();
        long start = System.nanoTime();
        String status;
        String message;
        try {
            message = switch (id) {
                case "TC01" -> concurrentWithdrawals(actor);
                case "TC02" -> idempotency(actor);
                case "TC03" -> negativeBalance(actor);
                case "TC04" -> transferAtomicity(actor);
                case "TC05" -> duplicateIdMismatch(actor);
                case "TC06" -> inactiveAccount(actor);
                case "TC07" -> opposingTransfers(actor);
                case "TC08" -> auditTrail(actor);
                case "TC09" -> highVolumeBatch(actor);
                case "TC10" -> rollbackOnFailure();
                default -> throw new ApiException(HttpStatus.NOT_FOUND, "Unknown test case");
            };
            status = "PASSED";
        } catch (ApiException exception) {
            throw exception;
        } catch (Exception exception) {
            log.error("Banking test {} failed", id, exception);
            status = "FAILED";
            message = "Test failed: " + exception.getMessage();
        } finally {
            cleanupTestTransactions();
            resetAccounts();
        }
        TestDtos.Result result = new TestDtos.Result(
                id, status, message, elapsedMillis(start), UUID.randomUUID().toString(), batchId, actor.id(), Instant.now());
        persist(result);
        return result;
    }

    private void persist(TestDtos.Result result) {
        jdbc.update("""
                INSERT INTO simulation_runs
                  (run_id, batch_id, test_id, status, message, initiated_by, duration_ms, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, result.runId(), result.batchId(), result.id(), result.status(),
                result.message(), result.initiatedBy(), result.durationMs(), result.createdAt());
    }

    private String concurrentWithdrawals(SessionUser actor) throws Exception {
        resetAccounts(new BigDecimal("15000.00"), BigDecimal.ZERO);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<TransactionDtos.Result> first = workers.submit(
                    () -> execute(actor, "WITHDRAWAL", ACCOUNT_ONE, null, "7000.00"));
            Future<TransactionDtos.Result> second = workers.submit(
                    () -> execute(actor, "WITHDRAWAL", ACCOUNT_ONE, null, "9000.00"));
            TransactionDtos.Result resultOne = first.get(30, TimeUnit.SECONDS);
            TransactionDtos.Result resultTwo = second.get(30, TimeUnit.SECONDS);
            long successes = List.of(resultOne, resultTwo).stream()
                    .filter(result -> "SUCCESS".equals(result.status())).count();
            BigDecimal balance = balance(ACCOUNT_ONE);
            if (successes != 1 || balance.signum() < 0
                    || !(balance.compareTo(new BigDecimal("6000.00")) == 0
                    || balance.compareTo(new BigDecimal("8000.00")) == 0)) {
                throw new IllegalStateException("Competing withdrawals violated the balance invariant");
            }
            return "One withdrawal succeeded; final balance was " + balance.toPlainString();
        } finally {
            workers.shutdownNow();
        }
    }

    private String idempotency(SessionUser actor) {
        resetAccounts(new BigDecimal("10000.00"), BigDecimal.ZERO);
        String id = testTransactionId("TC02");
        TransactionDtos.Request request = request(id, "DEPOSIT", null, ACCOUNT_ONE, "250.00");
        TransactionDtos.Result first = transactions.execute(request, actor);
        TransactionDtos.Result retry = transactions.execute(request, actor);
        if (!"SUCCESS".equals(first.status()) || !first.transactionId().equals(retry.transactionId())
                || balance(ACCOUNT_ONE).compareTo(new BigDecimal("10250.00")) != 0) {
            throw new IllegalStateException("An idempotent retry changed the account balance more than once");
        }
        return "Retry returned the original result and the deposit was applied once";
    }

    private String negativeBalance(SessionUser actor) {
        resetAccounts(new BigDecimal("10000.00"), BigDecimal.ZERO);
        TransactionDtos.Result result = execute(actor, "WITHDRAWAL", ACCOUNT_ONE, null, "10001.00");
        if (!"REJECTED".equals(result.status()) || balance(ACCOUNT_ONE).compareTo(new BigDecimal("10000.00")) != 0) {
            throw new IllegalStateException("An overdraw was not rejected without changing the balance");
        }
        return "Overdraw was rejected and the balance remained 10000.00";
    }

    private String transferAtomicity(SessionUser actor) {
        resetAccounts(new BigDecimal("10000.00"), new BigDecimal("10000.00"));
        TransactionDtos.Result result = execute(actor, "TRANSFER", ACCOUNT_ONE, ACCOUNT_TWO, "250.00");
        if (!"SUCCESS".equals(result.status())
                || balance(ACCOUNT_ONE).compareTo(new BigDecimal("9750.00")) != 0
                || balance(ACCOUNT_TWO).compareTo(new BigDecimal("10250.00")) != 0
                || ledgerCount(result.transactionId()) != 2) {
            throw new IllegalStateException("Transfer did not debit and credit both accounts atomically");
        }
        return "Transfer posted both ledger entries and preserved the combined balance";
    }

    private String duplicateIdMismatch(SessionUser actor) {
        resetAccounts(new BigDecimal("10000.00"), BigDecimal.ZERO);
        String id = testTransactionId("TC05");
        transactions.execute(request(id, "DEPOSIT", null, ACCOUNT_ONE, "100.00"), actor);
        try {
            transactions.execute(request(id, "DEPOSIT", null, ACCOUNT_ONE, "101.00"), actor);
            throw new IllegalStateException("The reused ID was accepted with a different request");
        } catch (ApiException exception) {
            if (exception.status() != HttpStatus.CONFLICT) throw exception;
        }
        if (balance(ACCOUNT_ONE).compareTo(new BigDecimal("10100.00")) != 0) {
            throw new IllegalStateException("A duplicate request changed the balance");
        }
        return "Reusing an ID with a different request returned HTTP 409 with no extra impact";
    }

    private String inactiveAccount(SessionUser actor) {
        resetAccounts(new BigDecimal("10000.00"), BigDecimal.ZERO);
        jdbc.update("UPDATE bank_accounts SET status = 'INACTIVE' WHERE account_id = ?", ACCOUNT_ONE);
        try {
            TransactionDtos.Result result = execute(actor, "DEPOSIT", null, ACCOUNT_ONE, "10.00");
            if (!"REJECTED".equals(result.status()) || balance(ACCOUNT_ONE).compareTo(new BigDecimal("10000.00")) != 0) {
                throw new IllegalStateException("An inactive account accepted a deposit");
            }
        } finally {
            jdbc.update("UPDATE bank_accounts SET status = 'ACTIVE' WHERE account_id = ?", ACCOUNT_ONE);
        }
        return "Operation on the inactive account was rejected without changing its balance";
    }

    private String opposingTransfers(SessionUser actor) throws Exception {
        resetAccounts(new BigDecimal("10000.00"), new BigDecimal("10000.00"));
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<TransactionDtos.Result> first = workers.submit(
                    () -> execute(actor, "TRANSFER", ACCOUNT_ONE, ACCOUNT_TWO, "100.00"));
            Future<TransactionDtos.Result> second = workers.submit(
                    () -> execute(actor, "TRANSFER", ACCOUNT_TWO, ACCOUNT_ONE, "100.00"));
            TransactionDtos.Result resultOne = first.get(30, TimeUnit.SECONDS);
            TransactionDtos.Result resultTwo = second.get(30, TimeUnit.SECONDS);
            if (!"SUCCESS".equals(resultOne.status()) || !"SUCCESS".equals(resultTwo.status())
                    || balance(ACCOUNT_ONE).add(balance(ACCOUNT_TWO)).compareTo(new BigDecimal("20000.00")) != 0) {
                throw new IllegalStateException("Opposing transfers deadlocked or changed the combined balance");
            }
            return "Both opposing transfers completed and preserved the combined balance";
        } finally {
            workers.shutdownNow();
        }
    }

    private String auditTrail(SessionUser actor) {
        resetAccounts(BigDecimal.ZERO, BigDecimal.ZERO);
        TransactionDtos.Result result = execute(actor, "WITHDRAWAL", ACCOUNT_ONE, null, "1.00");
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM transaction_audit WHERE transaction_id = ?
                """, Integer.class, result.transactionId());
        if (!"REJECTED".equals(result.status()) || count == null || count != 1) {
            throw new IllegalStateException("The rejected transaction has no matching audit event");
        }
        return "Rejected transaction was persisted with an audit event and reason";
    }

    private String highVolumeBatch(SessionUser actor) throws Exception {
        resetAccounts(new BigDecimal("6000.00"), BigDecimal.ZERO);
        ExecutorService workers = Executors.newFixedThreadPool(10);
        try {
            List<Callable<TransactionDtos.Result>> tasks = new ArrayList<>(5000);
            for (int i = 0; i < 2500; i++) {
                tasks.add(() -> execute(actor, "DEPOSIT", null, ACCOUNT_ONE, "0.01"));
                tasks.add(() -> execute(actor, "WITHDRAWAL", ACCOUNT_ONE, null, "0.01"));
            }
            List<Future<TransactionDtos.Result>> results = workers.invokeAll(tasks, 60, TimeUnit.SECONDS);
            for (Future<TransactionDtos.Result> future : results) {
                if (future.isCancelled()) {
                    throw new IllegalStateException("The 5,000-transaction simulation exceeded its 60-second timeout");
                }
                if (!"SUCCESS".equals(future.get().status())) {
                    throw new IllegalStateException("A transaction in the batch did not succeed");
                }
            }
            if (balance(ACCOUNT_ONE).compareTo(new BigDecimal("6000.00")) != 0) {
                throw new IllegalStateException("The batch produced an unexpected final balance");
            }
            return "5,000 transactions completed on 10 workers with the expected final balance";
        } finally {
            workers.shutdownNow();
            if (!workers.awaitTermination(5, TimeUnit.SECONDS)) {
                log.warn("Simulation workers did not stop within five seconds");
            }
        }
    }

    private String rollbackOnFailure() {
        resetAccounts(new BigDecimal("10000.00"), new BigDecimal("10000.00"));
        BigDecimal firstBefore = balance(ACCOUNT_ONE);
        BigDecimal secondBefore = balance(ACCOUNT_TWO);
        try {
            transactionTemplate.executeWithoutResult(status -> {
                jdbc.update("UPDATE bank_accounts SET balance = balance - 100 WHERE account_id = ?", ACCOUNT_ONE);
                jdbc.update("UPDATE bank_accounts SET balance = balance + 100 WHERE account_id = ?", ACCOUNT_TWO);
                throw new IllegalStateException("Intentional rollback verification");
            });
        } catch (IllegalStateException expected) {
            if (!"Intentional rollback verification".equals(expected.getMessage())) throw expected;
        }
        if (balance(ACCOUNT_ONE).compareTo(firstBefore) != 0
                || balance(ACCOUNT_TWO).compareTo(secondBefore) != 0) {
            throw new IllegalStateException("The failed database transaction was not rolled back");
        }
        return "An injected mid-transaction failure rolled back both account updates";
    }

    private TransactionDtos.Result execute(
            SessionUser actor, String type, String sourceId, String destinationId, String amount) {
        return transactions.execute(request(testTransactionId(type), type, sourceId, destinationId, amount), actor);
    }

    private TransactionDtos.Request request(
            String id, String type, String sourceId, String destinationId, String amount) {
        return new TransactionDtos.Request(id, type, sourceId, destinationId, new BigDecimal(amount), "BRANCH");
    }

    private String testTransactionId(String type) {
        return "TEST-" + type + "-" + UUID.randomUUID();
    }

    private long ledgerCount(String transactionId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_entries WHERE transaction_id = ?", Long.class, transactionId);
        return count == null ? 0 : count;
    }

    private BigDecimal balance(String accountId) {
        return jdbc.queryForObject("SELECT balance FROM bank_accounts WHERE account_id = ?",
                BigDecimal.class, accountId);
    }

    private void ensureTestAccounts() {
        String passwordHash = passwordEncoder.encode(UUID.randomUUID().toString());
        ensureTestUser("TSTCUS01", "BMB Transaction Test 1", "test1@bmb.invalid", passwordHash);
        ensureTestUser("TSTCUS02", "BMB Transaction Test 2", "test2@bmb.invalid", passwordHash);
        ensureTestAccount(ACCOUNT_ONE, "TSTCUS01");
        ensureTestAccount(ACCOUNT_TWO, "TSTCUS02");
    }

    private void ensureTestUser(String id, String name, String email, String passwordHash) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_users WHERE user_id = ?", Integer.class, id);
        if (count == null || count == 0) {
            jdbc.update("""
                    INSERT INTO app_users (user_id, name, email, password_hash, role, branch_id, status)
                    VALUES (?, ?, ?, ?, 'CUSTOMER', 'BR01', 'ACTIVE')
                    """, id, name, email, passwordHash);
        }
    }

    private void ensureTestAccount(String accountId, String customerId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM bank_accounts WHERE account_id = ?", Integer.class, accountId);
        if (count == null || count == 0) {
            jdbc.update("""
                    INSERT INTO bank_accounts (account_id, customer_id, branch_id, balance, status)
                    VALUES (?, ?, 'BR01', 0.00, 'RECEIVE_ONLY')
                    """, accountId, customerId);
        }
    }

    private void resetAccounts() {
        resetAccounts(BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private void resetAccounts(BigDecimal first, BigDecimal second) {
        jdbc.update("UPDATE bank_accounts SET balance = ?, status = ?, transactions_blocked = FALSE WHERE account_id = ?",
                first, accountStatus(first), ACCOUNT_ONE);
        jdbc.update("UPDATE bank_accounts SET balance = ?, status = ?, transactions_blocked = FALSE WHERE account_id = ?",
                second, accountStatus(second), ACCOUNT_TWO);
    }

    private String accountStatus(BigDecimal balance) {
        return balance.compareTo(new BigDecimal("5000.00")) > 0 ? "ACTIVE" : "RECEIVE_ONLY";
    }

    private void cleanupTestTransactions() {
        jdbc.update("DELETE FROM failed_transactions WHERE transaction_id LIKE 'TEST-%'");
        jdbc.update("DELETE FROM transaction_audit WHERE transaction_id LIKE 'TEST-%'");
        jdbc.update("DELETE FROM ledger_entries WHERE transaction_id LIKE 'TEST-%'");
        jdbc.update("DELETE FROM bank_transactions WHERE transaction_id LIKE 'TEST-%'");
    }

    private long elapsedMillis(long start) {
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }
}
