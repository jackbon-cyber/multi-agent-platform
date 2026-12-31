// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\api\research\ResearchController.java
package com.example.border.map.api.research;

import com.example.border.map.application.research.HybridRetrievalService;
import com.example.border.map.application.research.Ports;
import com.example.border.map.application.research.ReportVerificationService;
import com.example.border.map.application.research.ResearchService;
import com.example.border.map.application.research.ResearchService.EvidenceView;
import com.example.border.map.application.research.ResearchService.IngestResult;
import com.example.border.map.application.tenant.TenantContext;
import com.example.border.map.domain.research.GraphCandidate;
import com.example.border.map.domain.research.KnowledgeChunk;
import com.example.border.map.domain.research.KnowledgeDocument;
import com.example.border.map.domain.research.ResearchReport;
import com.example.border.map.domain.research.ResearchReport.ReportField;
import com.example.border.map.domain.research.ResearchTask;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * GraphHarness 研究端点：摄入、检索、证据、长任务、图谱审核、报告核验。
 * 仅当能力启用时装配；所有出参均为 DTO，不暴露领域实体。
 */
@RestController
@ConditionalOnProperty(name = "map.graph-harness.enabled", havingValue = "true")
@RequestMapping("/api/v1/research")
public class ResearchController {

    private final ResearchService service;
    private final Ports.CommunityDetector communityDetector;
    private final ReportVerificationService verifier;

    public ResearchController(ResearchService service, Ports.CommunityDetector communityDetector,
                              ReportVerificationService verifier) {
        this.service = service;
        this.communityDetector = communityDetector;
        this.verifier = verifier;
    }

    /** 摄入文件（multipart）或文本正文（JSON 兜底，便于离线联调）。 */
    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public IngestResponse ingest(@RequestParam("file") MultipartFile file) throws IOException {
        IngestResult result = service.ingest(TenantContext.require(), file.getOriginalFilename(),
                file.getBytes());
        return toIngest(result);
    }

    /** 文本正文摄入（无文件上传通道时使用）。 */
    @PostMapping(value = "/documents/text", consumes = MediaType.APPLICATION_JSON_VALUE)
    public IngestResponse ingestText(@Valid @RequestBody TextIngestRequest request) {
        IngestResult result = service.ingest(TenantContext.require(), request.fileName(),
                request.content().getBytes(StandardCharsets.UTF_8));
        return toIngest(result);
    }

    @GetMapping("/documents")
    public List<DocumentDto> documents() {
        return service.listDocuments(TenantContext.require()).stream().map(ResearchController::toDocument).toList();
    }

    @GetMapping("/documents/{documentId}/chunks")
    public List<ChunkDto> chunks(@PathVariable String documentId) {
        return service.chunksOf(TenantContext.require(), documentId).stream()
                .map(ResearchController::toChunk).toList();
    }

    /** 原文下载：RFC 5987 文件名，保证中文文件名在下载头中不乱码。 */
    @GetMapping("/documents/{documentId}/original")
    public ResponseEntity<byte[]> original(@PathVariable String documentId) {
        ResearchService.OriginalFile file = service.originalFile(TenantContext.require(), documentId);
        String disposition = ContentDisposition.attachment()
                .filename(file.fileName(), StandardCharsets.UTF_8).build().toString();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .contentType(contentTypeOf(file.fileName()))
                .contentLength(file.bytes().length)
                .body(file.bytes());
    }

