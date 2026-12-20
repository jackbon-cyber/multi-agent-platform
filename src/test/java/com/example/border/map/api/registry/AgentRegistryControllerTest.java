// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\api\registry\AgentRegistryControllerTest.java
package com.example.border.map.api.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 注册端点的 Web 层测试。
 *
 * <p>重点覆盖三类外部可观察行为：错误信封形状、跨租户不可见、版本不可变。
 * 这些都是 spec 里 agent-registry 与 platform-api-contract 的场景。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("智能体注册端点")
class AgentRegistryControllerTest {

    private static final String TENANT_A_KEY = "dev-tenant-a-key";
    private static final String TENANT_B_KEY = "dev-tenant-b-key";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("创建定义返回 201 并自动产生版本 1")
    void createsDefinitionWithFirstVersion() throws Exception {
        mockMvc.perform(post("/api/v1/agents")
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"code-reviewer","description":"reviews code","instruction":"be strict"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.definition.name").value("code-reviewer"))
                .andExpect(jsonPath("$.version.versionNumber").value(1))
                .andExpect(jsonPath("$.version.instruction").value("be strict"));
    }

    @Test
    @DisplayName("空名称返回统一错误信封")
    void rejectsBlankName() throws Exception {
        mockMvc.perform(post("/api/v1/agents")
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"   ","instruction":"x"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.requestId").isNotEmpty());
    }

    @Test
    @DisplayName("缺少凭证返回 401 且不泄露任何资源信息")
    void rejectsMissingApiKey() throws Exception {
        mockMvc.perform(get("/api/v1/agents"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("同租户重名返回 409")
    void rejectsDuplicateName() throws Exception {
        String payload = """
                {"name":"duplicate-agent","instruction":"x"}
                """;
        mockMvc.perform(post("/api/v1/agents").header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/agents").header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_AGENT_NAME"));
    }

    @Test
    @DisplayName("跨租户读取返回 404，且不暴露资源是否存在")
    void crossTenantReadIsNotFound() throws Exception {
        String created = mockMvc.perform(post("/api/v1/agents")
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"tenant-a-agent","instruction":"secret instruction"}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = objectMapper.readTree(created).path("definition").path("id").asText();

        String body = mockMvc.perform(get("/api/v1/agents/{id}", id).header("X-API-Key", TENANT_B_KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("AGENT_NOT_FOUND"))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).as("不得回显 A 租户的内容").doesNotContain("secret instruction");
        assertThat(body).doesNotContain("tenant-a-agent");

        mockMvc.perform(get("/api/v1/agents/{id}", id).header("X-API-Key", TENANT_A_KEY))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("客户端自报的租户头被忽略")
    void clientSuppliedTenantHeaderIsIgnored() throws Exception {
        String created = mockMvc.perform(post("/api/v1/agents")
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"header-spoof-target","instruction":"x"}
                                """))
                .andReturn().getResponse().getContentAsString();
        String id = objectMapper.readTree(created).path("definition").path("id").asText();

        // B 租户的 key，却声称自己是 A：结果必须按 B 处理，即 404。
        mockMvc.perform(get("/api/v1/agents/{id}", id)
                        .header("X-API-Key", TENANT_B_KEY)
                        .header("X-Tenant-Id", "tenant-a"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("新版本不改变旧版本内容")
    void newVersionDoesNotMutateOldOne() throws Exception {
        String created = mockMvc.perform(post("/api/v1/agents")
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"versioned-agent","instruction":"v1 instruction"}
                                """))
                .andReturn().getResponse().getContentAsString();
        String id = objectMapper.readTree(created).path("definition").path("id").asText();

        mockMvc.perform(post("/api/v1/agents/{id}/versions", id)
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"instruction":"v2 instruction"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.versionNumber").value(2));

        mockMvc.perform(get("/api/v1/agents/{id}/versions/{n}", id, 1).header("X-API-Key", TENANT_A_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instruction").value("v1 instruction"));
    }

    @Test
    @DisplayName("未知版本返回 404")
    void unknownVersionIsNotFound() throws Exception {
        String created = mockMvc.perform(post("/api/v1/agents")
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"unknown-version-agent","instruction":"x"}
                                """))
                .andReturn().getResponse().getContentAsString();
        String id = objectMapper.readTree(created).path("definition").path("id").asText();

        mockMvc.perform(get("/api/v1/agents/{id}/versions/{n}", id, 99).header("X-API-Key", TENANT_A_KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("AGENT_NOT_FOUND"));
    }

    @Test
    @DisplayName("分页列出不跨租户")
    void listingIsTenantScoped() throws Exception {
        for (int index = 0; index < 3; index++) {
            mockMvc.perform(post("/api/v1/agents").header("X-API-Key", TENANT_A_KEY)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"list-a-" + index + "\",\"instruction\":\"x\"}"));
        }
        for (int index = 0; index < 2; index++) {
            mockMvc.perform(post("/api/v1/agents").header("X-API-Key", TENANT_B_KEY)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"list-b-" + index + "\",\"instruction\":\"x\"}"));
        }

        String body = mockMvc.perform(get("/api/v1/agents").param("pageSize", "100").header("X-API-Key", TENANT_B_KEY))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode items = objectMapper.readTree(body).path("items");

        assertThat(items).hasSize(2);
        items.forEach(item -> assertThat(item.path("name").asText()).startsWith("list-b-"));
    }

    @Test
    @DisplayName("请求标识被透传")
    void requestIdIsEchoed() throws Exception {
        mockMvc.perform(get("/api/v1/agents").header("X-API-Key", TENANT_A_KEY).header("X-Request-Id", "req-123"))
                .andExpect(header().string("X-Request-Id", "req-123"));
    }
}
