// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\api\session\SessionController.java
package com.example.border.map.api.session;

import com.example.border.map.application.session.SessionService;
import com.example.border.map.application.tenant.TenantContext;
import com.example.border.map.domain.session.AgentSession;
import com.example.border.map.domain.session.SessionEvent;
import com.example.border.map.domain.session.SessionState;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 会话与轮次端点。
 */
@RestController
@RequestMapping("/api/v1/sessions")
public class SessionController {

    private final SessionService sessionService;

    public SessionController(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    /**
     * 创建会话。
     *
     * @param request 请求
     * @return 会话
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SessionDto create(@Valid @RequestBody CreateSessionRequest request) {
        AgentSession session = sessionService.create(TenantContext.require(),
                request.definitionId(), request.versionNumber());
        return toDto(session);
    }

    /**
     * 执行一轮。
     *
     * @param id      会话标识
     * @param request 请求
     * @return 轮次结果
     */
    @PostMapping("/{id}/turns")
    public TurnResponse runTurn(@PathVariable String id, @Valid @RequestBody TurnRequest request) {
        SessionService.TurnOutcome outcome = sessionService.runTurn(TenantContext.require(), id, request.message());
        return new TurnResponse(outcome.reply(), outcome.modelName());
    }

    /**
     * 读取事件。
     *
     * @param id 会话标识
     * @return 事件列表
     */
    @GetMapping("/{id}/events")
    public EventListResponse events(@PathVariable String id) {
        List<SessionEvent> events = sessionService.events(TenantContext.require(), id);
        return new EventListResponse(events.stream()
                .map(event -> new SessionEventDto(event.sequence(), event.type().name(), event.content(), event.createdAt()))
                .toList());
    }

    /**
     * 终止会话。
     *
     * @param id 会话标识
     * @return 会话
     */
    @PostMapping("/{id}/terminate")
    public SessionDto terminate(@PathVariable String id) {
        return toDto(sessionService.terminate(TenantContext.require(), id));
    }

    private static SessionDto toDto(AgentSession session) {
        return new SessionDto(session.id(), session.definitionId(), session.versionNumber(),
                session.state().name(), session.createdAt());
    }

    /**
     * 创建会话请求。
     *
     * @param definitionId  定义标识
     * @param versionNumber 版本号
     */
    public record CreateSessionRequest(@NotBlank String definitionId, @Min(1) int versionNumber) {
    }

    /**
     * 轮次请求。
     *
     * @param message 用户消息
     */
    public record TurnRequest(@NotBlank @Size(max = 32_768) String message) {
    }

    /**
     * 会话 DTO。
     *
     * @param id            标识
     * @param definitionId  定义
     * @param versionNumber 版本号
     * @param state         状态
     * @param createdAt     创建时间
     */
    public record SessionDto(String id, String definitionId, int versionNumber, String state, Instant createdAt) {
    }

    /**
     * 轮次响应。
     *
     * @param reply     助手回复
     * @param modelName 模型名
     */
    public record TurnResponse(String reply, String modelName) {
    }

    /**
     * 事件 DTO。
     *
     * @param sequence  序号
     * @param type      类型
     * @param content   内容
     * @param createdAt 时间
     */
    public record SessionEventDto(long sequence, String type, String content, Instant createdAt) {
    }

    /**
     * 事件列表。
     *
     * @param events 事件
     */
    public record EventListResponse(List<SessionEventDto> events) {
    }
}
