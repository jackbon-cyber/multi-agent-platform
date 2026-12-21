// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\persistence\RestartDurabilityTest.java
package com.example.border.map.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.border.map.domain.registry.AgentDefinition;
import com.example.border.map.domain.registry.AgentVersion;
import com.example.border.map.domain.session.AgentSession;
import com.example.border.map.domain.session.SessionEvent;
import com.example.border.map.domain.session.SessionEventType;
import com.example.border.map.domain.session.SessionState;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.infrastructure.registry.JdbcAgentDefinitionRepository;
import com.example.border.map.infrastructure.session.JdbcAgentSessionRepository;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * 重启持久化验证：新建仓储实例（等价进程重启后重新装配）仍能读到全部数据，事件序号不重置。
 *
 * <p>使用真实 PostgreSQL 与 Flyway V1 迁移脚本；设置 {@code MAP_TEST_DB_URL} 后运行。</p>
 */
@EnabledIfEnvironmentVariable(named = "MAP_TEST_DB_URL", matches = "jdbc:.*")
@DisplayName("持久化重启不丢数据")
class RestartDurabilityTest {

    private static final TenantId TENANT = new TenantId("tenant-a");
    private static final Instant NOW = Instant.parse("2026-12-20T00:00:00Z");
    private static final String MIGRATION_PATH =
            "src/main/resources/db/platform-migration/V1__create_agent_tables.sql";

    private static JdbcTemplate jdbcTemplate;

    @BeforeAll
    static void prepareDatabase() throws Exception {
        String url = System.getenv("MAP_TEST_DB_URL");
        String username = System.getenv().getOrDefault("MAP_TEST_DB_USER", "map");
        String password = System.getenv().getOrDefault("MAP_TEST_DB_PASSWORD", "map");
        jdbcTemplate = new JdbcTemplate(new DriverManagerDataSource(url, username, password));
        try (Connection connection = DriverManager.getConnection(url, username, password);
             Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE IF EXISTS session_event");
            statement.execute("DROP TABLE IF EXISTS agent_session");
            statement.execute("DROP TABLE IF EXISTS agent_version");
            statement.execute("DROP TABLE IF EXISTS agent_definition");
            String sql = java.nio.file.Files.readString(
                    java.nio.file.Path.of(MIGRATION_PATH), StandardCharsets.UTF_8);
            for (String command : sql.split(";")) {
                if (!command.isBlank()) {
                    statement.execute(command);
                }
            }
        }
    }

    @AfterAll
    static void cleanDatabase() {
        jdbcTemplate.execute("DELETE FROM session_event");
        jdbcTemplate.execute("DELETE FROM agent_session");
        jdbcTemplate.execute("DELETE FROM agent_version");
        jdbcTemplate.execute("DELETE FROM agent_definition");
    }

    @Test
    @DisplayName("定义、版本、会话和事件在新仓储实例中保持完整")
    void dataSurvivesANewRepositoryInstance() {
        JdbcAgentDefinitionRepository definitions = new JdbcAgentDefinitionRepository(jdbcTemplate);
        JdbcAgentSessionRepository sessions =
                new JdbcAgentSessionRepository(jdbcTemplate, Clock.fixed(NOW, ZoneOffset.UTC));

        definitions.save(new AgentDefinition("def-1", TENANT, "reviewer", "review code", NOW, NOW));
        definitions.saveVersion(new AgentVersion("version-1", "def-1", TENANT, 1, "be strict", NOW));
        sessions.save(new AgentSession("session-1", TENANT, "def-1", 1, NOW, SessionState.ACTIVE));
        sessions.appendEvent(TENANT, "session-1", SessionEventType.SESSION_CREATED, "created");
        sessions.appendEvent(TENANT, "session-1", SessionEventType.USER_MESSAGE, "first");
        sessions.appendEvent(TENANT, "session-1", SessionEventType.ASSISTANT_MESSAGE, "reply");

        // 模拟进程重启：丢弃旧仓储实例，用同一个数据库重新构造。
        JdbcAgentDefinitionRepository restartedDefinitions = new JdbcAgentDefinitionRepository(jdbcTemplate);
        JdbcAgentSessionRepository restartedSessions =
                new JdbcAgentSessionRepository(jdbcTemplate, Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(restartedDefinitions.findById(TENANT, "def-1")).isPresent();
        assertThat(restartedDefinitions.findVersion(TENANT, "def-1", 1))
                .get()
                .extracting(AgentVersion::instruction)
                .isEqualTo("be strict");
        assertThat(restartedSessions.findById(TENANT, "session-1"))
                .get()
                .extracting(AgentSession::state)
                .isEqualTo(SessionState.ACTIVE);
        assertThat(restartedSessions.events(TENANT, "session-1"))
                .extracting(SessionEvent::sequence)
                .containsExactly(1L, 2L, 3L);
        SessionEvent appended = restartedSessions.appendEvent(
                TENANT, "session-1", SessionEventType.USER_MESSAGE, "after restart");
        assertThat(appended.sequence()).isEqualTo(4L);
    }
}
