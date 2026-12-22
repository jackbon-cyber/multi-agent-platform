// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\orchestration\strategy\SequentialStrategy.java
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

/** 顺序策略：按分解顺序逐个派发；一个子任务失败即停止后续派发。 */
public final class SequentialStrategy extends AbstractOrchestrationStrategy {

    public SequentialStrategy() {
        this(Clock.systemUTC());
    }

    public SequentialStrategy(Clock clock) {
        super(clock);
    }

    @Override
    public StrategyId strategyId() {
        return StrategyId.SEQUENTIAL;
    }

    @Override
    protected OrchestrationRun doExecute(
            OrchestrationRequest request, List<SubTaskSpec> subTasks,
            SubAgentExecutionPort execution, OrchestrationEventWriter writer) {
        List<SubTaskOutcome> outcomes = new ArrayList<>();
        for (SubTaskSpec spec : subTasks) {
            append(writer, request, SessionEventType.SUBTASK_DISPATCHED, spec.instruction());
            String taskId = execution.dispatch(spec);
            SubTaskOutcome outcome = execution.awaitResult(taskId, spec);
            outcomes.add(outcome);
            append(writer, request,
                    outcome.timedOut() ? SessionEventType.SUBTASK_TIMED_OUT : SessionEventType.SUBTASK_COMPLETED,
                    outcome.output());
            if (outcome.timedOut() || outcome.cancelled()) {
                return finish(request, outcomes, RunStatus.FAILED, aggregate(outcomes), writer);
            }
        }
        return finish(request, outcomes, RunStatus.COMPLETED, aggregate(outcomes), writer);
    }
}
