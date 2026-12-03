package com.bmb.banking.transaction;

import com.bmb.banking.api.ApiException;
import com.bmb.banking.auth.SessionUser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:bmbtest;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "BMB_BOOTSTRAP_PASSWORD=Integration-Test-Password"
})
@AutoConfigureMockMvc
class TransactionServiceIntegrationTest {
    private static final String ACCOUNT_ONE = "ITACC001";
    private static final String ACCOUNT_TWO = "ITACC002";
    private static final SessionUser MANAGER =
            new SessionUser("MGR001", "Neha Gupta", "manager@bmb.bank", "MANAGER", "BR01");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionService service;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        ensureUser("ITCUS01", "it-customer-1@bmb.invalid");
        ensureUser("ITCUS02", "it-customer-2@bmb.invalid");
        ensureAccount(ACCOUNT_ONE, "ITCUS01");
        ensureAccount(ACCOUNT_TWO, "ITCUS02");
        resetAccounts(new BigDecimal("10000.00"), new BigDecimal("10000.00"));
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM failed_transactions WHERE transaction_id LIKE 'IT-%'");
        jdbc.update("DELETE FROM transaction_audit WHERE transaction_id LIKE 'IT-%'");
        jdbc.update("DELETE FROM ledger_entries WHERE transaction_id LIKE 'IT-%'");
        jdbc.update("DELETE FROM bank_transactions WHERE transaction_id LIKE 'IT-%'");
    }

    @Test
    void retriesSameTransactionIdWithoutApplyingMoneyTwice() {
        String id = transactionId();
        TransactionDtos.Request request = request(id, "DEPOSIT", null, ACCOUNT_ONE, "12.50");

        TransactionDtos.Result first = service.execute(request, MANAGER);
        TransactionDtos.Result retry = service.execute(request, MANAGER);

        assertEquals("SUCCESS", first.status(), first.reason());
        assertEquals(first.transactionId(), retry.transactionId());
        assertEquals(0, new BigDecimal("10012.50").compareTo(balance(ACCOUNT_ONE)));
        assertEquals(1L, ledgerCount(id));
    }

    @Test
    void concurrentWithdrawalsCannotOverdrawAnAccount() throws Exception {
        resetAccounts(new BigDecimal("15000.00"), BigDecimal.ZERO);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<TransactionDtos.Result> first = workers.submit(
                    () -> service.execute(request(transactionId(), "WITHDRAWAL", ACCOUNT_ONE, null, "7000.00"), MANAGER));
            Future<TransactionDtos.Result> second = workers.submit(
                    () -> service.execute(request(transactionId(), "WITHDRAWAL", ACCOUNT_ONE, null, "9000.00"), MANAGER));

            List<TransactionDtos.Result> results = List.of(first.get(), second.get());
            String outcomes = results.stream()
                    .map(result -> result.status() + ": " + result.reason()).toList().toString();
            assertEquals(1L, results.stream().filter(result -> "SUCCESS".equals(result.status())).count(), outcomes);
            assertEquals(1L, results.stream().filter(result -> "REJECTED".equals(result.status())).count());
            assertTrue(balance(ACCOUNT_ONE).signum() >= 0);
        } finally {
            workers.shutdownNow();
        }
    }

    @Test
    void transferUpdatesBothAccountsAndWritesBalancedLedgerEntries() {
        resetAccounts(new BigDecimal("10000.00"), new BigDecimal("10000.00"));
        String id = transactionId();

        TransactionDtos.Result result = service.execute(
                request(id, "TRANSFER", ACCOUNT_ONE, ACCOUNT_TWO, "250.00"), MANAGER);

        assertEquals("SUCCESS", result.status(), result.reason());
        assertEquals(0, new BigDecimal("9750.00").compareTo(balance(ACCOUNT_ONE)));
        assertEquals(0, new BigDecimal("10250.00").compareTo(balance(ACCOUNT_TWO)));
        assertEquals(2L, ledgerCount(id));
    }

    @Test
    void transactionIdCannotBeReusedForDifferentAmount() {
        String id = transactionId();
        service.execute(request(id, "DEPOSIT", null, ACCOUNT_ONE, "100.00"), MANAGER);

        ApiException exception = org.junit.jupiter.api.Assertions.assertThrows(
                ApiException.class,
                () -> service.execute(request(id, "DEPOSIT", null, ACCOUNT_ONE, "101.00"), MANAGER));
        assertEquals(org.springframework.http.HttpStatus.CONFLICT, exception.status());
        assertEquals(0, balance(ACCOUNT_ONE).compareTo(new BigDecimal("10100.00")));
    }

    @Test
    void browserApiRequiresAuthenticationAndAcceptsASeededLogin() throws Exception {
        mockMvc.perform(get("/api/v1/accounts"))
                .andExpect(status().isUnauthorized());

        String loginJson = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identity":"MGR001","password":"Integration-Test-Password"}
                                """))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode login = objectMapper.readTree(loginJson);
        String token = login.path("token").asText();

        mockMvc.perform(get("/api/v1/accounts")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").exists());
        mockMvc.perform(post("/api/v1/tests/TC03")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PASSED"));
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk());

        String profileJson = mockMvc.perform(post("/api/v1/profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"API Test User","email":"api-test-user@bmb.invalid",
                                 "requestedRole":"CUSTOMER","branchId":"BR01"}
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String requestId = objectMapper.readTree(profileJson).path("requestId").asText();
        String approvalJson = mockMvc.perform(post("/api/v1/profiles/" + requestId + "/decision")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String temporaryPassword = objectMapper.readTree(approvalJson).path("temporaryPassword").asText();
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Map.of("identity", "api-test-user@bmb.invalid",
                                        "password", temporaryPassword))))
                .andExpect(status().isOk());
    }

    private void ensureUser(String id, String email) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM app_users WHERE user_id = ?", Integer.class, id);
        if (count == null || count == 0) {
            jdbc.update("""
                    INSERT INTO app_users (user_id, name, email, password_hash, role, branch_id, status)
                    VALUES (?, ?, ?, ?, 'CUSTOMER', 'BR01', 'ACTIVE')
                    """, id, id, email, passwordEncoder.encode(UUID.randomUUID().toString()));
        }
    }

    private void ensureAccount(String id, String customerId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM bank_accounts WHERE account_id = ?", Integer.class, id);
        if (count == null || count == 0) {
            jdbc.update("""
                    INSERT INTO bank_accounts (account_id, customer_id, branch_id, balance, status)
                    VALUES (?, ?, 'BR01', 0.00, 'RECEIVE_ONLY')
                    """, id, customerId);
        }
    }

    private void resetAccounts(BigDecimal first, BigDecimal second) {
        jdbc.update("UPDATE bank_accounts SET balance = ?, status = ? WHERE account_id = ?",
                first, accountStatus(first), ACCOUNT_ONE);
        jdbc.update("UPDATE bank_accounts SET balance = ?, status = ? WHERE account_id = ?",
                second, accountStatus(second), ACCOUNT_TWO);
    }

    private String accountStatus(BigDecimal balance) {
        return balance.compareTo(new BigDecimal("5000.00")) > 0 ? "ACTIVE" : "RECEIVE_ONLY";
    }

    private BigDecimal balance(String accountId) {
        return jdbc.queryForObject("SELECT balance FROM bank_accounts WHERE account_id = ?",
                BigDecimal.class, accountId);
    }

    private long ledgerCount(String transactionId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_entries WHERE transaction_id = ?", Long.class, transactionId);
        return count == null ? 0 : count;
    }

    private TransactionDtos.Request request(
            String id, String type, String source, String destination, String amount) {
        return new TransactionDtos.Request(id, type, source, destination, new BigDecimal(amount), "BRANCH");
    }

    private String transactionId() {
        return "IT-" + UUID.randomUUID();
    }
}
