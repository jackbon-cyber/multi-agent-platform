# Design

## 1. 工程与依赖

单模块 Maven 工程（见 ADR-0004）：

```
multi-agent-platform/
├── pom.xml
├── GLOSSARY.md
├── docs/adr/
├── openspec/
└── src/
    ├── main/java/com/example/border/map/{api,application,domain,infrastructure,config}
    └── test/java/com/example/border/map/...
```

关键属性（与 `agentos-platform/pom.xml` 保持一致，避免两个工程不同步）：

```
java.version              21
spring-boot.version       3.3.5
junit.version             5.10.5
assertj.version           3.26.3
agentplatform.version     0.1.0-SNAPSHOT
agentos.version           0.1.0-SNAPSHOT
```

依赖：`agent-platform-starter`（内含 spi/core/runtime 传递依赖）、`agentos-spi`（A2A/A2UI 契约）、`spring-boot-starter-web`、`spring-boot-starter-test`。

**不声明** `ontology-*` 任何依赖。

## 2. 包分层与依赖方向

| 包 | 职责 | 允许依赖 |
|---|---|---|
| `api` | Controller、请求/响应 DTO、异常映射 | `application`, `domain` 的只读类型 |
| `application` | 用例编排、事务边界、DTO ↔ 领域转换 | `domain`, `infrastructure` 的接口 |
| `domain` | 实体、值对象、仓储接口、领域异常 | 无（纯 Java） |
| `infrastructure` | 仓储实现、上游 `agent-platform` 适配、租户过滤器 | `domain` |
| `config` | Spring 装配、租户解析、可观测性、错误处理 | 全部（仅装配） |

规则：`domain` 不出现 Spring 注解；`api` 不注入仓储实现；实体不直接序列化给客户端。

## 3. 领域模型

```java
// 定义：可变的元信息壳
AgentDefinition {
  DefinitionId id; TenantId tenant; String name; String description;
  Instant createdAt; Instant updatedAt;
}

// 版本：不可变快照
AgentVersion {
  VersionId id; DefinitionId definitionId; TenantId tenant;
  int versionNumber; String instruction; Instant createdAt;
}
```

- `versionNumber` 从 1 开始，按定义内单调递增，不可回退、不可复用。
- 版本内容不可变：更新定义为"追加新版本"，而不是原地修改。
- 唯一约束：`(tenant, name)` 唯一。

会话侧：

```java
AgentSession {
  SessionId id; TenantId tenant; DefinitionId definitionId; int versionNumber;
  SessionState state;  // ACTIVE / TERMINATED
  Instant createdAt;
}
```

`SessionState` 是枚举（`ACTIVE`、`TERMINATED`），不用布尔字段。

## 4. 上游适配策略

| 需要的能力 | 上游来源 | 本工程做什么 |
|---|---|---|
| 执行一轮对话 | `agent-platform-runtime` 的 `AgentRuntime.invoke(...)` | 适配成 `TurnExecutor` 接口，隔离上游签名 |
| 会话与事件 | `SessionManager`（`create`/`withTurn`/`events`/`terminate`） | 包装，不重写状态机 |
| 租户解析 | `TenantResolver` / `TenantFilter` | 实现 HTTP 版 resolver（从凭证推导） |
| A2A/A2UI 契约 | `agentos-spi` | 阶段 0 只做依赖引入，不暴露端点 |

**不复制上游代码。** 上游接口变化时只改 `infrastructure` 下的适配类。

## 5. API 契约

基础路径 `/api/v1`。

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/agents` | 创建定义并产生版本 1 |
| GET | `/agents` | 分页列出 |
| GET | `/agents/{id}` | 读取定义元信息 |
| POST | `/agents/{id}/versions` | 追加新版本 |
| GET | `/agents/{id}/versions/{n}` | 读取指定版本 |
| POST | `/sessions` | 创建会话（绑定版本） |
| POST | `/sessions/{id}/turns` | 执行一轮 |
| GET | `/sessions/{id}/events` | 读取事件 |
| POST | `/sessions/{id}/terminate` | 终止会话 |
| GET | `/healthz` `/ready` `/metrics` | 可观测性 |

错误信封：

```json
{ "code": "AGENT_NOT_FOUND", "message": "Agent definition not found", "requestId": "..." }
```

## 6. 错误码

| 码 | HTTP | 触发条件 |
|---|---|---|
| `VALIDATION_FAILED` | 400 | 字段缺失、空值、格式错 |
| `DUPLICATE_AGENT_NAME` | 409 | 同租户重名 |
| `AGENT_NOT_FOUND` | 404 | 定义或版本不存在（含跨租户） |
| `SESSION_NOT_FOUND` | 404 | 会话不存在（含跨租户） |
| `SESSION_BUSY` | 409 | 同会话并发轮次 |
| `SESSION_TERMINATED` | 409 | 已终止会话再发消息 |
| `IDEMPOTENCY_KEY_REUSED` | 409 | 同 key 不同 payload |
| `CAPABILITY_NOT_ENABLED` | 501 | 可选能力未装配 |
| `INTERNAL_ERROR` | 500 | 未预期异常（不回传堆栈） |

跨租户一律复用 `*_NOT_FOUND`，不引入 `FORBIDDEN`，避免泄露资源存在性。

## 7. 租户与安全

- 阶段 0 凭证形式：`X-API-Key`，映射表由配置提供（`map.tenants.api-keys`）。缺失或未知一律 401。
- 租户 ID 由服务端从 API key 解析，请求体/请求头里的 `tenantId` 被忽略。
- 所有仓储查询带租户参数，`domain` 层接口签名强制要求租户参数，不给"无租户重载"。

## 8. 可观测性

- `/healthz`：恒 200，不检查依赖。
- `/ready`：检查上游运行时 bean 是否可用；不可用返回 503 并列出名称。
- `/metrics`：沿用 `data-agent-production-gaps` 的 `Metrics` 思路（`LongAdder` + 固定路由标签 + 固定延迟桶），标签值来自枚举而非用户输入。
- 请求 ID：优先取 `X-Request-Id`，否则生成 UUID，回写响应头并进 MDC。

## 9. 测试策略

| 层 | 手段 | 必测 |
|---|---|---|
| 单元 | JUnit 5 + AssertJ | 版本号单调递增、跨租户越权、状态机转换 |
| Web | `MockMvc` | 每个端点的成功 + 至少一条失败路径、错误信封形状 |
| 契约 | 断言错误码集合固定 | 未文档化的错误码测试失败 |
| 并发 | 双线程同一会话 | 第二个轮次得到 `SESSION_BUSY` |
| 集成 | 真实 HTTP 端口 | `/healthz`、`/ready`、`/metrics` 与一轮完整对话 |

## 10. 已知限制（阶段 0 明确接受）

- 内存存储：进程重启后定义、版本、会话全部丢失。
- 无认证服务、无 OAuth：API key 静态配置。
- 无前端界面：只交 OpenAPI 文档。
- 无发布中心、无评测、无分布式追踪（后续变更）。
