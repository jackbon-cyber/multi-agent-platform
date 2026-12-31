// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\research\Evidence.java
package com.example.border.map.domain.research;

import com.example.border.map.domain.shared.TenantId;
import java.util.Objects;

/**
 * 证据编号记录。E 编号按 chunk 幂等分配：同一片段被多次检索到也只有一个编号，
 * 报告引用才稳定（GraphHarness G5）。
 *
 * @param evidenceId     对外标识（如 E12）
 * @param evidenceNumber 数值序号
 * @param tenantId       所属租户
 * @param chunkId        来源块
 */
public record Evidence(String evidenceId, long evidenceNumber, TenantId tenantId, String chunkId) {

    /** 对外标识前缀。 */
    public static final String EVIDENCE_PREFIX = "E";

    /** 规范化构造。 */
    public Evidence {
        Objects.requireNonNull(evidenceId, "evidenceId");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(chunkId, "chunkId");
    }

    /**
     * 由数值序号构成证据。
     *
     * @param number   序号
     * @param tenantId 租户
     * @param chunkId  块标识
     * @return 证据
     */
    public static Evidence of(long number, TenantId tenantId, String chunkId) {
        return new Evidence(EVIDENCE_PREFIX + number, number, tenantId, chunkId);
    }
}
