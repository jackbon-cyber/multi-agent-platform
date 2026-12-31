// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\research\ResearchService.java
package com.example.border.map.application.research;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.research.Evidence;
import com.example.border.map.domain.research.GraphCandidate;
import com.example.border.map.domain.research.GraphCandidate.Verdict;
import com.example.border.map.domain.research.KnowledgeChunk;
import com.example.border.map.domain.research.KnowledgeDocument;
import com.example.border.map.domain.research.KnowledgeDocument.DocumentStatus;
import com.example.border.map.domain.research.ResearchReport;
import com.example.border.map.domain.research.ResearchReport.ReportStatus;
import com.example.border.map.domain.research.ResearchStore;
import com.example.border.map.domain.research.ResearchTask;
import com.example.border.map.domain.research.ResearchTask.TaskStatus;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 研究能力用例服务：入库、检索、证据、长任务、图谱抽取/审核、报告核验。
 *
 * <p>降级规则贯穿全程：视觉/解析失败只产生待处理状态，绝不编造文本；
 * 进度读取只查持久化快照，不触碰任何召回或模型端口。</p>
 */
public class ResearchService {

    /** 租约过期阈值：超过该时长无心跳即可被其他 Worker 接管。 */
    public static final Duration LEASE_TTL = Duration.ofSeconds(30);
    /** 单块抽取上限（原文 G3：≤12 实体 / ≤15 关系）。 */
    public static final int MAX_ENTITIES_PER_CHUNK = 12;
    public static final int MAX_RELATIONS_PER_CHUNK = 15;

    /** 证据视图：编号回溯到来源文档、位置与原文。 */
    public record EvidenceView(String evidenceId, String chunkId, String documentId, String fileName,
                               String headingPath, String excerpt, int positionStart, int positionEnd,
                               String modality) {
    }

    /** 入库结果。 */
    public record IngestResult(KnowledgeDocument document, int chunkCount) {
    }

    private final ResearchStore store;
    private final ChunkingService chunking;
    private final HybridRetrievalService retrieval;
    private final ReportVerificationService verifier;
    private final GraphExtractionValidator graphValidator;
    private final Ports.DocumentParser textParser;
    private final Ports.DocumentParser docxParser;
    private final Ports.DocumentParser pdfParser;
    private final Ports.VisionDescriptionPort visionPort;
    private final Ports.ExtractionPort extractionPort;
    private final Ports.EmbeddingPort embeddingPort;
    private final Ports.ChatAnswerPort chatPort;
    private final Clock clock;

    /** 流式问答结果：命中证据与增量文本块（无模型时为接地回退块）。 */
    public record ChatResult(List<HybridRetrievalService.Hit> hits, List<String> chunks) {
    }

    public ResearchService(ResearchStore store, ChunkingService chunking,
                           HybridRetrievalService retrieval, ReportVerificationService verifier,
                           GraphExtractionValidator graphValidator,
                           Ports.DocumentParser textParser, Ports.DocumentParser docxParser,
                           Ports.DocumentParser pdfParser, Ports.VisionDescriptionPort visionPort,
                           Ports.ExtractionPort extractionPort, Clock clock) {
        this(store, chunking, retrieval, verifier, graphValidator, textParser, docxParser,
                pdfParser, visionPort, extractionPort, null, null, clock);
    }

    public ResearchService(ResearchStore store, ChunkingService chunking,
                           HybridRetrievalService retrieval, ReportVerificationService verifier,
                           GraphExtractionValidator graphValidator,
                           Ports.DocumentParser textParser, Ports.DocumentParser docxParser,
                           Ports.DocumentParser pdfParser, Ports.VisionDescriptionPort visionPort,
                           Ports.ExtractionPort extractionPort, Ports.EmbeddingPort embeddingPort,
                           Clock clock) {
        this(store, chunking, retrieval, verifier, graphValidator, textParser, docxParser,
                pdfParser, visionPort, extractionPort, embeddingPort, null, clock);
    }

