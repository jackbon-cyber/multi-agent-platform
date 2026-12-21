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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 定义与版本仓储的内存实现契约测试。
 *
 * <p>JDBC 分支单独放在 {@code JdbcAgentDefinitionRepositoryContractTest} 中并由环境变量显式启用：
 * 当前环境的 Docker 客户端存在但 daemon 不可用，Testcontainers 类一旦被加载就会探测 Docker，
 * 混在同一个类里会让无 Docker 的机器连内存分支都跑不起来。</p>
 */
@DisplayName("智能体定义仓储契约（内存实现）")
class AgentDefinitionRepositoryContractTest {

    private static final TenantId TENANT_A = new TenantId("tenant-a");
    private static final TenantId TENANT_B = new TenantId("tenant-b");
    private static final Instant NOW = Instant.parse("2026-12-20T00:00:00Z");
    private static final int PAGE_SIZE = 2;

    private AgentDefinitionRepository newRepository() {
        return new InMemoryAgentDefinitionRepository();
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
    @DisplayName("不同租户允许同名定义")
    void duplicateNameInOtherTenantIsAllowed() {
        AgentDefinitionRepository repository = newRepository();
        repository.save(definition("def-1", TENANT_A, "alpha"));

        assertThat(repository.save(definition("def-2", TENANT_B, "alpha")).id()).isEqualTo("def-2");
    }

    @Test
    @DisplayName("版本不可变：同号二次写入失败且旧内容不变")
    void versionIsImmutable() {
        AgentDefinitionRepository repository = newRepository();
        repository.save(definition("def-1", TENANT_A, "alpha"));
        AgentVersion first = version("v-1", "def-1", TENANT_A, 1, "instruction v1");
        repository.saveVersion(first);

        assertThatThrownBy(() -> repository.saveVersion(
                version("v-2", "def-1", TENANT_A, 1, "instruction v2")))
                .isInstanceOf(IllegalStateException.class);

        assertThat(repository.findVersion(TENANT_A, "def-1", 1).orElseThrow().instruction())
                .isEqualTo("instruction v1");
    }

    @Test
    @DisplayName("版本号单调递增且跨租户读版本不可见")
    void versionNumbersIncreaseAndStayTenantScoped() {
        AgentDefinitionRepository repository = newRepository();
        repository.save(definition("def-1", TENANT_A, "alpha"));
        assertThat(repository.nextVersionNumber(TENANT_A, "def-1")).isEqualTo(1);
        repository.saveVersion(version("v-1", "def-1", TENANT_A, 1, "instruction v1"));
        assertThat(repository.nextVersionNumber(TENANT_A, "def-1")).isEqualTo(2);
        repository.saveVersion(version("v-2", "def-1", TENANT_A, 2, "instruction v2"));

        assertThat(repository.findVersion(TENANT_B, "def-1", 1)).isEmpty();
        assertThat(repository.findVersion(TENANT_A, "def-1", 2).orElseThrow().instruction())
                .isEqualTo("instruction v2");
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

    @Test
    @DisplayName("其他租户的游标被拒绝")
    void cursorFromOtherTenantIsRejected() {
        AgentDefinitionRepository repository = newRepository();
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

    static String encodeCursor(TenantId tenantId, String lastId) {
        String raw = tenantId.value() + "|" + lastId;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
