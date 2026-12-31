// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\JdbcResearchStore.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.domain.research.Evidence;
import com.example.border.map.domain.research.GraphCandidate;
import com.example.border.map.domain.research.GraphCandidate.Verdict;
import com.example.border.map.domain.research.KnowledgeChunk;
import com.example.border.map.domain.research.KnowledgeDocument;
import com.example.border.map.domain.research.KnowledgeDocument.DocumentStatus;
import com.example.border.map.domain.research.ResearchReport;
import com.example.border.map.domain.research.ResearchReport.ReportField;
import com.example.border.map.domain.research.ResearchReport.ReportStatus;
import com.example.border.map.domain.research.ResearchStore;
import com.example.border.map.domain.research.ResearchTask;
import com.example.border.map.domain.research.ResearchTask.TaskStatus;
import com.example.border.map.domain.shared.TenantId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * JDBC 研究仓储。证据号分配用 ON CONFLICT DO NOTHING + 重查兜底，
 * 与内存实现同一幂等语义；租约抢占是单条 CAS UPDATE，避免读后写竞态。
 */
public class JdbcResearchStore implements ResearchStore {

    private static final int MAX_EVIDENCE_RETRIES = 5;
    private static final String STEP_SEPARATOR = "\n";

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final ObjectMapper json = new ObjectMapper();

