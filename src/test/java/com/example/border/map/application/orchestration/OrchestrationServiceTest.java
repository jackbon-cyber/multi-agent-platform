// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\application\orchestration\OrchestrationServiceTest.java
package com.example.border.map.application.orchestration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.border.map.application.error.PlatformException;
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
import com.example.border.map.domain.session.SessionEventType;
import com.example.border.map.domain.session.SessionState;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Task 4: 编排应用服务的租户校验、策略路由与执行。 */
@DisplayName("编排应用服务")
class OrchestrationServiceTest {

    private static final TenantId TENANT = new TenantId("tenant-a");
    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");

    @Test
    @DisplayName("按请求中的策略标识路由并汇合")
    void routesToRequestedStrategy() {
        FakeSessionRepository sessions = new FakeSessionRepository();
        Map<StrategyId, OrchestrationStrategy> strategies = new EnumMap<>(StrategyId.class);
        strategies.put(StrategyId.PARALLEL, new StubStrategy(StrategyId.PARALLEL));

        OrchestrationService service = new OrchestrationService(
                sessions, new FakeDefinitions(), strategies, new NoopExecution(), new FakeEventWriter(sessions));

        OrchestrationRun run = service.run(new OrchestrationRequest(
                TENANT, "session-1", "def-1", 2, StrategyId.PARALLEL, "line-1\nline-2"));

        assertThat(run.status()).isEqualTo(RunStatus.COMPLETED);
        assertThat(run.strategyId()).isEqualTo(StrategyId.PARALLEL);
        assertThat(sessions.events).contains(SessionEventType.RUN_AGGREGATED);
    }

