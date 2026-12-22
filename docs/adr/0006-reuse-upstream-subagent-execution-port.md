# ADR-0006：复用上游子智能体执行端口，本平台实现产品级编排

- 状态：Accepted
- 日期：2026-12-22
- 关联：ADR-0001（独立产品仓库）、ADR-0003（本体可选插件）、ADR-0005（复用上游运行时）

## 决策

多智能体编排的**执行层**复用 `agent-platform` 的 `SubAgentExecutorPort` 及其 `InProcessSubAgentExecutor` / `FallbackSubAgentExecutor` 实现；本平台只在 `application` / `infrastructure` 层实现**产品级编排策略**（任务分解、handoff、结果汇合）、对外 API、事件投影与前端控制台联动，不重建子任务执行引擎。

需要明确边界：上游提供的是**子任务执行 SPI 与执行器**，以及 `multiagent` 能力声明/提示词配置；它**不提供**本需求所需的产品级编排运行生命周期（run 创建/查询/取消、REST API、会话事件投影、租户隔离、控制台）。这些能力由本平台实现，不能把“上游有编排能力”误读成“上游已有完整产品编排”。

## 理由

1. 上游 SPI 已是零框架类型契约：`dispatch` 立即返回句柄，`awaitResult` 带显式超时，`cancel` 可验证终止；派发/回收分离使取消真正可用。
2. `SubAgentExecutionRequest` / `SubAgentExecutionResult` 均为 JDK-only record，引入不会污染领域层，也不引入 `ontology` 依赖。
3. 本阶段的差异化价值在"编排策略可配置 + 会话事件可观测 + 跨租户隔离"，不在再写一套线程池与取消语义。

## 放弃的选项

| 选项 | 放弃原因 |
|---|---|
| 本平台自建编排执行引擎 | 重复实现超时/取消/资源回收，且容易与上游运行时行为漂移。 |
| 依赖 `agentos-agent-bridge` 的 A2A 实现 | 该 bridge 编译依赖 `agentos-ontology-bridge`，会破坏 ADR-0001/0003 的 `ontology = 0` 边界。 |
| 在 `domain` 中直接使用上游 SPI 类型 | 会把外部端口泄露进核心模型，违反分层依赖单向约束。 |

## 约束

- 上游类型只允许出现在 `infrastructure` 适配类中；`domain` 与 `api` 不得 import 上游包。
- 编排策略通过接口 + 策略实现暴露，每种策略一个实现类，禁止 `if (strategy == X)` 分支。
- 所有编排输入/输出经过本平台 DTO；会话事件记录子任务标识但不泄露上游异常类型或堆栈。
- 沿用 `map.persistence.enabled` 开关：持久化开启时编排事件写入 PostgreSQL，关闭时使用内存事件仓储。
