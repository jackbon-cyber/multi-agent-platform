// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\infrastructure\session\AgentSessionRepositoryContractTest.java
package com.example.border.map.infrastructure.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.session.AgentSession;
import com.example.border.map.domain.session.AgentSessionRepository;
import com.example.border.map.domain.session.SessionEvent;
import com.example.border.map.domain.session.SessionEventType;
import com.example.border.map.domain.session.SessionState;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 会话仓储的共享契约：内存实现必须满足，JDBC 实现也必须满足。 */
@DisplayName("智能体会话仓储契约（内存实现）")
class AgentSessionRepositoryContractTest {

    private static final TenantId TENANT_A = new TenantId("tenant-a");
    private static final TenantId TENANT_B = new TenantId("tenant-b");
    private static final Instant NOW = Instant.parse("2026-12-20T00:00:00Z");

    @Test
    @DisplayName("会话按租户隔离，跨租户读取为空")
    void sessionIsTenantScoped() {
        AgentSessionRepository repository = newRepository();
        AgentSession session = repository.save(session("session-1", TENANT_A));

        assertThat(repository.findById(TENANT_A, session.id())).isPresent();
        assertThat(repository.findById(TENANT_B, session.id())).isEmpty();
    }

    @Test
    @DisplayName("保存会话后状态和版本绑定保持不变")
    void savePreservesStateAndVersion() {
        AgentSessionRepository repository = newRepository();
        AgentSession saved = repository.save(session("session-2", TENANT_A));

        assertThat(saved.state()).isEqualTo(SessionState.ACTIVE);
        assertThat(saved.definitionId()).isEqualTo("def-1");
        assertThat(saved.versionNumber()).isEqualTo(2);
        assertThat(repository.findById(TENANT_A, saved.id())).contains(saved);
    }

    @Test
    @DisplayName("事件序号严格递增，内容按序返回")
    void eventsKeepOrderAndSequence() {
        AgentSessionRepository repository = newRepository();
        repository.save(session("session-3", TENANT_A));
        repository.appendEvent(TENANT_A, "session-3", SessionEventType.USER_MESSAGE, "first");
        repository.appendEvent(TENANT_A, "session-3", SessionEventType.ASSISTANT_MESSAGE, "second");
        repository.appendEvent(TENANT_A, "session-3", SessionEventType.USER_MESSAGE, "third");

        assertThat(repository.events(TENANT_A, "session-3"))
                .extracting(SessionEvent::sequence)
                .containsExactly(1L, 2L, 3L);
        assertThat(repository.events(TENANT_A, "session-3"))
                .extracting(SessionEvent::content)
                .containsExactly("first", "second", "third");
    }

    @Test
    @DisplayName("同一实例内事件序号持续递增")
    void eventSequenceKeepsIncreasing() {
        AgentSessionRepository repository = newRepository();
        repository.save(session("session-4", TENANT_A));
        repository.appendEvent(TENANT_A, "session-4", SessionEventType.USER_MESSAGE, "first");
        repository.appendEvent(TENANT_A, "session-4", SessionEventType.ASSISTANT_MESSAGE, "second");

        SessionEvent appended = repository.appendEvent(
                TENANT_A, "session-4", SessionEventType.USER_MESSAGE, "third");
        assertThat(appended.sequence()).isEqualTo(3L);
        assertThat(repository.events(TENANT_A, "session-4"))
                .extracting(SessionEvent::sequence)
                .containsExactly(1L, 2L, 3L);
    }

    @Test
    @DisplayName("跨租户追加事件与读取事件均被拒绝")
    void eventsAreTenantScoped() {
        AgentSessionRepository repository = newRepository();
        repository.save(session("session-5", TENANT_A));

        assertThatThrownBy(() -> repository.appendEvent(
                TENANT_B, "session-5", SessionEventType.USER_MESSAGE, "intrusion"))
                .isInstanceOf(PlatformException.class)
                .extracting(exception -> ((PlatformException) exception).errorCode())
                .isEqualTo(ErrorCode.SESSION_NOT_FOUND);
        assertThat(repository.events(TENANT_B, "session-5")).isEmpty();
    }

    private static AgentSessionRepository newRepository() {
        return new InMemoryAgentSessionRepository(Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static AgentSession session(String id, TenantId tenantId) {
        return new AgentSession(id, tenantId, "def-1", 2, NOW, SessionState.ACTIVE);
    }
}
