// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\orchestration\OrchestrationStrategy.java
package com.example.border.map.domain.orchestration;

import java.util.List;

/**
 * 编排策略端口：每种策略一个实现，由注册表按策略标识路由。
 */
public interface OrchestrationStrategy {

    /** @return 本实现支持的策略标识 */
    StrategyId strategyId();

    /**
     * 执行一次编排。
     *
     * @param request 编排请求
     * @param subTasks 已分解的子任务
     * @param execution 子任务执行端口
     * @param eventWriter 事件写入端口
     * @return 运行聚合结果
     */
    OrchestrationRun execute(
            OrchestrationRequest request,
            List<SubTaskSpec> subTasks,
            SubAgentExecutionPort execution,
            OrchestrationEventWriter eventWriter);
}