    public ResearchService(ResearchStore store, ChunkingService chunking,
                           HybridRetrievalService retrieval, ReportVerificationService verifier,
                           GraphExtractionValidator graphValidator,
                           Ports.DocumentParser textParser, Ports.DocumentParser docxParser,
                           Ports.DocumentParser pdfParser, Ports.VisionDescriptionPort visionPort,
                           Ports.ExtractionPort extractionPort, Ports.EmbeddingPort embeddingPort,
                           Ports.ChatAnswerPort chatPort, Clock clock) {
        this.store = store;
        this.chunking = chunking;
        this.retrieval = retrieval;
        this.verifier = verifier;
        this.graphValidator = graphValidator;
        this.textParser = textParser;
        this.docxParser = docxParser;
        this.pdfParser = pdfParser;
        this.visionPort = visionPort;
        this.extractionPort = extractionPort;
        this.embeddingPort = embeddingPort;
        this.chatPort = chatPort;
        this.clock = clock;
    }

    // ---- 摄入 ----

    /**
     * 摄入一个文件并切分入库。解析/视觉失败降级为待处理状态，不阻断其他内容。
     *
     * @param tenantId 租户
     * @param fileName 文件名
     * @param bytes    文件内容
     * @return 入库结果
     */
    public IngestResult ingest(TenantId tenantId, String fileName, byte[] bytes) {
        String documentId = UUID.randomUUID().toString();
        Instant now = clock.instant();
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (isImage(lower)) {
            return ingestImage(tenantId, documentId, fileName, bytes, now);
        }
        Ports.ParsedText parsed;
        try {
            parsed = parseByExtension(lower, fileName, bytes);
        } catch (Ports.PortUnavailableException unavailable) {
            KnowledgeDocument pending = new KnowledgeDocument(documentId, tenantId, fileName,
                    modalityOf(lower), DocumentStatus.PENDING_PARSE, now, bytes);
            store.saveDocument(pending);
            return new IngestResult(pending, 0);
        }
        List<ChunkingService.RawChunk> rawChunks = "table".equals(parsed.modality()) && lower.endsWith(".csv")
                ? chunking.chunkCsv(parsed.text())
                : chunking.chunkText(parsed.text());
        List<KnowledgeChunk> chunks = new ArrayList<>();
        int index = 0;
        for (ChunkingService.RawChunk raw : rawChunks) {
            chunks.add(new KnowledgeChunk(
                    KnowledgeChunk.deterministicId(tenantId, documentId, index),
                    tenantId, documentId, raw.headingPath(), raw.content(), raw.start(), raw.end(),
                    raw.modality(), raw.tableHeader(), index));
            index++;
        }
        chunks = embedChunks(chunks);
        store.saveChunks(chunks);
        KnowledgeDocument saved = new KnowledgeDocument(documentId, tenantId, fileName,
                parsed.modality(), DocumentStatus.INDEXED, now, bytes);
        store.saveDocument(saved);
        return new IngestResult(saved, chunks.size());
    }

    private IngestResult ingestImage(TenantId tenantId, String documentId, String fileName,
                                     byte[] bytes, Instant now) {
        String description;
        try {
            description = visionPort.describe(fileName, bytes);
        } catch (Ports.PortUnavailableException unavailable) {
            KnowledgeDocument pending = new KnowledgeDocument(documentId, tenantId, fileName,
                    "image", DocumentStatus.PENDING_DESCRIPTION, now, bytes);
            store.saveDocument(pending);
            return new IngestResult(pending, 0);
        }
        String chunkId = KnowledgeChunk.deterministicId(tenantId, documentId, 0);
        KnowledgeChunk imageChunk = new KnowledgeChunk(chunkId, tenantId, documentId, "",
                description, 0, description.length(), "image", "", 0);
        store.saveChunks(embedChunks(List.of(imageChunk)));
        KnowledgeDocument saved = new KnowledgeDocument(documentId, tenantId, fileName,
                "image", DocumentStatus.INDEXED, now, bytes);
        store.saveDocument(saved);
        return new IngestResult(saved, 1);
    }

