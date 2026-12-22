// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\orchestration\OrchestrationService.java
package com.example.border.map.application.orchestration;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.registry.AgentDefinitionRepository;
import com.example.border.map.domain.orchestration.OrchestrationEventWriter;
import com.example.border.map.domain.orchestration.OrchestrationRequest;
import com.example.border.map.domain.orchestration.OrchestrationRun;
import com.example.border.map.domain.orchestration.OrchestrationStrategy;
import com.example.border.map.domain.orchestration.RunStatus;
import com.example.border.map.domain.orchestration.StrategyId;
import com.example.border.map.domain.orchestration.SubAgentExecutionPort;
import com.example.border.map.domain.orchestration.SubTaskOutcome;
import com.example.border.map.domain.orchestration.SubTaskSpec;
import com.example.border.map.domain.session.AgentSession;
import com.example.border.map.domain.session.AgentSessionRepository;
import com.example.border.map.shared.error.ErrorCode;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/** 编排运行用例：校验租户与会话、分解输入、按策略标识路由执行。 */
@Service
public class OrchestrationService {

    private static final int MAX_SUB_TASKS = 16;
    private static final long SUB_TASK_TIMEOUT_SECONDS = 30L;

    private final AgentSessionRepository sessions;
    private final AgentDefinitionRepository definitions;
    private final Map<StrategyId, OrchestrationStrategy> strategies;
    private final SubAgentExecutionPort execution;
    private final OrchestrationEventWriter eventWriter;
    private final FixedSubTaskDecomposition decomposition;
    // 运行聚合在内存注册表里保存，供查询与取消使用；重启后可从会话事件流重建，V1 不做独立持久化。
    private final Map<String, OrchestrationRun> runs = new ConcurrentHashMap<>();

    public OrchestrationService(AgentSessionRepository sessions,
                                AgentDefinitionRepository definitions,
                                Map<StrategyId, OrchestrationStrategy> strategies,
                                SubAgentExecutionPort execution,
                                OrchestrationEventWriter eventWriter) {
        this.sessions = sessions;
        this.definitions = definitions;
        this.strategies = Map.copyOf(strategies);
        this.execution = execution;
        this.eventWriter = eventWriter;
        this.decomposition = new FixedSubTaskDecomposition(
                java.time.Duration.ofSeconds(SUB_TASK_TIMEOUT_SECONDS), MAX_SUB_TASKS);
    }

    /**
     * 执行一次编排运行。
     *
     * @param request 编排请求
     * @return 运行聚合结果
     * @throws PlatformException 会话不可见、终止或策略不支持
     */
    public OrchestrationRun run(OrchestrationRequest request) {
        AgentSession session = sessions.findById(request.tenantId(), request.sessionId())
                .orElseThrow(() -> new PlatformException(ErrorCode.SESSION_NOT_FOUND, "session not found"));
        if (!session.active()) {
            throw new PlatformException(ErrorCode.SESSION_TERMINATED, "session is terminated");
        }
        // 版本不存在或与会话绑定不一致一律拒绝，避免编排使用与会话不同的指令。
        definitions.findVersion(request.tenantId(), request.definitionId(), request.versionNumber())
                .orElseThrow(() -> new PlatformException(ErrorCode.AGENT_NOT_FOUND, "version not found"));
        if (!session.definitionId().equals(request.definitionId())
                || session.versionNumber() != request.versionNumber()) {
            throw new PlatformException(ErrorCode.VALIDATION_FAILED, "run version does not match session binding");
        }
        OrchestrationStrategy strategy = strategies.get(request.strategyId());
        if (strategy == null) {
            throw new PlatformException(ErrorCode.VALIDATION_FAILED, "unsupported orchestration strategy");
        }
        List<SubTaskSpec> subTasks = decomposition.decompose(request.input());
        OrchestrationRun run = strategy.execute(request, subTasks, execution, eventWriter);
        runs.put(runKey(request.tenantId(), run.runId()), run);
        return run;
    }

    /** 查询运行；跨租户一律返回 not-found。 */
    public OrchestrationRun findRun(com.example.border.map.domain.shared.TenantId tenantId, String runId) {
        OrchestrationRun run = runs.get(runKey(tenantId, runId));
        if (run == null) {
            throw new PlatformException(ErrorCode.SESSION_NOT_FOUND, "run not found");
        }
        return run;
    }

    /** 取消运行中的子任务；已完成的任务不受影响。 */
    public OrchestrationRun cancelRun(com.example.border.map.domain.shared.TenantId tenantId, String runId) {
        OrchestrationRun run = findRun(tenantId, runId);
        if (run.status() == RunStatus.COMPLETED || run.status() == RunStatus.FAILED) {
            return run;
        }
        for (SubTaskOutcome outcome : run.outcomes()) {
            execution.cancel(outcome.taskId());
        }
        OrchestrationRun cancelled = new OrchestrationRun(run.runId(), run.tenantId(), run.sessionId(),
                run.strategyId(), RunStatus.CANCELLED, run.outcomes(), run.aggregatedOutput(), run.createdAt());
        runs.put(runKey(tenantId, runId), cancelled);
        return cancelled;
    }

    private static String runKey(com.example.border.map.domain.shared.TenantId tenantId, String runId) {
        return tenantId.value() + ":" + runId;
    }
}
