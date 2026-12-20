// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\registry\AgentDefinition.java
package com.example.border.map.domain.registry;

import com.example.border.map.domain.shared.TenantId;
import java.time.Instant;
import java.util.Objects;

/**
 * 智能体定义：开发者声明的可变元信息外壳。
 *
 * <p>真正被会话与发布引用的是 {@link AgentVersion}，而不是这个对象。
 * 定义只承载"这是谁"，版本承载"它是什么"。这样改一次指令不会悄悄改变已有会话的行为。</p>
 */
public final class AgentDefinition {

    private final String id;
    private final TenantId tenantId;
    private final String name;
    private final String description;
    private final Instant createdAt;
    private final Instant updatedAt;

    /**
     * 构造定义。
     *
     * @param id          定义标识
     * @param tenantId    所属租户
     * @param name        租户内唯一的名称
     * @param description 可选描述，可为 null
     * @param createdAt   创建时间
     * @param updatedAt   最近更新时间
     */
    public AgentDefinition(String id, TenantId tenantId, String name, String description,
                           Instant createdAt, Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.name = Objects.requireNonNull(name, "name");
        this.description = description;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
    }

    /**
     * 返回一个更新过描述与更新时间的副本。
     *
     * <p>定义本身不可变：每次变更返回新对象，避免仓储里的引用被意外改写。</p>
     *
     * @param newDescription 新描述，可为 null 表示清除
     * @param now            本次变更时间
     * @return 新的定义实例
     */
    public AgentDefinition withDescription(String newDescription, Instant now) {
        return new AgentDefinition(id, tenantId, name, newDescription, createdAt, now);
    }

    public String id() {
        return id;
    }

    public TenantId tenantId() {
        return tenantId;
    }

    public String name() {
        return name;
    }

    public String description() {
        return description;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
