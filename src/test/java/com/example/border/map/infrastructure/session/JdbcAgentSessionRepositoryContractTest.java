// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\infrastructure\session\JdbcAgentSessionRepositoryContractTest.java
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
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

/** JDBC 会话仓储契约，显式 opt-in 后才启动 Testcontainers。 */
@EnabledIfEnvironmentVariable(named = "MAP_TESTCONTAINERS", matches = "true")
@DisplayName("智能体会话仓储契约（JDBC 实现）")
class JdbcAgentSessionRepositoryContractTest {

    private static final TenantId TENANT_A = new TenantId("tenant-a");
    private static final TenantId TENANT_B = new TenantId("tenant-b");
    private static final Instant NOW = Instant.parse("2026-12-20T00:00:00Z");

    private static PostgreSQLContainer<?> postgres;
    private static JdbcTemplate jdbcTemplate;

    @BeforeAll
    static void startPostgres() {
        String externalUrl = System.getenv("MAP_TEST_DB_URL");
        String url;
        String username;
        String password;
        if (externalUrl != null && !externalUrl.isBlank()) {
            // 本机 Testcontainers 无法探测 Docker Desktop 时使用外部已启动的 PostgreSQL。
            url = externalUrl;
            username = System.getenv().getOrDefault("MAP_TEST_DB_USER", "map");
            password = System.getenv().getOrDefault("MAP_TEST_DB_PASSWORD", "map");
        } else {
            postgres = new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("map_contract")
                    .withUsername("map")
                    .withPassword("map");
            postgres.start();
            url = postgres.getJdbcUrl();
            username = postgres.getUsername();
            password = postgres.getPassword();
        }
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, username, password);
        jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.execute("DROP TABLE IF EXISTS session_event");
        jdbcTemplate.execute("DROP TABLE IF EXISTS agent_session");
        jdbcTemplate.execute("""
                CREATE TABLE agent_session (
                    id             VARCHAR(64) PRIMARY KEY,
                    tenant_id      VARCHAR(64) NOT NULL,
                    definition_id  VARCHAR(64) NOT NULL,
                    version_number INTEGER     NOT NULL,
                    state          VARCHAR(32) NOT NULL,
                    created_at     TIMESTAMPTZ NOT NULL
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE session_event (
                    session_id VARCHAR(64) NOT NULL REFERENCES agent_session (id),
                    sequence   BIGINT      NOT NULL,
                    type       VARCHAR(32) NOT NULL,
                    content    TEXT        NOT NULL,
                    created_at TIMESTAMPTZ NOT NULL,
                    PRIMARY KEY (session_id, sequence)
                )
                """);
    }

    @AfterAll
    static void stopPostgres() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    @BeforeEach
    void cleanTables() {
        jdbcTemplate.execute("DELETE FROM session_event");
        jdbcTemplate.execute("DELETE FROM agent_session");
    }

    @Test
    @DisplayName("会话按租户隔离，跨租户读取为空")
    void sessionIsTenantScoped() {
        AgentSessionRepository repository = newRepository();
        repository.save(session("session-1", TENANT_A));

        assertThat(repository.findById(TENANT_A, "session-1")).isPresent();
        assertThat(repository.findById(TENANT_B, "session-1")).isEmpty();
    }

    @Test
    @DisplayName("保存会话后状态和版本绑定保持不变")
    void savePreservesStateAndVersion() {
        AgentSessionRepository repository = newRepository();
        AgentSession saved = repository.save(session("session-2", TENANT_A));

        assertThat(saved.state()).isEqualTo(SessionState.ACTIVE);
        assertThat(saved.versionNumber()).isEqualTo(2);
        assertThat(repository.findById(TENANT_A, saved.id())).contains(saved);
    }

    @Test
    @DisplayName("事件序号严格递增且新实例读取后继续递增")
    void eventsSurviveNewRepositoryInstance() {
        AgentSessionRepository first = newRepository();
        first.save(session("session-3", TENANT_A));
        first.appendEvent(TENANT_A, "session-3", SessionEventType.USER_MESSAGE, "first");
        first.appendEvent(TENANT_A, "session-3", SessionEventType.ASSISTANT_MESSAGE, "second");

        AgentSessionRepository restarted = newRepository();
        assertThat(restarted.events(TENANT_A, "session-3"))
                .extracting(SessionEvent::content)
                .containsExactly("first", "second");
        SessionEvent appended = restarted.appendEvent(
                TENANT_A, "session-3", SessionEventType.USER_MESSAGE, "third");
        assertThat(appended.sequence()).isEqualTo(3L);
        assertThat(restarted.events(TENANT_A, "session-3"))
                .extracting(SessionEvent::sequence)
                .containsExactly(1L, 2L, 3L);
    }

    @Test
    @DisplayName("跨租户追加事件与读取事件均被拒绝")
    void eventsAreTenantScoped() {
        AgentSessionRepository repository = newRepository();
        repository.save(session("session-4", TENANT_A));

        assertThatThrownBy(() -> repository.appendEvent(
                TENANT_B, "session-4", SessionEventType.USER_MESSAGE, "intrusion"))
                .isInstanceOf(PlatformException.class)
                .extracting(exception -> ((PlatformException) exception).errorCode())
                .isEqualTo(ErrorCode.SESSION_NOT_FOUND);
        assertThat(repository.events(TENANT_B, "session-4")).isEmpty();
    }

    private static AgentSessionRepository newRepository() {
        return new JdbcAgentSessionRepository(jdbcTemplate, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static AgentSession session(String id, TenantId tenantId) {
        return new AgentSession(id, tenantId, "def-1", 2, NOW, SessionState.ACTIVE);
    }
}
