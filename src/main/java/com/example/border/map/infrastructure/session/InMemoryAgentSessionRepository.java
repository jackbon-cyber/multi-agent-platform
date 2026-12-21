// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\session\InMemoryAgentSessionRepository.java
package com.example.border.map.infrastructure.session;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.session.AgentSession;
import com.example.border.map.domain.session.AgentSessionRepository;
import com.example.border.map.domain.session.SessionEvent;
import com.example.border.map.domain.session.SessionEventType;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 会话与事件的内存实现。
 *
 * <p>键一律包含租户，让越权在结构上不可能，而不是靠调用方自觉；
 * 追加事件前显式校验会话归属，保证与 JDBC 实现的错误语义一致。</p>
 */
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
        if (!sessions.containsKey(key)) {
            // 跨租户会话标识必须和"不存在"返回同样的错误，避免泄露资源存在性。
            throw new PlatformException(ErrorCode.SESSION_NOT_FOUND, "session not found: " + sessionId);
        }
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
