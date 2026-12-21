// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\session\AgentRuntimeTurnExecutor.java
package com.example.border.map.infrastructure.session;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.application.session.TurnExecutor;
import com.example.border.map.shared.error.ErrorCode;
import io.github.itaudio.agentplatform.runtime.AgentRuntime;
import io.github.itaudio.agentplatform.spi.capability.AgentInvoker;

/**
 * 把轮次执行委托给上游 {@link AgentRuntime} 的适配器。
 *
 * <p>这一层存在的意义是隔离上游契约：上游的签名、异常类型与失败表达方式都属于外部细节，
 * 本工程只暴露 {@link TurnExecutor} 的语义。上游变化时只改这里，应用层不动。</p>
 */
public final class AgentRuntimeTurnExecutor implements TurnExecutor {

    /** 当前实现标识，便于配置与排查时区分不同执行器。 */
    public static final String IMPLEMENTATION_ID = "agent-runtime";

    /** 上游未返回模型名时的占位值 —— 本工程不臆造模型名。 */
    private static final String UNKNOWN_MODEL_NAME = "agent-runtime";

    private final AgentRuntime agentRuntime;

    /**
     * 构造。
     *
     * @param agentRuntime 上游运行时
     */
    public AgentRuntimeTurnExecutor(AgentRuntime agentRuntime) {
        this.agentRuntime = agentRuntime;
    }

    /**
     * 执行一轮对话。
     *
     * <p>上游签名是 {@code invoke(agentName, version, sessionId, input)}，<b>没有租户参数</b>，
     * 因此租户隔离仍由本工程的仓储层负责，不能指望上游兜底。</p>
     *
     * @param request 轮次请求
     * @return 轮次结果
     * @throws PlatformException 上游失败时，错误码为 {@link ErrorCode#RUNTIME_EXECUTION_FAILED}
     */
    @Override
    public TurnResult execute(TurnRequest request) {
        try {
            AgentInvoker.InvocationResult result = agentRuntime.invoke(
                    request.definitionId(),
                    String.valueOf(request.versionNumber()),
                    request.sessionId(),
                    request.message());
            if (!result.success()) {
                // 上游用 success=false 表达业务失败，而不是抛异常；必须显式判断，否则会把失败当成功返回。
                throw new PlatformException(ErrorCode.RUNTIME_EXECUTION_FAILED,
                        "agent runtime reported failure: " + result.error());
            }
            return new TurnResult(result.output(), UNKNOWN_MODEL_NAME);
        } catch (PlatformException alreadyMapped) {
            throw alreadyMapped;
        } catch (RuntimeException failure) {
            // 上游异常类型不属于本工程契约，统一收口为平台错误码，避免泄漏上游细节。
            // PlatformException 只有 (错误码, 说明) 两参构造，cause 通过 initCause 保留以便排查。
            PlatformException mapped = new PlatformException(ErrorCode.RUNTIME_EXECUTION_FAILED,
                    "agent runtime failed to execute turn");
            mapped.initCause(failure);
            throw mapped;
        }
    }
}
