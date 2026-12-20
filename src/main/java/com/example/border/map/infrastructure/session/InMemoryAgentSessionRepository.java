// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\session\InMemoryAgentSessionRepository.java
package com.example.border.map.infrastructure.session;

import com.example.border.map.domain.session.AgentSession;
import com.example.border.map.domain.session.AgentSessionRepository;
import com.example.border.map.domain.session.SessionEvent;
import com.example.border.map.domain.session.SessionEventType;
import com.example.border.map.domain.shared.TenantId;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Repository;

/**
 * 会话与事件的内存实现。
 *
 * <p>键一律包含租户，理由同定义仓储：让越权在结构上不可能，而不是靠调用方自觉。
 * 事件列表用写时复制的列表，因为读多写少且读方要求快照一致。</p>
 */
@Repository
public class InMemoryAgentSessionRepository implements AgentSessionRepository {

    private static final String KEY_SEPARATOR = "|";

    private final Map<String, AgentSession> sessions = new ConcurrentHashMap<>();
    private final Map<String, List<SessionEvent>> events = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> sequences = new ConcurrentHashMap<>();
    private final Clock clock;

    public InMemoryAgentSessionRepository(Clock clock) {
        this.clock = clock;
    }

    @Override
    public AgentSession save(AgentSession session) {
        sessions.put(key(session.tenantId(), session.id()), session);
        return session;
    }

    @Override
    public Optional<AgentSession> findById(TenantId tenantId, String id) {
        return Optional.ofNullable(sessions.get(key(tenantId, id)));
    }

    @Override
    public SessionEvent appendEvent(TenantId tenantId, String sessionId, SessionEventType type, String content) {
        String key = key(tenantId, sessionId);
        long sequence = sequences.computeIfAbsent(key, ignored -> new AtomicLong()).incrementAndGet();
        SessionEvent event = new SessionEvent(sequence, type, content, clock.instant());
        events.computeIfAbsent(key, ignored -> new CopyOnWriteArrayList<>()).add(event);
        return event;
    }

    @Override
    public List<SessionEvent> events(TenantId tenantId, String sessionId) {
        return List.copyOf(events.getOrDefault(key(tenantId, sessionId), List.of()));
    }

    private static String key(TenantId tenantId, String id) {
        return tenantId.value() + KEY_SEPARATOR + id;
    }
}
