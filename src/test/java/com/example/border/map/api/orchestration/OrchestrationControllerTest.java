// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\api\orchestration\OrchestrationControllerTest.java
package com.example.border.map.api.orchestration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.border.map.domain.registry.AgentDefinition;
import com.example.border.map.domain.registry.AgentDefinitionRepository;
import com.example.border.map.domain.registry.AgentVersion;
import com.example.border.map.domain.session.AgentSession;
import com.example.border.map.domain.session.AgentSessionRepository;
import com.example.border.map.domain.session.SessionState;
import com.example.border.map.domain.shared.TenantId;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Task 4: 编排 API 的请求校验、租户注入与响应契约。 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("编排 API")
class OrchestrationControllerTest {

    private static final String TENANT_A_KEY = "dev-tenant-a-key";
    private static final String TENANT_B_KEY = "dev-tenant-b-key";
    private static final AtomicInteger NAME_SEQUENCE = new AtomicInteger();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AgentDefinitionRepository definitions;

    @Autowired
    private AgentSessionRepository sessions;

    @Autowired
    private Clock clock;

    @Test
    @DisplayName("POST /runs 返回运行聚合并写入会话事件")
    void createRunReturnsAggregate() throws Exception {
        CreatedSession createdSession = createSession(TENANT_A_KEY, new TenantId("tenant-a"));
        String sessionId = createdSession.sessionId();

        String body = mockMvc.perform(post("/api/v1/sessions/{sessionId}/orchestration/runs", sessionId)
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"definitionId":"%s","versionNumber":1,"strategy":"SEQUENTIAL","input":"first\\nsecond"}
                                """.formatted(createdSession.definitionId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.strategy").value("SEQUENTIAL"))
                .andExpect(jsonPath("$.outcomes.length()").value(2))
                .andReturn().getResponse().getContentAsString();

        JsonNode run = objectMapper.readTree(body);
        String runId = run.path("runId").asText();
        assertThat(runId).isNotBlank();
        assertThat(run.path("aggregatedOutput").asText()).isNotBlank();

        mockMvc.perform(get("/api/v1/orchestration/runs/{runId}", runId)
                        .header("X-API-Key", TENANT_A_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(post("/api/v1/orchestration/runs/{runId}/cancel", runId)
                        .header("X-API-Key", TENANT_A_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(get("/api/v1/orchestration/runs/{runId}", runId)
                        .header("X-API-Key", TENANT_B_KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));

        String eventsBody = mockMvc.perform(get("/api/v1/sessions/{sessionId}/events", sessionId)
                        .header("X-API-Key", TENANT_A_KEY))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode events = objectMapper.readTree(eventsBody).path("events");
        assertThat(events).isNotEmpty();
        assertThat(events.get(events.size() - 1).path("type").asText()).isEqualTo("RUN_AGGREGATED");
    }

    @Test
    @DisplayName("未知运行返回 404")
    void unknownStrategyReturnsValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/orchestration/runs/not-a-run/cancel")
                        .header("X-API-Key", TENANT_A_KEY))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /strategies 返回可用策略")
    void listStrategies() throws Exception {
        mockMvc.perform(get("/api/v1/orchestration/strategies")
                        .header("X-API-Key", TENANT_A_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.strategies", org.hamcrest.Matchers.hasItems(
                        "SEQUENTIAL", "PARALLEL", "HANDOFF")));
    }

    private CreatedSession createSession(String apiKey, TenantId tenantId) {
        String name = "orchestration-agent-" + NAME_SEQUENCE.incrementAndGet();
        String definitionId = UUID.randomUUID().toString();
        AgentDefinition definition = new AgentDefinition(definitionId, tenantId,
                name, "description", clock.instant(), clock.instant());
        definitions.save(definition);
        definitions.saveVersion(new AgentVersion(UUID.randomUUID().toString(), definitionId, tenantId,
                1, "instruction", clock.instant()));
        AgentSession session = new AgentSession(UUID.randomUUID().toString(), tenantId,
                definitionId, 1, clock.instant(), SessionState.ACTIVE);
        return new CreatedSession(definitionId, sessions.save(session).id());
    }

    private record CreatedSession(String definitionId, String sessionId) {
    }
}
