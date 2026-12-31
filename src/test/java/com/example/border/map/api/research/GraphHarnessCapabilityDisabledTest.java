// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\api\research\GraphHarnessCapabilityDisabledTest.java
package com.example.border.map.api.research;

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
 * 能力关闭时：目录无 graph-harness-research、单查返回 501、研究端点未装配（404）。
 * 默认配置即关闭，本测试钉死默认行为防止误装配。
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("GraphHarness 能力关闭行为")
class GraphHarnessCapabilityDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("能力目录不包含 graph-harness-research")
    void catalogExcludesGraphHarness() throws Exception {
        mockMvc.perform(get("/api/v1/capabilities").header("X-API-Key", "dev-tenant-a-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled[?(@ == 'graph-harness-research')]").doesNotExist());
    }

    @Test
    @DisplayName("单查能力返回 501")
    void singleCapabilityReturns501() throws Exception {
        mockMvc.perform(get("/api/v1/capabilities/graph-harness-research")
                        .header("X-API-Key", "dev-tenant-a-key"))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.code").value("CAPABILITY_NOT_ENABLED"));
    }

    @Test
    @DisplayName("研究端点未装配")
    void researchEndpointsAbsent() throws Exception {
        mockMvc.perform(get("/api/v1/research/documents").header("X-API-Key", "dev-tenant-a-key"))
                .andExpect(status().isNotFound());
    }
}
