// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\research\ResearchReport.java
package com.example.border.map.domain.research;

import com.example.border.map.domain.shared.TenantId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 研究报告（G6）。引用真实性由服务端逐字段核验，提交次数也由服务端计数：
 * 模型能生成引用，但不能自证引用存在，这是原文 §5.5 的核心教训。
 */
public final class ResearchReport {

    /** 报告状态：草稿 / 已核验 / 转人工复核。 */
    public enum ReportStatus {
        DRAFT, VERIFIED, HUMAN_REVIEW
    }

    /**
     * 报告字段：正文加其引用的证据标识列表。
     *
     * @param name       字段名（如 background）
     * @param content    字段正文
     * @param citationIds 引用的证据标识（E 编号）
     */
    public record ReportField(String name, String content, List<String> citationIds) {
        /** 规范化构造。 */
        public ReportField {
            Objects.requireNonNull(name, "name");
            content = content == null ? "" : content;
            citationIds = citationIds == null ? List.of() : List.copyOf(citationIds);
        }
    }

    private final String reportId;
    private final TenantId tenantId;
    private final String title;
    private ReportStatus status;
    private int verificationAttempts;
    private List<ReportField> fields;
    private List<String> errors;
    private final Instant createdAt;
    private Instant updatedAt;

    /**
     * 构造草稿报告。
     *
     * @param reportId  标识
     * @param tenantId  租户
     * @param title     标题
     * @param fields    字段列表
     * @param createdAt 创建时间
     */
    public ResearchReport(String reportId, TenantId tenantId, String title,
                          List<ReportField> fields, Instant createdAt) {
        this.reportId = Objects.requireNonNull(reportId, "reportId");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.title = Objects.requireNonNull(title, "title");
        this.status = ReportStatus.DRAFT;
        this.verificationAttempts = 0;
        this.fields = List.copyOf(Objects.requireNonNull(fields, "fields"));
        this.errors = List.of();
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = createdAt;
    }

    /** 是否已用尽自动核验次数（达到上限后只能人工复核）。 */
    public static final int MAX_VERIFICATION_ATTEMPTS = 3;

    public String reportId() { return reportId; }
    public TenantId tenantId() { return tenantId; }
    public String title() { return title; }
    public ReportStatus status() { return status; }
    public void setStatus(ReportStatus s) { this.status = s; }
    public int verificationAttempts() { return verificationAttempts; }
    public void setVerificationAttempts(int n) { this.verificationAttempts = n; }
    public List<ReportField> fields() { return fields; }
    public void setFields(List<ReportField> f) { this.fields = List.copyOf(f); }
    public List<String> errors() { return errors; }
    public void setErrors(List<String> e) { this.errors = List.copyOf(e); }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant at) { this.updatedAt = at; }
}
