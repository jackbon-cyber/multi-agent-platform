# Proposal: Orchestration Strategies

## Why

当前平台只能让单个智能体执行会话轮次。开发者要完成需要多角色协作的任务（例如"先由研究员拆解、再由审稿人校验、最后汇合"）时，只能自己在应用侧串联，无法在平台上配置、观测和复用。上游 `agent-platform` 已经提供可取消、带超时的 `SubAgentExecutorPort`，本阶段把它接入产品层，交付可配置的多智能体编排能力。

## What Changes

- 新增编排 API：开发者可创建一次编排运行，指定策略与任务，查询运行状态与结果；运行过程写入会话事件流。
- 新增三种可替换编排策略：顺序流水线（sequential）、并行分派后汇合（parallel）、按条件转交（handoff）。每种策略一个实现，通过接口路由，不使用类型分支。
- 新增任务分解：把编排输入拆解成带独立指令、上下文、超时的子任务，交给上游 `SubAgentExecutorPort` 执行。
- 新增编排事件投影：子任务派发、完成、超时、取消与汇合结果以本平台事件类型写入已有会话事件流，供 API 与控制台读取。
- 前端控制台增加编排运行入口：选择策略、发起运行、查看子任务状态与汇合结果。
- **BREAKING**：无。现有会话与轮次 API 保持兼容；编排为新增能力。

## Capabilities

### New Capabilities

- `orchestration`: 多智能体编排运行的行为契约——策略选择、任务分解与子任务派发、handoff、结果汇合、事件可观测、租户隔离与失败处置。

### Modified Capabilities

- `agent-session`: 会话事件流需要承载编排事件类型（subtask dispatched / completed / timed out / cancelled / aggregated），因此事件类型枚举与读取契约发生行为变化。

## Impact

- 新增包：`domain/orchestration`、`application/orchestration`、`infrastructure/orchestration`，以及对应 API Controller 与 DTO。
- 修改：`domain/session/SessionEventType`（新增编排事件类型）、前端控制台（编排运行页与 API client）。
- 依赖：只引入已有 `agent-platform-spi` / `agent-platform-adapter` 依赖，不新增 `ontology-*`，不触碰 `agentos-agent-bridge`。
- 数据：编排运行与子任务记录复用现有 `agent_session` / `session_event` 持久化；如需要独立运行表则在 design.md 说明并新增 V2 迁移。
