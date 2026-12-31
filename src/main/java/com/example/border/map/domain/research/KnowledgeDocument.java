// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\research\KnowledgeDocument.java
package com.example.border.map.domain.research;

import com.example.border.map.domain.shared.TenantId;
import java.time.Instant;
import java.util.Objects;

/**
 * 入库文档。status 表达降级语义：视觉或解析失败时保留原文件等待后续处理，
 * 不编造内容、也不阻断其他文档入库（GraphHarness G1 规则）。
 *
 * @param id        文档标识
 * @param tenantId  所属租户
 * @param fileName  原始文件名
 * @param modality  模态（text/table/image/pdf/docx）
 * @param status    入库状态
 * @param createdAt 创建时间
 * @param originalBytes 原始文件字节（证据回溯与原文下载用；列表查询不加载）
 */
public record KnowledgeDocument(String id, TenantId tenantId, String fileName, String modality,
                                DocumentStatus status, Instant createdAt, byte[] originalBytes) {

    /** 无原文构造（仓储列表重建用）。 */
    public KnowledgeDocument(String id, TenantId tenantId, String fileName, String modality,
                             DocumentStatus status, Instant createdAt) {
        this(id, tenantId, fileName, modality, status, createdAt, new byte[0]);
    }

    /** 文档入库状态。 */
    public enum DocumentStatus {
        /** 已切分并可检索。 */
        INDEXED,
        /** 解析失败待处理（如 PDF 文本流不可提取）。 */
        PENDING_PARSE,
        /** 图片已留存但视觉描述缺失，待后续补描述。 */
        PENDING_DESCRIPTION
    }

    /** 规范化构造。 */
    public KnowledgeDocument {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(fileName, "fileName");
        Objects.requireNonNull(modality, "modality");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        originalBytes = originalBytes == null ? new byte[0] : originalBytes.clone();
    }

    /**
     * 变更状态并返回副本（record 字段不可变，状态流转靠复制）。
     *
     * @param newStatus 新状态
     * @return 新文档
     */
    public KnowledgeDocument withStatus(DocumentStatus newStatus) {
        return new KnowledgeDocument(id, tenantId, fileName, modality, newStatus, createdAt, originalBytes);
    }
}
