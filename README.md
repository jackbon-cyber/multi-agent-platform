# Multi-Agent Platform (MAP)

面向开发者的通用多智能体产品。开发者在这里注册智能体、开会话跑轮次、观测链路，
**不需要理解任何业务本体**。

## 定位与边界

| 层 | 工程 | 职责 |
|---|---|---|
| 智能体运行时 | `agent-platform` | 执行内核、会话、记忆、工具、沙箱、技能 |
| 业务语义层 | `ontology-platform` | 对象、关系、规则、动作、指标 |
| 语义桥 + 控制面 | `agentos-platform` | 本体与智能体之间的桥接、企业控制面 |
| **开发者产品** | **本工程** | 注册、编排、调试、评测、发布、观测 |

本工程**不引用** `ontology-platform`。本体如需接入，作为可选插件实现（见
`docs/adr/0003-ontology-as-optional-plugin.md`）。A2A / A2UI 契约直接依赖
`agentos-spi`，不复制代码（见 `docs/adr/0001-independent-product-repository.md`）。

## 快速开始

```bash
# 构建（需要 JDK 21）
mvn -q clean package

# 启动
java -jar target/multi-agent-platform-0.1.0-SNAPSHOT.jar

# 端到端验证（服务已启动时）
node scripts/verify-e2e.js
```

### 前端控制台

```bash
cd multi-agent-web
npm install

npm run dev     # http://localhost:5173，开发服务器已代理 /api 到 8080
npm test        # Vitest 单元与页面测试
npm run build   # 类型检查 + 生产构建

# 浏览器端到端（需要后端已在 8080 运行）
npm run e2e
```

控制台顶部可以填写 API Key（保存在浏览器 localStorage）；不填则使用构建期
`VITE_API_KEY` 或开发默认值 `dev-tenant-a-key`。

开发期凭证（`src/main/resources/application.yaml`）：

| API Key | 租户 |
|---|---|
| `dev-tenant-a-key` | `tenant-a` |
| `dev-tenant-b-key` | `tenant-b` |

## API 一览

