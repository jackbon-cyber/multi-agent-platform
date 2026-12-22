// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\orchestration\OrchestrationService.java
package com.example.border.map.application.orchestration;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.orchestration.OrchestrationEventWriter;
import com.example.border.map.domain.orchestration.OrchestrationRequest;
import com.example.border.map.domain.orchestration.OrchestrationRun;
import com.example.border.map.domain.orchestration.OrchestrationStrategy;
import com.example.border.map.domain.orchestration.StrategyId;
import com.example.border.map.domain.orchestration.SubAgentExecutionPort;
import com.example.border.map.domain.orchestration.SubTaskSpec;
import com.example.border.map.domain.session.AgentSession;
import com.example.border.map.domain.session.AgentSessionRepository;
import com.example.border.map.shared.error.ErrorCode;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** 编排运行用例：校验租户与会话、分解输入、按策略标识路由执行。 */
@Service
public class OrchestrationService {

    private static final int MAX_SUB_TASKS = 16;
    private static final long SUB_TASK_TIMEOUT_SECONDS = 30L;

    private final AgentSessionRepository sessions;
    private final Map<StrategyId, OrchestrationStrategy> strategies;
    private final SubAgentExecutionPort execution;
    private final OrchestrationEventWriter eventWriter;
    private final FixedSubTaskDecomposition decomposition;

    public OrchestrationService(AgentSessionRepository sessions,
                                Map<StrategyId, OrchestrationStrategy> strategies,
                                SubAgentExecutionPort execution,
                                OrchestrationEventWriter eventWriter) {
        this.sessions = sessions;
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
        OrchestrationStrategy strategy = strategies.get(request.strategyId());
        if (strategy == null) {
            throw new PlatformException(ErrorCode.VALIDATION_FAILED, "unsupported orchestration strategy");
        }
        List<SubTaskSpec> subTasks = decomposition.decompose(request.input());
        return strategy.execute(request, subTasks, execution, eventWriter);
    }
}
