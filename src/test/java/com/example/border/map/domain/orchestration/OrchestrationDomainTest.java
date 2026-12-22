// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\domain\orchestration\OrchestrationDomainTest.java
package com.example.border.map.domain.orchestration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.border.map.domain.session.SessionEventType;
import com.example.border.map.domain.shared.TenantId;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Task 1: 编排领域类型与端口的构造不变量。 */
@DisplayName("编排领域模型")
class OrchestrationDomainTest {

    private static final TenantId TENANT = new TenantId("tenant-a");
    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");

    @Test
    @DisplayName("子任务规约拒绝空白指令和非正超时")
    void subTaskSpecRejectsBlankInstructionAndNonPositiveTimeout() {
        assertThatThrownBy(() -> new SubTaskSpec("  ", Map.of("key", "value"), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SubTaskSpec("instruction", Map.of(), Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("子任务规约冻结上下文映射")
    void subTaskSpecFreezesContext() {
        java.util.Map<String, Object> context = new java.util.HashMap<>();
        context.put("key", "value");
        SubTaskSpec spec = new SubTaskSpec("instruction", context, Duration.ofSeconds(1));

        context.put("key", "mutated");

        assertThat(spec.context()).containsEntry("key", "value");
    }

    @Test
    @DisplayName("编排请求绑定租户、会话与版本")
    void requestBindsTenantSessionAndVersion() {
        OrchestrationRequest request = new OrchestrationRequest(
                TENANT, "session-1", "def-1", 2, StrategyId.SEQUENTIAL, "split this task");

        assertThat(request.tenantId()).isEqualTo(TENANT);
        assertThat(request.sessionId()).isEqualTo("session-1");
        assertThat(request.versionNumber()).isEqualTo(2);
        assertThat(request.strategyId()).isEqualTo(StrategyId.SEQUENTIAL);
    }

    @Test
    @DisplayName("运行聚合结果按参与任务顺序汇总")
    void runAggregatesOutcomesInOrder() {
        OrchestrationRun run = new OrchestrationRun(
                "run-1", TENANT, "session-1", StrategyId.PARALLEL, RunStatus.COMPLETED,
                java.util.List.of(
                        new SubTaskOutcome("task-1", "first", false, false),
                        new SubTaskOutcome("task-2", "second", false, false)),
                "first\nsecond", NOW);

        assertThat(run.status()).isEqualTo(RunStatus.COMPLETED);
        assertThat(run.outcomes()).extracting(SubTaskOutcome::taskId).containsExactly("task-1", "task-2");
        assertThat(run.aggregatedOutput()).isEqualTo("first\nsecond");
    }

    @Test
    @DisplayName("编排事件类型已进入会话事件枚举")
    void orchestrationEventTypesAreAvailable() {
        assertThat(SessionEventType.valueOf("SUBTASK_DISPATCHED")).isNotNull();
        assertThat(SessionEventType.valueOf("SUBTASK_COMPLETED")).isNotNull();
        assertThat(SessionEventType.valueOf("SUBTASK_TIMED_OUT")).isNotNull();
        assertThat(SessionEventType.valueOf("SUBTASK_CANCELLED")).isNotNull();
        assertThat(SessionEventType.valueOf("HANDOFF_RECORDED")).isNotNull();
        assertThat(SessionEventType.valueOf("RUN_AGGREGATED")).isNotNull();
    }
}
