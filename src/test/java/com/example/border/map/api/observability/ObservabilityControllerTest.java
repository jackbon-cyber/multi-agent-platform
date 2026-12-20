// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\api\observability\ObservabilityControllerTest.java
package com.example.border.map.api.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 可观测性端点测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("可观测性端点")
class ObservabilityControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("存活与就绪端点无需凭证即可访问")
    void probesArePublic() throws Exception {
        mockMvc.perform(get("/healthz")).andExpect(status().isOk());
        mockMvc.perform(get("/ready")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("指标端点无需凭证，且输出可解析的文本格式")
    void metricsIsPublicAndWellFormed() throws Exception {
        String body = mockMvc.perform(get("/metrics"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).contains("# TYPE map_http_requests_total counter");
        body.lines()
                .filter(line -> !line.startsWith("#"))
                .filter(line -> !line.isBlank())
                .forEach(line -> assertThat(line)
                        .as("每行必须是 name{labels} value 的形式: %s", line)
                        // 标签值里可能出现花括号（例如路由模板 /agents/{id}），所以按最后一个右括号切分。
                        .matches("[a-zA-Z_:][a-zA-Z0-9_:]*\\{(?:[^{}]|\\{[^{}]*})*} [-+0-9.eE]+"));
    }

    @Test
    @DisplayName("用户输入不进入指标标签")
    void userInputNeverBecomesLabel() throws Exception {
        String agentName = "leaky-label-agent-" + System.nanoTime();
        mockMvc.perform(post("/api/v1/agents")
                        .header("X-API-Key", "dev-tenant-a-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + agentName + "\",\"instruction\":\"x\"}"))
                .andExpect(status().isCreated());

        String body = mockMvc.perform(get("/metrics")).andReturn().getResponse().getContentAsString();

        assertThat(body).as("智能体名等用户数据不得作为标签值").doesNotContain(agentName);
        assertThat(body).contains("route=\"/api/v1/agents\"");
    }

    @Test
    @DisplayName("失败请求被记为错误结果")
    void failuresAreCountedAsErrors() throws Exception {
        mockMvc.perform(get("/api/v1/agents/does-not-exist").header("X-API-Key", "dev-tenant-a-key"))
                .andExpect(status().isNotFound());

        String body = mockMvc.perform(get("/metrics")).andReturn().getResponse().getContentAsString();

        assertThat(body).contains("outcome=\"client_error\"");
        assertThat(body).contains("route=\"/api/v1/agents/{id}\"");
    }
}
