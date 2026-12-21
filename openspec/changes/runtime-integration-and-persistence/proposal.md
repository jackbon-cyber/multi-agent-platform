# Proposal

## Why

当前 `TurnExecutor` 是 `DeterministicTurnExecutor`（确定性桩），仓储也全是内存实现：
进程重启数据即丢失，智能体回复与真实模型无关。产品因此只能演示，不能使用。

上游 `agent-platform` 已提供真实的执行内核（`AgentRuntime.assemble/invoke`）、编排、
模型接入（`ModelProviderPort`、`HttpModelProvider`）、工具、记忆与 RAG，但**它的定义/会话/事件存储
同样是内存实现**。所以「接入真实运行时」与「自建持久化」必须同时解决，缺一不可。

## What Changes

- `TurnExecutor` 新增适配器实现，把上游 `AgentRuntime` 收窄为本工程语义；`DeterministicTurnExecutor`
  保留为测试替身，不再是默认生产实现。
- 上游执行失败、超时、不可用等情况统一归一为既有错误信封（`ErrorResponse`），必要时新增错误码。
- 新增 PostgreSQL 持久化仓储（Flyway 管理 schema），实现既有的
  `AgentDefinitionRepository` / `AgentSessionRepository` 端口；`InMemory*` 实现保留给测试。
- 通过 Spring 配置在「内存实现」与「PostgreSQL 实现」之间切换。
- 不引入 `agentos-agent-bridge`：它依赖 `agentos-ontology-bridge`，会破坏「不耦合本体」边界。

## Capabilities

### New Capabilities

- `runtime-execution`: 把一轮对话委派给上游运行时并归一化其结果与失败，包括运行时不可用时的降级与错误映射。
- `platform-persistence`: 以 PostgreSQL 持久化智能体定义、版本、会话与事件，保证租户隔离、版本不可变与事件顺序在重启后依然成立。

### Modified Capabilities

（无。现有 `agent-session` / `agent-registry` 的需求文本不变，本次是它们的实现从桩/内存换成真实实现；
新增的失败语义与持久化语义由上面两个新能力承载。）

## Impact

- 代码：`application/session/TurnExecutor.java` 新增适配实现；`infrastructure/*` 新增 JDBC 仓储；
  `config/PlatformConfiguration.java` 增加条件装配。
- 依赖：新增 PostgreSQL JDBC 驱动、Flyway、Spring JDBC；不新增任何 `ontology-*` 依赖。
- 数据：新增数据库 schema 与迁移脚本。
- 接口：公开 REST 契约不变；错误码可能新增一项（上游运行时失败）。
- 测试：新增仓储契约测试（内存与 JDBC 共用同一套断言）与运行时适配器测试。
