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
class TransactionApiIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    private final String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    private String customerId;
    private String accountId;
    private String transactionId;

    @BeforeEach
    void setUp() {
        customerId = "ITCUS" + suffix;
        accountId = "ITACC" + suffix;
        transactionId = "API-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app_users (user_id, name, email, password_hash, role, branch_id, status)
                VALUES (?, 'API Test Customer', ?, ?, 'CUSTOMER', 'BR01', 'ACTIVE')
                """, customerId, "api-" + suffix + "@bmb.invalid",
                passwordEncoder.encode(UUID.randomUUID().toString()));
        jdbc.update("""
                INSERT INTO bank_accounts (account_id, customer_id, branch_id, balance, status)
                VALUES (?, ?, 'BR01', 10.00, 'RECEIVE_ONLY')
                """, accountId, customerId);
    }

    @AfterEach
    void cleanUp() {
        if (transactionId != null) {
            jdbc.update("DELETE FROM failed_transactions WHERE transaction_id = ?", transactionId);
            jdbc.update("DELETE FROM transaction_audit WHERE transaction_id = ?", transactionId);
            jdbc.update("DELETE FROM ledger_entries WHERE transaction_id = ?", transactionId);
            jdbc.update("DELETE FROM bank_transactions WHERE transaction_id = ?", transactionId);
        }
        if (accountId != null) {
            jdbc.update("DELETE FROM bank_accounts WHERE account_id = ?", accountId);
        }
        if (customerId != null) {
            jdbc.update("DELETE FROM app_users WHERE user_id = ?", customerId);
        }
    }

    @Test
    void authenticatedDepositIsPersistentAndIdempotentAcrossReadback() throws Exception {
        mockMvc.perform(get("/api/v1/transactions"))
                .andExpect(status().isUnauthorized());

        String login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identity":"MGR001","password":"Integration-Test-Password"}
                                """))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String token = objectMapper.readTree(login).path("token").asText();
        String payload = objectMapper.writeValueAsString(Map.of(
                "transactionId", transactionId,
                "type", "DEPOSIT",
                "destinationAccountId", accountId,
                "amount", new BigDecimal("25.50"),
                "channel", "BRANCH"));

        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.receiverName").value("API Test Customer"))
                .andExpect(jsonPath("$.receiverBranchCode").value("MUM-C"));
        assertEquals(0, new BigDecimal("35.50").compareTo(jdbc.queryForObject(
                "SELECT balance FROM bank_accounts WHERE account_id = ?", BigDecimal.class, accountId)));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_entries WHERE transaction_id = ?", Integer.class, transactionId));

        mockMvc.perform(get("/api/v1/transactions?limit=100")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.transactionId == '" + transactionId + "')]").exists());

        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "transactionId", transactionId,
                                "type", "DEPOSIT",
                                "destinationAccountId", accountId,
                                "amount", new BigDecimal("26.50"),
                                "channel", "BRANCH"))))
                .andExpect(status().isConflict());
        assertEquals(0, new BigDecimal("35.50").compareTo(jdbc.queryForObject(
                "SELECT balance FROM bank_accounts WHERE account_id = ?", BigDecimal.class, accountId)));
    }
}
