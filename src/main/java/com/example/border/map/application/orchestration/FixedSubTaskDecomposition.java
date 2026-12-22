// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\orchestration\FixedSubTaskDecomposition.java
package com.example.border.map.application.orchestration;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.orchestration.SubTaskSpec;
import com.example.border.map.shared.error.ErrorCode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 固定规则分解器：用户输入按行切分，每行一个子任务。 */
public final class FixedSubTaskDecomposition {

    private static final String INPUT_CONTEXT_KEY = "source";

    private final Duration timeout;
    private final int maxTasks;

    public FixedSubTaskDecomposition(Duration timeout, int maxTasks) {
        this.timeout = timeout;
        this.maxTasks = maxTasks;
    }

    /**
     * 按行分解用户输入。
     *
     * @param input 原始输入
     * @return 有序子任务列表
     * @throws PlatformException 输入为空或超出上限
     */
    public List<SubTaskSpec> decompose(String input) {
        if (input == null || input.isBlank()) {
            throw new PlatformException(ErrorCode.VALIDATION_FAILED, "orchestration input must not be blank");
        }
        List<SubTaskSpec> tasks = new ArrayList<>();
        for (String line : input.split("\\R")) {
            String instruction = line.trim();
            if (instruction.isEmpty()) {
                continue;
            }
            if (tasks.size() >= maxTasks) {
                throw new PlatformException(ErrorCode.VALIDATION_FAILED,
                        "orchestration input exceeds maximum sub-task count");
            }
            tasks.add(new SubTaskSpec(instruction, Map.of(INPUT_CONTEXT_KEY, "user-input"), timeout));
        }
        if (tasks.isEmpty()) {
            throw new PlatformException(ErrorCode.VALIDATION_FAILED, "orchestration input must not be blank");
        }
        return List.copyOf(tasks);
    }
}
