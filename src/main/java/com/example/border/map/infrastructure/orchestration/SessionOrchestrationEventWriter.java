// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\orchestration\SessionOrchestrationEventWriter.java
package com.example.border.map.infrastructure.orchestration;

import com.example.border.map.domain.orchestration.OrchestrationEventWriter;
import com.example.border.map.domain.session.AgentSessionRepository;
import com.example.border.map.domain.session.SessionEventType;
import com.example.border.map.domain.shared.TenantId;

/** 把编排事件写入会话事件流，复用已有仓储的追加端口，不新增平行持久化路径。 */
public class SessionOrchestrationEventWriter implements OrchestrationEventWriter {

    private final AgentSessionRepository sessions;

    public SessionOrchestrationEventWriter(AgentSessionRepository sessions) {
        this.sessions = sessions;
    }

    @Override
    public void append(TenantId tenantId, String sessionId, SessionEventType type, String content) {
        sessions.appendEvent(tenantId, sessionId, type, content);
    }
}
