// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\registry\AgentVersion.java
package com.example.border.map.domain.registry;

import com.example.border.map.domain.shared.TenantId;
import java.time.Instant;
import java.util.Objects;

/**
 * 智能体版本：定义的一次不可变快照。
 *
 * <p>会话与发布都绑定具体版本号，绝不绑定"最新"。这样一次发布新版本不会改变
 * 正在运行的会话的行为，线上问题也可复现。</p>
 *
 * @param id             版本标识
 * @param definitionId   所属定义
 * @param tenantId       所属租户
 * @param versionNumber  定义内单调递增的版本号，从 1 开始
 * @param instruction    智能体指令
 * @param createdAt      创建时间
 */
public record AgentVersion(String id, String definitionId, TenantId tenantId,
                           int versionNumber, String instruction, Instant createdAt) {

    /**
     * 校验并构造。
     *
     * @throws IllegalArgumentException 当版本号小于 1 或指令为空白
     */
    public AgentVersion {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(definitionId, "definitionId");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(createdAt, "createdAt");
        if (versionNumber < 1) {
            throw new IllegalArgumentException("version number starts at 1");
        }
        if (instruction == null || instruction.isBlank()) {
            throw new IllegalArgumentException("instruction must not be blank");
        }
    }
}
