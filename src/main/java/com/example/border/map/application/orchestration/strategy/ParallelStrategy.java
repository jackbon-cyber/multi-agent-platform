// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\orchestration\strategy\ParallelStrategy.java
package com.example.border.map.application.orchestration.strategy;

import com.example.border.map.domain.orchestration.OrchestrationEventWriter;
import com.example.border.map.domain.orchestration.OrchestrationRequest;
import com.example.border.map.domain.orchestration.OrchestrationRun;
import com.example.border.map.domain.orchestration.RunStatus;
import com.example.border.map.domain.orchestration.StrategyId;
import com.example.border.map.domain.orchestration.SubAgentExecutionPort;
import com.example.border.map.domain.orchestration.SubTaskOutcome;
import com.example.border.map.domain.orchestration.SubTaskSpec;
import com.example.border.map.domain.session.SessionEventType;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

/** 并行策略：先派发全部子任务，再按分解顺序等待与汇合。 */
public final class ParallelStrategy extends AbstractOrchestrationStrategy {

    public ParallelStrategy() {
        this(Clock.systemUTC());
    }

    public ParallelStrategy(Clock clock) {
        super(clock);
    }

    @Override
    public StrategyId strategyId() {
        return StrategyId.PARALLEL;
    }

    @Override
    protected OrchestrationRun doExecute(
            OrchestrationRequest request, List<SubTaskSpec> subTasks,
            SubAgentExecutionPort execution, OrchestrationEventWriter writer) {
        List<String> taskIds = new ArrayList<>();
        for (SubTaskSpec spec : subTasks) {
            append(writer, request, SessionEventType.SUBTASK_DISPATCHED, spec.instruction());
            // 派发只取句柄；等待统一在后段做，避免慢任务阻塞其它任务的派发。
            taskIds.add(execution.dispatch(spec));
        }
        List<SubTaskOutcome> outcomes = new ArrayList<>();
        boolean failed = false;
        for (int index = 0; index < subTasks.size(); index++) {
            SubTaskOutcome outcome = execution.awaitResult(taskIds.get(index), subTasks.get(index));
            outcomes.add(outcome);
            append(writer, request,
                    outcome.timedOut() ? SessionEventType.SUBTASK_TIMED_OUT : SessionEventType.SUBTASK_COMPLETED,
                    outcome.output());
            failed = failed || outcome.timedOut() || outcome.cancelled();
        }
        return finish(request, outcomes,
                failed ? RunStatus.FAILED : RunStatus.COMPLETED, aggregate(outcomes), writer);
    }
}
