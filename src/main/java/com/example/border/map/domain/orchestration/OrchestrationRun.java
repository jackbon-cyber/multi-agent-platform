// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\orchestration\OrchestrationRun.java
package com.example.border.map.domain.orchestration;

import com.example.border.map.domain.shared.TenantId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 编排运行聚合，承载最终状态与汇合结果。
 *
 * @param runId            运行标识
 * @param tenantId         所属租户
 * @param sessionId        绑定的会话
 * @param strategyId       使用的策略
 * @param status           运行状态
 * @param outcomes         子任务结果，按分解顺序
 * @param aggregatedOutput 汇合输出
 * @param createdAt        创建时间
 */
public final class OrchestrationRun {

    private final String runId;
    private final TenantId tenantId;
    private final String sessionId;
    private final StrategyId strategyId;
    private final RunStatus status;
    private final List<SubTaskOutcome> outcomes;
    private final String aggregatedOutput;
    private final Instant createdAt;

    public OrchestrationRun(String runId, TenantId tenantId, String sessionId, StrategyId strategyId,
                            RunStatus status, List<SubTaskOutcome> outcomes, String aggregatedOutput,
                            Instant createdAt) {
        this.runId = Objects.requireNonNull(runId, "runId");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        this.strategyId = Objects.requireNonNull(strategyId, "strategyId");
        this.status = Objects.requireNonNull(status, "status");
        this.outcomes = List.copyOf(Objects.requireNonNull(outcomes, "outcomes"));
        this.aggregatedOutput = aggregatedOutput == null ? "" : aggregatedOutput;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    public String runId() {
        return runId;
    }

    public TenantId tenantId() {
        return tenantId;
    }

    public String sessionId() {
        return sessionId;
    }

    public StrategyId strategyId() {
        return strategyId;
    }

    public RunStatus status() {
        return status;
    }

    public List<SubTaskOutcome> outcomes() {
        return outcomes;
    }

    public String aggregatedOutput() {
        return aggregatedOutput;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