    /** 配置了真实嵌入时批量嵌入；端点失败只降级为无向量块，原文仍可由本地通道检索。 */
    private List<KnowledgeChunk> embedChunks(List<KnowledgeChunk> chunks) {
        if (embeddingPort == null || chunks.isEmpty()) {
            return chunks;
        }
        try {
            List<double[]> vectors = embeddingPort.embed(chunks.stream().map(KnowledgeChunk::content).toList());
            List<KnowledgeChunk> embedded = new ArrayList<>(chunks.size());
            for (int i = 0; i < chunks.size(); i++) {
                double[] vector = i < vectors.size() ? vectors.get(i) : null;
                embedded.add(vector == null ? chunks.get(i) : chunks.get(i).withEmbedding(vector));
            }
            return embedded;
        } catch (Ports.PortUnavailableException unavailable) {
            return chunks;
        }
    }

    private Ports.ParsedText parseByExtension(String lower, String fileName, byte[] bytes) {
        if (lower.endsWith(".pdf")) {
            return pdfParser.parse(fileName, bytes);
        }
        if (lower.endsWith(".docx")) {
            return docxParser.parse(fileName, bytes);
        }
        return textParser.parse(fileName, bytes);
    }

    private static boolean isImage(String lower) {
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".gif") || lower.endsWith(".webp");
    }

    private static String modalityOf(String lower) {
        if (lower.endsWith(".pdf")) {
            return "pdf";
        }
        if (lower.endsWith(".docx")) {
            return "docx";
        }
        if (lower.endsWith(".csv")) {
            return "table";
        }
        return "text";
    }

    /**
     * 文档列表。
     *
     * @param tenantId 租户
     */
    public List<KnowledgeDocument> listDocuments(TenantId tenantId) {
        return store.listDocuments(tenantId);
    }

    /**
     * 文档的块列表；跨租户与不存在同一错误。
     *
     * @param tenantId   租户
     * @param documentId 文档
     */
    public List<KnowledgeChunk> chunksOf(TenantId tenantId, String documentId) {
        store.findDocument(tenantId, documentId)
                .orElseThrow(() -> new PlatformException(
                        ErrorCode.RESEARCH_DOCUMENT_NOT_FOUND, "document not found: " + documentId));
        return store.chunksOf(tenantId, documentId);
    }

    /** 原始文件（含文件名与字节）；跨租户与不存在同一错误。 */
    public record OriginalFile(String fileName, String modality, byte[] bytes) {}

    /**
     * 读取原文（证据回溯下载）。只走仓储，不触发解析/召回。
     *
     * @param tenantId   租户
     * @param documentId 文档
     */
    public OriginalFile originalFile(TenantId tenantId, String documentId) {
        KnowledgeDocument document = store.findDocument(tenantId, documentId)
                .orElseThrow(() -> new PlatformException(
                        ErrorCode.RESEARCH_DOCUMENT_NOT_FOUND, "document not found: " + documentId));
        byte[] bytes = store.originalBytes(tenantId, documentId)
                .orElseGet(document::originalBytes);
        return new OriginalFile(document.fileName(), document.modality(), bytes);
    }

    // ---- 检索与证据 ----

    /**
     * 混合检索。
     *
     * @param tenantId 租户
     * @param query    查询
     * @param topK     上限
     */
    public List<HybridRetrievalService.Hit> search(TenantId tenantId, String query, int topK) {
        return retrieval.search(tenantId, query, Math.clamp(topK, 1, 100));
    }

    /**
     * 流式问答：先混合检索，再由聊天端口生成；无模型/失败时回退为仅引用真实证据的接地摘要，绝不编造引用。
     *
     * @param tenantId 租户
     * @param question 问题
     * @param topK     命中上限
     */
    public ChatResult answer(TenantId tenantId, String question, int topK) {
        List<HybridRetrievalService.Hit> hits = search(tenantId, question, topK);
        if (hits.isEmpty()) {
            return new ChatResult(hits, List.of("未找到与该问题相关的证据，无法给出有依据的回答。"));
        }
        if (chatPort != null) {
            try {
                StringBuilder context = new StringBuilder();
                for (HybridRetrievalService.Hit hit : hits) {
                    context.append('[').append(hit.evidence().evidenceId()).append("] ")
                            .append(hit.chunk().content()).append('\n');
                }
                String system = "你是检索问答助手。只能依据给定证据回答，每个关键结论后标注对应 [E编号]，不要编造证据。";
                List<String> chunks = chatPort.streamChunks(system, "问题：" + question + "\n证据：\n" + context);
                if (!chunks.isEmpty()) {
                    return new ChatResult(hits, chunks);
                }
            } catch (Ports.PortUnavailableException unavailable) {
                // 回退接地回答，不中断问答
            }
        }
        List<String> chunks = new ArrayList<>();
        for (HybridRetrievalService.Hit hit : hits) {
            chunks.add("[" + hit.evidence().evidenceId() + "] " + hit.chunk().content() + " ");
        }
        return new ChatResult(hits, chunks);
    }

    /**
     * 证据回溯视图。
     *
     * @param tenantId   租户
     * @param evidenceId E 编号
     */
    public EvidenceView evidenceView(TenantId tenantId, String evidenceId) {
        Evidence evidence = store.findEvidence(tenantId, evidenceId)
                .orElseThrow(() -> new PlatformException(
                        ErrorCode.EVIDENCE_NOT_FOUND, "evidence not found: " + evidenceId));
        KnowledgeChunk chunk = store.chunkById(tenantId, evidence.chunkId())
                .orElseThrow(() -> new PlatformException(
                        ErrorCode.EVIDENCE_NOT_FOUND, "evidence source missing: " + evidenceId));
        String fileName = store.findDocument(tenantId, chunk.documentId())
                .map(KnowledgeDocument::fileName).orElse("");
        return new EvidenceView(evidence.evidenceId(), chunk.chunkId(), chunk.documentId(), fileName,
                chunk.headingPath(), chunk.content(), chunk.positionStart(), chunk.positionEnd(),
                chunk.modality());
    }

    // ---- 长任务 ----

    /**
     * 创建研究任务（持久化后才返回，前端只存引用）。
     *
     * @param tenantId 租户
     * @param question 研究问题
     */
    public ResearchTask createTask(TenantId tenantId, String question) {
        return store.saveTask(new ResearchTask(UUID.randomUUID().toString(), tenantId, question, clock.instant()));
    }

    /**
     * 进度快照读取：只查仓储，不触发召回/模型（G4 硬约束，测试以计数端口守卫）。
     *
     * @param tenantId 租户
     * @param taskId   任务
     */
    public ResearchTask getTask(TenantId tenantId, String taskId) {
        return store.findTask(tenantId, taskId)
                .orElseThrow(() -> new PlatformException(
                        ErrorCode.RESEARCH_TASK_NOT_FOUND, "task not found: " + taskId));
    }

    /**
     * 抢占租约（含过期租约接管）。
     *
     * @return 是否抢占成功
     */
    public boolean claimTask(TenantId tenantId, String taskId, String owner) {
        getTask(tenantId, taskId);
        Instant now = clock.instant();
        // tryClaim 已完成租约写入（内存实现同步修改聚合，JDBC 实现单条 CAS UPDATE），
        // 不再 saveTask：JDBC 路径下用内存中的旧对象回写会覆盖刚更新的心跳/租约。
        // 调用方需要最新状态时重新 getTask（控制器 claim 端点即如此）。
        return store.tryClaim(tenantId, taskId, owner, now, now.minus(LEASE_TTL));
    }

    /**
     * 续心跳（仅租约持有者）。
     *
     * @return 是否续期成功
     */
    public boolean heartbeat(TenantId tenantId, String taskId, String owner) {
        boolean ok = store.heartbeat(tenantId, taskId, owner, clock.instant());
        if (!ok) {
            throw new PlatformException(ErrorCode.RESEARCH_TASK_BUSY, "lease not owned by caller");
        }
        return true;
    }

    /**
     * 申请执行一步：首次返回 true 并记录幂等键，恢复重跑同一键返回 false（跳过副作用）。
     *
     * @param tenantId 租户
     * @param taskId   任务
     * @param owner    租约持有者
     * @param stepKey  步骤幂等键
     */
    public boolean applyStep(TenantId tenantId, String taskId, String owner, String stepKey) {
        ResearchTask task = getTask(tenantId, taskId);
        if (!owner.equals(task.leaseOwner())) {
            throw new PlatformException(ErrorCode.RESEARCH_TASK_BUSY, "lease not owned by caller");
        }
        boolean first = task.markStepApplied(stepKey);
        if (first) {
            store.saveTask(task);
        }
        return first;
    }

    /**
     * 暂停（终态为幂等空操作）。
     */
    public ResearchTask pauseTask(TenantId tenantId, String taskId) {
        ResearchTask task = getTask(tenantId, taskId);
        if (!task.terminal()) {
            task.setStatus(TaskStatus.PAUSED);
            store.saveTask(task);
        }
        return task;
    }

    /**
     * 恢复：PAUSED → PENDING 并释放租约，等待任意 Worker 重新抢占。
     */
    public ResearchTask resumeTask(TenantId tenantId, String taskId) {
        ResearchTask task = getTask(tenantId, taskId);
        if (task.status() == TaskStatus.PAUSED) {
            task.setStatus(TaskStatus.PENDING);
            task.setLeaseOwner(null);
            task.setHeartbeatAt(null);
            store.saveTask(task);
        }
        return task;
    }

    /**
     * 取消（终态幂等）。
     */
    public ResearchTask cancelTask(TenantId tenantId, String taskId) {
        ResearchTask task = getTask(tenantId, taskId);
        if (!task.terminal()) {
            task.setStatus(TaskStatus.CANCELLED);
            task.setLeaseOwner(null);
            store.saveTask(task);
        }
        return task;
    }

    // ---- 报告 ----

    /**
     * 创建报告草稿。
     */
    public ResearchReport createReport(TenantId tenantId, String title,
                                       List<ResearchReport.ReportField> fields) {
        return store.saveReport(new ResearchReport(
                UUID.randomUUID().toString(), tenantId, title, fields, clock.instant()));
    }

    /**
     * 读取报告。
     */
    public ResearchReport getReport(TenantId tenantId, String reportId) {
        return store.findReport(tenantId, reportId)
                .orElseThrow(() -> new PlatformException(
                        ErrorCode.REPORT_NOT_FOUND, "report not found: " + reportId));
    }

    /**
     * 提交核验：服务端计数，超 3 次转人工复核，全部引用真实才 VERIFIED。
     */
    public ResearchReport submitReport(TenantId tenantId, String reportId) {
        ResearchReport report = getReport(tenantId, reportId);
        if (report.status() == ReportStatus.HUMAN_REVIEW
                || report.verificationAttempts() >= ResearchReport.MAX_VERIFICATION_ATTEMPTS) {
            report.setStatus(ReportStatus.HUMAN_REVIEW);
            report.setErrors(List.of("human review required: automatic verification attempts exhausted"));
            report.setUpdatedAt(clock.instant());
            return store.saveReport(report);
        }
        report.setVerificationAttempts(report.verificationAttempts() + 1);
        List<String> errors = verifier.verify(tenantId, report);
        report.setErrors(errors);
        if (errors.isEmpty()) {
            report.setStatus(ReportStatus.VERIFIED);
        } else if (report.verificationAttempts() >= ResearchReport.MAX_VERIFICATION_ATTEMPTS) {
            report.setStatus(ReportStatus.HUMAN_REVIEW);
        } else {
            report.setStatus(ReportStatus.DRAFT);
        }
        report.setUpdatedAt(clock.instant());
        return store.saveReport(report);
    }

    // ---- 图谱 ----

    /**
     * 对租户全部块执行抽取并落候选（三重校验，失败标 REJECTED 并附原因）。
     *
     * @param tenantId 租户
     * @param taskId   来源任务
     * @return 本轮候选列表
     */
    public List<GraphCandidate> extract(TenantId tenantId, String taskId) {
        getTask(tenantId, taskId);
        Ports.Extraction extractionAll;
        List<GraphCandidate> saved = new ArrayList<>();
        Instant now = clock.instant();
        for (KnowledgeChunk chunk : store.listChunks(tenantId)) {
            try {
                extractionAll = extractionPort.extract(chunk.content());
            } catch (Ports.PortUnavailableException unavailable) {
                throw new PlatformException(ErrorCode.CAPABILITY_NOT_ENABLED,
                        "extraction port not configured");
            }
            Evidence evidence = store.ensureEvidence(tenantId, chunk.chunkId());
            List<Ports.RawEntity> entities = extractionAll.entities() == null
                    ? List.of() : extractionAll.entities().stream()
                    .limit(MAX_ENTITIES_PER_CHUNK).toList();
            List<Ports.RawRelation> relations = extractionAll.relations() == null
                    ? List.of() : extractionAll.relations().stream()
                    .limit(MAX_RELATIONS_PER_CHUNK).toList();
            Set<String> names = new HashSet<>();
            for (Ports.RawEntity entity : entities) {
                if (entity.name() != null) {
                    names.add(entity.name());
                }
                List<String> reasons = graphValidator.validateEntity(entity, evidence.evidenceId());
                GraphCandidate candidate = GraphCandidate.entity(
                        UUID.randomUUID().toString(), tenantId, taskId, chunk.chunkId(),
                        entity.name(), entity.type(), evidence.evidenceId(), now);
                if (!reasons.isEmpty()) {
                    candidate = candidate.withVerdict(Verdict.REJECTED, reasons);
                }
                saved.add(store.saveCandidate(candidate));
            }
            for (Ports.RawRelation relation : relations) {
                List<String> reasons = graphValidator.validateRelation(
                        relation, names, evidence.evidenceId());
                GraphCandidate candidate = GraphCandidate.relation(
                        UUID.randomUUID().toString(), tenantId, taskId, chunk.chunkId(),
                        relation.source(), relation.target(), relation.type(),
                        evidence.evidenceId(), now);
                if (!reasons.isEmpty()) {
                    candidate = candidate.withVerdict(Verdict.REJECTED, reasons);
                }
                saved.add(store.saveCandidate(candidate));
            }
        }
        return saved;
    }

    /**
     * 审核候选：APPROVED / REJECTED / MERGE（实体合并，血缘记入 reasons）。
     *
     * @param tenantId       租户
     * @param candidateId    候选
     * @param decision       结论
     * @param mergeTargetId  合并目标候选（MERGE 时必填）
     */
    public GraphCandidate review(TenantId tenantId, String candidateId, String decision,
                                 String mergeTargetId) {
        GraphCandidate candidate = store.findCandidate(tenantId, candidateId)
                .orElseThrow(() -> new PlatformException(
                        ErrorCode.GRAPH_CANDIDATE_NOT_FOUND, "candidate not found: " + candidateId));
        return switch (decision == null ? "" : decision.toUpperCase(Locale.ROOT)) {
            case "APPROVE", "APPROVED" -> store.saveCandidate(candidate.withVerdict(Verdict.APPROVED, List.of()));
            case "REJECT", "REJECTED" -> store.saveCandidate(candidate.withVerdict(
                    Verdict.REJECTED, List.of("rejected by reviewer")));
            case "MERGE" -> merge(tenantId, candidate, mergeTargetId);
            default -> throw new PlatformException(ErrorCode.VALIDATION_FAILED,
                    "unknown review decision: " + decision);
        };
    }

    private GraphCandidate merge(TenantId tenantId, GraphCandidate candidate, String mergeTargetId) {
        if (!"ENTITY".equals(candidate.kind()) || mergeTargetId == null || mergeTargetId.isBlank()) {
            throw new PlatformException(ErrorCode.VALIDATION_FAILED,
                    "merge requires an entity candidate and mergeTargetId");
        }
        GraphCandidate target = store.findCandidate(tenantId, mergeTargetId)
                .orElseThrow(() -> new PlatformException(ErrorCode.GRAPH_CANDIDATE_NOT_FOUND,
                        "candidate not found: " + mergeTargetId));
        return store.saveCandidate(candidate.withVerdict(Verdict.REJECTED, List.of(
                "merged into " + target.id() + " (" + target.entityName()
                        + "); lineage: chunk " + candidate.chunkId()
                        + " evidence " + candidate.evidenceId())));
    }

    /**
     * 候选列表（可按任务过滤）。
     */
    public List<GraphCandidate> candidates(TenantId tenantId, String taskId) {
        return store.listCandidates(tenantId, taskId);
    }

    /**
     * 已发布图（仅 APPROVED 实体与关系构成的边集，供社区发现）。
     */
    public List<String[]> approvedEdges(TenantId tenantId) {
        List<String[]> edges = new ArrayList<>();
        for (GraphCandidate candidate : store.approvedGraph(tenantId)) {
            if ("RELATION".equals(candidate.kind())) {
                edges.add(new String[]{candidate.sourceName(), candidate.targetName()});
            }
        }
        return edges;
    }
}
