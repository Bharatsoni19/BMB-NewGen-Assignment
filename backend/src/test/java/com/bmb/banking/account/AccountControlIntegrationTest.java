package com.bmb.banking.account;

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
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
class AccountControlIntegrationTest {
    private static final String ACCOUNT_ID = "ACC1001";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    private String managerToken;
    private String customerToken;
    private String itToken;
    private BigDecimal originalBalance;
    private String originalStatus;

    @BeforeEach
    void setUp() throws Exception {
        originalBalance = jdbc.queryForObject(
                "SELECT balance FROM bank_accounts WHERE account_id = ?", BigDecimal.class, ACCOUNT_ID);
        originalStatus = jdbc.queryForObject(
                "SELECT status FROM bank_accounts WHERE account_id = ?", String.class, ACCOUNT_ID);
        jdbc.update("UPDATE bank_accounts SET balance = 5000.00, status = 'BLOCKED', transactions_blocked = FALSE WHERE account_id = ?",
                ACCOUNT_ID);
        managerToken = login("MGR001");
        customerToken = login("CUS001");
        itToken = login("IT001");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM account_control_requests WHERE account_id = ?", ACCOUNT_ID);
        for (String id : new String[]{
                "MIN-BALANCE-TEST", "LOW-BALANCE-DEPOSIT", "TRANSACTION-BLOCK-TEST", "TRANSACTION-UNBLOCK-TEST"
        }) {
            jdbc.update("DELETE FROM failed_transactions WHERE transaction_id = ?", id);
            jdbc.update("DELETE FROM transaction_audit WHERE transaction_id = ?", id);
            jdbc.update("DELETE FROM ledger_entries WHERE transaction_id = ?", id);
            jdbc.update("DELETE FROM bank_transactions WHERE transaction_id = ?", id);
        }
        jdbc.update("UPDATE bank_accounts SET balance = ?, status = ?, transactions_blocked = FALSE WHERE account_id = ?",
                originalBalance, originalStatus, ACCOUNT_ID);
    }

    @Test
    void lowBalanceUnblockRequiresManagerAndOnlyAllowsDepositsUntilThresholdIsExceeded() throws Exception {
        String requestJson = mockMvc.perform(post("/api/v1/accounts/{accountId}/requests", ACCOUNT_ID)
                        .header("Authorization", bearer(customerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"requestType":"UNBLOCK_ACCOUNT","reason":"Please allow deposits"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String requestId = objectMapper.readTree(requestJson).path("requestId").asText();

        mockMvc.perform(post("/api/v1/accounts/requests/{requestId}/decision", requestId)
                        .header("Authorization", bearer(itToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/accounts/requests/{requestId}/decision", requestId)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        assertEquals("RECEIVE_ONLY", accountStatus());

        postDeposit("1.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCESS"));
        assertEquals("ACTIVE", accountStatus());
        assertEquals(0, new BigDecimal("5001.00").compareTo(accountBalance()));
    }

    @Test
    void withdrawalsCannotReduceAnActiveAccountToTheMinimumBalance() throws Exception {
        jdbc.update("UPDATE bank_accounts SET balance = 6000.00, status = 'ACTIVE' WHERE account_id = ?", ACCOUNT_ID);
        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", bearer(customerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"transactionId":"MIN-BALANCE-TEST","type":"WITHDRAWAL",
                                 "sourceAccountId":"ACC1001","amount":1000.00,"channel":"MOBILE"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.reason").value(org.hamcrest.Matchers.containsString("above ₹5,000")));
        assertEquals(0, new BigDecimal("6000.00").compareTo(accountBalance()));
    }

    @Test
    void customerCanRequestTransactionBlockingAndManagerCanReviewIt() throws Exception {
        jdbc.update("UPDATE bank_accounts SET balance = 10000.00, status = 'ACTIVE' WHERE account_id = ?", ACCOUNT_ID);
        String blockId = submitCustomerRequest("BLOCK_TRANSACTIONS");
        decideAsManager(blockId);
        assertEquals(Boolean.TRUE, jdbc.queryForObject(
                "SELECT transactions_blocked FROM bank_accounts WHERE account_id = ?", Boolean.class, ACCOUNT_ID));
        postDeposit("1.00", "TRANSACTION-BLOCK-TEST")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        String unblockId = submitCustomerRequest("UNBLOCK_TRANSACTIONS");
        decideAsManager(unblockId);
        assertEquals(Boolean.FALSE, jdbc.queryForObject(
                "SELECT transactions_blocked FROM bank_accounts WHERE account_id = ?", Boolean.class, ACCOUNT_ID));
        postDeposit("1.00", "TRANSACTION-UNBLOCK-TEST")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCESS"));
    }

    @Test
    void itMayBlockAnAccountButCannotRestoreFullAccessBelowMinimumBalance() throws Exception {
        mockMvc.perform(post("/api/v1/accounts/{accountId}/status", ACCOUNT_ID)
                        .header("Authorization", bearer(itToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/accounts/{accountId}/status", ACCOUNT_ID)
                        .header("Authorization", bearer(itToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RECEIVE_ONLY\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/accounts/{accountId}/status", ACCOUNT_ID)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RECEIVE_ONLY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVE_ONLY"));
        mockMvc.perform(post("/api/v1/accounts/{accountId}/status", ACCOUNT_ID)
                        .header("Authorization", bearer(itToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/accounts/{accountId}/status", ACCOUNT_ID)
                        .header("Authorization", bearer(itToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));
    }

    private org.springframework.test.web.servlet.ResultActions postDeposit(String amount) throws Exception {
        return postDeposit(amount, "LOW-BALANCE-DEPOSIT");
    }

    private org.springframework.test.web.servlet.ResultActions postDeposit(String amount, String transactionId)
            throws Exception {
        return mockMvc.perform(post("/api/v1/transactions")
                .header("Authorization", bearer(customerToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"transactionId":"%s","type":"DEPOSIT",
                         "destinationAccountId":"ACC1001","amount":%s,"channel":"MOBILE"}
                        """.formatted(transactionId, amount)));
    }

    private String submitCustomerRequest(String requestType) throws Exception {
        String json = mockMvc.perform(post("/api/v1/accounts/{accountId}/requests", ACCOUNT_ID)
                        .header("Authorization", bearer(customerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"requestType":"%s","reason":"Please change transaction access"}
                                """.formatted(requestType)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(json).path("requestId").asText();
    }

    private void decideAsManager(String requestId) throws Exception {
        mockMvc.perform(post("/api/v1/accounts/requests/{requestId}/decision", requestId)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    private String accountStatus() {
        return jdbc.queryForObject("SELECT status FROM bank_accounts WHERE account_id = ?", String.class, ACCOUNT_ID);
    }

    private BigDecimal accountBalance() {
        return jdbc.queryForObject("SELECT balance FROM bank_accounts WHERE account_id = ?", BigDecimal.class, ACCOUNT_ID);
    }

    private String login(String identity) throws Exception {
        String json = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identity":"%s","password":"Integration-Test-Password"}
                                """.formatted(identity)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode response = objectMapper.readTree(json);
        return response.path("token").asText();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
