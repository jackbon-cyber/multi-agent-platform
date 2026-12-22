// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\orchestration\OrchestrationRequest.java
package com.example.border.map.domain.orchestration;

import com.example.border.map.domain.shared.TenantId;
import java.util.Objects;

/**
 * 编排运行请求，绑定调用方租户与会话版本。
 *
 * @param tenantId      调用方租户
 * @param sessionId     绑定的会话
 * @param definitionId  智能体定义
 * @param versionNumber 绑定的版本号
 * @param strategyId    策略标识
 * @param input         用户输入任务
 */
public record OrchestrationRequest(
        TenantId tenantId,
        String sessionId,
        String definitionId,
        int versionNumber,
        StrategyId strategyId,
        String input) {

    /** 规范化构造：校验必填字段。 */
    public OrchestrationRequest {
        Objects.requireNonNull(tenantId, "tenantId");
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("session id must not be blank");
        }
        if (definitionId == null || definitionId.isBlank()) {
            throw new IllegalArgumentException("definition id must not be blank");
        }
        Objects.requireNonNull(strategyId, "strategyId");
        if (input == null || input.isBlank()) {
            throw new IllegalArgumentException("orchestration input must not be blank");
        }
    }
}
