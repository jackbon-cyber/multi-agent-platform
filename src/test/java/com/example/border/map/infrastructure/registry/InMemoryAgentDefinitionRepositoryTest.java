// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\infrastructure\registry\InMemoryAgentDefinitionRepositoryTest.java
package com.example.border.map.infrastructure.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.registry.AgentDefinition;
import com.example.border.map.domain.registry.AgentVersion;
import com.example.border.map.domain.registry.AgentDefinitionRepository;
import com.example.border.map.domain.shared.PageResult;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 内存仓储的行为测试。
 *
 * <p>校验的重点不是"能存能取"，而是两条容易在后续 JDBC 实现里被悄悄破坏的性质：
 * 租户隔离与游标分页不重不漏。这两条同时也是 spec 里 agent-registry 的场景。</p>
 */
@DisplayName("内存智能体定义仓储")
class InMemoryAgentDefinitionRepositoryTest {

    private static final TenantId TENANT_A = new TenantId("tenant-a");
    private static final TenantId TENANT_B = new TenantId("tenant-b");
    private static final Instant NOW = Instant.parse("2026-12-20T00:00:00Z");

    private AgentDefinitionRepository repository;

    @BeforeEach
    void setUp() {
        repository = new InMemoryAgentDefinitionRepository();
    }

    @Test
    @DisplayName("同一租户内的定义可被读回")
    void savesAndReadsBackDefinition() {
        AgentDefinition saved = repository.save(definition("def-1", TENANT_A, "code-reviewer"));

        assertThat(repository.findById(TENANT_A, saved.id())).isPresent();
        assertThat(repository.findById(TENANT_A, saved.id()).orElseThrow().name()).isEqualTo("code-reviewer");
    }

    @Test
    @DisplayName("跨租户读取返回空，且原租户仍可读")
    void crossTenantReadIsInvisible() {
        AgentDefinition saved = repository.save(definition("def-1", TENANT_A, "code-reviewer"));

        assertThat(repository.findById(TENANT_B, saved.id()))
                .as("B 租户不得看到 A 的定义")
                .isEmpty();
        assertThat(repository.findById(TENANT_A, saved.id()))
                .as("隔离不能把原租户也挡住")
                .isPresent();
    }

    @Test
    @DisplayName("同名定义在同一租户内被拒绝，不同租户互不影响")
    void rejectsDuplicateNameWithinTenantOnly() {
        repository.save(definition("def-1", TENANT_A, "code-reviewer"));

        assertThatThrownBy(() -> repository.save(definition("def-2", TENANT_A, "code-reviewer")))
                .isInstanceOf(PlatformException.class)
                .extracting(exception -> ((PlatformException) exception).errorCode())
                .isEqualTo(ErrorCode.DUPLICATE_AGENT_NAME);

        assertThat(repository.save(definition("def-3", TENANT_B, "code-reviewer")).id()).isEqualTo("def-3");
    }

    @Test
    @DisplayName("游标分页遍历不重不漏")
    void cursorPaginationCoversEveryItemExactlyOnce() {
        for (int index = 0; index < 25; index++) {
            repository.save(definition("def-" + index, TENANT_A, "agent-" + index));
        }

        java.util.List<String> seen = new java.util.ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            PageResult<AgentDefinition> page = repository.list(TENANT_A, cursor, 10);
            assertThat(page.items()).hasSizeLessThanOrEqualTo(10);
            page.items().forEach(item -> seen.add(item.id()));
            cursor = page.nextCursor();
            pages++;
        } while (cursor != null && pages < 100);

        assertThat(seen).hasSize(25).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("列表不跨租户")
    void listingNeverCrossesTenants() {
        for (int index = 0; index < 3; index++) {
            repository.save(definition("a-" + index, TENANT_A, "a-" + index));
        }
        for (int index = 0; index < 4; index++) {
            repository.save(definition("b-" + index, TENANT_B, "b-" + index));
        }

        assertThat(repository.list(TENANT_B, null, 100).items()).hasSize(4);
    }

    @Test
    @DisplayName("版本号单调递增且旧版本内容不变")
    void versionNumbersIncreaseAndOldVersionsStayIntact() {
        repository.save(definition("def-1", TENANT_A, "code-reviewer"));

        int first = repository.nextVersionNumber(TENANT_A, "def-1");
        assertThat(first).isEqualTo(1);
        repository.saveVersion(version("v-1", "def-1", TENANT_A, first, "instruction v1"));

        int second = repository.nextVersionNumber(TENANT_A, "def-1");
        assertThat(second).isEqualTo(2);
        repository.saveVersion(version("v-2", "def-1", TENANT_A, second, "instruction v2"));

        assertThat(repository.findVersion(TENANT_A, "def-1", 1).orElseThrow().instruction())
                .as("旧版本必须保持不可变")
                .isEqualTo("instruction v1");
        assertThat(repository.findVersion(TENANT_A, "def-1", 2).orElseThrow().instruction())
                .isEqualTo("instruction v2");
    }

    @Test
    @DisplayName("跨租户读版本返回空")
    void crossTenantVersionReadIsInvisible() {
        repository.save(definition("def-1", TENANT_A, "code-reviewer"));
        repository.saveVersion(version("v-1", "def-1", TENANT_A, 1, "instruction v1"));

        assertThat(repository.findVersion(TENANT_B, "def-1", 1)).isEmpty();
    }

    @Test
    @DisplayName("未知版本返回空")
    void unknownVersionIsEmpty() {
        repository.save(definition("def-1", TENANT_A, "code-reviewer"));

        assertThat(repository.findVersion(TENANT_A, "def-1", 99)).isEmpty();
    }

    private static AgentDefinition definition(String id, TenantId tenantId, String name) {
        return new AgentDefinition(id, tenantId, name, null, NOW, NOW);
    }

    private static AgentVersion version(String id, String definitionId, TenantId tenantId,
                                        int versionNumber, String instruction) {
        return new AgentVersion(id, definitionId, tenantId, versionNumber, instruction, NOW);
    }
}
