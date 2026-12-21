// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\infrastructure\registry\JdbcAgentDefinitionRepositoryContractTest.java
package com.example.border.map.infrastructure.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.registry.AgentDefinition;
import com.example.border.map.domain.registry.AgentDefinitionRepository;
import com.example.border.map.domain.registry.AgentVersion;
import com.example.border.map.domain.shared.PageResult;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * JDBC 定义仓储的契约测试，仅在 Docker 可用且显式 opt-in 时运行。
 *
 * <p>使用 {@code MAP_TESTCONTAINERS=true mvn -Dtest=JdbcAgentDefinitionRepositoryContractTest test} 运行。
 * 单独成类是为了避免 Testcontainers 的类初始化在默认测试里探测 Docker —— 当前环境的
 * Docker 客户端存在但 daemon 不可用，混在一起会让所有测试都启动失败。</p>
 */
@EnabledIfEnvironmentVariable(named = "MAP_TESTCONTAINERS", matches = "true")
@DisplayName("智能体定义仓储契约（JDBC 实现）")
class JdbcAgentDefinitionRepositoryContractTest {

    private static final TenantId TENANT_A = new TenantId("tenant-a");
    private static final TenantId TENANT_B = new TenantId("tenant-b");
    private static final Instant NOW = Instant.parse("2026-12-20T00:00:00Z");
    private static final int PAGE_SIZE = 2;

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
        jdbcTemplate.execute("DROP TABLE IF EXISTS agent_version");
        jdbcTemplate.execute("DROP TABLE IF EXISTS agent_definition");
        jdbcTemplate.execute("""
                CREATE TABLE agent_definition (
                    id           VARCHAR(64)  PRIMARY KEY,
                    tenant_id    VARCHAR(64)  NOT NULL,
                    name         VARCHAR(200) NOT NULL,
                    description  VARCHAR(2000),
                    created_at   TIMESTAMPTZ  NOT NULL,
                    updated_at   TIMESTAMPTZ  NOT NULL,
                    CONSTRAINT uq_agent_definition_tenant_name UNIQUE (tenant_id, name)
                )
                """);
        jdbcTemplate.execute("CREATE INDEX idx_agent_definition_tenant ON agent_definition (tenant_id, id)");
        jdbcTemplate.execute("""
                CREATE TABLE agent_version (
                    definition_id  VARCHAR(64)  NOT NULL REFERENCES agent_definition (id),
                    tenant_id      VARCHAR(64)  NOT NULL,
                    version_number INTEGER      NOT NULL,
                    instruction    TEXT         NOT NULL,
                    created_at     TIMESTAMPTZ  NOT NULL,
                    PRIMARY KEY (definition_id, version_number)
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
        jdbcTemplate.execute("DELETE FROM agent_version");
        jdbcTemplate.execute("DELETE FROM agent_definition");
    }

    private AgentDefinitionRepository newRepository() {
        return new JdbcAgentDefinitionRepository(jdbcTemplate);
    }

    @Test
    @DisplayName("定义按租户隔离")
    void definitionIsTenantScoped() {
        AgentDefinitionRepository repository = newRepository();
        AgentDefinition saved = repository.save(definition("def-1", TENANT_A, "alpha"));

        assertThat(repository.findById(TENANT_B, saved.id())).isEmpty();
        assertThat(repository.findById(TENANT_A, saved.id())).isPresent();
    }

    @Test
    @DisplayName("同租户重名被拒绝并映射为平台错误码")
    void duplicateNameInSameTenantIsRejected() {
        AgentDefinitionRepository repository = newRepository();
        repository.save(definition("def-1", TENANT_A, "alpha"));

        assertThatThrownBy(() -> repository.save(definition("def-2", TENANT_A, "alpha")))
                .isInstanceOf(PlatformException.class)
                .extracting(exception -> ((PlatformException) exception).errorCode())
                .isEqualTo(ErrorCode.DUPLICATE_AGENT_NAME);
    }

    @Test
    @DisplayName("版本不可变：同号二次写入失败且旧内容不变")
    void versionIsImmutable() {
        AgentDefinitionRepository repository = newRepository();
        repository.save(definition("def-1", TENANT_A, "alpha"));
        repository.saveVersion(version("v-1", "def-1", TENANT_A, 1, "instruction v1"));

        assertThatThrownBy(() -> repository.saveVersion(
                version("v-2", "def-1", TENANT_A, 1, "instruction v2")))
                .isInstanceOf(IllegalStateException.class);

        assertThat(repository.findVersion(TENANT_A, "def-1", 1).orElseThrow().instruction())
                .isEqualTo("instruction v1");
    }

    @Test
    @DisplayName("游标按租户编码，分页不重不漏")
    void cursorPaginationIsTenantScopedAndComplete() {
        AgentDefinitionRepository repository = newRepository();
        List<String> expected = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            String id = "def-" + index;
            expected.add(id);
            repository.save(definition(id, TENANT_A, "alpha-" + index));
        }
        repository.save(definition("other-1", TENANT_B, "beta-1"));

        List<String> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            PageResult<AgentDefinition> page = repository.list(TENANT_A, cursor, PAGE_SIZE);
            List<String> pageIds = page.items().stream().map(AgentDefinition::id).toList();
            assertThat(pageIds).containsExactlyElementsOf(
                    expected.subList(seen.size(), seen.size() + pageIds.size()));
            if (cursor != null) {
                assertThat(cursor).isEqualTo(
                        AgentDefinitionRepositoryContractTest.encodeCursor(TENANT_A, expected.get(seen.size() - 1)));
            }
            pageIds.forEach(seen::add);
            cursor = page.nextCursor();
            pages++;
        } while (cursor != null && pages < 100);

        assertThat(seen).containsExactlyElementsOf(expected);
    }

    private static AgentDefinition definition(String id, TenantId tenantId, String name) {
        return new AgentDefinition(id, tenantId, name, "description of " + name, NOW, NOW);
    }

    private static AgentVersion version(String id, String definitionId, TenantId tenantId,
                                        int versionNumber, String instruction) {
        return new AgentVersion(id, definitionId, tenantId, versionNumber, instruction, NOW);
    }
}
