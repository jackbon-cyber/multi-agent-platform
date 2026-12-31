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

    private final ResearchStore store;

    public ReportVerificationService(ResearchStore store) {
        this.store = store;
    }

    /**
     * 核验报告全部字段。
     *
     * @param tenantId 租户
     * @param report   报告
     * @return 错误列表，每项含字段名与修正动作；通过时为空
     */
    public List<String> verify(TenantId tenantId, ResearchReport report) {
        List<String> errors = new ArrayList<>();
        for (ReportField field : report.fields()) {
            if (field.citationIds().isEmpty()) {
                errors.add("field '" + field.name() + "': missing citations; add at least one [E-number]");
                continue;
            }
            for (String citationId : field.citationIds()) {
                if (store.findEvidence(tenantId, citationId).isEmpty()) {
                    errors.add("field '" + field.name() + "': unknown citation '" + citationId
                            + "'; replace it with an existing evidence id");
                }
            }
        }
        return errors;
    }
}
