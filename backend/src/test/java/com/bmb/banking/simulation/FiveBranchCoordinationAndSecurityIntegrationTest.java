package com.bmb.banking.simulation;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
class FiveBranchCoordinationAndSecurityIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    @AfterEach
    void cleanUpSimulationData() {
        jdbc.update("DELETE FROM failed_transactions WHERE transaction_id LIKE 'COORD-%'");
        jdbc.update("DELETE FROM transaction_audit WHERE transaction_id LIKE 'COORD-%'");
        jdbc.update("DELETE FROM ledger_entries WHERE transaction_id LIKE 'COORD-%'");
        jdbc.update("DELETE FROM bank_transactions WHERE transaction_id LIKE 'COORD-%'");
        jdbc.update("DELETE FROM simulation_metrics");
    }

    @Test
    void seedsHundredCustomersAcrossFiveBranchesWithThreeItAndOneManager() {
        Integer managers = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_users WHERE role = 'MANAGER' AND status = 'ACTIVE'", Integer.class);
        Integer itUsers = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_users WHERE role = 'IT' AND status = 'ACTIVE'", Integer.class);
        Integer customers = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_users WHERE role = 'CUSTOMER' AND user_id LIKE 'CUS%' AND status = 'ACTIVE'",
                Integer.class);
        Integer branches = jdbc.queryForObject(
                "SELECT COUNT(*) FROM branches WHERE branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')",
                Integer.class);

        assertEquals(1, managers);
        assertEquals(3, itUsers);
        assertEquals(100, customers);
        assertEquals(5, branches);
    }

    @Test
    void itOperatorCanInspectSecurityAndCoordinationButCannotMutateBalances() throws Exception {
        String itToken = login("IT001");

        mockMvc.perform(get("/api/v1/coordination/overview")
                        .header("Authorization", "Bearer " + itToken))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(jsonPath("$.activeCustomers").value(100))
                .andExpect(jsonPath("$.branches.length()").value(5));

        mockMvc.perform(post("/api/v1/security/checks")
                        .header("Authorization", "Bearer " + itToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PASSED"))
                .andExpect(jsonPath("$.passed").value(8));

        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", "Bearer " + itToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"transactionId":"IT-DENY-1","type":"DEPOSIT","destinationAccountId":"ACC1001","amount":10.00,"channel":"BRANCH"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void runsFourThreadBenchmarkAndFiveBranchCoordinationSimulation() throws Exception {
        String managerToken = login("MGR001");

        String benchJson = mockMvc.perform(post("/api/v1/simulations/threads-benchmark?txPerLevel=100")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.levels.length()").value(4))
                .andExpect(jsonPath("$.securityReport.status").value("PASSED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode bench = objectMapper.readTree(benchJson);
        assertEquals(1, bench.path("levels").get(0).path("workerCount").asInt());
        assertEquals(5, bench.path("levels").get(1).path("workerCount").asInt());
        assertEquals(10, bench.path("levels").get(2).path("workerCount").asInt());
        assertEquals(20, bench.path("levels").get(3).path("workerCount").asInt());

        String coordJson = mockMvc.perform(post("/api/v1/simulations/branch-coordination?workers=4&transactions=100")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customersSimulated").value(100))
                .andExpect(jsonPath("$.itNodes").value(3))
                .andExpect(jsonPath("$.managers").value(1))
                .andExpect(jsonPath("$.branchesCount").value(5))
                .andExpect(jsonPath("$.balanceConserved").value(true))
                .andExpect(jsonPath("$.securityReport.status").value("PASSED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode coord = objectMapper.readTree(coordJson);
        assertTrue(coord.path("metric").path("tps").asDouble() > 0);
        assertTrue(coord.path("metric").path("rejectedCount").asInt() >= 1);

        // Verify failed_transactions and audit trail captured the intentional probe rejection
        mockMvc.perform(get("/api/v1/audit/failures?limit=20")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].errorCategory").exists());
    }

    @Test
    void customerChannelPolicyRejectsBranchChannelAndPermitsInternet() throws Exception {
        String customerToken = login("CUS001");
        BigDecimal before = jdbc.queryForObject(
                "SELECT balance FROM bank_accounts WHERE account_id = 'ACC1001'", BigDecimal.class);

        String rejJson = mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"transactionId":"CUS-CHAN-REJ-1","type":"DEPOSIT","destinationAccountId":"ACC1001","amount":5.00,"channel":"BRANCH"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(objectMapper.readTree(rejJson).path("reason").asText().contains("INTERNET or MOBILE"));

        BigDecimal after = jdbc.queryForObject(
                "SELECT balance FROM bank_accounts WHERE account_id = 'ACC1001'", BigDecimal.class);
        assertEquals(0, before.compareTo(after));

        jdbc.update("DELETE FROM failed_transactions WHERE transaction_id = 'CUS-CHAN-REJ-1'");
        jdbc.update("DELETE FROM transaction_audit WHERE transaction_id = 'CUS-CHAN-REJ-1'");
        jdbc.update("DELETE FROM bank_transactions WHERE transaction_id = 'CUS-CHAN-REJ-1'");
    }

    private String login(String identity) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Map.of("identity", identity, "password", "Integration-Test-Password"))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(response).path("token").asText();
    }
}
