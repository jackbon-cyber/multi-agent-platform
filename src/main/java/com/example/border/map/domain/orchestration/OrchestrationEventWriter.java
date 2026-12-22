// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\orchestration\OrchestrationEventWriter.java
package com.example.border.map.domain.orchestration;

import com.example.border.map.domain.session.SessionEventType;
import com.example.border.map.domain.shared.TenantId;

/** 编排事件写入端口，隔离策略与具体仓储实现。 */
public interface OrchestrationEventWriter {

    /**
     * 追加一条编排事件到运行绑定的会话。
     *
     * @param tenantId  所属租户
     * @param sessionId 会话标识
     * @param type      编排事件类型
     * @param content   事件内容
     */
    void append(TenantId tenantId, String sessionId, SessionEventType type, String content);
}