    @Test
    @DisplayName("未知策略标识返回校验失败")
    void unknownStrategyIsRejected() {
        FakeSessionRepository sessions = new FakeSessionRepository();
        OrchestrationService service = new OrchestrationService(
                sessions, new FakeDefinitions(), new EnumMap<>(StrategyId.class),
                new NoopExecution(), new FakeEventWriter(sessions));

        assertThatThrownBy(() -> service.run(new OrchestrationRequest(
                TENANT, "session-1", "def-1", 2, StrategyId.SEQUENTIAL, "task")))
                .isInstanceOf(PlatformException.class)
                .extracting(exception -> ((PlatformException) exception).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    @Test
    @DisplayName("跨租户会话不可见")
    void foreignTenantSessionIsRejected() {
        Map<StrategyId, OrchestrationStrategy> strategies = new EnumMap<>(StrategyId.class);
        strategies.put(StrategyId.SEQUENTIAL, new StubStrategy(StrategyId.SEQUENTIAL));
        FakeSessionRepository sessions = new FakeSessionRepository();
        OrchestrationService service = new OrchestrationService(
                sessions, new FakeDefinitions(), strategies, new NoopExecution(), new FakeEventWriter(sessions));

        assertThatThrownBy(() -> service.run(new OrchestrationRequest(
                new TenantId("tenant-b"), "session-1", "def-1", 2, StrategyId.SEQUENTIAL, "task")))
                .isInstanceOf(PlatformException.class)
                .extracting(exception -> ((PlatformException) exception).errorCode())
                .isEqualTo(ErrorCode.SESSION_NOT_FOUND);
    }

    @Test
    @DisplayName("输入按行分解为有序子任务")
    void decomposesInputByLines() {
        FixedSubTaskDecomposition decomposition = new FixedSubTaskDecomposition(
                Duration.ofSeconds(30), 8);

        List<SubTaskSpec> tasks = decomposition.decompose("first\n second \nthird");

        assertThat(tasks).extracting(SubTaskSpec::instruction).containsExactly("first", "second", "third");
        assertThat(tasks).allSatisfy(task -> assertThat(task.timeout()).isEqualTo(Duration.ofSeconds(30)));
    }

    @Test
    @DisplayName("输入为空时拒绝分解")
    void rejectsBlankInput() {
        FixedSubTaskDecomposition decomposition = new FixedSubTaskDecomposition(Duration.ofSeconds(30), 8);

        assertThatThrownBy(() -> decomposition.decompose("  \n  "))
                .isInstanceOf(PlatformException.class)
                .extracting(exception -> ((PlatformException) exception).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    private static final class StubStrategy implements OrchestrationStrategy {

        private final StrategyId id;

        private StubStrategy(StrategyId id) {
            this.id = id;
        }

        @Override
        public StrategyId strategyId() {
            return id;
        }

        @Override
        public OrchestrationRun execute(OrchestrationRequest request, List<SubTaskSpec> subTasks,
                                        SubAgentExecutionPort execution,
                                        com.example.border.map.domain.orchestration.OrchestrationEventWriter writer) {
            writer.append(request.tenantId(), request.sessionId(), SessionEventType.RUN_AGGREGATED, "done");
            return new OrchestrationRun("run-1", request.tenantId(), request.sessionId(), id,
                    RunStatus.COMPLETED,
                    subTasks.stream().map(task -> new SubTaskOutcome("task", task.instruction(), false, false)).toList(),
                    "done", NOW);
        }
    }

    private static final class FakeDefinitions
            implements com.example.border.map.domain.registry.AgentDefinitionRepository {

        @Override
        public com.example.border.map.domain.registry.AgentDefinition save(
                com.example.border.map.domain.registry.AgentDefinition definition) {
            return definition;
        }

        @Override
        public java.util.Optional<com.example.border.map.domain.registry.AgentDefinition> findById(
                TenantId tenantId, String id) {
            return java.util.Optional.empty();
        }

        @Override
        public java.util.Optional<com.example.border.map.domain.registry.AgentDefinition> findByName(
                TenantId tenantId, String name) {
            return java.util.Optional.empty();
        }

        @Override
        public com.example.border.map.domain.shared.PageResult<com.example.border.map.domain.registry.AgentDefinition>
                list(TenantId tenantId, String cursor, int pageSize) {
            return new com.example.border.map.domain.shared.PageResult<>(java.util.List.of(), null);
        }

        @Override
        public com.example.border.map.domain.registry.AgentVersion saveVersion(
                com.example.border.map.domain.registry.AgentVersion version) {
            return version;
        }

        @Override
        public java.util.Optional<com.example.border.map.domain.registry.AgentVersion> findVersion(
                TenantId tenantId, String definitionId, int versionNumber) {
            return java.util.Optional.of(new com.example.border.map.domain.registry.AgentVersion(
                    "version-1", definitionId, tenantId, versionNumber, "instruction", NOW));
        }

        @Override
        public int nextVersionNumber(TenantId tenantId, String definitionId) {
            return 2;
        }
    }

    private static final class FakeEventWriter
            implements com.example.border.map.domain.orchestration.OrchestrationEventWriter {

        private final FakeSessionRepository sessions;

        private FakeEventWriter(FakeSessionRepository sessions) {
            this.sessions = sessions;
        }

        @Override
        public void append(TenantId tenantId, String sessionId, SessionEventType type, String content) {
            sessions.appendEvent(tenantId, sessionId, type, content);
        }
    }

    private static final class NoopExecution implements SubAgentExecutionPort {

        @Override
        public String dispatch(SubTaskSpec spec) {
            return "task";
        }

        @Override
        public SubTaskOutcome awaitResult(String taskId, SubTaskSpec spec) {
            return new SubTaskOutcome(taskId, spec.instruction(), false, false);
        }

        @Override
        public boolean cancel(String taskId) {
            return true;
        }
    }

    private static final class FakeSessionRepository implements AgentSessionRepository {

        private final List<SessionEventType> events = new ArrayList<>();

        @Override
        public AgentSession save(AgentSession session) {
            return session;
        }

        @Override
        public Optional<AgentSession> findById(TenantId tenantId, String id) {
            if (!tenantId.value().equals(TENANT.value()) || !id.equals("session-1")) {
                return Optional.empty();
            }
            return Optional.of(new AgentSession(id, tenantId, "def-1", 2, NOW, SessionState.ACTIVE));
        }

        @Override
        public com.example.border.map.domain.session.SessionEvent appendEvent(
                TenantId tenantId, String sessionId, SessionEventType type, String content) {
            events.add(type);
            return new com.example.border.map.domain.session.SessionEvent(1, type, content, NOW);
        }

        @Override
        public List<com.example.border.map.domain.session.SessionEvent> events(TenantId tenantId, String sessionId) {
            return List.of();
        }
    }
}
