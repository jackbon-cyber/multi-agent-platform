// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\session\AgentSessionRepository.java
package com.example.border.map.domain.session;

import com.example.border.map.domain.shared.TenantId;
import java.util.List;
import java.util.Optional;

/**
 * 会话与事件的持久化契约。
 *
 * <p>与定义仓储一样，每个方法强制带租户，不提供无租户重载。</p>
 */
public interface AgentSessionRepository {

    /**
     * 保存会话（新建或覆盖状态）。
     *
     * @param session 会话
     * @return 保存后的会话
     */
    AgentSession save(AgentSession session);

    /**
     * 按标识与租户查找。
     *
     * @param tenantId 调用方租户
     * @param id       会话标识
     * @return 命中时返回；跨租户返回空
     */
    Optional<AgentSession> findById(TenantId tenantId, String id);

    /**
     * 追加事件并返回其序号。
     *
     * @param tenantId 调用方租户
     * @param sessionId 会话标识
     * @param type      事件类型
     * @param content   内容
     * @return 写入的事件
     */
    SessionEvent appendEvent(TenantId tenantId, String sessionId, SessionEventType type, String content);

    /**
     * 按顺序读取事件。
     *
     * @param tenantId 调用方租户
     * @param sessionId 会话标识
     * @return 有序事件列表
     */
    List<SessionEvent> events(TenantId tenantId, String sessionId);
}
