# Design

## 上下文

本工程是产品化的薄层：租户隔离、注册表、版本不可变、会话与轮次互斥、事件流、可观测性由本工程定义；
执行内核、编排、模型、工具、记忆、RAG 由上游 `agent-platform` 提供。本变更把「桩执行 + 内存存储」
换成「真实运行时 + 持久化存储」。

关键事实（已核实）：

- 上游入口：`AgentRuntime.assemble(String agentName, String version)` 与 `AgentRuntime.invoke(...)`。
- 上游运行时存储（定义/会话/事件）只有 `InMemory*` 实现，没有可复用的持久化适配器。
- 上游模型接入：`ModelProviderPort`，实现有 `HttpModelProvider`（真实）与 `FixedResponseModelProvider`（测试）。
- `agentos-agent-bridge` 依赖 `agentos-ontology-bridge`，故不引入。

## 决策与取舍

| 决策点 | 选项 | 选定 | 理由 | 不选其他选项的原因 |
|---|---|---|---|---|
| 运行时接入点 | A. 直接在 Controller 调 AgentRuntime；B. 实现 TurnExecutor 端口 | **B** | 端口已是既有抽象，会话/租户/互斥逻辑不动 | A 会把上游类型渗进 api 层，违反分层 |
| 存储策略 | A. 复用上游 store；B. 自建 JDBC 仓储 | **B** | 上游 store 也是内存实现；租户与版本语义由本工程定义 | A 不解决持久化，且削弱隔离语义 |
| 内存实现去留 | A. 删除；B. 保留供测试 | **B** | 单元测试无需数据库，反馈快 | A 会让测试依赖外部数据库，变慢变脆 |
| 适配器切换 | A. 编译期二选一；B. Spring 条件装配 | **B** | 同一份代码支持两种部署 | A 无法在测试与生产间切换 |
| 数据库 | PostgreSQL + Flyway | **PostgreSQL + Flyway** | 上游已出现 Postgres 适配，团队熟悉；迁移脚本可控 | H2 只适合本地；手写 DDL 无法安全升级既有部署 |

## 架构

```
api (Controller)
  └── application (SessionService, AgentRegistryService)      ← 不变
        ├── TurnExecutor (端口)                                ← 不变
        │     ├── DeterministicTurnExecutor (测试替身)          ← 保留
        │     └── AgentRuntimeTurnExecutor (新增适配器)
        │           └── 上游 AgentRuntime.assemble/invoke
        └── Repository (端口)                                  ← 不变
              ├── InMemory* (测试)
              └── Jdbc* (新增) → PostgreSQL (Flyway)
```

分层约束不变：`domain` 不出现 Spring 注解，`api` 不直接依赖 `infrastructure`。
上游类型只出现在 `infrastructure` 的适配器内部。

## 错误映射

| 上游情况 | 平台表现 |
|---|---|
| 正常返回 | 200 + 回复，追加 ASSISTANT_MESSAGE 事件 |
| 执行抛异常 | 500 + 既有错误信封，记录带 `X-Request-Id` 的日志，会话仍可用 |
| 超时 | 同上，超时时长可配置 |
| 会话已终止 / 并发轮次 | 沿用既有 409 错误，**不调用**运行时 |

不向上游泄漏本工程错误码，也不向调用方泄漏上游异常类型。

## 数据模型（草案）

| 表 | 关键列 | 约束 |
|---|---|---|
| `agent_definition` | `id`, `tenant_id`, `name`, `description`, `created_at`, `updated_at` | 主键 `id`；`(tenant_id, name)` 唯一 |
| `agent_version` | `definition_id`, `version_number`, `instruction`, `created_at` | 主键 `(definition_id, version_number)`；不可更新 |
| `agent_session` | `id`, `tenant_id`, `definition_id`, `version_number`, `state`, `created_at` | 主键 `id`；`tenant_id` 索引 |
| `session_event` | `session_id`, `sequence`, `type`, `content`, `created_at` | 主键 `(session_id, sequence)`；`sequence` 每会话递增 |

所有查询都带 `tenant_id` 条件；版本表只允许 INSERT。

## 风险

| 风险 | 缓解 |
|---|---|
| 上游 `AgentRuntime` 签名变化 | 适配器隔离在一个类内 |
| 两套仓储行为漂移 | 共用同一套契约测试 |
| 测试变慢 | 单元测试用内存实现；JDBC 契约测试用 Testcontainers 按需运行 |
| 迁移脚本误改数据 | 迁移只增不改；在空库与已有库两种场景各验证一次 |

## 验收

公开 REST 接口 + 契约测试：重启后数据可读、跨租户 404、版本不可变、事件有序、运行时失败归一为错误信封。