    private static MediaType contentTypeOf(String fileName) {
        String lower = fileName.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".pdf")) { return MediaType.APPLICATION_PDF; }
        if (lower.endsWith(".md") || lower.endsWith(".txt") || lower.endsWith(".csv")) {
            return new MediaType("text", "plain", StandardCharsets.UTF_8);
        }
        if (lower.endsWith(".png")) { return MediaType.IMAGE_PNG; }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) { return MediaType.IMAGE_JPEG; }
        if (lower.endsWith(".docx")) {
            return new MediaType("application", "vnd.openxmlformats-officedocument.wordprocessingml.document");
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }

    @PostMapping("/search")
    public List<HitDto> search(@Valid @RequestBody SearchRequest request) {
        return service.search(TenantContext.require(), request.query(), request.topK()).stream()
                .map(ResearchController::toHit).toList();
    }

    /** 流式问答（SSE）：hits → delta* → done；无模型时回退接地回答，引用仅为真实证据。 */
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@Valid @RequestBody ChatRequest request) {
        SseEmitter emitter = new SseEmitter(120_000L);
        var tenant = TenantContext.require();
        ResearchService.ChatResult result = service.answer(tenant, request.question(), request.topK() <= 0 ? 5 : request.topK());
        try {
            emitter.send(SseEmitter.event().name("hits").data(java.util.Map.of(
                    "hits", result.hits().stream().map(ResearchController::toHit).toList())));
            for (String chunk : result.chunks()) {
                emitter.send(SseEmitter.event().name("delta").data(java.util.Map.of("text", chunk)));
            }
            emitter.send(SseEmitter.event().name("done").data(java.util.Map.of(
                    "evidenceIds", result.hits().stream().map(h -> h.evidence().evidenceId()).toList())));
            emitter.complete();
        } catch (IOException e) {
            emitter.completeWithError(e);
        }
        return emitter;
    }

    @GetMapping("/evidence/{evidenceId}")
    public EvidenceDto evidence(@PathVariable String evidenceId) {
        EvidenceView view = service.evidenceView(TenantContext.require(), evidenceId);
        return new EvidenceDto(view.evidenceId(), view.chunkId(), view.documentId(), view.fileName(),
                view.headingPath(), view.excerpt(), view.positionStart(), view.positionEnd(), view.modality());
    }

    @PostMapping("/tasks")
    public TaskDto createTask(@Valid @RequestBody CreateTaskRequest request) {
        return toTask(service.createTask(TenantContext.require(), request.question()));
    }

    @GetMapping("/tasks/{taskId}")
    public TaskDto getTask(@PathVariable String taskId) {
        return toTask(service.getTask(TenantContext.require(), taskId));
    }

    @PostMapping("/tasks/{taskId}/claim")
    public ClaimResponse claim(@PathVariable String taskId, @Valid @RequestBody OwnerRequest request) {
        boolean ok = service.claimTask(TenantContext.require(), taskId, request.owner());
        return new ClaimResponse(ok, toTask(service.getTask(TenantContext.require(), taskId)));
    }

    @PostMapping("/tasks/{taskId}/heartbeat")
    public TaskDto heartbeat(@PathVariable String taskId, @Valid @RequestBody OwnerRequest request) {
        service.heartbeat(TenantContext.require(), taskId, request.owner());
        return toTask(service.getTask(TenantContext.require(), taskId));
    }

    @PostMapping("/tasks/{taskId}/apply-step")
    public ApplyStepResponse applyStep(@PathVariable String taskId, @Valid @RequestBody ApplyStepRequest request) {
        boolean applied = service.applyStep(TenantContext.require(), taskId, request.owner(), request.stepKey());
        return new ApplyStepResponse(applied);
    }

    @PostMapping("/tasks/{taskId}/pause")
    public TaskDto pause(@PathVariable String taskId) {
        return toTask(service.pauseTask(TenantContext.require(), taskId));
    }

    @PostMapping("/tasks/{taskId}/resume")
    public TaskDto resume(@PathVariable String taskId) {
        return toTask(service.resumeTask(TenantContext.require(), taskId));
    }

    @PostMapping("/tasks/{taskId}/cancel")
    public TaskDto cancel(@PathVariable String taskId) {
        return toTask(service.cancelTask(TenantContext.require(), taskId));
    }

    @PostMapping("/tasks/{taskId}/extract")
    public List<CandidateDto> extract(@PathVariable String taskId) {
        return service.extract(TenantContext.require(), taskId).stream()
                .map(ResearchController::toCandidate).toList();
    }

    @GetMapping("/graph/candidates")
    public List<CandidateDto> candidates(@RequestParam(required = false) String taskId) {
        return service.candidates(TenantContext.require(), taskId).stream()
                .map(ResearchController::toCandidate).toList();
    }

    @PostMapping("/graph/candidates/{candidateId}/review")
    public CandidateDto review(@PathVariable String candidateId, @Valid @RequestBody ReviewRequest request) {
        return toCandidate(service.review(TenantContext.require(), candidateId,
                request.decision(), request.mergeTargetId()));
    }

    @GetMapping("/graph/communities")
    public Map<String, String> communities() {
        return communityDetector.detect(service.approvedEdges(TenantContext.require()), 42L);
    }

    @PostMapping("/reports")
    public ReportDto createReport(@Valid @RequestBody CreateReportRequest request) {
        List<ReportField> fields = request.fields().stream()
                .map(f -> new ReportField(f.name(), f.content(), f.citationIds())).toList();
        return toReport(service.createReport(TenantContext.require(), request.title(), fields));
    }

    @GetMapping("/reports/{reportId}")
    public ReportDto getReport(@PathVariable String reportId) {
        return toReport(service.getReport(TenantContext.require(), reportId));
    }

    @PostMapping("/reports/{reportId}/submit")
    public ReportDto submitReport(@PathVariable String reportId) {
        return toReport(service.submitReport(TenantContext.require(), reportId));
    }

    private static IngestResponse toIngest(IngestResult result) {
        return new IngestResponse(toDocument(result.document()), result.chunkCount());
    }

    private static DocumentDto toDocument(KnowledgeDocument d) {
        return new DocumentDto(d.id(), d.fileName(), d.modality(), d.status().name(), d.createdAt());
    }

    private static ChunkDto toChunk(KnowledgeChunk c) {
        return new ChunkDto(c.chunkId(), c.documentId(), c.headingPath(), c.content(),
                c.positionStart(), c.positionEnd(), c.modality(), c.tableHeader(), c.chunkIndex());
    }

    private static HitDto toHit(HybridRetrievalService.Hit hit) {
        return new HitDto(toChunk(hit.chunk()), hit.evidence().evidenceId(),
                hit.keywordRank(), hit.vectorRank(), hit.graphRank(), hit.fusedScore());
    }

    private static TaskDto toTask(ResearchTask t) {
        return new TaskDto(t.taskId(), t.question(), t.status().name(), t.currentStep(),
                t.leaseOwner(), t.heartbeatAt(), List.copyOf(t.appliedSteps()), t.createdAt(), t.updatedAt());
    }

    private static CandidateDto toCandidate(GraphCandidate c) {
        return new CandidateDto(c.id(), c.taskId(), c.chunkId(), c.kind(), c.entityName(), c.entityType(),
                c.sourceName(), c.targetName(), c.relationType(), c.evidenceId(), c.verdict().name(),
                c.reasons(), c.createdAt());
    }

    private ReportDto toReport(ResearchReport r) {
        var tenant = TenantContext.require();
        var fieldErrors = verifier.verifyDetailed(tenant, r).stream()
                .map(e -> new FieldErrorDto(e.field(), e.code(), e.message(), e.action())).toList();
        return new ReportDto(r.reportId(), r.title(), r.status().name(), r.verificationAttempts(),
                r.fields().stream().map(f -> new FieldDto(f.name(), f.content(), f.citationIds())).toList(),
                r.errors(), fieldErrors, r.createdAt(), r.updatedAt());
    }

    public record TextIngestRequest(@NotBlank String fileName, @NotBlank String content) {}
    public record IngestResponse(DocumentDto document, int chunkCount) {}
    public record DocumentDto(String id, String fileName, String modality, String status, Instant createdAt) {}
    public record ChunkDto(String chunkId, String documentId, String headingPath, String content,
                           int positionStart, int positionEnd, String modality, String tableHeader, int chunkIndex) {}
    public record SearchRequest(@NotBlank String query, int topK) {}
    public record HitDto(ChunkDto chunk, String evidenceId, int keywordRank, int vectorRank, int graphRank, double fusedScore) {}
    public record EvidenceDto(String evidenceId, String chunkId, String documentId, String fileName,
                              String headingPath, String excerpt, int positionStart, int positionEnd, String modality) {}
    public record CreateTaskRequest(@NotBlank String question) {}
    public record TaskDto(String taskId, String question, String status, String currentStep,
                          String leaseOwner, Instant heartbeatAt, List<String> appliedSteps,
                          Instant createdAt, Instant updatedAt) {}
    public record OwnerRequest(@NotBlank String owner) {}
    public record ClaimResponse(boolean claimed, TaskDto task) {}
    public record ApplyStepRequest(@NotBlank String owner, @NotBlank String stepKey) {}
    public record ApplyStepResponse(boolean applied) {}
    public record CandidateDto(String id, String taskId, String chunkId, String kind, String entityName,
                               String entityType, String sourceName, String targetName, String relationType,
                               String evidenceId, String verdict, List<String> reasons, Instant createdAt) {}
    public record ReviewRequest(@NotBlank String decision, String mergeTargetId) {}
    public record FieldDto(String name, String content, List<String> citationIds) {}
    public record CreateReportRequest(@NotBlank String title, List<FieldDto> fields) {}
    public record ReportDto(String reportId, String title, String status, int verificationAttempts,
                            List<FieldDto> fields, List<String> errors, List<FieldErrorDto> fieldErrors,
                            Instant createdAt, Instant updatedAt) {}
    public record FieldErrorDto(String field, String code, String message, String action) {}
    public record ChatRequest(@NotBlank String question, int topK) {}
}
