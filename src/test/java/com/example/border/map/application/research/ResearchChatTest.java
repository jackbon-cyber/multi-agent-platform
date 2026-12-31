// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\application\research\ResearchChatTest.java
package com.example.border.map.application.research;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.border.map.domain.research.ResearchReport;
import com.example.border.map.domain.research.ResearchReport.ReportField;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.infrastructure.research.DocxDocumentParser;
import com.example.border.map.infrastructure.research.InMemoryResearchStore;
import com.example.border.map.infrastructure.research.LocalRecallPorts;
import com.example.border.map.infrastructure.research.PdfTextDocumentParser;
import com.example.border.map.infrastructure.research.TextDocumentParser;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 流式问答与结构化字段错误契约（frontend-gap-closure）。 */
@DisplayName("流式问答与结构化报告错误")
class ResearchChatTest {

    private static final TenantId TENANT = new TenantId("tenant-a");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-31T00:00:00Z"), ZoneOffset.UTC);

    private ResearchService newService(InMemoryResearchStore store, Ports.ChatAnswerPort chatPort) {
        HybridRetrievalService retrieval = new HybridRetrievalService(
                new LocalRecallPorts.Bm25KeywordRecallPort(store),
                new LocalRecallPorts.LocalVectorRecallPort(store), store);
        return new ResearchService(store, new ChunkingService(), retrieval,
                new ReportVerificationService(store), new GraphExtractionValidator(),
                new TextDocumentParser(), new DocxDocumentParser(), new PdfTextDocumentParser(),
                new Ports.UnavailableVisionPort(),
                text -> new Ports.Extraction(List.of(), List.of()), null, chatPort, CLOCK);
    }

    private ResearchService seeded(Ports.ChatAnswerPort chatPort) {
        InMemoryResearchStore store = new InMemoryResearchStore();
        ResearchService service = newService(store, chatPort);
        service.ingest(TENANT, "spec.md",
                "# 背景\nX200 工作温度范围满足标准。".getBytes(StandardCharsets.UTF_8));
        return service;
    }

    @Test
    @DisplayName("无聊天模型时回退为仅引用真实证据的接地回答")
    void fallbackAnswerCitesOnlyRealEvidence() {
        ResearchService service = seeded(null);
        ResearchService.ChatResult result = service.answer(TENANT, "X200 工作温度？", 3);
        assertThat(result.hits()).isNotEmpty();
        String joined = String.join("", result.chunks());
        String evidenceId = result.hits().get(0).evidence().evidenceId();
        assertThat(joined).contains("[" + evidenceId + "]");
    }

    @Test
    @DisplayName("无命中时回答明示无证据且不编造引用")
    void noHitsAnswerHasNoCitation() {
        ResearchService service = seeded(null);
        ResearchService.ChatResult result = service.answer(TENANT, "完全不存在的关键词zzzqqq", 3);
        assertThat(result.hits()).isEmpty();
        assertThat(String.join("", result.chunks())).contains("未找到");
        assertThat(String.join("", result.chunks())).doesNotContain("[E");
    }

    @Test
    @DisplayName("结构化字段错误定位缺失与未知引用并给出修正动作")
    void structuredFieldErrors() {
        InMemoryResearchStore store = new InMemoryResearchStore();
        ResearchService service = newService(store, null);
        ReportVerificationService verifier = new ReportVerificationService(store);
        var report = service.createReport(TENANT, "r", List.of(
                new ReportField("background", "无引用。", List.of()),
                new ReportField("solution", "错误引用。", List.of("E99999"))));
        var errors = verifier.verifyDetailed(TENANT, report);
        assertThat(errors).hasSize(2);
        assertThat(errors.get(0).field()).isEqualTo("background");
        assertThat(errors.get(0).code()).isEqualTo("MISSING_CITATIONS");
        assertThat(errors.get(0).action()).contains("background");
        assertThat(errors.get(1).code()).isEqualTo("UNKNOWN_CITATION");
        assertThat(errors.get(1).action()).contains("E99999");
        // 旧字符串口径仍可用
        assertThat(verifier.verify(TENANT, report).toString()).contains("background");
    }
}
