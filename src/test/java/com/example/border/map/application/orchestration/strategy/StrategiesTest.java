// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\application\orchestration\strategy\StrategiesTest.java
package com.example.border.map.application.orchestration.strategy;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.border.map.domain.orchestration.OrchestrationRequest;
import com.example.border.map.domain.orchestration.OrchestrationRun;
import com.example.border.map.domain.orchestration.RunStatus;
import com.example.border.map.domain.orchestration.StrategyId;
import com.example.border.map.domain.orchestration.SubAgentExecutionPort;
import com.example.border.map.domain.orchestration.SubTaskOutcome;
import com.example.border.map.domain.orchestration.SubTaskSpec;
import com.example.border.map.domain.session.SessionEventType;
import com.example.border.map.domain.shared.TenantId;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Task 3: 三种编排策略的成功与失败路径。 */
@DisplayName("编排策略")
class StrategiesTest {

    private static final TenantId TENANT = new TenantId("tenant-a");
    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");

    @Test
    @DisplayName("顺序策略按分解顺序派发并汇合")
    void sequentialDispatchesInOrder() {
        RecordingExecution execution = new RecordingExecution();
        RecordingEvents events = new RecordingEvents();
        List<SubTaskSpec> tasks = List.of(
                new SubTaskSpec("first", Map.of(), Duration.ofSeconds(1)),
                new SubTaskSpec("second", Map.of(), Duration.ofSeconds(1)));

        OrchestrationRun run = new SequentialStrategy().execute(request(StrategyId.SEQUENTIAL), tasks, execution, events);

        assertThat(run.status()).isEqualTo(RunStatus.COMPLETED);
        assertThat(run.aggregatedOutput()).isEqualTo("first\nsecond");
        assertThat(events.types).containsExactly(
                SessionEventType.SUBTASK_DISPATCHED, SessionEventType.SUBTASK_COMPLETED,
                SessionEventType.SUBTASK_DISPATCHED, SessionEventType.SUBTASK_COMPLETED,
                SessionEventType.RUN_AGGREGATED);
    }

    @Test
    @DisplayName("顺序策略在子任务超时后停止并标记失败")
    void sequentialStopsOnTimeout() {
        RecordingExecution execution = new RecordingExecution();
        execution.timedOut = true;
        List<SubTaskSpec> tasks = List.of(
                new SubTaskSpec("first", Map.of(), Duration.ofSeconds(1)),
                new SubTaskSpec("second", Map.of(), Duration.ofSeconds(1)));

        OrchestrationRun run = new SequentialStrategy().execute(request(StrategyId.SEQUENTIAL), tasks, execution, new RecordingEvents());

        assertThat(run.status()).isEqualTo(RunStatus.FAILED);
        assertThat(execution.dispatched).hasSize(1);
        assertThat(run.outcomes().get(0).timedOut()).isTrue();
    }

    @Test
    @DisplayName("并行策略派发全部子任务并按分解顺序汇合")
    void parallelDispatchesAllAndAggregatesInOrder() {
        RecordingExecution execution = new RecordingExecution();
        RecordingEvents events = new RecordingEvents();
        List<SubTaskSpec> tasks = List.of(
                new SubTaskSpec("first", Map.of(), Duration.ofSeconds(1)),
                new SubTaskSpec("second", Map.of(), Duration.ofSeconds(1)));

        OrchestrationRun run = new ParallelStrategy().execute(request(StrategyId.PARALLEL), tasks, execution, events);

        assertThat(run.status()).isEqualTo(RunStatus.COMPLETED);
        assertThat(execution.dispatched).hasSize(2);
        assertThat(run.aggregatedOutput()).isEqualTo("first\nsecond");
        assertThat(events.types).endsWith(SessionEventType.RUN_AGGREGATED);
    }

    @Test
    @DisplayName("并行策略把超时任务记录为超时结果")
    void parallelMarksTimedOutTask() {
        RecordingExecution execution = new RecordingExecution();
        execution.timedOut = true;

        OrchestrationRun run = new ParallelStrategy().execute(
                request(StrategyId.PARALLEL),
                List.of(new SubTaskSpec("first", Map.of(), Duration.ofSeconds(1))),
                execution, new RecordingEvents());

        assertThat(run.status()).isEqualTo(RunStatus.FAILED);
        assertThat(run.outcomes().get(0).timedOut()).isTrue();
    }

    @Test
    @DisplayName("转交策略把前序输出放进后序上下文并记录转交事件")
    void handoffCarriesPriorOutput() {
        RecordingExecution execution = new RecordingExecution();
        RecordingEvents events = new RecordingEvents();
        List<SubTaskSpec> tasks = List.of(
                new SubTaskSpec("research", Map.of(), Duration.ofSeconds(1)),
                new SubTaskSpec("review", Map.of(), Duration.ofSeconds(1)));

        OrchestrationRun run = new HandoffStrategy().execute(request(StrategyId.HANDOFF), tasks, execution, events);

        assertThat(run.status()).isEqualTo(RunStatus.COMPLETED);
        assertThat(execution.contexts.get(1)).containsEntry("priorOutput", "research");
        assertThat(events.types).contains(SessionEventType.HANDOFF_RECORDED);
    }

    @Test
    @DisplayName("转交策略拒绝缺少前序输出的运行")
    void handoffRequiresPriorOutput() {
        RecordingExecution execution = new RecordingExecution();
        execution.emptyOutput = true;

        OrchestrationRun run = new HandoffStrategy().execute(
                request(StrategyId.HANDOFF),
                List.of(new SubTaskSpec("research", Map.of(), Duration.ofSeconds(1)),
                        new SubTaskSpec("review", Map.of(), Duration.ofSeconds(1))),
                execution, new RecordingEvents());

        assertThat(run.status()).isEqualTo(RunStatus.FAILED);
        assertThat(execution.contexts).hasSize(1);
    }

    private static OrchestrationRequest request(StrategyId strategyId) {
        return new OrchestrationRequest(TENANT, "session-1", "def-1", 2, strategyId, "split this task");
    }

    private static final class RecordingExecution implements SubAgentExecutionPort {

        private final List<String> dispatched = new ArrayList<>();
        private final List<Map<String, Object>> contexts = new ArrayList<>();
        private boolean timedOut;
        private boolean emptyOutput;

        @Override
        public String dispatch(SubTaskSpec spec) {
            String taskId = "task-" + (dispatched.size() + 1);
            dispatched.add(taskId);
            contexts.add(spec.context());
            return taskId;
        }

        @Override
        public SubTaskOutcome awaitResult(String taskId, SubTaskSpec spec) {
            String output = emptyOutput ? "" : spec.instruction();
            return new SubTaskOutcome(taskId, output, timedOut, false);
        }

        @Override
        public boolean cancel(String taskId) {
            return true;
        }
    }

    private static final class RecordingEvents implements com.example.border.map.domain.orchestration.OrchestrationEventWriter {

        private final List<SessionEventType> types = new ArrayList<>();

        @Override
        public void append(TenantId tenantId, String sessionId, SessionEventType type, String content) {
            types.add(type);
        }
    }
}
