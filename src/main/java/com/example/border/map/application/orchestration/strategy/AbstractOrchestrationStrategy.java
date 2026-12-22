// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\orchestration\strategy\AbstractOrchestrationStrategy.java
package com.example.border.map.application.orchestration.strategy;

import com.example.border.map.domain.orchestration.OrchestrationEventWriter;
import com.example.border.map.domain.orchestration.OrchestrationRequest;
import com.example.border.map.domain.orchestration.OrchestrationRun;
import com.example.border.map.domain.orchestration.OrchestrationStrategy;
import com.example.border.map.domain.orchestration.RunStatus;
import com.example.border.map.domain.orchestration.SubAgentExecutionPort;
import com.example.border.map.domain.orchestration.SubTaskOutcome;
import com.example.border.map.domain.orchestration.SubTaskSpec;
import com.example.border.map.domain.session.SessionEventType;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

/** 编排策略共用骨架：事件写入、结果汇合与运行构造；具体派发顺序由子类决定。 */
abstract class AbstractOrchestrationStrategy implements OrchestrationStrategy {

    private final Clock clock;

    protected AbstractOrchestrationStrategy(Clock clock) {
        this.clock = clock;
    }

    /** 追加一条编排事件到当前请求绑定的会话。 */
    protected void append(OrchestrationEventWriter writer, OrchestrationRequest request,
                          SessionEventType type, String content) {
        writer.append(request.tenantId(), request.sessionId(), type, content);
    }

    /** 根据结果类型选择完成事件；超时/取消/正常完成必须区分。 */
    protected SessionEventType completionEvent(SubTaskOutcome outcome) {
        if (outcome.timedOut()) {
            return SessionEventType.SUBTASK_TIMED_OUT;
        }
        if (outcome.cancelled()) {
            return SessionEventType.SUBTASK_CANCELLED;
        }
        return SessionEventType.SUBTASK_COMPLETED;
    }

    /** 构造一次运行的聚合结果并写入汇合事件。 */
    protected OrchestrationRun finish(
            OrchestrationRequest request,
            List<SubTaskOutcome> outcomes,
            RunStatus status,
            String aggregatedOutput,
            OrchestrationEventWriter writer) {
        append(writer, request, SessionEventType.RUN_AGGREGATED, aggregatedOutput);
        return new OrchestrationRun(
                UUID.randomUUID().toString(), request.tenantId(), request.sessionId(), strategyId(),
                status, outcomes, aggregatedOutput, clock.instant());
    }

    /** 汇合子任务输出；超时或取消的结果不进入成功汇合。 */
    protected String aggregate(List<SubTaskOutcome> outcomes) {
        StringBuilder builder = new StringBuilder();
        for (SubTaskOutcome outcome : outcomes) {
            if (outcome.timedOut() || outcome.cancelled()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(outcome.output());
        }
        return builder.toString();
    }

    /** 执行一次策略，事件写入端口由调用方注入，策略本身无状态。 */
    @Override
    public OrchestrationRun execute(
            OrchestrationRequest request,
            List<SubTaskSpec> subTasks,
            SubAgentExecutionPort execution,
            OrchestrationEventWriter eventWriter) {
        return doExecute(request, subTasks, execution, eventWriter);
    }

    /** 子类实现具体派发顺序。 */
    protected abstract OrchestrationRun doExecute(
            OrchestrationRequest request,
            List<SubTaskSpec> subTasks,
            SubAgentExecutionPort execution,
            OrchestrationEventWriter writer);
}
