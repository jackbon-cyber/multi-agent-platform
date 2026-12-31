// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\infrastructure\research\ModelAdaptersTest.java
package com.example.border.map.infrastructure.research;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.border.map.application.research.ChunkingService;
import com.example.border.map.application.research.GraphExtractionValidator;
import com.example.border.map.application.research.HybridRetrievalService;
import com.example.border.map.application.research.Ports;
import com.example.border.map.application.research.ReportVerificationService;
import com.example.border.map.application.research.ResearchService;
import com.example.border.map.domain.research.ResearchTask;
import com.example.border.map.domain.shared.TenantId;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 生产模型适配契约：真实 HTTP 协议形状、错误不泄密、Louvain、PDFBox、Worker 生命周期。 */
@DisplayName("生产模型适配契约")
class ModelAdaptersTest {

    private static final TenantId TENANT = new TenantId("tenant-a");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-31T00:00:00Z"), ZoneOffset.UTC);

    private HttpServer server;
    private final AtomicReference<String> lastBody = new AtomicReference<>("");

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private String startStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/embeddings", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            lastBody.set(body);
            respond(exchange, 200,
                    "{\"data\":[{\"index\":0,\"embedding\":[1.0,0.0]},{\"index\":1,\"embedding\":[0.0,1.0]}]}");
        });
        server.createContext("/chat/completions", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            lastBody.set(body);
            int count = body.split("image_url", -1).length - 1;
            String content = count > 0
                    ? "一张接线图，包含空开与浪涌保护器"
                    : "```json\n{\"entities\":[{\"name\":\"浪涌保护器\",\"type\":\"设备\"}],"
                      + "\"relations\":[{\"source\":\"电源\",\"target\":\"浪涌保护器\",\"type\":\"连接\"}]}\n```";
            respond(exchange, 200,
                    "{\"choices\":[{\"message\":{\"content\":" + quote(content) + "}}]}");
        });
        server.createContext("/fail", exchange -> {
            exchange.getRequestBody().readAllBytes();
            respond(exchange, 400, "{\"error\":{\"message\":\"Arrearage\"}}");
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n") + "\"";
    }

    @Test
    @DisplayName("嵌入/抽取/视觉经 OpenAI 兼容协议往返，视觉发送 base64 image_url")
    void remotePortsRoundTripOverHttp() throws Exception {
        String baseUrl = startStub();
        OpenAiCompatibleClient client = new OpenAiCompatibleClient(baseUrl, "test-secret", Duration.ofSeconds(5));

        Ports.EmbeddingPort embedding = new RemoteModelPorts.HttpEmbeddingPort(client, "emb-model");
        List<double[]> vectors = embedding.embed(List.of("甲", "乙"));
        assertThat(vectors).hasSize(2);
        assertThat(vectors.get(0)).containsExactly(1.0, 0.0);

        Ports.ExtractionPort extraction = new RemoteModelPorts.LlmExtractionPort(client, "chat-model");
        Ports.Extraction result = extraction.extract("电源连接浪涌保护器");
        assertThat(result.entities()).hasSize(1);
        assertThat(result.entities().get(0).name()).isEqualTo("浪涌保护器");
        assertThat(result.relations()).hasSize(1);

        Ports.VisionDescriptionPort vision = new RemoteModelPorts.LlmVisionPort(client, "vision-model");
        String description = vision.describe("wiring.png", new byte[] {1, 2, 3});
        assertThat(description).contains("接线图");
        assertThat(lastBody.get()).contains("data:image/png;base64,").contains("image_url");
    }

    @Test
    @DisplayName("端点失败抛不可用错误且不泄漏密钥")
    void endpointFailureDoesNotLeakKey() throws Exception {
        String baseUrl = startStub();
        OpenAiCompatibleClient client = new OpenAiCompatibleClient(baseUrl + "/fail", "super-secret-key",
                Duration.ofSeconds(5));
        assertThatThrownBy(() -> client.embed("emb-model", List.of("x")))
                .isInstanceOf(Ports.PortUnavailableException.class)
                .hasMessageContaining("emb-model")
                .hasMessageNotContaining("super-secret-key");
    }

    @Test
    @DisplayName("Louvain 把两团三角分成不同社区且同种子确定")
    void louvainSplitsTwoTriangles() {
        LouvainCommunityDetector detector = new LouvainCommunityDetector();
        List<String[]> edges = List.of(
                new String[] {"A", "B"}, new String[] {"B", "C"}, new String[] {"C", "A"},
                new String[] {"D", "E"}, new String[] {"E", "F"}, new String[] {"F", "D"},
                new String[] {"C", "D"});
        Map<String, String> first = detector.detect(edges, 42L);
        Map<String, String> second = detector.detect(edges, 42L);
        assertThat(first).isEqualTo(second);
        assertThat(first.get("A")).isEqualTo(first.get("B"));
        assertThat(first.get("A")).isEqualTo(first.get("C"));
        assertThat(first.get("D")).isEqualTo(first.get("E"));
        assertThat(first.get("A")).isNotEqualTo(first.get("D"));
    }

    @Test
    @DisplayName("PDFBox 解析压缩 PDF 文本，空白 PDF 降级不编造")
    void pdfBoxParsesCompressedPdfAndRejectsBlank() throws Exception {
        byte[] pdf = buildPdf("Surge Protection 400V");
        Ports.ParsedText parsed = new PdfBoxPdfDocumentParser().parse("spec.pdf", pdf);
        assertThat(parsed.text()).contains("Surge Protection");

        byte[] blank = buildPdf(null);
        assertThatThrownBy(() -> new PdfBoxPdfDocumentParser().parse("blank.pdf", blank))
                .isInstanceOf(Ports.PortUnavailableException.class);
    }

    private static byte[] buildPdf(String text) throws IOException {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            if (text != null) {
                try (PDPageContentStream stream = new PDPageContentStream(document,
                        document.getPage(0))) {
                    stream.beginText();
                    stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    stream.newLineAtOffset(72, 720);
                    stream.showText(text);
                    stream.endText();
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    @Test
    @DisplayName("向量召回端点不可用时回退本地通道不抛错")
    void vectorRecallFallsBackToLocalWhenEndpointDown() {
        InMemoryResearchStore store = new InMemoryResearchStore();
        ResearchService service = newService(store,
                text -> new Ports.Extraction(List.of(), List.of()), new Ports.UnavailableVisionPort());
        service.ingest(TENANT, "a.md", "# 浪涌防护\n设备浪涌防护满足 400V 标准。".getBytes(StandardCharsets.UTF_8));

        Ports.EmbeddingPort failing = texts -> {
            throw new Ports.PortUnavailableException("endpoint down");
        };
        RemoteVectorRecallPort port = new RemoteVectorRecallPort(store, failing,
                new LocalRecallPorts.LocalVectorRecallPort(store));
        var hits = port.recall(TENANT.value(), "浪涌防护 400V", 5);
        assertThat(hits).isNotEmpty();
    }

    @Test
    @DisplayName("后台 Worker 领取任务执行 search/extract 至 COMPLETED 且幂等")
    void workerCompletesPendingTaskIdempotently() {
        InMemoryResearchStore store = new InMemoryResearchStore();
        ResearchService service = newService(store,
                text -> new Ports.Extraction(List.of(new Ports.RawEntity("浪涌保护器", "设备")), List.of()),
                new Ports.UnavailableVisionPort());
        service.ingest(TENANT, "a.md", "# 方案\n电源连接浪涌保护器。".getBytes(StandardCharsets.UTF_8));
        ResearchTask task = service.createTask(TENANT, "浪涌保护器接线");

        ResearchTaskWorker worker = new ResearchTaskWorker(store, service, CLOCK);
        assertThat(worker.runOnce()).isEqualTo(1);
        ResearchTask done = service.getTask(TENANT, task.taskId());
        assertThat(done.status()).isEqualTo(ResearchTask.TaskStatus.COMPLETED);
        assertThat(done.appliedSteps()).containsExactlyInAnyOrder(
                "search:" + task.taskId(), "extract:" + task.taskId());

        // 终态任务不再被轮询源返回，重复 runOnce 无副作用。
        assertThat(worker.runOnce()).isZero();
        assertThat(service.getTask(TENANT, task.taskId()).status())
                .isEqualTo(ResearchTask.TaskStatus.COMPLETED);
    }

    private static ResearchService newService(InMemoryResearchStore store,
                                              Ports.ExtractionPort extraction,
                                              Ports.VisionDescriptionPort vision) {
        HybridRetrievalService retrieval = new HybridRetrievalService(
                new LocalRecallPorts.Bm25KeywordRecallPort(store),
                new LocalRecallPorts.LocalVectorRecallPort(store), store);
        return new ResearchService(store, new ChunkingService(), retrieval,
                new ReportVerificationService(store), new GraphExtractionValidator(),
                new TextDocumentParser(), new DocxDocumentParser(),
                new PdfTextDocumentParser(), vision, extraction, CLOCK);
    }
}
