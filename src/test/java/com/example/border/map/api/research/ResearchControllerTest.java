// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\api\research\ResearchControllerTest.java
package com.example.border.map.api.research;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.test.web.servlet.MvcResult;

/** 研究端点契约：能力开启时可用且错误信封统一，租户由 API Key 推导。 */
@SpringBootTest(properties = "map.graph-harness.enabled=true")
@AutoConfigureMockMvc
@DisplayName("研究端点契约")
class ResearchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String ingestText() throws Exception {
        String body = objectMapper.writeValueAsString(java.util.Map.of(
                "fileName", "spec.md",
                "content", "# 背景\nX200 型号浪涌防护能力满足标准要求。"));
        MvcResult result = mockMvc.perform(post("/api/v1/research/documents/text")
                        .header("X-API-Key", "dev-tenant-a-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.path("document").path("id").asText();
    }

    @Test
    @DisplayName("摄入后检索得到带证据编号的命中，证据可回溯")
    void ingestSearchEvidenceFlow() throws Exception {
        String documentId = ingestText();
        mockMvc.perform(post("/api/v1/research/search")
                        .header("X-API-Key", "dev-tenant-a-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"X200 浪涌\",\"topK\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].evidenceId").isString())
                .andExpect(jsonPath("$[0].chunk.content").value(org.hamcrest.Matchers.containsString("X200")));
        mockMvc.perform(get("/api/v1/research/documents/{id}/chunks", documentId)
                        .header("X-API-Key", "dev-tenant-a-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].chunkId").isString());
    }

    @Test
    @DisplayName("跨租户读取块返回文档不存在")
    void crossTenantChunksReturn404() throws Exception {
        String documentId = ingestText();
        mockMvc.perform(get("/api/v1/research/documents/{id}/chunks", documentId)
                        .header("X-API-Key", "dev-tenant-b-key"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESEARCH_DOCUMENT_NOT_FOUND"));
    }

    @Test
    @DisplayName("原文下载返回真实字节、正确类型与 RFC 5987 文件名")
    void originalDownloadReturnsRealBytes() throws Exception {
        String documentId = ingestText();
        mockMvc.perform(get("/api/v1/research/documents/{id}/original", documentId)
                        .header("X-API-Key", "dev-tenant-a-key"))
                .andExpect(status().isOk())
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(
                                result.getResponse().getContentAsString())
                        .contains("X200"))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(
                                result.getResponse().getHeader("Content-Disposition"))
                        .contains("filename*"))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(
                                result.getResponse().getContentType())
                        .contains("text/plain"));
    }

    @Test
    @DisplayName("任务创建到取消全链路，终态取消幂等")
    void taskLifecycle() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/v1/research/tasks")
                        .header("X-API-Key", "dev-tenant-a-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"设备是否满足标准？\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        String taskId = objectMapper.readTree(created.getResponse().getContentAsString())
                .path("taskId").asText();

        mockMvc.perform(post("/api/v1/research/tasks/{id}/claim", taskId)
                        .header("X-API-Key", "dev-tenant-a-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"owner\":\"worker-1\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/research/tasks/{id}/heartbeat", taskId)
                        .header("X-API-Key", "dev-tenant-a-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"owner\":\"worker-1\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/research/tasks/{id}/cancel", taskId)
                        .header("X-API-Key", "dev-tenant-a-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mockMvc.perform(post("/api/v1/research/tasks/{id}/cancel", taskId)
                        .header("X-API-Key", "dev-tenant-a-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }
}