完整契约见 [`docs/api/openapi.md`](docs/api/openapi.md)。基础路径 `/api/v1`。

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/agents` | 创建定义并产生版本 1 |
| GET | `/agents` | 分页列出 |
| GET | `/agents/{id}` | 读取定义 |
| POST | `/agents/{id}/versions` | 追加不可变版本 |
| GET | `/agents/{id}/versions/{n}` | 读取指定版本 |
| POST | `/sessions` | 创建会话（绑定版本） |
| POST | `/sessions/{id}/turns` | 执行一轮 |
| GET | `/sessions/{id}/events` | 读取事件 |
| POST | `/sessions/{id}/terminate` | 终止（幂等） |
| GET | `/orchestration/strategies` | 编排策略目录 |
| POST | `/sessions/{id}/orchestration/runs` | 执行一次多智能体编排 |
| GET | `/capabilities` | 已启用的可选能力（含 `multi-agent-orchestration`） |
| POST/GET | `/research/documents` | 文档摄入与列表（需 `MAP_GRAPH_HARNESS_ENABLED=true`） |
| GET | `/research/documents/{id}/original` | 原文下载（RFC 5987 文件名） |
| POST | `/research/search` | 混合检索（RRF + 单位奖励，稳定 E 编号） |
| GET | `/research/evidence/{evidenceId}` | 证据回溯 |
| POST/GET | `/research/tasks/**` | 长任务租约/心跳/暂停恢复取消/抽取 |
| GET/POST | `/research/graph/**` | 图谱候选、审核合并、社区发现 |
| POST/GET | `/research/reports/**` | 报告创建与逐字段核验 |
| GET | `/healthz` `/ready` `/metrics` | 可观测性（免鉴权） |

### 示例

```bash
curl -X POST http://localhost:8080/api/v1/agents \
  -H "X-API-Key: dev-tenant-a-key" -H "Content-Type: application/json" \
  -d '{"name":"code-reviewer","instruction":"review strictly"}'
```

## 设计要点

- **租户由服务端推导**：只认 `X-API-Key`，请求里的 `tenantId` 一律忽略。
- **版本不可变**：会话绑定具体版本号，发布新版本不改变在跑的会话。
- **跨租户一律 404**：不返回 403，避免泄露资源是否存在。
- **分层强制**：`domain` 是纯 Java，`api` 不得直接依赖 `infrastructure`，由
  `ArchitectureGuardTest` 实际断言。
- **指标标签有界**：只用路由模板与结果枚举，用户输入不进入标签。

## 持久化（PostgreSQL）

默认使用内存存储，进程重启后数据丢失。启用持久化：

```bash
export MAP_PERSISTENCE_ENABLED=true
export MAP_DB_URL=jdbc:postgresql://localhost:5432/map
export MAP_DB_USERNAME=map
export MAP_DB_PASSWORD=map
mvn spring-boot:run   # Flyway 自动执行 V1__create_agent_tables.sql
```

切回内存模式：取消 `MAP_PERSISTENCE_ENABLED`（或设为 `false`）即可，两个仓储通过
`@ConditionalOnProperty` 互斥装配，不需要改代码。

迁移验证测试（需真实 PostgreSQL，可用 `MAP_TEST_DB_URL` 指向外部数据库）：

```bash
MAP_TESTCONTAINERS=true MAP_TEST_DB_URL=jdbc:postgresql://localhost:5432/map_contract \
  mvn -Dtest=JdbcAgentDefinitionRepositoryContractTest,JdbcAgentSessionRepositoryContractTest,RestartDurabilityTest test
```

## 多智能体编排

控制台「编排运行」页或在已有会话上调用编排 API。用户输入按行拆分为子任务：

```bash
curl -X POST http://localhost:8080/api/v1/sessions/{sessionId}/orchestration/runs \
  -H "X-API-Key: dev-tenant-a-key" -H "Content-Type: application/json" \
  -d '{"definitionId":"...","versionNumber":1,"strategy":"SEQUENTIAL","input":"first task\nsecond task"}'
```

| 策略 | 行为 |
|---|---|
| `SEQUENTIAL` | 按行顺序派发；子任务超时/取消后停止后续派发 |
| `PARALLEL` | 先派发全部子任务，再按原顺序等待汇合 |
| `HANDOFF` | 把前序输出放进后序任务的 `priorOutput` 上下文，前序无输出则运行失败 |

策略由 `OrchestrationStrategy` 接口 + `Map<StrategyId, ...>` 注册表路由，新增策略无需改运行服务。
边界说明：`agent-platform` 提供子任务执行端口（`SubAgentExecutorPort`）与 `multiagent` 能力声明/提示词配置，但**不提供**本平台的编排运行生命周期（run 创建/查询/取消、REST API、会话事件投影、租户隔离、控制台）；这些由本平台实现（ADR-0006）。

执行通过 `SubAgentExecutionPort` 适配上游 `agent-platform` 的 `SubAgentExecutorPort`（ADR-0006）；
默认装配 `InProcessSubAgentExecutor`，以进程内确定性逻辑回显子任务指令，不是真实模型输出；可替换为其它上游实现。
编排事件写入同一会话事件流：`SUBTASK_DISPATCHED` / `SUBTASK_COMPLETED` / `SUBTASK_TIMED_OUT` /
`SUBTASK_CANCELLED` / `HANDOFF_RECORDED` / `RUN_AGGREGATED`，租户隔离由会话仓储保证。
失败与重试：子任务超时不抛异常，运行返回 `FAILED` 且事件流保留超时原因；调用方可对同一会话重试，
不产生跨运行状态复用。

## GraphHarness 研究能力（可选）

默认关闭，启用：`MAP_GRAPH_HARNESS_ENABLED=true`（对应 `map.graph-harness.enabled`）。
关闭时 `/capabilities` 不含 `graph-harness-research`、研究端点未装配、前端无研究工作台入口。

- **摄入（G1）**：TXT/MD/CSV/DOCX/PDF 文本流与图片；标题递归切分、表格独立成块重复表头；
  视觉/解析失败降级 `PENDING_DESCRIPTION`/`PENDING_PARSE`，不编造文本，原文留存可下载。
- **检索（G2）**：BM25 + 本地向量近似双路召回，RRF（k=60）融合 + 数值/单位奖励（+0.08/项，封顶 0.24）。
- **证据（G5）**：按 `(tenant, chunk)` 幂等分配稳定 E 编号（并发同一编号），可回溯原文位置。
- **长任务（G4）**：持久化任务 + CAS 租约 + 心跳续约 + 过期接管 + 暂停/恢复/取消 + 步骤幂等键；
  进度读取只查快照不触发召回/模型。
- **图谱（G3）**：抽取上限 12 实体/15 关系每块；结构/端点/证据三重校验；确定性社区发现；
  审核 APPROVE/REJECT/MERGE（合并保留血缘），未通过永不入已发布图。
- **报告（G6）**：逐字段引用真实性核验，错误定位字段；服务端计数，3 次失败转人工复核。

视觉与抽取为端口（`VisionDescriptionPort`/`ExtractionPort`），默认如实失败端口；
部署方绑定真实模型实现后经同一配置装配，无需改服务代码。JDBC 模式走 `V2__graph_harness.sql`。

离线联调：`node multi-agent-web/mock/research-contract-server.mjs`（零依赖研究路由 Mock）。

完整部署说明（服务组合、唯一入口、构建/配置/验收、生产注意事项）见
[`docs/deployment.md`](docs/deployment.md)；其首节为文章 G1–G8 能力落地对照。

## 阶段 0 已知限制

- 静态 API key，无认证服务。
- 桩模型（`deterministic-stub`）与编排进程内确定性执行器（`InProcessSubAgentExecutor`），未接真实模型。
- 尚无发布中心、评测、分布式追踪。

## 测试

```bash
mvn -B test                              # 后端单元 + Web 层测试
node scripts/verify-e2e.js               # 后端端到端（真实端口，需先启动服务）
cd multi-agent-web && npm test          # 前端单元 + 页面测试
cd multi-agent-web && npm run e2e        # 浏览器端到端（需后端运行）
```
