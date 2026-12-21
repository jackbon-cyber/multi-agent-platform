// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\registry\InMemoryAgentDefinitionRepository.java
package com.example.border.map.infrastructure.registry;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.registry.AgentDefinition;
import com.example.border.map.domain.registry.AgentDefinitionRepository;
import com.example.border.map.domain.registry.AgentVersion;
import com.example.border.map.domain.shared.PageResult;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Repository;

/**
 * 内存实现，用于阶段 0 先验证契约。
 *
 * <p>这里刻意把租户并进主键（{@code tenant|id}）而不是先查后过滤：
 * 后过滤的写法一旦有人忘记判断租户就会越权，而并进键里从结构上就不可能读到别的租户。</p>
 *
 * <p>数据不持久化，进程重启即丢失；这是 ADR-0004 明确接受的阶段 0 限制。</p>
 */
@Repository
@ConditionalOnMissingBean(AgentDefinitionRepository.class)
public class InMemoryAgentDefinitionRepository implements AgentDefinitionRepository {

    private static final String KEY_SEPARATOR = "|";

    private final Map<String, AgentDefinition> definitionsById = new ConcurrentHashMap<>();
    private final Map<String, String> idByName = new ConcurrentHashMap<>();
    private final Map<String, AgentVersion> versionsByKey = new ConcurrentHashMap<>();

    @Override
    public AgentDefinition save(AgentDefinition definition) {
        String nameKey = nameKey(definition.tenantId(), definition.name());
        String existingId = idByName.putIfAbsent(nameKey, definition.id());
        if (existingId != null && !existingId.equals(definition.id())) {
            // 并发下服务层的前置检查挡不住重名，仓储必须自己归一为平台错误码。
            throw new PlatformException(ErrorCode.DUPLICATE_AGENT_NAME,
                    "agent definition name already exists in tenant: " + definition.name());
        }
        definitionsById.put(resourceKey(definition.tenantId(), definition.id()), definition);
        return definition;
    }

    @Override
    public Optional<AgentDefinition> findById(TenantId tenantId, String id) {
        return Optional.ofNullable(definitionsById.get(resourceKey(tenantId, id)));
    }

    @Override
    public Optional<AgentDefinition> findByName(TenantId tenantId, String name) {
        String id = idByName.get(nameKey(tenantId, name));
        return id == null ? Optional.empty() : findById(tenantId, id);
    }

    @Override
    public PageResult<AgentDefinition> list(TenantId tenantId, String cursor, int pageSize) {
        requirePositivePageSize(pageSize);
        String tenantPrefix = tenantId.value() + KEY_SEPARATOR;
        List<AgentDefinition> all = definitionsById.entrySet().stream()
                .filter(entry -> entry.getKey().startsWith(tenantPrefix))
                .map(Map.Entry::getValue)
                .sorted(Comparator.comparing(AgentDefinition::id))
                .toList();

        int start = cursor == null ? 0 : indexAfterCursor(all, cursor, tenantId);
        int end = Math.min(start + pageSize, all.size());
        List<AgentDefinition> page = new ArrayList<>(all.subList(start, end));
        String nextCursor = end < all.size() && !page.isEmpty() ? encodeCursor(page.get(page.size() - 1).id(), tenantId) : null;
        return new PageResult<>(page, nextCursor);
    }

    @Override
    public AgentVersion saveVersion(AgentVersion version) {
        String key = versionKey(version.tenantId(), version.definitionId(), version.versionNumber());
        AgentVersion existing = versionsByKey.putIfAbsent(key, version);
        if (existing != null) {
            throw new IllegalStateException("version already exists and is immutable: " + version.versionNumber());
        }
        return version;
    }

    @Override
    public Optional<AgentVersion> findVersion(TenantId tenantId, String definitionId, int versionNumber) {
        return Optional.ofNullable(versionsByKey.get(versionKey(tenantId, definitionId, versionNumber)));
    }

    @Override
    public int nextVersionNumber(TenantId tenantId, String definitionId) {
        String prefix = tenantId.value() + KEY_SEPARATOR + definitionId + KEY_SEPARATOR;
        int max = versionsByKey.keySet().stream()
                .filter(key -> key.startsWith(prefix))
                .mapToInt(key -> Integer.parseInt(key.substring(prefix.length())))
                .max()
                .orElse(0);
        return max + 1;
    }

    private static void requirePositivePageSize(int pageSize) {
        if (pageSize < 1) {
            throw new IllegalArgumentException("page size must be positive");
        }
    }

    /**
     * 游标里带租户，因此把别的租户的游标拿过来会被判为非法，而不是悄悄返回一堆错位数据。
     */
    private static int indexAfterCursor(List<AgentDefinition> all, String cursor, TenantId tenantId) {
        String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        String expectedPrefix = tenantId.value() + KEY_SEPARATOR;
        if (!decoded.startsWith(expectedPrefix)) {
            throw new IllegalArgumentException("cursor does not belong to this tenant");
        }
        String lastId = decoded.substring(expectedPrefix.length());
        for (int index = 0; index < all.size(); index++) {
            if (all.get(index).id().equals(lastId)) {
                return index + 1;
            }
        }
        throw new IllegalArgumentException("cursor does not point to a known item");
    }

    private static String encodeCursor(String lastId, TenantId tenantId) {
        String raw = tenantId.value() + KEY_SEPARATOR + lastId;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static String resourceKey(TenantId tenantId, String id) {
        return tenantId.value() + KEY_SEPARATOR + id;
    }

    private static String nameKey(TenantId tenantId, String name) {
        return tenantId.value() + KEY_SEPARATOR + name;
    }

    private static String versionKey(TenantId tenantId, String definitionId, int versionNumber) {
        return tenantId.value() + KEY_SEPARATOR + definitionId + KEY_SEPARATOR + versionNumber;
    }
}
