// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\session\DeterministicTurnExecutor.java
package com.example.border.map.infrastructure.session;

import com.example.border.map.application.session.TurnExecutor;
import org.springframework.stereotype.Component;

/**
 * 确定性轮次执行器，用于阶段 0。
 *
 * <p>不接真实模型是刻意的：阶段 0 要验证的是会话生命周期、并发互斥、事件账本与
 * 租户隔离，这些都不该依赖模型输出的随机性与外部可用性。接真实模型时只需换一个
 * {@link TurnExecutor} 实现，其余代码不动。</p>
 */
@Component
public class DeterministicTurnExecutor implements TurnExecutor {

    /** 桩模型名，出现在响应里以便一眼看出当前没有调用真实模型。 */
    public static final String STUB_MODEL_NAME = "deterministic-stub";

    @Override
    public TurnResult execute(TurnRequest request) {
        String reply = "agent=" + request.definitionId()
                + " version=" + request.versionNumber()
                + " reply-to=" + request.message();
        return new TurnResult(reply, STUB_MODEL_NAME);
    }
}
