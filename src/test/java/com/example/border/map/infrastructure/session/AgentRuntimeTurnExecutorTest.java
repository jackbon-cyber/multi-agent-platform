// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\infrastructure\session\AgentRuntimeTurnExecutorTest.java
package com.example.border.map.infrastructure.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.application.session.TurnExecutor;
import com.example.border.map.shared.error.ErrorCode;
import io.github.itaudio.agentplatform.runtime.AgentRuntime;
import io.github.itaudio.agentplatform.spi.capability.AgentInvoker.InvocationResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 运行时适配器的契约测试。
 *
 * <p>重点不是"能调到上游"，而是"上游的一切失败形态都归一成本工程错误码"：
 * 上游既会用 {@code success=false} 表达业务失败，也会直接抛运行时异常，
 * 两条路径都必须映射为 {@link ErrorCode#RUNTIME_EXECUTION_FAILED}，
 * 否则细节会穿透到 API 响应。</p>
 */
@DisplayName("运行时轮次执行器")
class AgentRuntimeTurnExecutorTest {

    @Test
    @DisplayName("成功时返回上游输出")
    void returnsReplyFromRuntime() {
        AgentRuntime runtime = stubRuntimeReturning(InvocationResult.success("hello from model"));
        AgentRuntimeTurnExecutor executor = new AgentRuntimeTurnExecutor(runtime);

        TurnExecutor.TurnResult result = executor.execute(
                new TurnExecutor.TurnRequest("tenant-a", "def-1", 2, "sess-1", "hi"));

        assertThat(result.reply()).isEqualTo("hello from model");
    }

    @Test
    @DisplayName("success=false 归一为平台错误码")
    void unsuccessfulResultBecomesPlatformException() {
        AgentRuntime runtime = stubRuntimeReturning(InvocationResult.failure("model unavailable"));
        AgentRuntimeTurnExecutor executor = new AgentRuntimeTurnExecutor(runtime);

        assertThatThrownBy(() -> executor.execute(
                new TurnExecutor.TurnRequest("tenant-a", "def-1", 1, "sess-1", "hi")))
                .isInstanceOf(PlatformException.class)
                .extracting(exception -> ((PlatformException) exception).errorCode())
                .isEqualTo(ErrorCode.RUNTIME_EXECUTION_FAILED);
    }

    @Test
    @DisplayName("上游抛异常归一为平台错误码并保留 cause")
    void runtimeFailureBecomesPlatformException() {
        AgentRuntime runtime = stubRuntimeThrowing(new IllegalStateException("upstream boom"));
        AgentRuntimeTurnExecutor executor = new AgentRuntimeTurnExecutor(runtime);

        assertThatThrownBy(() -> executor.execute(
                new TurnExecutor.TurnRequest("tenant-a", "def-1", 1, "sess-1", "hi")))
                .isInstanceOf(PlatformException.class)
                .hasCauseInstanceOf(IllegalStateException.class)
                .extracting(exception -> ((PlatformException) exception).errorCode())
                .isEqualTo(ErrorCode.RUNTIME_EXECUTION_FAILED);
    }

    private static AgentRuntime stubRuntimeReturning(InvocationResult result) {
        AgentRuntime runtime = mock(AgentRuntime.class);
        when(runtime.invoke(anyString(), anyString(), anyString(), anyString())).thenReturn(result);
        return runtime;
    }

    private static AgentRuntime stubRuntimeThrowing(RuntimeException failure) {
        AgentRuntime runtime = mock(AgentRuntime.class);
        when(runtime.invoke(anyString(), anyString(), anyString(), anyString())).thenThrow(failure);
        return runtime;
    }
}
