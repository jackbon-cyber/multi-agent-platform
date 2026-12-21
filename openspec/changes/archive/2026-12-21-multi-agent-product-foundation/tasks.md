# Tasks

## 1. 工程骨架

- [x] 1.1 创建根 `pom.xml`：Java 21、Spring Boot 3.3.5、依赖 `agent-platform-starter` 与 `agentos-spi`，**不引入任何 `ontology-*`**；`mvn -q dependency:tree` 输出中无 `ontology` 字样
- [x] 1.2 建立包骨架 `api / application / domain / infrastructure / config` 与启动类 `MultiAgentPlatformApplication`
- [x] 1.3 添加架构守护测试：断言 `domain` 包下无 Spring 注解、`api` 包不直接依赖 `infrastructure` 包

## 2. 领域模型与仓储

- [x] 2.1 定义 `AgentDefinition`、`AgentVersion`、`AgentSession`、`SessionState` 与相应 ID 值对象
- [x] 2.2 定义仓储接口 `AgentDefinitionRepository`、`AgentVersionRepository`、`AgentSessionRepository`（方法签名强制带租户参数）
- [x] 2.3 实现内存仓储，含 `(tenant, name)` 唯一约束与分页游标
- [x] 2.4 单元测试：版本号单调递增、唯一约束冲突、跨租户不可见、分页游标遍历不重不漏

## 3. 租户与安全

- [x] 3.1 实现 `ApiKeyTenantResolver`：从 `X-API-Key` 推导租户，未知/缺失返回 401
- [x] 3.2 编写测试证明请求头/请求体中的 `tenantId` 被忽略
- [x] 3.3 编写跨租户访问测试：A 凭证访问 B 资源返回 404 且不含任何资源内容

## 4. API 契约与错误处理

- [x] 4.1 定义错误码枚举与统一错误信封 DTO
- [x] 4.2 实现全局异常处理器，映射领域异常到错误码；未预期异常返回 `INTERNAL_ERROR` 且不带堆栈/类名
- [x] 4.3 实现请求 ID 过滤器（`X-Request-Id` 透传或生成，回写响应头与 MDC）
- [x] 4.4 契约测试：断言实际返回的错误码都存在于文档集合中
- [x] 4.5 实现 `CAPABILITY_NOT_ENABLED` 能力查询端点，并在未装配插件时返回该码而非 500

## 5. 智能体注册端点

- [x] 5.1 `POST /api/v1/agents`：创建定义并自动产生版本 1
- [x] 5.2 `POST /api/v1/agents/{id}/versions`：追加不可变版本
- [x] 5.3 `GET /api/v1/agents/{id}` 与 `GET /api/v1/agents/{id}/versions/{n}`
- [x] 5.4 `GET /api/v1/agents`：分页列表，页大小上限受控
- [x] 5.5 MockMvc 测试：每个端点成功路径 + 至少一条失败路径；含空名、重名、未知版本

## 6. 会话与轮次

- [x] 6.1 适配上游 `SessionManager` 与 `AgentRuntime` 为 `TurnExecutor` 接口
- [x] 6.2 `POST /api/v1/sessions`：绑定具体版本，未知版本返回 404
- [x] 6.3 `POST /api/v1/sessions/{id}/turns`：空消息 400、已终止会话 409
- [x] 6.4 并发互斥：同一会话第二个轮次返回 `SESSION_BUSY`（双线程测试）
- [x] 6.5 `GET /api/v1/sessions/{id}/events`：事件有序且跨租户不可读
- [x] 6.6 `POST /api/v1/sessions/{id}/terminate`：幂等，重复调用不报错
- [x] 6.7 测试：会话绑定版本后，发布新版本不改变该会话行为

## 7. 可观测性

- [x] 7.1 `/healthz`：恒 200，不检查依赖
- [x] 7.2 `/ready`：依赖不可用时 503 并在响应体列出依赖名；`/healthz` 仍 200
- [x] 7.3 `/metrics`：按路由与结果计数、延迟直方图；测试证明用户输入（智能体名）不进入标签
- [x] 7.4 测试：指标输出可被标准文本解析格式解析

## 8. 文档与端到端验证

- [x] 8.1 生成 OpenAPI 描述并提交到 `docs/api/openapi.md`
- [x] 8.2 编写 `README.md`：定位、边界（不内嵌本体）、快速启动、API 一览
- [x] 8.3 编写端到端脚本：真实端口启动 → 创建定义 → 发一轮 → 读事件 → 查指标，全部断言通过
- [x] 8.4 `mvn -q verify` 全绿；输出测试数量与耗时
