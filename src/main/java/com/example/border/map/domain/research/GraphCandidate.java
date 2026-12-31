// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\research\GraphCandidate.java
package com.example.border.map.domain.research;

import com.example.border.map.domain.shared.TenantId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 图谱候选（G3）。LLM 抽取结果先以候选形态落库，经三重校验后才可审核发布；
 * 未绑定真实证据的候选永远进不了正式图谱——图谱不能成为幻觉的存储容器。
 *
 * @param id          候选标识
 * @param tenantId    租户
 * @param taskId      来源任务
 * @param chunkId     来源块
 * @param kind        ENTITY 或 RELATION
 * @param entityName  实体名（RELATION 时为空）
 * @param entityType  实体类型（RELATION 时为空）
 * @param sourceName  关系起点（ENTITY 时为空）
 * @param targetName  关系终点（ENTITY 时为空）
 * @param relationType 关系类型（ENTITY 时为空）
 * @param evidenceId  绑定的证据标识
 * @param verdict     审核结论
 * @param reasons     校验失败原因（通过时为空）
 * @param createdAt   创建时间
 */
public record GraphCandidate(String id, TenantId tenantId, String taskId, String chunkId, String kind,
                             String entityName, String entityType, String sourceName, String targetName,
                             String relationType, String evidenceId, Verdict verdict,
                             List<String> reasons, Instant createdAt) {

    /** 审核结论。 */
    public enum Verdict {
        PENDING, APPROVED, REJECTED
    }

    /** 规范化构造。 */
    public GraphCandidate {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(chunkId, "chunkId");
        Objects.requireNonNull(kind, "kind");
        entityName = entityName == null ? "" : entityName;
        entityType = entityType == null ? "" : entityType;
        sourceName = sourceName == null ? "" : sourceName;
        targetName = targetName == null ? "" : targetName;
        relationType = relationType == null ? "" : relationType;
        evidenceId = evidenceId == null ? "" : evidenceId;
        Objects.requireNonNull(verdict, "verdict");
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
        Objects.requireNonNull(createdAt, "createdAt");
    }

    /** 构造实体候选。 */
    public static GraphCandidate entity(String id, TenantId tenantId, String taskId, String chunkId,
                                        String name, String type, String evidenceId, Instant createdAt) {
        return new GraphCandidate(id, tenantId, taskId, chunkId, "ENTITY", name, type, "", "", "",
                evidenceId, Verdict.PENDING, List.of(), createdAt);
    }

    /** 构造关系候选。 */
    public static GraphCandidate relation(String id, TenantId tenantId, String taskId, String chunkId,
                                          String source, String target, String type, String evidenceId,
                                          Instant createdAt) {
        return new GraphCandidate(id, tenantId, taskId, chunkId, "RELATION", "", "", source, target, type,
                evidenceId, Verdict.PENDING, List.of(), createdAt);
    }

    /** 以新结论返回副本。 */
    public GraphCandidate withVerdict(Verdict newVerdict, List<String> newReasons) {
        return new GraphCandidate(id, tenantId, taskId, chunkId, kind, entityName, entityType,
                sourceName, targetName, relationType, evidenceId, newVerdict, newReasons, createdAt);
    }
}