    public JdbcResearchStore(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // ---- 文档与块 ----

    @Override
    public KnowledgeDocument saveDocument(KnowledgeDocument d) {
        jdbc.update("""
                INSERT INTO research_document (id, tenant_id, file_name, modality, status, created_at, original_bytes)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET file_name=EXCLUDED.file_name,
                  modality=EXCLUDED.modality, status=EXCLUDED.status, original_bytes=EXCLUDED.original_bytes
                """, d.id(), d.tenantId().value(), d.fileName(), d.modality(), d.status().name(),
                Timestamp.from(d.createdAt()), d.originalBytes());
        return d;
    }

    @Override
    public Optional<byte[]> originalBytes(TenantId tenantId, String documentId) {
        List<byte[]> rows = jdbc.query("SELECT original_bytes FROM research_document WHERE tenant_id=? AND id=?",
                (rs, row) -> rs.getBytes(1), tenantId.value(), documentId);
        if (rows.isEmpty() || rows.get(0) == null) {
            return Optional.empty();
        }
        return Optional.of(rows.get(0));
    }

    @Override
    public Optional<KnowledgeDocument> findDocument(TenantId tenantId, String documentId) {
        return jdbc.query("SELECT * FROM research_document WHERE tenant_id=? AND id=?",
                this::mapDocument, tenantId.value(), documentId).stream().findFirst();
    }

    @Override
    public List<KnowledgeDocument> listDocuments(TenantId tenantId) {
        return jdbc.query("SELECT * FROM research_document WHERE tenant_id=? ORDER BY created_at, id",
                this::mapDocument, tenantId.value());
    }

    @Override
    public void saveChunks(List<KnowledgeChunk> chunks) {
        for (KnowledgeChunk c : chunks) {
            jdbc.update("""
                    INSERT INTO research_chunk (chunk_id, tenant_id, document_id, heading_path, content,
                      position_start, position_end, modality, table_header, chunk_index, embedding)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (chunk_id) DO UPDATE SET embedding=EXCLUDED.embedding
                    """, c.chunkId(), c.tenantId().value(), c.documentId(), c.headingPath(), c.content(),
                    c.positionStart(), c.positionEnd(), c.modality(), c.tableHeader(), c.chunkIndex(),
                    embeddingJson(c));
        }
    }

    private String embeddingJson(KnowledgeChunk chunk) {
        double[] vector = chunk.embedding();
        if (vector == null || vector.length == 0) {
            return null;
        }
        try {
            return json.writeValueAsString(java.util.Arrays.stream(vector).boxed().toList());
        } catch (Exception ex) {
            throw new IllegalStateException("failed to serialize embedding", ex);
        }
    }

    @Override
    public List<KnowledgeChunk> chunksOf(TenantId tenantId, String documentId) {
        return jdbc.query("SELECT * FROM research_chunk WHERE tenant_id=? AND document_id=? ORDER BY chunk_index",
                this::mapChunk, tenantId.value(), documentId);
    }

    @Override
    public Optional<KnowledgeChunk> chunkById(TenantId tenantId, String chunkId) {
        return jdbc.query("SELECT * FROM research_chunk WHERE tenant_id=? AND chunk_id=?",
                this::mapChunk, tenantId.value(), chunkId).stream().findFirst();
    }

    @Override
    public List<KnowledgeChunk> listChunks(TenantId tenantId) {
        return jdbc.query("SELECT * FROM research_chunk WHERE tenant_id=? ORDER BY document_id, chunk_index",
                this::mapChunk, tenantId.value());
    }

    // ---- 证据 ----

    @Override
    public Evidence ensureEvidence(TenantId tenantId, String chunkId) {
        Optional<Evidence> existing = findEvidenceByChunk(tenantId, chunkId);
        if (existing.isPresent()) {
            return existing.get();
        }
        for (int attempt = 1; attempt <= MAX_EVIDENCE_RETRIES; attempt++) {
            Long next = jdbc.queryForObject(
                    "SELECT COALESCE(MAX(evidence_number),0)+1 FROM research_evidence WHERE tenant_id=?",
                    Long.class, tenantId.value());
            long number = next == null ? 1L : next;
            try {
                jdbc.update("INSERT INTO research_evidence (tenant_id, chunk_id, evidence_number) VALUES (?,?,?)",
                        tenantId.value(), chunkId, number);
            } catch (DuplicateKeyException conflict) {
                Optional<Evidence> winner = findEvidenceByChunk(tenantId, chunkId);
                if (winner.isPresent()) {
                    return winner.get();
                }
                continue;
            }
            return findEvidenceByChunk(tenantId, chunkId)
                    .orElseThrow(() -> new IllegalStateException("evidence allocation lost: " + chunkId));
        }
        throw new IllegalStateException("failed to allocate evidence after retries: " + chunkId);
    }

    @Override
    public Optional<Evidence> findEvidence(TenantId tenantId, String evidenceId) {
        long number;
        try {
            number = Long.parseLong(evidenceId.substring(1));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
        return jdbc.query("SELECT * FROM research_evidence WHERE tenant_id=? AND evidence_number=?",
                this::mapEvidence, tenantId.value(), number).stream().findFirst();
    }

    @Override
    public Optional<Evidence> findEvidenceByChunk(TenantId tenantId, String chunkId) {
        return jdbc.query("SELECT * FROM research_evidence WHERE tenant_id=? AND chunk_id=?",
                this::mapEvidence, tenantId.value(), chunkId).stream().findFirst();
    }

    // ---- 任务 ----

    @Override
    public ResearchTask saveTask(ResearchTask task) {
        Instant now = clock.instant();
        jdbc.update("""
                INSERT INTO research_task (task_id, tenant_id, question, status, current_step,
                  lease_owner, heartbeat_at, applied_steps, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (task_id) DO UPDATE SET question=EXCLUDED.question, status=EXCLUDED.status,
                  current_step=EXCLUDED.current_step, lease_owner=EXCLUDED.lease_owner,
                  heartbeat_at=EXCLUDED.heartbeat_at, applied_steps=EXCLUDED.applied_steps,
                  updated_at=EXCLUDED.updated_at
                """, task.taskId(), task.tenantId().value(), task.question(), task.status().name(),
                task.currentStep(), task.leaseOwner(),
                task.heartbeatAt() == null ? null : Timestamp.from(task.heartbeatAt()),
                String.join(STEP_SEPARATOR, task.appliedSteps()),
                Timestamp.from(task.createdAt()), Timestamp.from(now));
        task.setUpdatedAt(now);
        return task;
    }

    @Override
    public Optional<ResearchTask> findTask(TenantId tenantId, String taskId) {
        return jdbc.query("SELECT * FROM research_task WHERE tenant_id=? AND task_id=?",
                this::mapTask, tenantId.value(), taskId).stream().findFirst();
    }

    @Override
    public boolean tryClaim(TenantId tenantId, String taskId, String owner, Instant now, Instant staleBefore) {
        int updated = jdbc.update("""
                UPDATE research_task SET lease_owner=?, heartbeat_at=?, status='RUNNING', updated_at=?
                WHERE tenant_id=? AND task_id=? AND status NOT IN ('COMPLETED','FAILED','CANCELLED','PAUSED')
                  AND (lease_owner IS NULL OR lease_owner=? OR heartbeat_at IS NULL OR heartbeat_at < ?)
                """, owner, Timestamp.from(now), Timestamp.from(now), tenantId.value(), taskId, owner,
                Timestamp.from(staleBefore));
        return updated == 1;
    }

    @Override
    public boolean heartbeat(TenantId tenantId, String taskId, String owner, Instant now) {
        int updated = jdbc.update("""
                UPDATE research_task SET heartbeat_at=?, updated_at=?
                WHERE tenant_id=? AND task_id=? AND lease_owner=?
                """, Timestamp.from(now), Timestamp.from(now), tenantId.value(), taskId, owner);
        return updated == 1;
    }

    // ---- 报告 ----

    @Override
    public ResearchReport saveReport(ResearchReport report) {
        jdbc.update("""
                INSERT INTO research_report (report_id, tenant_id, title, status, attempts,
                  fields_json, errors_json, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (report_id) DO UPDATE SET title=EXCLUDED.title, status=EXCLUDED.status,
                  attempts=EXCLUDED.attempts, fields_json=EXCLUDED.fields_json,
                  errors_json=EXCLUDED.errors_json, updated_at=EXCLUDED.updated_at
                """, report.reportId(), report.tenantId().value(), report.title(), report.status().name(),
                report.verificationAttempts(), toJson(report.fields()), toJson(report.errors()),
                Timestamp.from(report.createdAt()), Timestamp.from(report.updatedAt()));
        return report;
    }

    @Override
    public Optional<ResearchReport> findReport(TenantId tenantId, String reportId) {
        return jdbc.query("SELECT * FROM research_report WHERE tenant_id=? AND report_id=?",
                this::mapReport, tenantId.value(), reportId).stream().findFirst();
    }

    // ---- 图谱候选 ----

    @Override
    public GraphCandidate saveCandidate(GraphCandidate c) {
        jdbc.update("""
                INSERT INTO graph_candidate (id, tenant_id, task_id, chunk_id, kind, entity_name, entity_type,
                  source_name, target_name, relation_type, evidence_id, verdict, reasons_json, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET verdict=EXCLUDED.verdict, reasons_json=EXCLUDED.reasons_json
                """, c.id(), c.tenantId().value(), c.taskId(), c.chunkId(), c.kind(), c.entityName(),
                c.entityType(), c.sourceName(), c.targetName(), c.relationType(), c.evidenceId(),
                c.verdict().name(), toJson(c.reasons()), Timestamp.from(c.createdAt()));
        return c;
    }

    @Override
    public Optional<GraphCandidate> findCandidate(TenantId tenantId, String candidateId) {
        return jdbc.query("SELECT * FROM graph_candidate WHERE tenant_id=? AND id=?",
                this::mapCandidate, tenantId.value(), candidateId).stream().findFirst();
    }

    @Override
    public List<GraphCandidate> listCandidates(TenantId tenantId, String taskId) {
        if (taskId == null) {
            return jdbc.query("SELECT * FROM graph_candidate WHERE tenant_id=? ORDER BY created_at, id",
                    this::mapCandidate, tenantId.value());
        }
        return jdbc.query("SELECT * FROM graph_candidate WHERE tenant_id=? AND task_id=? ORDER BY created_at, id",
                this::mapCandidate, tenantId.value(), taskId);
    }

    @Override
    public List<ResearchTask> listPendingTasks() {
        return jdbc.query("""
                SELECT * FROM research_task
                WHERE status NOT IN ('COMPLETED','FAILED','CANCELLED')
                ORDER BY created_at, task_id
                """, this::mapTask);
    }

    @Override
    public List<GraphCandidate> approvedGraph(TenantId tenantId) {
        return jdbc.query("SELECT * FROM graph_candidate WHERE tenant_id=? AND verdict='APPROVED'",
                this::mapCandidate, tenantId.value());
    }

    // ---- mappers ----

    private KnowledgeDocument mapDocument(ResultSet rs, int row) throws SQLException {
        byte[] original = rs.getBytes("original_bytes");
        return new KnowledgeDocument(rs.getString("id"), new TenantId(rs.getString("tenant_id")),
                rs.getString("file_name"), rs.getString("modality"),
                DocumentStatus.valueOf(rs.getString("status")), instant(rs.getTimestamp("created_at")),
                original == null ? new byte[0] : original);
    }

    private KnowledgeChunk mapChunk(ResultSet rs, int row) throws SQLException {
        String embeddingText = null;
        try {
            embeddingText = rs.getString("embedding");
        } catch (SQLException ignored) {
            embeddingText = null;
        }
        double[] embedding = null;
        if (embeddingText != null && !embeddingText.isBlank()) {
            List<Double> values = fromJson(embeddingText, new TypeReference<List<Double>>() {});
            embedding = values.stream().mapToDouble(Double::doubleValue).toArray();
        }
        return new KnowledgeChunk(rs.getString("chunk_id"), new TenantId(rs.getString("tenant_id")),
                rs.getString("document_id"), rs.getString("heading_path"), rs.getString("content"),
                rs.getInt("position_start"), rs.getInt("position_end"), rs.getString("modality"),
                rs.getString("table_header"), rs.getInt("chunk_index"), embedding);
    }

    private Evidence mapEvidence(ResultSet rs, int row) throws SQLException {
        long number = rs.getLong("evidence_number");
        return Evidence.of(number, new TenantId(rs.getString("tenant_id")), rs.getString("chunk_id"));
    }

    private ResearchTask mapTask(ResultSet rs, int row) throws SQLException {
        Set<String> steps = new LinkedHashSet<>();
        String joined = rs.getString("applied_steps");
        if (joined != null && !joined.isBlank()) {
            steps.addAll(Arrays.asList(joined.split(STEP_SEPARATOR)));
        }
        Timestamp heartbeat = rs.getTimestamp("heartbeat_at");
        return new ResearchTask(rs.getString("task_id"), new TenantId(rs.getString("tenant_id")),
                rs.getString("question"), TaskStatus.valueOf(rs.getString("status")),
                rs.getString("current_step"), rs.getString("lease_owner"),
                heartbeat == null ? null : heartbeat.toInstant(), steps,
                instant(rs.getTimestamp("created_at")), instant(rs.getTimestamp("updated_at")));
    }

    private ResearchReport mapReport(ResultSet rs, int row) throws SQLException {
        ResearchReport report = new ResearchReport(rs.getString("report_id"),
                new TenantId(rs.getString("tenant_id")), rs.getString("title"),
                fromJson(rs.getString("fields_json"), new TypeReference<List<ReportField>>() { }),
                instant(rs.getTimestamp("created_at")));
        report.setStatus(ReportStatus.valueOf(rs.getString("status")));
        report.setVerificationAttempts(rs.getInt("attempts"));
        report.setErrors(fromJson(rs.getString("errors_json"), new TypeReference<List<String>>() { }));
        report.setUpdatedAt(instant(rs.getTimestamp("updated_at")));
        return report;
    }

    private GraphCandidate mapCandidate(ResultSet rs, int row) throws SQLException {
        return new GraphCandidate(rs.getString("id"), new TenantId(rs.getString("tenant_id")),
                rs.getString("task_id"), rs.getString("chunk_id"), rs.getString("kind"),
                rs.getString("entity_name"), rs.getString("entity_type"), rs.getString("source_name"),
                rs.getString("target_name"), rs.getString("relation_type"), rs.getString("evidence_id"),
                Verdict.valueOf(rs.getString("verdict")),
                fromJson(rs.getString("reasons_json"), new TypeReference<List<String>>() { }),
                instant(rs.getTimestamp("created_at")));
    }

    private String toJson(Object value) {
        try {
            return json.writeValueAsString(value == null ? List.of() : value);
        } catch (Exception ex) {
            throw new IllegalStateException("failed to serialize research payload", ex);
        }
    }

    private <T> T fromJson(String text, TypeReference<T> type) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return json.readValue(text, type);
        } catch (Exception ex) {
            throw new IllegalStateException("failed to parse stored research payload", ex);
        }
    }

    private static Instant instant(Timestamp ts) throws SQLException {
        if (ts == null) {
            throw new SQLException("non-null timestamp column is null");
        }
        return ts.toInstant();
    }
}
