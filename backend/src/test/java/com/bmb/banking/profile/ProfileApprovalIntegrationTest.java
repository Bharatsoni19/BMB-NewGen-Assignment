package com.bmb.banking.profile;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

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
class ProfileApprovalIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    private String email;
    private String requestId;
    private String createdUserId;
    private String createdAccountId;

    @AfterEach
    void cleanUp() {
        if (createdUserId != null) {
            jdbc.update("DELETE FROM auth_sessions WHERE user_id = ?", createdUserId);
        }
        if (createdAccountId != null) {
            jdbc.update("DELETE FROM bank_accounts WHERE account_id = ?", createdAccountId);
        }
        if (requestId != null) {
            jdbc.update("DELETE FROM profile_requests WHERE request_id = ?", requestId);
        }
        if (createdUserId != null) {
            jdbc.update("DELETE FROM app_users WHERE user_id = ?", createdUserId);
        }
    }

    @Test
    void customerRequestRequiresManagerApprovalAndCreatesAccount() throws Exception {
        email = "profile-" + UUID.randomUUID() + "@bmb.invalid";
        mockMvc.perform(get("/api/v1/profiles"))
                .andExpect(status().isUnauthorized());

        String submitted = mockMvc.perform(post("/api/v1/profiles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ProfileDtos.Request(
                                "Integration Customer", email, "CUSTOMER", "BR01"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        requestId = objectMapper.readTree(submitted).path("requestId").asText();
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM profile_requests WHERE request_id = ? AND status = 'PENDING'",
                Integer.class, requestId));

        String login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"identity":"MGR001","password":"Integration-Test-Password"}
                                """))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String managerToken = objectMapper.readTree(login).path("token").asText();
        mockMvc.perform(get("/api/v1/profiles")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.requestId == '" + requestId + "')]").exists());
        mockMvc.perform(get("/api/v1/profiles?status=ALL")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.requestId == '" + requestId + "')]").exists());

        String decision = mockMvc.perform(post("/api/v1/profiles/" + requestId + "/decision")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode result = objectMapper.readTree(decision);
        createdUserId = result.path("userId").asText();
        createdAccountId = result.path("accountId").asText();
        assertEquals("APPROVED", jdbc.queryForObject(
                "SELECT status FROM profile_requests WHERE request_id = ?", String.class, requestId));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_users WHERE user_id = ? AND email = ? AND role = 'CUSTOMER'",
                Integer.class, createdUserId, email));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM bank_accounts WHERE account_id = ? AND customer_id = ?",
                Integer.class, createdAccountId, createdUserId));
        mockMvc.perform(get("/api/v1/profiles?status=ALL")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.requestId == '" + requestId + "')]").exists());

        String temporaryPassword = result.path("temporaryPassword").asText();
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Map.of("identity", email, "password", temporaryPassword))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("CUSTOMER"));
    }
}
