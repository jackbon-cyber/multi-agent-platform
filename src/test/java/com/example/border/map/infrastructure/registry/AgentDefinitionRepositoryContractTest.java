// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\infrastructure\registry\AgentDefinitionRepositoryContractTest.java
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
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * 定义与版本仓储的共享契约测试。
 *
 * <p>同一套断言分别跑内存实现与 JDBC 实现：只有两条分支都通过，才能说换存储没有破坏
 * 租户隔离、版本不可变与游标分页这些对外承诺。游标在这里显式断言为与内存实现相同的
 * Base64URL 编码，避免两套实现各自"合法"却无法混用。</p>
 */
@DisplayName("智能体定义仓储契约")
class AgentDefinitionRepositoryContractTest {

    private static final TenantId TENANT_A = new TenantId("tenant-a");
    private static final TenantId TENANT_B = new TenantId("tenant-b");
    private static final Instant NOW = Instant.parse("2026-12-20T00:00:00Z");
    private static final int PAGE_SIZE = 2;

    private static PostgreSQLContainer<?> postgres;
    private static JdbcTemplate jdbcTemplate;

    private AgentDefinitionRepository repository;

    @BeforeAll
    static void startPostgres() {
        postgres = new PostgreSQLContainer<>("postgres:16-alpine")
                .withDatabaseName("map_contract")
                .withUsername("map")
                .withPassword("map");
        postgres.start();
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        jdbcTemplate = new JdbcTemplate(dataSource);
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

    /**
     * 每个用例使用干净的存储，避免参数化分支之间互相污染。
     *
     * <p>这里不跑 Flyway：契约测试只关心仓储 SQL 与端口语义，表结构与迁移脚本由
     * Task 3 的迁移测试负责；但本测试建表语句与迁移脚本保持一致。</p>
     */
    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM agent_version");
        jdbcTemplate.execute("DELETE FROM agent_definition");
    }

    /**
     * 必须是实例方法：JUnit 为每个参数化调用创建新测试实例，
     * 因此每次都会得到全新的内存仓储；PostgreSQL 容器只启动一次。
     */
    private Stream<Arguments> implementations() {
        return Stream.of(
                Arguments.of("in-memory", new InMemoryAgentDefinitionRepository()),
                Arguments.of("jdbc", new JdbcAgentDefinitionRepository(jdbcTemplate))
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("implementations")
    @DisplayName("定义按租户隔离")
    void definitionIsTenantScoped(String adapterName, AgentDefinitionRepository repository) {
        AgentDefinition saved = repository.save(definition("def-1", TENANT_A, "alpha"));

        assertThat(repository.findById(TENANT_B, saved.id())).isEmpty();
        assertThat(repository.findById(TENANT_A, saved.id())).isPresent();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("implementations")
    @DisplayName("同租户重名被拒绝并映射为平台错误码")
    void duplicateNameInSameTenantIsRejected(String adapterName, AgentDefinitionRepository repository) {
        repository.save(definition("def-1", TENANT_A, "alpha"));

        assertThatThrownBy(() -> repository.save(definition("def-2", TENANT_A, "alpha")))
                .isInstanceOf(PlatformException.class)
                .extracting(exception -> ((PlatformException) exception).errorCode())
                .isEqualTo(ErrorCode.DUPLICATE_AGENT_NAME);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("implementations")
    @DisplayName("不同租户允许同名定义")
    void duplicateNameInOtherTenantIsAllowed(String adapterName, AgentDefinitionRepository repository) {
        repository.save(definition("def-1", TENANT_A, "alpha"));

        assertThat(repository.save(definition("def-2", TENANT_B, "alpha")).id()).isEqualTo("def-2");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("implementations")
    @DisplayName("版本不可变：同号二次写入失败且旧内容不变")
    void versionIsImmutable(String adapterName, AgentDefinitionRepository repository) {
        repository.save(definition("def-1", TENANT_A, "alpha"));
        AgentVersion first = version("v-1", "def-1", TENANT_A, 1, "instruction v1");
        repository.saveVersion(first);

        assertThatThrownBy(() -> repository.saveVersion(
                version("v-2", "def-1", TENANT_A, 1, "instruction v2")))
                .isInstanceOf(IllegalStateException.class);

        assertThat(repository.findVersion(TENANT_A, "def-1", 1).orElseThrow().instruction())
                .isEqualTo("instruction v1");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("implementations")
    @DisplayName("版本号单调递增且跨租户读版本不可见")
    void versionNumbersIncreaseAndStayTenantScoped(String adapterName, AgentDefinitionRepository repository) {
        repository.save(definition("def-1", TENANT_A, "alpha"));
        assertThat(repository.nextVersionNumber(TENANT_A, "def-1")).isEqualTo(1);
        repository.saveVersion(version("v-1", "def-1", TENANT_A, 1, "instruction v1"));
        assertThat(repository.nextVersionNumber(TENANT_A, "def-1")).isEqualTo(2);
        repository.saveVersion(version("v-2", "def-1", TENANT_A, 2, "instruction v2"));

        assertThat(repository.findVersion(TENANT_B, "def-1", 1)).isEmpty();
        assertThat(repository.findVersion(TENANT_A, "def-1", 2).orElseThrow().instruction())
                .isEqualTo("instruction v2");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("implementations")
    @DisplayName("游标按租户编码，分页不重不漏")
    void cursorPaginationIsTenantScopedAndComplete(String adapterName, AgentDefinitionRepository repository) {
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
            assertThat(page.items()).hasSizeLessThanOrEqualTo(PAGE_SIZE);
            List<String> pageIds = page.items().stream().map(AgentDefinition::id).toList();
            assertThat(pageIds).as("新一页必须严格接在上一页之后")
                    .containsExactlyElementsOf(expected.subList(seen.size(), seen.size() + pageIds.size()));
            if (cursor != null) {
                assertThat(cursor).as("游标编码必须与内存实现一致")
                        .isEqualTo(encodeCursor(TENANT_A, expected.get(seen.size() - 1)));
            }
            pageIds.forEach(seen::add);
            cursor = page.nextCursor();
            pages++;
        } while (cursor != null && pages < 100);

        assertThat(seen).containsExactlyElementsOf(expected);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("implementations")
    @DisplayName("其他租户的游标被拒绝")
    void cursorFromOtherTenantIsRejected(String adapterName, AgentDefinitionRepository repository) {
        repository.save(definition("def-1", TENANT_A, "alpha"));

        String foreignCursor = encodeCursor(TENANT_B, "def-1");
        assertThatThrownBy(() -> repository.list(TENANT_A, foreignCursor, PAGE_SIZE))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static AgentDefinition definition(String id, TenantId tenantId, String name) {
        return new AgentDefinition(id, tenantId, name, "description of " + name, NOW, NOW);
    }

    private static AgentVersion version(String id, String definitionId, TenantId tenantId,
                                        int versionNumber, String instruction) {
        return new AgentVersion(id, definitionId, tenantId, versionNumber, instruction, NOW);
    }

    private static String encodeCursor(TenantId tenantId, String lastId) {
        String raw = tenantId.value() + "|" + lastId;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
