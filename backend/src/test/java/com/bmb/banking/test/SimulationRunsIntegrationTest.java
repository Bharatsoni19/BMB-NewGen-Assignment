package com.bmb.banking.test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:bmbtest;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "BMB_BOOTSTRAP_PASSWORD=Integration-Test-Password"
})
@AutoConfigureMockMvc
class SimulationRunsIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void individualAndCombinedSimulationRunsAreBoundedAndPersisted() throws Exception {
        String token = managerToken();
        mockMvc.perform(post("/api/v1/tests/TC03").header("Authorization", bearer(token)))
                .andExpect(status().isOk());
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM simulation_runs WHERE test_id = 'TC03'", Integer.class));

        String batchResponse = mockMvc.perform(post("/api/v1/tests/run-all")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode batch = objectMapper.readTree(batchResponse);
        assertEquals("PASSED", batch.path("status").asText());
        assertEquals(10, batch.path("passed").asInt());
        assertEquals(0, batch.path("failed").asInt());
        assertEquals(10, batch.path("results").size());
        assertEquals(11, jdbc.queryForObject(
                "SELECT COUNT(*) FROM simulation_runs WHERE batch_id = ?",
                Integer.class, batch.path("batchId").asText()));

        mockMvc.perform(get("/api/v1/tests/runs?limit=100")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk());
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
