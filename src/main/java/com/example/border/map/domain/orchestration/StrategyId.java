// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\orchestration\StrategyId.java
package com.example.border.map.domain.orchestration;

/** 编排策略标识。新增策略只加枚举值并注册对应实现，不改运行服务的分支。 */
public enum StrategyId {

    /** 顺序执行子任务。 */
    SEQUENTIAL,

    /** 并行派发子任务后汇合。 */
    PARALLEL,

    /** 把前序结果转交给下一个子任务。 */
    HANDOFF
}
