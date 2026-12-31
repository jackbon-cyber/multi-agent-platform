// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\application\research\ResearchCapabilityTest.java
package com.example.border.map.application.research;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.border.map.domain.research.KnowledgeChunk;
import com.example.border.map.domain.research.ResearchReport;
import com.example.border.map.domain.research.ResearchReport.ReportField;
import com.example.border.map.domain.research.ResearchStore;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.infrastructure.research.DeterministicCommunityDetector;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * GraphHarness 能力契约测试组：切分、混合检索、证据幂等、租约恢复、
 * 报告核验、三重校验、社区确定性、多模态降级与 DOCX/PDF 解析。
 */
@DisplayName("GraphHarness 能力契约")
class ResearchCapabilityTest {

    private static final TenantId TENANT = new TenantId("tenant-a");
    private static final Instant NOW = Instant.parse("2026-12-31T00:00:00Z");

    /** 固定时钟，避免租约测试依赖系统时间。 */
    private static Clock fixedClock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    /** 可编程时钟：租约过期测试可推进时间。 */
    private static final class MutableClock extends Clock {
        private Instant now = NOW;

        void plusSeconds(long seconds) {
            now = now.plusSeconds(seconds);
        }

        @Override public Instant instant() { return now; }
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
    }

    private ResearchService newService(ResearchStore store, Clock clock,
                                       Ports.ExtractionPort extraction, Ports.VisionDescriptionPort vision) {
        ChunkingService chunking = new ChunkingService();
        HybridRetrievalService retrieval = new HybridRetrievalService(
                new LocalRecallPorts.Bm25KeywordRecallPort(store),
                new LocalRecallPorts.LocalVectorRecallPort(store), store);
        return new ResearchService(store, chunking, retrieval, new ReportVerificationService(store),
                new GraphExtractionValidator(), new TextDocumentParser(), new DocxDocumentParser(),
                new PdfTextDocumentParser(), vision, extraction, clock);
    }

    private ResearchService newService(ResearchStore store) {
        return newService(store, fixedClock(), text -> new Ports.Extraction(List.of(), List.of()),
                new Ports.UnavailableVisionPort());
    }

    @Test
    @DisplayName("Markdown 标题递归切分带标题路径，表格独立成块并重复表头")
    void markdownChunkingCarriesHeadingAndTableHeader() {
        ChunkingService chunking = new ChunkingService();
        String text = "# 背景\n设备介绍正文。\n\n## 方案\n| 参数 | 值 |\n| --- | --- |\n"
                + "| 电压 | 24V |\n| 电流 | 2A |\n\n结论正文。";
        var chunks = chunking.chunkText(text);
        assertThat(chunks).hasSizeGreaterThanOrEqualTo(3);
        assertThat(chunks.get(0).headingPath()).isEqualTo("背景");
        var tableChunks = chunks.stream().filter(c -> "table".equals(c.modality())).toList();
        assertThat(tableChunks).hasSize(2);
        assertThat(tableChunks.get(0).tableHeader()).contains("参数");
        assertThat(tableChunks.get(0).content()).startsWith("| 参数 | 值 |");
    }

    @Test
    @DisplayName("CSV 每行独立成块并重复首行表头")
    void csvRowsRepeatHeader() {
        var chunks = new ChunkingService().chunkCsv("型号,电压\nX200,24V\nX300,48V\n");
        assertThat(chunks).hasSize(2);
        assertThat(chunks.get(0).content()).isEqualTo("型号,电压\nX200,24V");
        assertThat(chunks.get(0).tableHeader()).isEqualTo("型号,电压");
    }

