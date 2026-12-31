// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\InMemoryResearchStore.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.domain.research.Evidence;
import com.example.border.map.domain.research.GraphCandidate;
import com.example.border.map.domain.research.KnowledgeChunk;
import com.example.border.map.domain.research.KnowledgeDocument;
import com.example.border.map.domain.research.ResearchReport;
import com.example.border.map.domain.research.ResearchStore;
import com.example.border.map.domain.research.ResearchTask;
import com.example.border.map.domain.shared.TenantId;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** 内存研究仓储：默认模式，与既有内存仓储一致，进程重启即丢失。 */
public class InMemoryResearchStore implements ResearchStore {

    private final ConcurrentHashMap<String, KnowledgeDocument> documents = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, KnowledgeChunk> chunks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Evidence> evidenceByKey = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Evidence> evidenceById = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ResearchTask> tasks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ResearchReport> reports = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, GraphCandidate> candidates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicLong> counters = new ConcurrentHashMap<>();

    private static String key(TenantId tenantId, String id) {
        return tenantId.value() + ":" + id;
    }

    @Override
    public KnowledgeDocument saveDocument(KnowledgeDocument document) {
        documents.put(key(document.tenantId(), document.id()), document);
        return document;
    }

    @Override
    public Optional<KnowledgeDocument> findDocument(TenantId tenantId, String documentId) {
        return Optional.ofNullable(documents.get(key(tenantId, documentId)));
    }

    @Override
    public List<KnowledgeDocument> listDocuments(TenantId tenantId) {
        return documents.values().stream()
                .filter(d -> d.tenantId().equals(tenantId))
                .sorted(Comparator.comparing(KnowledgeDocument::createdAt))
                .toList();
    }

    @Override
    public Optional<byte[]> originalBytes(TenantId tenantId, String documentId) {
        return findDocument(tenantId, documentId).map(d -> d.originalBytes().clone());
    }

    @Override
    public void saveChunks(List<KnowledgeChunk> chunkList) {
        for (KnowledgeChunk chunk : chunkList) {
            chunks.put(key(chunk.tenantId(), chunk.chunkId()), chunk);
        }
    }

    @Override
    public List<KnowledgeChunk> chunksOf(TenantId tenantId, String documentId) {
        return chunks.values().stream()
                .filter(c -> c.tenantId().equals(tenantId) && c.documentId().equals(documentId))
                .sorted(Comparator.comparingInt(KnowledgeChunk::chunkIndex))
                .toList();
    }

    @Override
    public Optional<KnowledgeChunk> chunkById(TenantId tenantId, String chunkId) {
        return Optional.ofNullable(chunks.get(key(tenantId, chunkId)));
    }

    @Override
    public List<KnowledgeChunk> listChunks(TenantId tenantId) {
        return chunks.values().stream().filter(c -> c.tenantId().equals(tenantId)).toList();
    }

    @Override
    public synchronized Evidence ensureEvidence(TenantId tenantId, String chunkId) {
        String chunkKey = key(tenantId, chunkId);
        Evidence existing = evidenceByKey.get(chunkKey);
        if (existing != null) {
            return existing;
        }
        long number = counters.computeIfAbsent(tenantId.value(), t -> new AtomicLong(0))
                .incrementAndGet();
        Evidence evidence = Evidence.of(number, tenantId, chunkId);
        evidenceByKey.put(chunkKey, evidence);
        evidenceById.put(key(tenantId, evidence.evidenceId()), evidence);
        return evidence;
    }

    @Override
    public Optional<Evidence> findEvidence(TenantId tenantId, String evidenceId) {
        return Optional.ofNullable(evidenceById.get(key(tenantId, evidenceId)));
    }

    @Override
    public Optional<Evidence> findEvidenceByChunk(TenantId tenantId, String chunkId) {
        return Optional.ofNullable(evidenceByKey.get(key(tenantId, chunkId)));
    }

    @Override
    public ResearchTask saveTask(ResearchTask task) {
        task.setUpdatedAt(Instant.now());
        tasks.put(key(task.tenantId(), task.taskId()), task);
        return task;
    }

    @Override
    public Optional<ResearchTask> findTask(TenantId tenantId, String taskId) {
        return Optional.ofNullable(tasks.get(key(tenantId, taskId)));
    }

    @Override
    public synchronized boolean tryClaim(TenantId tenantId, String taskId, String owner,
                                         Instant now, Instant staleBefore) {
        Optional<ResearchTask> found = findTask(tenantId, taskId);
        if (found.isEmpty()) {
            return false;
        }
        ResearchTask task = found.get();
        if (task.terminal() || task.status() == ResearchTask.TaskStatus.PAUSED) {
            return false;
        }
        boolean free = task.leaseOwner() == null || task.heartbeatAt() == null
                || task.heartbeatAt().isBefore(staleBefore);
        boolean mine = owner.equals(task.leaseOwner());
        if (!free && !mine) {
            return false;
        }
        task.setLeaseOwner(owner);
        task.setHeartbeatAt(now);
        task.setStatus(ResearchTask.TaskStatus.RUNNING);
        return true;
    }

    @Override
    public synchronized boolean heartbeat(TenantId tenantId, String taskId, String owner, Instant now) {
        Optional<ResearchTask> found = findTask(tenantId, taskId);
        if (found.isEmpty() || !owner.equals(found.get().leaseOwner())) {
            return false;
        }
        found.get().setHeartbeatAt(now);
        return true;
    }

    @Override
    public ResearchReport saveReport(ResearchReport report) {
        reports.put(key(report.tenantId(), report.reportId()), report);
        return report;
    }

    @Override
    public Optional<ResearchReport> findReport(TenantId tenantId, String reportId) {
        return Optional.ofNullable(reports.get(key(tenantId, reportId)));
    }

    @Override
    public GraphCandidate saveCandidate(GraphCandidate candidate) {
        candidates.put(key(candidate.tenantId(), candidate.id()), candidate);
        return candidate;
    }

    @Override
    public Optional<GraphCandidate> findCandidate(TenantId tenantId, String candidateId) {
        return Optional.ofNullable(candidates.get(key(tenantId, candidateId)));
    }

    @Override
    public List<GraphCandidate> listCandidates(TenantId tenantId, String taskId) {
        return candidates.values().stream()
                .filter(c -> c.tenantId().equals(tenantId)
                        && (taskId == null || c.taskId().equals(taskId)))
                .sorted(Comparator.comparing(GraphCandidate::createdAt))
                .toList();
    }

    @Override
    public List<ResearchTask> listPendingTasks() {
        return tasks.values().stream()
                .filter(t -> !t.terminal())
                .sorted(Comparator.comparing(ResearchTask::createdAt).thenComparing(ResearchTask::taskId))
                .toList();
    }

    @Override
    public List<GraphCandidate> approvedGraph(TenantId tenantId) {
        return candidates.values().stream()
                .filter(c -> c.tenantId().equals(tenantId)
                        && c.verdict() == GraphCandidate.Verdict.APPROVED)
                .toList();
    }
}
