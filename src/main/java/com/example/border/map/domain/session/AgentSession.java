// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\session\AgentSession.java
package com.example.border.map.domain.session;

import com.example.border.map.domain.shared.TenantId;
import java.time.Instant;
import java.util.Objects;

/**
 * 会话：一次持续交互的上下文。
 *
 * <p>会话绑定到具体版本号而不是定义 ID，这样发布新版本不会改变正在运行的会话行为，
 * 线上问题也可按版本复现。</p>
 */
public final class AgentSession {

    private final String id;
    private final TenantId tenantId;
    private final String definitionId;
    private final int versionNumber;
    private final Instant createdAt;
    private final SessionState state;

    /**
     * 构造。
     *
     * @param id            会话标识
     * @param tenantId      所属租户
     * @param definitionId  绑定的定义
     * @param versionNumber 绑定的版本号
     * @param createdAt     创建时间
     * @param state         状态
     */
    public AgentSession(String id, TenantId tenantId, String definitionId, int versionNumber,
                        Instant createdAt, SessionState state) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.definitionId = Objects.requireNonNull(definitionId, "definitionId");
        this.versionNumber = versionNumber;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.state = Objects.requireNonNull(state, "state");
    }

    /**
     * 转为终止状态。
     *
     * @return 新的终止态会话；已是终止态时返回自身，保证幂等
     */
    public AgentSession terminated() {
        return state == SessionState.TERMINATED
                ? this
                : new AgentSession(id, tenantId, definitionId, versionNumber, createdAt, SessionState.TERMINATED);
    }

    public String id() {
        return id;
    }

    public TenantId tenantId() {
        return tenantId;
    }

    public String definitionId() {
        return definitionId;
    }

    public int versionNumber() {
        return versionNumber;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public SessionState state() {
        return state;
    }

    /**
     * 是否处于活动状态。
     *
     * @return 活动态返回 true
     */
    public boolean active() {
        return state == SessionState.ACTIVE;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof AgentSession that)) {
            return false;
        }
        return versionNumber == that.versionNumber
                && Objects.equals(id, that.id)
                && Objects.equals(tenantId, that.tenantId)
                && Objects.equals(definitionId, that.definitionId)
                && Objects.equals(createdAt, that.createdAt)
                && state == that.state;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, tenantId, definitionId, versionNumber, createdAt, state);
    }
}
