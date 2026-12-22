// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\infrastructure\orchestration\UpstreamSubAgentExecutionAdapterTest.java
package com.example.border.map.infrastructure.orchestration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.orchestration.SubTaskOutcome;
import com.example.border.map.domain.orchestration.SubTaskSpec;
import com.example.border.map.shared.error.ErrorCode;
import io.github.itaudio.agentplatform.spi.orchestration.SubAgentExecutionRequest;
import io.github.itaudio.agentplatform.spi.orchestration.SubAgentExecutionResult;
import io.github.itaudio.agentplatform.spi.orchestration.SubAgentExecutorPort;
import io.github.itaudio.agentplatform.spi.orchestration.SubAgentTaskHandle;
import io.github.itaudio.agentplatform.spi.port.PortCapability;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Task 2: 上游子任务执行端口的适配与错误归一。 */
@DisplayName("上游子任务执行适配器")
class UpstreamSubAgentExecutionAdapterTest {

    private static final SubTaskSpec SPEC =
            new SubTaskSpec("review code", Map.of("priorOutput", "draft"), Duration.ofSeconds(5));

    @Test
    @DisplayName("派发、等待与取消映射到上游端口")
    void dispatchAwaitAndCancelAreMapped() {
        RecordingPort port = new RecordingPort();
        UpstreamSubAgentExecutionAdapter adapter = new UpstreamSubAgentExecutionAdapter(port);

        String taskId = adapter.dispatch(SPEC);
        SubTaskOutcome outcome = adapter.awaitResult(taskId, SPEC);
        boolean cancelled = adapter.cancel(taskId);

        assertThat(taskId).isEqualTo("task-1");
        assertThat(outcome.output()).isEqualTo("reviewed");
        assertThat(outcome.timedOut()).isFalse();
        assertThat(cancelled).isTrue();
        assertThat(port.request.instruction()).isEqualTo("review code");
        assertThat(port.request.context()).containsEntry("priorOutput", "draft");
        assertThat(port.request.timeout()).isEqualTo(Duration.ofSeconds(5));
    }

    @Test
    @DisplayName("上游超时结果映射为平台超时结果")
    void timeoutResultIsMapped() {
        UpstreamSubAgentExecutionAdapter adapter = new UpstreamSubAgentExecutionAdapter(RecordingPort.returning(SubAgentExecutionResult.timedOut("task-1")));

        SubTaskOutcome outcome = adapter.awaitResult("task-1", SPEC);

        assertThat(outcome.timedOut()).isTrue();
        assertThat(outcome.output()).isEmpty();
    }

    @Test
    @DisplayName("上游异常归一为平台错误码")
    void upstreamFailureBecomesPlatformError() {
        UpstreamSubAgentExecutionAdapter adapter = new UpstreamSubAgentExecutionAdapter(RecordingPort.failing(
                        new SubAgentExecutorPort.SubAgentExecutionException("boom")));

        assertThatThrownBy(() -> adapter.dispatch(SPEC))
                .isInstanceOf(PlatformException.class)
                .extracting(exception -> ((PlatformException) exception).errorCode())
                .isEqualTo(ErrorCode.RUNTIME_EXECUTION_FAILED);
    }

    private static final class RecordingPort implements SubAgentExecutorPort {

        private final SubAgentExecutionResult result;
        private final RuntimeException dispatchFailure;
        private SubAgentExecutionRequest request;

        private RecordingPort(SubAgentExecutionResult result, RuntimeException dispatchFailure) {
            this.result = result;
            this.dispatchFailure = dispatchFailure;
        }

        private RecordingPort() {
            this(SubAgentExecutionResult.completed("task-1", "reviewed"), null);
        }

        private static RecordingPort returning(SubAgentExecutionResult result) {
            return new RecordingPort(result, null);
        }

        private static RecordingPort failing(RuntimeException dispatchFailure) {
            return new RecordingPort(null, dispatchFailure);
        }

        @Override
        public String id() {
            return "test-port";
        }

        @Override
        public SubAgentTaskHandle dispatch(SubAgentExecutionRequest request) {
            if (dispatchFailure != null) {
                throw dispatchFailure;
            }
            this.request = request;
            return new SubAgentTaskHandle("task-1", request.subAgentName());
        }

        @Override
        public SubAgentExecutionResult awaitResult(String taskId, Duration timeout) {
            return result;
        }

        @Override
        public boolean cancel(String taskId) {
            return true;
        }

        @Override
        public PortCapability capability() {
            return new PortCapability(Map.of());
        }
    }
}