    @Test
    @DisplayName("摄入 Markdown 后可按标题检索到块且证据可回溯到原文")
    void ingestAndEvidenceRoundTrip() {
        ResearchStore store = new InMemoryResearchStore();
        ResearchService service = newService(store);
        var result = service.ingest(TENANT, "spec.md",
                "# 背景\nX200 工作温度 -25℃ 到 +55℃。".getBytes(StandardCharsets.UTF_8));
        assertThat(result.chunkCount()).isGreaterThanOrEqualTo(1);
        var hits = service.search(TENANT, "X200 工作温度", 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).evidence().evidenceId()).startsWith("E");
        var view = service.evidenceView(TENANT, hits.get(0).evidence().evidenceId());
        assertThat(view.excerpt()).contains("X200");
        assertThat(view.fileName()).isEqualTo("spec.md");
    }

    @Test
    @DisplayName("数值单位命中使融合排名优先（RRF + 单位奖励）")
    void unitBonusRanksMatchingChunkFirst() {
        ResearchStore store = new InMemoryResearchStore();
        ResearchService service = newService(store);
        service.ingest(TENANT, "a.md", "设备电源电压为未知。".getBytes(StandardCharsets.UTF_8));
        service.ingest(TENANT, "b.md", "设备电源电压 400V。".getBytes(StandardCharsets.UTF_8));
        var hits = service.search(TENANT, "电源电压 400V", 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).chunk().content()).contains("400V");
    }

    @Test
    @DisplayName("同一块并发分配证据号得到同一编号")
    void concurrentEvidenceAllocationIsIdempotent() throws Exception {
        ResearchStore store = new InMemoryResearchStore();
        String chunkId = KnowledgeChunk.deterministicId(TENANT, "doc-1", 0);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<String>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < 16; i++) {
                futures.add(pool.submit(() -> store.ensureEvidence(TENANT, chunkId).evidenceId()));
            }
            var ids = new java.util.HashSet<String>();
            for (Future<String> future : futures) {
                ids.add(future.get());
            }
            assertThat(ids).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("租约过期后新 Worker 可接管且已应用步骤不重复执行")
    void staleLeaseRecoverySkipsAppliedSteps() {
        ResearchStore store = new InMemoryResearchStore();
        MutableClock clock = new MutableClock();
        ResearchService service = newService(store, clock,
                text -> new Ports.Extraction(List.of(), List.of()), new Ports.UnavailableVisionPort());
        var task = service.createTask(TENANT, "q?");
        assertThat(service.claimTask(TENANT, task.taskId(), "worker-1")).isTrue();
        assertThat(service.applyStep(TENANT, task.taskId(), "worker-1", "step-1")).isTrue();
        clock.plusSeconds(120);
        assertThat(service.claimTask(TENANT, task.taskId(), "worker-2")).isTrue();
        assertThat(service.applyStep(TENANT, task.taskId(), "worker-2", "step-1")).isFalse();
        assertThat(service.applyStep(TENANT, task.taskId(), "worker-2", "step-2")).isTrue();
    }

    @Test
    @DisplayName("进度读取只查快照，不触发召回端口")
    void taskProgressDoesNotTriggerRecall() {
        ResearchStore store = new InMemoryResearchStore();
        var calls = new java.util.concurrent.atomic.AtomicInteger(0);
        Ports.KeywordRecallPort countingKeyword = (tenantId, query, topK) -> {
            calls.incrementAndGet();
            return List.of();
        };
        Ports.VectorRecallPort countingVector = (tenantId, query, topK) -> {
            calls.incrementAndGet();
            return List.of();
        };
        HybridRetrievalService retrieval = new HybridRetrievalService(countingKeyword, countingVector, store);
        ResearchService service = new ResearchService(store, new ChunkingService(), retrieval,
                new ReportVerificationService(store), new GraphExtractionValidator(),
                new TextDocumentParser(), new DocxDocumentParser(), new PdfTextDocumentParser(),
                new Ports.UnavailableVisionPort(),
                text -> new Ports.Extraction(List.of(), List.of()), fixedClock());
        var task = service.createTask(TENANT, "q?");
        service.getTask(TENANT, task.taskId());
        service.getTask(TENANT, task.taskId());
        assertThat(calls.get()).isZero();
    }

    @Test
    @DisplayName("报告无引用被拒并定位字段，错误引用被拒，三次后转人工复核")
    void reportVerificationGates() {
        ResearchStore store = new InMemoryResearchStore();
        ResearchService service = newService(store);
        service.ingest(TENANT, "spec.md", "X200 参数表。".getBytes(StandardCharsets.UTF_8));
        var hits = service.search(TENANT, "X200", 3);
        String realEvidence = hits.get(0).evidence().evidenceId();

        var noCitation = service.createReport(TENANT, "r1", List.of(
                new ReportField("background", "设备满足标准。", List.of())));
        var first = service.submitReport(TENANT, noCitation.reportId());
        assertThat(first.errors().toString()).contains("background");

        var bogus = service.createReport(TENANT, "r2", List.of(
                new ReportField("background", "设备满足标准。", List.of("E99999"))));
        assertThat(service.submitReport(TENANT, bogus.reportId()).errors().toString())
                .contains("background").contains("E99999");

        var good = service.createReport(TENANT, "r3", List.of(
                new ReportField("background", "设备参数见证据。", List.of(realEvidence))));
        assertThat(service.submitReport(TENANT, good.reportId()).status())
                .isEqualTo(ResearchReport.ReportStatus.VERIFIED);

        var alwaysBad = service.createReport(TENANT, "r4", List.of(
                new ReportField("background", "无引用。", List.of())));
        service.submitReport(TENANT, alwaysBad.reportId());
        service.submitReport(TENANT, alwaysBad.reportId());
        var third = service.submitReport(TENANT, alwaysBad.reportId());
        assertThat(third.status()).isEqualTo(ResearchReport.ReportStatus.HUMAN_REVIEW);
        var fourth = service.submitReport(TENANT, alwaysBad.reportId());
        assertThat(fourth.status()).isEqualTo(ResearchReport.ReportStatus.HUMAN_REVIEW);
        assertThat(fourth.errors().toString()).contains("human review");
    }

    @Test
    @DisplayName("三重校验拒绝端点缺失与自环关系，合并实体保留血缘")
    void graphValidationAndMergeLineage() {
        GraphExtractionValidator validator = new GraphExtractionValidator();
        assertThat(validator.validateRelation(
                new Ports.RawRelation("A", "B", "USES"), java.util.Set.of("A"), "E1"))
                .anyMatch(reason -> reason.contains("endpoint"));
        assertThat(validator.validateRelation(
                new Ports.RawRelation("A", "A", "USES"), java.util.Set.of("A"), "E1"))
                .anyMatch(reason -> reason.contains("self-loop"));
        assertThat(validator.validateEntity(new Ports.RawEntity("A", "DEVICE"), "")).isNotEmpty();

        ResearchStore store = new InMemoryResearchStore();
        Ports.ExtractionPort extraction = text -> new Ports.Extraction(
                List.of(new Ports.RawEntity("设备X", "DEVICE"), new Ports.RawEntity("设备X别名", "DEVICE")),
                List.of(new Ports.RawRelation("设备X", "不存在", "USES")));
        ResearchService service = newService(store, fixedClock(), extraction, new Ports.UnavailableVisionPort());
        service.ingest(TENANT, "g.md", "设备X 使用了组件。".getBytes(StandardCharsets.UTF_8));
        var task = service.createTask(TENANT, "抽取?");
        var candidates = service.extract(TENANT, task.taskId());
        assertThat(candidates).isNotEmpty();
        var relation = candidates.stream().filter(c -> "RELATION".equals(c.kind())).findFirst().orElseThrow();
        assertThat(relation.reasons().toString()).contains("endpoint");

        var entities = candidates.stream().filter(c -> "ENTITY".equals(c.kind())).toList();
        var merged = service.review(TENANT, entities.get(1).id(), "MERGE", entities.get(0).id());
        assertThat(merged.reasons().toString()).contains("merged into")
                .contains("lineage");
    }

    @Test
    @DisplayName("社区发现对固定输入可复现")
    void communityDetectionIsDeterministic() {
        DeterministicCommunityDetector detector = new DeterministicCommunityDetector();
        List<String[]> edges = List.of(
                new String[]{"A", "B"}, new String[]{"B", "C"}, new String[]{"C", "A"},
                new String[]{"D", "E"});
        var first = detector.detect(edges, 42L);
        var second = detector.detect(edges, 42L);
        assertThat(first).isEqualTo(second);
        assertThat(first).containsKeys("A", "B", "C", "D", "E");
    }

    @Test
    @DisplayName("视觉失败降级为待描述且不编造文本，PDF 不可提取降级为待解析")
    void multimodalDegradation() {
        ResearchStore store = new InMemoryResearchStore();
        ResearchService service = newService(store);
        var image = service.ingest(TENANT, "wiring.png", new byte[]{1, 2, 3});
        assertThat(image.document().status().name()).isEqualTo("PENDING_DESCRIPTION");
        assertThat(image.chunkCount()).isZero();

        var pdf = service.ingest(TENANT, "scan.pdf", "%PDF-1.4 binary".getBytes(StandardCharsets.ISO_8859_1));
        assertThat(pdf.document().status().name()).isEqualTo("PENDING_PARSE");
        assertThat(pdf.chunkCount()).isZero();
    }

    @Test
    @DisplayName("DOCX 与 PDF 文本流可被解析为正文")
    void docxAndPdfParsing() throws Exception {
        String docxRoot = "<w:document xmlns:w=\"urn:x\"><w:body><w:p><w:r><w:t>设备参数正文</w:t></w:r></w:p></w:body></w:document>";
        var zipOut = new java.io.ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(zipOut)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("word/document.xml"));
            zip.write(docxRoot.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        var parsed = new DocxDocumentParser().parse("a.docx", zipOut.toByteArray());
        assertThat(parsed.text()).contains("设备参数正文");

        String pdfText = "%PDF-1.4 (Hello Device) Tj";
        var pdfParsed = new PdfTextDocumentParser().parse("a.pdf",
                pdfText.getBytes(StandardCharsets.ISO_8859_1));
        assertThat(pdfParsed.text()).contains("Hello Device");
    }

    @Test
    @DisplayName("跨租户读取文档块与不存在不可区分")
    void crossTenantDocumentIsNotFound() {
        ResearchStore store = new InMemoryResearchStore();
        ResearchService service = newService(store);
        var result = service.ingest(TENANT, "secret.md",
                "机密正文。".getBytes(StandardCharsets.UTF_8));
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> service.chunksOf(new TenantId("tenant-b"), result.document().id()))
                .isInstanceOf(com.example.border.map.application.error.PlatformException.class)
                .hasMessageContaining("document not found");
    }
}
