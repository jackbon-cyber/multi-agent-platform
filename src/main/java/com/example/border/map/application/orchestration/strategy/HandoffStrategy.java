// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\orchestration\strategy\HandoffStrategy.java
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 转交策略：把前序输出显式放进后序上下文，并记录转交事件。 */
public final class HandoffStrategy extends AbstractOrchestrationStrategy {

    private static final String PRIOR_OUTPUT_CONTEXT_KEY = "priorOutput";

    public HandoffStrategy() {
        this(Clock.systemUTC());
    }

    public HandoffStrategy(Clock clock) {
        super(clock);
    }

    @Override
    public StrategyId strategyId() {
        return StrategyId.HANDOFF;
    }

    @Override
    protected OrchestrationRun doExecute(
            OrchestrationRequest request, List<SubTaskSpec> subTasks,
            SubAgentExecutionPort execution, OrchestrationEventWriter writer) {
        List<SubTaskOutcome> outcomes = new ArrayList<>();
        String priorOutput = null;
        for (int index = 0; index < subTasks.size(); index++) {
            SubTaskSpec spec = subTasks.get(index);
            SubTaskSpec effective = withPriorContext(spec, priorOutput);
            append(writer, request, SessionEventType.SUBTASK_DISPATCHED, effective.instruction());
            String taskId = execution.dispatch(effective);
            SubTaskOutcome outcome = execution.awaitResult(taskId, effective);
            outcomes.add(outcome);
            append(writer, request,
                    outcome.timedOut() ? SessionEventType.SUBTASK_TIMED_OUT : SessionEventType.SUBTASK_COMPLETED,
                    outcome.output());
            if (outcome.timedOut() || outcome.cancelled() || outcome.output().isBlank()) {
                return finish(request, outcomes, RunStatus.FAILED, aggregate(outcomes), writer);
            }
            priorOutput = outcome.output();
            if (index + 1 < subTasks.size()) {
                append(writer, request, SessionEventType.HANDOFF_RECORDED, priorOutput);
            }
        }
        return finish(request, outcomes, RunStatus.COMPLETED, aggregate(outcomes), writer);
    }

    /** 首个任务不带前序输出；后续任务显式带上非空前序输出。 */
    private SubTaskSpec withPriorContext(SubTaskSpec spec, String priorOutput) {
        if (priorOutput == null) {
            return spec;
        }
        Map<String, Object> context = new HashMap<>(spec.context());
        context.put(PRIOR_OUTPUT_CONTEXT_KEY, priorOutput);
        return new SubTaskSpec(spec.instruction(), context, spec.timeout());
    }
}
