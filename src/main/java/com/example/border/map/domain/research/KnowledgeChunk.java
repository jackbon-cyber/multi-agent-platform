// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\research\KnowledgeChunk.java
package com.example.border.map.domain.research;

import com.example.border.map.domain.shared.TenantId;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

/**
 * 检索单元。一个 Chunk 必须能独立被理解并回溯到原文范围：
 * 表格块重复表头、标题路径保留层级、position 指向源文本区间。
 *
 * @param chunkId      确定性标识（同租户同文档同序号稳定不变，证据编号据此幂等）
 * @param tenantId     所属租户
 * @param documentId   来源文档
 * @param headingPath  标题路径（如 "背景 > 方案"）
 * @param content      块文本
 * @param positionStart 源文本起始偏移
 * @param positionEnd   源文本结束偏移
 * @param modality     模态（text/table/image）
 * @param tableHeader  表格表头（非表格块为空串）
 * @param chunkIndex   文档内序号
 */
public record KnowledgeChunk(String chunkId, TenantId tenantId, String documentId, String headingPath,
                             String content, int positionStart, int positionEnd, String modality,
                             String tableHeader, int chunkIndex, double[] embedding) {

    /** 规范化构造。 */
    public KnowledgeChunk {
        Objects.requireNonNull(chunkId, "chunkId");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(documentId, "documentId");
        headingPath = headingPath == null ? "" : headingPath;
        Objects.requireNonNull(content, "content");
        modality = modality == null ? "text" : modality;
        tableHeader = tableHeader == null ? "" : tableHeader;
        embedding = embedding == null ? null : embedding.clone();
    }

    /** 无向量构造（离线模式、尚未嵌入的块）。 */
    public KnowledgeChunk(String chunkId, TenantId tenantId, String documentId, String headingPath,
                          String content, int positionStart, int positionEnd, String modality,
                          String tableHeader, int chunkIndex) {
        this(chunkId, tenantId, documentId, headingPath, content, positionStart, positionEnd,
                modality, tableHeader, chunkIndex, null);
    }

    /** 返回带向量的副本（其余字段不变）。 */
    public KnowledgeChunk withEmbedding(double[] vector) {
        return new KnowledgeChunk(chunkId, tenantId, documentId, headingPath, content,
                positionStart, positionEnd, modality, tableHeader, chunkIndex, vector);
    }

    /**
     * 由（租户, 文档, 序号）派生确定性 chunkId。
     * 确定性是证据链幂等的前提：同一片段重复入库/检索必须指向同一证据。
     *
     * @param tenantId   租户
     * @param documentId 文档
     * @param chunkIndex 序号
     * @return 确定性标识
     */
    public static String deterministicId(TenantId tenantId, String documentId, int chunkIndex) {
        String seed = tenantId.value() + "|" + documentId + "|" + chunkIndex;
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8)).toString();
    }
}
