// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\orchestration\UpstreamSubAgentExecutionAdapter.java
package com.example.border.map.infrastructure.orchestration;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.orchestration.SubAgentExecutionPort;
import com.example.border.map.domain.orchestration.SubTaskOutcome;
import com.example.border.map.domain.orchestration.SubTaskSpec;
import com.example.border.map.shared.error.ErrorCode;
import io.github.itaudio.agentplatform.spi.orchestration.SubAgentExecutionRequest;
import io.github.itaudio.agentplatform.spi.orchestration.SubAgentExecutionResult;
import io.github.itaudio.agentplatform.spi.orchestration.SubAgentExecutorPort;

/**
 * 把平台子任务端口适配到上游 {@link SubAgentExecutorPort}。
 *
 * <p>上游类型只在本类出现；异常统一收口为平台错误码，避免泄漏执行器细节。</p>
 */
public class UpstreamSubAgentExecutionAdapter implements SubAgentExecutionPort {

    private static final String SUB_AGENT_NAME = "orchestration-sub-agent";

    private final SubAgentExecutorPort executor;

    public UpstreamSubAgentExecutionAdapter(SubAgentExecutorPort executor) {
        this.executor = executor;
    }

    @Override
    public String dispatch(SubTaskSpec spec) {
        try {
            SubAgentExecutionRequest request = new SubAgentExecutionRequest(
                    SUB_AGENT_NAME, spec.instruction(), spec.context(), spec.timeout());
            // 派发必须立即返回句柄，任务标识来自上游，调用方不得自行生成。
            return executor.dispatch(request).taskId();
        } catch (PlatformException alreadyMapped) {
            throw alreadyMapped;
        } catch (RuntimeException failure) {
            throw normalized(failure);
        }
    }

    @Override
    public SubTaskOutcome awaitResult(String taskId, SubTaskSpec spec) {
        try {
            SubAgentExecutionResult result = executor.awaitResult(taskId, spec.timeout());
            return new SubTaskOutcome(
                    result.taskId(), result.output(), result.timedOut(), false);
        } catch (PlatformException alreadyMapped) {
            throw alreadyMapped;
        } catch (RuntimeException failure) {
            throw normalized(failure);
        }
    }

    @Override
    public boolean cancel(String taskId) {
        try {
            return executor.cancel(taskId);
        } catch (PlatformException alreadyMapped) {
            throw alreadyMapped;
        } catch (RuntimeException failure) {
            throw normalized(failure);
        }
    }

    /** 上游异常归一为平台错误码，cause 保留以便日志诊断，但不进入 API 响应。 */
    private static PlatformException normalized(RuntimeException failure) {
        PlatformException mapped = new PlatformException(
                ErrorCode.RUNTIME_EXECUTION_FAILED, "sub-agent execution failed");
        mapped.initCause(failure);
        return mapped;
    }
}
