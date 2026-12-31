// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\research\ReportVerificationService.java
package com.example.border.map.application.research;

import com.example.border.map.domain.research.ResearchReport;
import com.example.border.map.domain.research.ResearchReport.ReportField;
import com.example.border.map.domain.research.ResearchStore;
import com.example.border.map.domain.shared.TenantId;
import java.util.ArrayList;
import java.util.List;

/**
 * 逐字段核验（G6）：只认服务端证据库中的真实编号，错误定位到字段并给出修正动作。
 * 不查模型、不信前端计数——尝试次数与状态流转全部由服务端规则决定。
 */
public final class ReportVerificationService {

    /** 结构化字段错误：前端据此定位字段并展示修正动作，旧 errors 字符串保持兼容。 */
    public record FieldError(String field, String code, String message, String action) {
    }

    public static final String CODE_MISSING_CITATIONS = "MISSING_CITATIONS";
    public static final String CODE_UNKNOWN_CITATION = "UNKNOWN_CITATION";

    private final ResearchStore store;

    public ReportVerificationService(ResearchStore store) {
        this.store = store;
    }

    /** 结构化核验结果；通过时为空。 */
    public List<FieldError> verifyDetailed(TenantId tenantId, ResearchReport report) {
        List<FieldError> errors = new ArrayList<>();
        for (ReportField field : report.fields()) {
            if (field.citationIds().isEmpty()) {
                errors.add(new FieldError(field.name(), CODE_MISSING_CITATIONS,
                        "field '" + field.name() + "': missing citations",
                        "add at least one [E-number] citation to field '" + field.name() + "'"));
                continue;
            }
            for (String citationId : field.citationIds()) {
                if (store.findEvidence(tenantId, citationId).isEmpty()) {
                    errors.add(new FieldError(field.name(), CODE_UNKNOWN_CITATION,
                            "field '" + field.name() + "': unknown citation '" + citationId + "'",
                            "replace citation '" + citationId + "' in field '" + field.name()
                                    + "' with an existing evidence id"));
                }
            }
        }
        return errors;
    }

    /** 旧字符串口径（兼容既有调用方与已持久化 errors）。 */
    public List<String> verify(TenantId tenantId, ResearchReport report) {
        return verifyDetailed(tenantId, report).stream()
                .map(error -> error.message() + "; " + error.action()).toList();
    }
}
