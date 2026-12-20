// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\session\SessionService.java
package com.example.border.map.application.session;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.application.registry.AgentRegistryService;
import com.example.border.map.domain.session.AgentSession;
import com.example.border.map.domain.session.AgentSessionRepository;
import com.example.border.map.domain.session.SessionEvent;
import com.example.border.map.domain.session.SessionEventType;
import com.example.border.map.domain.session.SessionState;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * 会话与轮次用例。
 *
 * <p>并发互斥用"会话标识加锁"的方式实现：同一会话的第二个轮次立刻被拒绝（409），
 * 而不是排队。排队会把用户的等待时间变成不可预测的堆积，也掩盖了客户端重试的问题。</p>
 */
@Service
public class SessionService {

    private final AgentSessionRepository sessionRepository;
    private final AgentRegistryService registryService;
    private final TurnExecutor turnExecutor;
    private final Clock clock;
    private final Set<String> runningSessions = ConcurrentHashMap.newKeySet();

    public SessionService(AgentSessionRepository sessionRepository, AgentRegistryService registryService,
                          TurnExecutor turnExecutor, Clock clock) {
        this.sessionRepository = sessionRepository;
        this.registryService = registryService;
        this.turnExecutor = turnExecutor;
        this.clock = clock;
    }

    /**
     * 创建会话并绑定具体版本。
     *
     * @param tenantId      租户
     * @param definitionId  定义
     * @param versionNumber 版本号
     * @return 会话
     */
    public AgentSession create(TenantId tenantId, String definitionId, int versionNumber) {
        // 版本不存在（含跨租户）一律 404，先校验再落库，避免产生指向空版本的会话。
        registryService.findVersion(tenantId, definitionId, versionNumber);

        AgentSession session = new AgentSession(UUID.randomUUID().toString(), tenantId, definitionId,
                versionNumber, clock.instant(), SessionState.ACTIVE);
        AgentSession saved = sessionRepository.save(session);
        sessionRepository.appendEvent(tenantId, saved.id(), SessionEventType.SESSION_CREATED,
                "version=" + versionNumber);
        return saved;
    }

    /**
     * 执行一轮。
     *
     * @param tenantId  租户
     * @param sessionId 会话
     * @param message   用户消息
     * @return 助手回复
     */
    public TurnOutcome runTurn(TenantId tenantId, String sessionId, String message) {
        if (message == null || message.isBlank()) {
            throw new PlatformException(ErrorCode.VALIDATION_FAILED, "missing required field: message");
        }
        AgentSession session = requireSession(tenantId, sessionId);
        if (!session.active()) {
            throw new PlatformException(ErrorCode.SESSION_TERMINATED, "session is terminated");
        }
        if (!runningSessions.add(sessionId)) {
            throw new PlatformException(ErrorCode.SESSION_BUSY, "another turn is running in this session");
        }
        try {
            sessionRepository.appendEvent(tenantId, sessionId, SessionEventType.USER_MESSAGE, message);
            TurnExecutor.TurnResult result = turnExecutor.execute(new TurnExecutor.TurnRequest(
                    tenantId.value(), session.definitionId(), session.versionNumber(), sessionId, message));
            sessionRepository.appendEvent(tenantId, sessionId, SessionEventType.ASSISTANT_MESSAGE, result.reply());
            return new TurnOutcome(result.reply(), result.modelName());
        } finally {
            // 必须在 finally 里释放：异常路径上不释放会让会话永久"忙"。
            runningSessions.remove(sessionId);
        }
    }

    /**
     * 读取事件。
     *
     * @param tenantId  租户
     * @param sessionId 会话
     * @return 有序事件
     */
    public List<SessionEvent> events(TenantId tenantId, String sessionId) {
        requireSession(tenantId, sessionId);
        return sessionRepository.events(tenantId, sessionId);
    }

    /**
     * 终止会话，幂等。
     *
     * @param tenantId  租户
     * @param sessionId 会话
     * @return 终止后的会话
     */
    public AgentSession terminate(TenantId tenantId, String sessionId) {
        AgentSession session = requireSession(tenantId, sessionId);
        if (!session.active()) {
            return session;
        }
        AgentSession terminated = sessionRepository.save(session.terminated());
        sessionRepository.appendEvent(tenantId, sessionId, SessionEventType.SESSION_TERMINATED, "terminated");
        return terminated;
    }

    private AgentSession requireSession(TenantId tenantId, String sessionId) {
        return sessionRepository.findById(tenantId, sessionId)
                .orElseThrow(() -> new PlatformException(ErrorCode.SESSION_NOT_FOUND, "session not found"));
    }

    /**
     * 一轮的结果。
     *
     * @param reply     助手回复
     * @param modelName 使用的模型名
     */
    public record TurnOutcome(String reply, String modelName) {
    }
}
