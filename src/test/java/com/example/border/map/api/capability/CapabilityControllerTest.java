// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\api\capability\CapabilityControllerTest.java
package com.example.border.map.api.capability;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 可选能力端点的测试。
 *
 * <p>核心断言：没有装配插件时必须是 501 且带专用错误码，
 * 而不是 500 或空指针——这是 ADR-0003 的可观察后果。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("可选能力端点")
class CapabilityControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("未装配插件时返回 501 与 CAPABILITY_NOT_ENABLED")
    void notEnabledCapabilityReturns501() throws Exception {
        mockMvc.perform(get("/api/v1/capabilities/{id}", "semantic-context")
                        .header("X-API-Key", "dev-tenant-a-key"))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.code").value("CAPABILITY_NOT_ENABLED"));
    }

    @Test
    @DisplayName("能力列表包含编排能力")
    void catalogIncludesOrchestration() throws Exception {
        mockMvc.perform(get("/api/v1/capabilities").header("X-API-Key", "dev-tenant-a-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled",
                        org.hamcrest.Matchers.hasItem("multi-agent-orchestration")));
    }
}
