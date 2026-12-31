// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\research\ResearchStore.java
package com.example.border.map.domain.research;

import com.example.border.map.domain.shared.TenantId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 研究能力的持久化契约。每个方法强制带租户，跨租户与不存在不可区分。 */
public interface ResearchStore {

    KnowledgeDocument saveDocument(KnowledgeDocument document);

    Optional<KnowledgeDocument> findDocument(TenantId tenantId, String documentId);

    List<KnowledgeDocument> listDocuments(TenantId tenantId);

    /** 原始文件字节（证据原文下载）；跨租户与不存在均为空。 */
    Optional<byte[]> originalBytes(TenantId tenantId, String documentId);

    void saveChunks(List<KnowledgeChunk> chunks);

    List<KnowledgeChunk> chunksOf(TenantId tenantId, String documentId);

    Optional<KnowledgeChunk> chunkById(TenantId tenantId, String chunkId);

    List<KnowledgeChunk> listChunks(TenantId tenantId);

    /** 幂等分配证据号：同 (tenant, chunk) 并发调用返回同一编号。 */
    Evidence ensureEvidence(TenantId tenantId, String chunkId);

    Optional<Evidence> findEvidence(TenantId tenantId, String evidenceId);

    Optional<Evidence> findEvidenceByChunk(TenantId tenantId, String chunkId);

    ResearchTask saveTask(ResearchTask task);

    Optional<ResearchTask> findTask(TenantId tenantId, String taskId);

    /** CAS 占租约：无租约或心跳过期时成功。 */
    boolean tryClaim(TenantId tenantId, String taskId, String owner, Instant now, Instant staleBefore);

    boolean heartbeat(TenantId tenantId, String taskId, String owner, Instant now);

    ResearchReport saveReport(ResearchReport report);

    Optional<ResearchReport> findReport(TenantId tenantId, String reportId);

    GraphCandidate saveCandidate(GraphCandidate candidate);

    Optional<GraphCandidate> findCandidate(TenantId tenantId, String candidateId);

    List<GraphCandidate> listCandidates(TenantId tenantId, String taskId);

    /** 已发布图节点名（审核通过的实体），供社区发现与合并使用。 */
    List<GraphCandidate> approvedGraph(TenantId tenantId);

    /** 后台 Worker 的轮询源：未终结任务（PENDING/RUNNING），按创建时间升序。 */
    default List<ResearchTask> listPendingTasks() {
        return List.of();
    }
}
