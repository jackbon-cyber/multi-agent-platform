// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\orchestration\SubAgentExecutionPort.java
package com.example.border.map.domain.orchestration;

/** 平台侧子任务执行端口，由基础设施层适配上游执行器。 */
public interface SubAgentExecutionPort {

    /**
     * 派发子任务并立即返回任务标识。
     *
     * @param spec 子任务规约
     * @return 上游派发返回的任务标识
     */
    String dispatch(SubTaskSpec spec);

    /**
     * 等待子任务完成。
     *
     * @param taskId 任务标识
     * @param spec   对应规约，携带超时
     * @return 子任务结果
     */
    SubTaskOutcome awaitResult(String taskId, SubTaskSpec spec);

    /**
     * 取消子任务；任务已结束时返回 true。
     *
     * @param taskId 任务标识
     * @return 取消是否达成目标
     */
    boolean cancel(String taskId);
}
