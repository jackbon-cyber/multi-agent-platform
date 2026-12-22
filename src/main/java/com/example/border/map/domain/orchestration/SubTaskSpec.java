// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\orchestration\SubTaskSpec.java
package com.example.border.map.domain.orchestration;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;

/**
 * 子任务规约：指令、隔离上下文与超时。
 *
 * @param instruction 子任务指令，不可空白
 * @param context     子任务上下文，冻结且不含空键空值
 * @param timeout     执行超时，必须为正
 */
public record SubTaskSpec(String instruction, Map<String, Object> context, Duration timeout) {

    /** 规范化构造：校验必填字段并冻结上下文。 */
    public SubTaskSpec {
        if (instruction == null || instruction.isBlank()) {
            throw new IllegalArgumentException("sub-task instruction must not be blank");
        }
        if (timeout == null || timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("sub-task timeout must be positive");
        }
        Objects.requireNonNull(context, "context");
        for (Map.Entry<String, Object> entry : context.entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank()) {
                throw new IllegalArgumentException("context key must not be blank");
            }
            if (entry.getValue() == null) {
                throw new IllegalArgumentException("context value must not be null");
            }
        }
        instruction = instruction.trim();
        context = Map.copyOf(context);
    }
}
