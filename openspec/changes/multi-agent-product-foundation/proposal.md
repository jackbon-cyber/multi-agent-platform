# Proposal

## Why

`agent-platform` 提供了智能体运行时，但它只是内核库：没有产品面、没有租户、没有可观测入口，也没有面向开发者的注册/会话/发布流程。`agentos-platform` 则被明确定位为本体-智能体桥接控制面（见其 ADR-0001/0002 与 `POSITIONING.md`），不是通用产品。

因此需要一个独立的、面向开发者的通用多智能体产品：开发者能在其中注册智能体、开会话跑轮次、观测链路，而完全不需要理解"本体"。本变更交付这个产品的第一个可运行骨架。

## What Changes

- 新建独立仓库 `multi-agent-platform`（groupId `com.example.border`，包根 `com.example.border.map`），以 Maven 依赖引用 `agent-platform-*` 与 `agentos-spi`，**不引用** `ontology-platform`。
- 引入租户隔离：租户由服务端从凭证推导，贯穿 API 与仓储，不采信客户端自报。
- 提供智能体定义的注册与版本化：创建定义、产生不可变版本、按版本查询。
- 提供会话与轮次：创建会话（绑定具体版本）、发送一轮消息、读取事件流。
- 提供可观测入口：健康检查、就绪检查、指标、链路查询。
- 提供统一的错误契约：所有失败以稳定错误码 + 请求 ID 返回。
- 本体保持不装配：相关能力在未启用时返回明确的"未启用"错误码，而非 500。

## Capabilities

### New Capabilities

- `agent-registry`：智能体定义的创建、版本化与按版本读取，含租户隔离与命名约束。
- `agent-session`：会话生命周期与轮次执行，含并发轮次互斥、事件流读取。
- `platform-observability`：健康/就绪/指标端点与请求链路标识。
- `platform-api-contract`：统一错误契约、请求关联 ID、分页与幂等约定。

### Modified Capabilities

（无。这是新工程的首个变更，`openspec/specs/` 为空。）

## Impact

- **新增代码**：`multi-agent-platform` 单模块 Maven 工程，包分层 `api / application / domain / infrastructure / config`。
- **依赖**：`agent-platform-spi`、`agent-platform-core`、`agent-platform-runtime`、`agent-platform-starter`、`agentos-spi`、Spring Boot 3.3.5、JUnit 5、AssertJ。
- **不受影响**：`ontology-platform`、`agentos-platform` 的代码与发布不受本变更影响；`agentos-spi` 仅被作为依赖读取，不修改。
- **运维**：阶段 0 使用上游内存存储，重启后数据不保留（记录在 `design.md` 的已知限制中）。
