package com.bmb.banking.transaction;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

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
class CustomerAccessIntegrationTest {
    private static final String CUSTOMER_ACCOUNT = "ACC1001";
    private static final String OTHER_CUSTOMER = "CUSIT0001";
    private static final String OTHER_ACCOUNT = "ACCIT0001";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    private String customerToken;
    private BigDecimal originalBalance;
    private final String depositId = "CUS-DEP-" + UUID.randomUUID();
    private final String transferId = "CUS-TRF-" + UUID.randomUUID();
    private final String rejectedId = "CUS-REJ-" + UUID.randomUUID();
    private final String managerDepositId = "MGR-DEP-" + UUID.randomUUID();
    private final String managerWithdrawalId = "MGR-WDR-" + UUID.randomUUID();

    @BeforeEach
    void setUp() throws Exception {
        originalBalance = jdbc.queryForObject(
                "SELECT balance FROM bank_accounts WHERE account_id = ?", BigDecimal.class, CUSTOMER_ACCOUNT);
        jdbc.update("UPDATE bank_accounts SET balance = 10000.00, status = 'ACTIVE' WHERE account_id = ?", CUSTOMER_ACCOUNT);
        jdbc.update("""
                INSERT INTO app_users (user_id, name, email, password_hash, role, branch_id, status)
                VALUES (?, 'Other Customer', 'other-customer@bmb.invalid', ?, 'CUSTOMER', 'BR02', 'ACTIVE')
                """, OTHER_CUSTOMER, passwordEncoder.encode(UUID.randomUUID().toString()));
        jdbc.update("""
                INSERT INTO bank_accounts (account_id, customer_id, branch_id, balance, status)
                VALUES (?, ?, 'BR02', 5500.00, 'ACTIVE')
                """, OTHER_ACCOUNT, OTHER_CUSTOMER);

        String login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identity":"CUS001","password":"Integration-Test-Password"}
                                """))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        customerToken = objectMapper.readTree(login).path("token").asText();
    }

    @AfterEach
    void cleanUp() {
        for (String id : new String[]{depositId, transferId, rejectedId, managerDepositId, managerWithdrawalId}) {
            jdbc.update("DELETE FROM failed_transactions WHERE transaction_id = ?", id);
            jdbc.update("DELETE FROM transaction_audit WHERE transaction_id = ?", id);
            jdbc.update("DELETE FROM ledger_entries WHERE transaction_id = ?", id);
            jdbc.update("DELETE FROM bank_transactions WHERE transaction_id = ?", id);
        }
        jdbc.update("DELETE FROM bank_accounts WHERE account_id = ?", OTHER_ACCOUNT);
        jdbc.update("DELETE FROM app_users WHERE user_id = ?", OTHER_CUSTOMER);
        jdbc.update("UPDATE bank_accounts SET balance = ? WHERE account_id = ?", originalBalance, CUSTOMER_ACCOUNT);
    }

    @Test
    void customerTransactionsAreOwnedSearchedAndPersistedWithoutCrossAccountAccess() throws Exception {
        String accountsJson = mockMvc.perform(get("/api/v1/accounts")
                        .header("Authorization", bearer(customerToken)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode accounts = objectMapper.readTree(accountsJson);
        assertEquals(1, accounts.size());
        assertEquals("CUS001", accounts.get(0).path("customerId").asText());

        postTransaction(Map.of(
                "transactionId", depositId,
                "type", "DEPOSIT",
                "destinationAccountId", CUSTOMER_ACCOUNT,
                "amount", new BigDecimal("25.00"),
                "channel", "MOBILE"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCESS"));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_entries WHERE transaction_id = ?", Integer.class, depositId));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM transaction_audit WHERE transaction_id = ? AND outcome = 'SUCCESS'",
                Integer.class, depositId));

        mockMvc.perform(get("/api/v1/transactions")
                        .param("search", depositId)
                        .header("Authorization", bearer(customerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].transactionId").value(depositId));
        mockMvc.perform(get("/api/v1/transactions")
                        .param("search", OTHER_ACCOUNT)
                        .header("Authorization", bearer(customerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        postTransaction(Map.of(
                "transactionId", rejectedId,
                "type", "DEPOSIT",
                "destinationAccountId", OTHER_ACCOUNT,
                "amount", new BigDecimal("20.00"),
                "channel", "MOBILE"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        assertEquals(0, new BigDecimal("5500.00").compareTo(jdbc.queryForObject(
                "SELECT balance FROM bank_accounts WHERE account_id = ?", BigDecimal.class, OTHER_ACCOUNT)));
        assertTrue(jdbc.queryForObject(
                "SELECT COUNT(*) FROM transaction_audit WHERE transaction_id = ?", Integer.class, rejectedId) > 0);

        postTransaction(Map.of(
                "transactionId", transferId,
                "type", "TRANSFER",
                "sourceAccountId", CUSTOMER_ACCOUNT,
                "destinationAccountId", OTHER_ACCOUNT,
                "amount", new BigDecimal("10.00"),
                "channel", "MOBILE"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCESS"));
        assertEquals(0, new BigDecimal("10015.00").compareTo(jdbc.queryForObject(
                "SELECT balance FROM bank_accounts WHERE account_id = ?", BigDecimal.class, CUSTOMER_ACCOUNT)));
        assertEquals(0, new BigDecimal("5510.00").compareTo(jdbc.queryForObject(
                "SELECT balance FROM bank_accounts WHERE account_id = ?", BigDecimal.class, OTHER_ACCOUNT)));
    }

    @Test
    void customerCannotAccessManagerApprovalsOrSimulationApis() throws Exception {
        mockMvc.perform(get("/api/v1/profiles").header("Authorization", bearer(customerToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/dashboard/cashflow").header("Authorization", bearer(customerToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/tests/TC01").header("Authorization", bearer(customerToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerCashflowCountsSuccessfulDepositsAndWithdrawalsButNotTransfers() throws Exception {
        String managerToken = managerToken();
        JsonNode before = cashflow(managerToken);
        postTransaction(managerToken, Map.of(
                "transactionId", managerDepositId,
                "type", "DEPOSIT",
                "destinationAccountId", CUSTOMER_ACCOUNT,
                "amount", new BigDecimal("5.00"),
                "channel", "BRANCH"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCESS"));
        postTransaction(managerToken, Map.of(
                "transactionId", managerWithdrawalId,
                "type", "WITHDRAWAL",
                "sourceAccountId", CUSTOMER_ACCOUNT,
                "amount", new BigDecimal("2.00"),
                "channel", "BRANCH"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCESS"));
        JsonNode after = cashflow(managerToken);

        assertEquals(0, new BigDecimal("5.00").compareTo(
                after.path("deposits").decimalValue().subtract(before.path("deposits").decimalValue())));
        assertEquals(0, new BigDecimal("2.00").compareTo(
                after.path("withdrawals").decimalValue().subtract(before.path("withdrawals").decimalValue())));
        assertEquals(0, new BigDecimal("3.00").compareTo(
                after.path("net").decimalValue().subtract(before.path("net").decimalValue())));
    }

    private org.springframework.test.web.servlet.ResultActions postTransaction(Map<String, Object> payload)
            throws Exception {
        return postTransaction(customerToken, payload);
    }

    private org.springframework.test.web.servlet.ResultActions postTransaction(String token, Map<String, Object> payload)
            throws Exception {
        return mockMvc.perform(post("/api/v1/transactions")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(payload)));
    }

    private JsonNode cashflow(String token) throws Exception {
        String response = mockMvc.perform(get("/api/v1/dashboard/cashflow")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(response);
    }

    private String managerToken() throws Exception {
        String login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identity":"MGR001","password":"Integration-Test-Password"}
                                """))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(login).path("token").asText();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
