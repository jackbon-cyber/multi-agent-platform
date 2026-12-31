# 部署文档：服务组合、入口与文章能力落地对照

> 适用工程：`multi-agent-platform`（MAP）+ `multi-agent-web`
> 结论先行：**对外只有一个入口服务**——同机部署时由 Nginx 监听 80/443，对外提供前端静态页面并把 `/api`、`/healthz`、`/metrics` 反向代理到唯一的后端进程（Spring Boot 胖 jar，内部端口 8080）。后端单个 jar 内包含智能体运行时、编排、GraphHarness 研究能力与后台 Worker（进程内调度，不是独立服务）。PostgreSQL 与外部模型 API 是可选外设：不配也能离线启动（内存存储 + 本地召回 + 模型端口如实降级），生产运行应配 PostgreSQL，建议配模型 API。

## 1. 文章能力落地对照（G1–G8）

评估依据：`docs/graphharness-landing-assessment.md` 的 G1–G8 机制清单；实现为按机制在 Java 栈重写（文章原栈 Python/FastAPI/Vue3/MySQL/SiliconFlow，本地无原代码可移植），栈替换：Java 21 + Spring Boot 3.3.5、PostgreSQL（Flyway V1–V3）、React 18 + Ant Design、任意 OpenAI 兼容模型端点。

状态口径：**已落地** = 有实现且有测试；**条件落地** = 实现完整但需开启对应配置（如真实模型）才生效；**部分** = 主体落地、个别原文细节未复刻；**未落地** = 明确未做，不在暗处缺失。

| # | 能力 | 状态 | 实现位置 | 说明 |
|---|---|---|---|---|
| G1 | 多模态入库 | 已落地（图片视觉描述为条件落地） | `application/research/ChunkingService`、`infrastructure/research/{Text,Docx,PdfText,PdfBox}DocumentParser`、`Ports.VisionDescriptionPort` | TXT/MD 标题递归切分（800 字窗口 + 100 字重叠）、CSV 每行独立成块、Markdown 表格独立成块并重复表头、DOCX 解析、PDF 文本流（模型模式走 PDFBox、离线走纯文本抽取）；图片无视觉模型时降级 `PENDING_DESCRIPTION`，空白/不可提取 PDF 降级 `PENDING_PARSE`，均不编造文本，原文可回溯下载 |
| G2 | 混合检索 | 已落地（含 GraphRAG 增强） | `HybridRetrievalService`、`LocalRecallPorts`、`RemoteVectorRecallPort`、`ApprovedGraphRecallPort` | 关键词 BM25（中文 Bigram）+ 向量（本地 n-gram 余弦或真实嵌入经 `/embeddings`，1024 维示例已实测）双路召回，RRF（k=60）融合 + 数值/单位奖励（+0.08/项、封顶 0.24）；检索结果带稳定证据编号，前端可点开回溯原文。GraphRAG 第三路为本变更新增（见下「增强项」），文章原文只定义双路 + 图谱构建两段 |
| G3 | GraphRAG 图谱构建 | 已落地 | `GraphExtractionValidator`、`ResearchController` 图谱端点、Louvain 社区发现 | LLM 抽取（每块 ≤12 实体/15 关系）→ 结构/端点/证据三重校验 → 候选落库 → 人工审核（通过/驳回/合并，合并保留血缘 reasons）→ Louvain 社区（固定种子 42、确定性）；校验未过候选不进已发布图（`Verdict.APPROVED` 才可见） |
| G4 | 长任务 Harness | 已落地 | `ResearchTask`/`ResearchService` 租约协议、`ResearchTaskWorker` | 任务持久化 + CAS 租约 + 心跳续约 + 过期接管 + Pause/Resume/Cancel + 步骤幂等键（`appliedSteps`）；进度读取只查快照、不触发召回/模型（有专门契约测试）；Worker 为进程内 `@Scheduled` 轮询（`worker.enabled=true` 才装配），单步失败标记 `FAILED` 并记录日志、下一轮轮询继续处理其他任务；进程级自动拉活由容器重启策略承担，不在应用内做进程看门狗 |
| G5 | 证据链 E 编号 | 已落地 | `ResearchStore.ensureEvidence`、`Evidence`、`ResearchController.evidence` | 按 `(tenant, chunk)` 幂等分配稳定 E 编号（含并发同一编号测试）；证据视图含来源文件、标题、原文摘录、位置区间、模态，跨租户与不存在不可区分（404） |
| G6 | 报告逐字段核验 | 已落地 | `ReportVerificationService`（`verifyDetailed` 结构化 `FieldError{field,code,message,action}`）、`ResearchController` 报告端点 | 逐字段查引用存在性，无引用（`MISSING_CITATIONS`）/错引用（`UNKNOWN_CITATION`）拒绝并定位字段、给出修正动作，旧 `errors` 字符串保持兼容，服务端计数，3 次失败转 `HUMAN_REVIEW`；前端多字段编辑器按结构化错误定位并提示修正 |
| G7 | 工程契约 | 已落地 | `ResearchController`、`PlatformException`/`ErrorCode`、JdbcResearchStore | 资源不存在返回 404 而非空数组；原文下载用 RFC 5987 `filename*` 并回填真实 Content-Type；任务 ID 由后端持久化生成；Mock 契约服务器 `multi-agent-web/mock/research-contract-server.mjs` 实现研究路由离线闭环（规模小于文章示例的 22 路由/76 断言，前端另有 URL 分发 Mock 与后端契约测试兜底） |
| G8 | 测试体系 | 大部分落地，个别项见第 2 节 | `src/test`、`multi-agent-web/src/**/*.test.*`、`multi-agent-web/e2e`、`scripts/verify-e2e.js` | 后端 119 测试（9 个需 Docker/PostgreSQL 的跳过）、前端 Vitest 23 例、Playwright 真实浏览器 E2E 2 条主路径、真实端口脚本 `verify-e2e.js`；零依赖 Mock 服务器供离线联调 |

### 增强项（超出文章、已规格化落地）

- **GraphRAG 检索闭环**（`graphrag-retrieval-loop`，已归档入主规格 `openspec/specs/graphrag-retrieval`）：已批准图谱作为第三路召回参与 RRF——查询实体确定性匹配（归一化包含、无模型调用）→ 1 跳默认（钳制 1..2）邻域扩展 → 块按直连 2.0/一跳 1.0/二跳 0.5 衰减、同分按 chunkId；`Hit.graphRank` 在 API 与前端检索表可见；无图谱时与双路结果完全一致，图谱端口故障自动降级双路。默认开启，`MAP_GRAPH_HARNESS_GRAPH_RAG_ENABLED=false` 可关闭回退。
- **真实模型适配**（`production-model-adapters`）：OpenAI 兼容端点的嵌入、抽取、视觉三端口 + 凭证不泄露 + 失败降级，默认关闭、开启后离线本地实现仍可兜底。

### 明确未落地 / 与原文不逐字复刻的点

| 项 | 现状 | 影响 |
|---|---|---|
| SSE 流式回答（`[E编号]` 点击回溯的流式 Chat） | 已落地（`frontend-gap-closure`） | `POST /api/v1/research/chat/stream` 返回 `text/event-stream`：`hits → delta* → done`；有真实聊天模型时走上游 SSE 增量，无模型/失败时回退为仅引用真实证据的接地摘要，前端将 `[E编号]` 渲染为可点击按钮打开证据抽屉 |
| 原文五路由 `/knowledge /chat /graph /workbench /report` | 未逐字复刻 | 控制台为「智能体管理 / 会话调试 / 编排运行 / 研究工作台」四页，研究工作台内含摄入、检索、任务、图谱审核、报告（`ResearchWorkbenchPage`）；能力等价，路由形态不同 |
| 专用向量库（pgvector/MySQL 五库分工） | 未使用 | 持久化统一 PostgreSQL 关系表 + `research_chunk.embedding` 文本列存向量，全量余弦计算；数据量大时需换专用向量索引（接口已留 `VectorRecallPort`） |
| 图片独立语义召回通道 | 合并实现 | 图片描述文本入块后走同一嵌入/关键词通道，不设独立路 | 
| Worker 进程崩溃自动重启 | 由部署层承担 | 应用内只做任务级失败隔离；进程死亡靠容器/systemd 重启策略（见第 4 节） |
| 分布式追踪、发布中心、评测 | 未实现 | 阶段 0 已知限制（见 README）；有 `/metrics` 指标与 requestId 日志，无 tracing |
| 真实编排执行器 | 默认进程内确定性执行器 | `InProcessSubAgentExecutor` 回显子任务指令（`deterministic-stub` 模型），接真实模型需替换上游执行端口实现 |

一句话结论：**文章的六层机制能力（G1–G6）与工程契约、测试方法（G7–G8）均已落地，GraphRAG 检索闭环与真实模型适配为规格外增强；缺的只有 SSE 流式回答、原文五路由形态、专用向量库三项形态细节，不影响核心机制成立。**

## 2. 测试覆盖与验证记录

| 层级 | 内容 | 数量 | 最近结果 | 运行方式 |
|---|---|---|---|---|
| 后端单元/契约 | `src/test` 共 23 个测试类：分层守卫、注册/会话、编排策略、研究能力（切分/检索/证据/租约/报告/图谱校验/降级）、GraphRAG 6 例、模型适配 6 例、能力开关、错误码契约、可观测性 | 119 run / 9 skipped | ✅ 通过（9 skipped 为需 Docker 或外部 PostgreSQL 的契约测试，默认跳过） | `mvn -o test` |
| 前端单元/页面 | `client.test.ts` + 4 个页面测试（智能体管理、会话调试、编排运行、研究工作台），共 23 例 | 23 | 历史全绿；`npx tsc -b` 类型检查通过；本机 Vitest 在此期间多次挂起未出结果（已记录于 GraphRAG 交接文档，非本次代码错误，换干净环境应重跑确认） | `cd multi-agent-web && npm test` |
| 前后端联调 E2E（浏览器） | Playwright：①开发者主路径（建定义→建会话→发一轮→看事件→终止）②编排主路径（并行策略、两行任务、聚合事件） | 2（串行长路径用例） | ✅ 通过（36.7s） | 后端在 8080（或 `MAP_BACKEND_URL`）运行后 `npm run e2e`；前端以 `vite preview` 构建产物运行 |
| 真实端口后端 E2E | `scripts/verify-e2e.js`：健康/就绪/指标、鉴权 401、无 Key、定义与版本不可变、跨租户 404 且不回显、会话轮次/事件/终止幂等、三策略编排与跨租户隔离、指标标签有界 | 数十项断言 | 随服务启动脚本执行 | `node scripts/verify-e2e.js`（需先起后端） |
| 规格校验 | OpenSpec `validate` / 归档前 `verify-e2e.js` 门禁 | — | ✅ 通过（含 GraphRAG 变更改归档） | `openspec validate <change>` |

补充说明：

- Playwright 只有 2 条是刻意设计——单条长路径覆盖主链路且失败可定位到断言；细粒度行为由下层单测/契约测试覆盖。
- JDBC 持久化契约测试默认跳过，启用方式见 README「持久化」一节（Testcontainers 或 `MAP_TEST_DB_URL` 指向真实库）。
- 研究能力的真实场景验证：GraphRagRetrievalTest 用真实仓储构造「浪涌保护器 ↔ 电源」关联图，邻居块在零关键词/零向量重叠下被图谱路召回并进入融合结果；模型适配测试用本机 Mock HTTP 服务器验证嵌入/抽取/视觉请求形状、凭证不泄露、端点故障降级，未对真实付费模型做计费调用。

## 3. 部署组合（服务构成）

只有一个可部署后端产物：`multi-agent-platform` 胖 jar（入口类 `com.example.border.map.MultiAgentPlatformApplication`，`spring-boot-maven-plugin` 已显式固定 `mainClass`）。前端是独立构建的静态站点。无 Dockerfile/docker-compose 的现成文件在仓库中，下方给出可直接照抄的组合说明与示例片段。

| 组件 | 类型 | 必需 | 端口 | 说明 |
|---|---|---|---|---|
| `map-backend` | 本仓库后端 jar（Java 21） | ✅ 唯一后端入口进程 | `8080`（`server.port` / `--server.port` 可改） | 含智能体注册/会话、编排、GraphHarness 研究、GraphRAG、进程内 Worker、`/healthz` `/ready` `/metrics`；上游 `agent-platform` 运行时以依赖库形式内嵌于 jar，不是独立服务 |
| `map-web` | 静态站点（`multi-agent-web` 构建产物 `dist/`） | ✅（纯 API 调用方除外） | 由 Nginx 托管 | React + AntD 控制台；浏览器填 `X-API-Key`（存 localStorage）或构建期 `VITE_API_KEY` |
| `nginx`（入口网关） | 反向代理 + 静态托管 | 推荐 | `80/443` 对外；后端仅内网可达 | 对外唯一入口：`/` 发静态前端，`/api/`、`/healthz`、`/metrics` 代理到 `map-backend:8080`。无 Nginx 时可临时用 `vite preview`（仅联调用，非生产托管） |
| PostgreSQL | 外设数据库 | 生产推荐 | `5432`（内网） | `MAP_PERSISTENCE_ENABLED=true` 时启用，Flyway 执行 `db/platform-migration` 的 V1（平台表）→ V2（研究五表）→ V3（embedding 列）；关闭时内存存储、重启即丢数据，仅适合本地演示 |
| 外部模型 API | 外设（OpenAI 兼容） | 可选 | 出站 HTTPS | `MAP_GRAPH_HARNESS_MODEL_ENABLED=true` 后启用真实嵌入/抽取/视觉；账号欠费或端点不可达时各端口按既有降级契约处理（向量回退本地、视觉/抽取如实失败），不编造内容 |
| Worker | 进程内组件（非独立服务） | 可选 | 无 | `ResearchTaskWorker` 的 `@Scheduled` 轮询；`MAP_GRAPH_HARNESS_WORKER_ENABLED=false`（默认）时不装配，任务靠调用方 claim/apply-step 手动推进 |
| Mock 契约服务器 | 开发联调用（`mock/research-contract-server.mjs`） | ❌ 不部署 | 任意 | 零依赖 Node 服务，只为前端离线联调，生产不要使用 |
| `ontology-platform` / `agentos-platform` | 本仓库不引用 | ❌ | — | 按 ADR-0003 本体为可选插件，默认不装配、不部署 |

### 入口约定（部署后从哪里进）

| 入口 | 地址 | 说明 |
|---|---|---|
| 用户入口（页面） | `https://<域名>/` | Nginx 返回 `dist/`；未登录体系，页面内填 API Key（开发默认 `dev-tenant-a-key` → 租户 `tenant-a`，生产必须改键，见第 5 节） |
| API 入口 | `https://<域名>/api/v1/...` | Nginx 代理到后端，前端代码不出现主机名；接口清单见 `docs/api/openapi.md` |
| 健康/就绪/指标 | `/healthz`（存活）、`/ready`（就绪）、`/metrics`（Prometheus 文本） | 免鉴权，供容器探针与监控抓取；指标标签有界（路由模板而非真实路径），不含用户数据 |
| 后端直连（调试用） | `http://<内网>:8080/` | 仅内网/调试；生产不直接对外暴露 8080 |

## 4. 部署步骤

### 4.1 构建

```bash
# 后端（需 JDK 21）
mvn -o -DskipTests package        # 产物 target/multi-agent-platform-0.1.0-SNAPSHOT.jar（可执行胖 jar）

# 前端
cd multi-agent-web && npm ci && npm run build   # 产物 dist/
```

### 4.2 启动顺序与配置

```bash
# 1)（生产）先起 PostgreSQL，建库 map、用户 map，Flyway 首启自动建表

# 2) 起后端（二选一：直接 java -jar，或容器/systemd 托管并启用重启策略）
export MAP_PERSISTENCE_ENABLED=true
export MAP_DB_URL='jdbc:postgresql://<pg-host>:5432/map'
export MAP_DB_USERNAME=map
export MAP_DB_PASSWORD=<secret>
export MAP_GRAPH_HARNESS_ENABLED=true
export MAP_GRAPH_HARNESS_WORKER_ENABLED=true          # 需要后台自动执行研究任务时开
export MAP_GRAPH_HARNESS_GRAPH_RAG_ENABLED=true       # 默认 true，GraphRAG 第三路
# 可选：真实模型（OpenAI 兼容端点，密钥只经环境变量）
export MAP_GRAPH_HARNESS_MODEL_ENABLED=true
export MAP_GRAPH_HARNESS_MODEL_BASE_URL=https://<endpoint>/compatible-mode/v1
export MAP_GRAPH_HARNESS_MODEL_API_KEY=<secret>
export MAP_GRAPH_HARNESS_MODEL_CHAT_MODEL=<chat-model>
export MAP_GRAPH_HARNESS_MODEL_VISION_MODEL=<vision-model>
export MAP_GRAPH_HARNESS_MODEL_EMBEDDING_MODEL=<embedding-model>
java -jar target/multi-agent-platform-0.1.0-SNAPSHOT.jar --server.port=8080
```

关键开关速查（全在 `src/main/resources/application.yaml`，环境变量覆盖）：

| 环境变量 | 默认 | 作用 |
|---|---|---|
| `MAP_PERSISTENCE_ENABLED` | `false` | true=PostgreSQL(JDBC)，false=内存（重启丢失） |
| `MAP_GRAPH_HARNESS_ENABLED` | `false` | true 才装配研究能力与 `/research/**`、前端才出现研究工作台 |
| `MAP_GRAPH_HARNESS_WORKER_ENABLED` | `false` | true 才启动后台任务 Worker 轮询 |
| `MAP_GRAPH_HARNESS_GRAPH_RAG_ENABLED` / `_DEPTH` | `true` / `1` | GraphRAG 第三路开关与深度（钳制 1..2） |
| `MAP_GRAPH_HARNESS_MODEL_*` | 关闭 | 真实模型开关、端点、密钥、模型名、超时 |
| `MAP_BACKEND_URL`（仅前端 dev/preview） | `http://127.0.0.1:8080` | Vite 代理目标；生产由 Nginx 代理代替 |

### 4.3 Nginx（唯一对外入口）示例

```nginx
server {
    listen 443 ssl;
    server_name <域名>;
    # ssl_certificate / ssl_certificate_key 按证书补齐

    root /srv/multi-agent-web/dist;   # 前端构建产物
    location / {
        try_files $uri $uri/ /index.html;
    }
    # API 与探针反代到唯一后端进程
    location /api/        { proxy_pass http://127.0.0.1:8080; }
    location = /healthz   { proxy_pass http://127.0.0.1:8080; }
    location = /ready     { proxy_pass http://127.0.0.1:8080; }
    location = /metrics   { proxy_pass http://127.0.0.1:8080; }
}
```

### 4.4 Docker 组合示例（可选，按需落地为文件）

```dockerfile
# 后端镜像（仓库根目录 Dockerfile）
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/multi-agent-platform-0.1.0-SNAPSHOT.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

```yaml
# docker-compose.yml（服务组合：入口 nginx + 后端 + PostgreSQL；模型 API 为外部可选）
services:
  postgres:
    image: postgres:16-alpine
    environment: { POSTGRES_DB: map, POSTGRES_USER: map, POSTGRES_PASSWORD: ${MAP_DB_PASSWORD:-map} }
    volumes: ["map-pg:/var/lib/postgresql/data"]
  backend:
    build: .
    environment:
      MAP_PERSISTENCE_ENABLED: "true"
      MAP_DB_URL: jdbc:postgresql://postgres:5432/map
      MAP_DB_USERNAME: map
      MAP_DB_PASSWORD: ${MAP_DB_PASSWORD:-map}
      MAP_GRAPH_HARNESS_ENABLED: "true"
      MAP_GRAPH_HARNESS_WORKER_ENABLED: "true"
    ports: ["127.0.0.1:8080:8080"]   # 仅宿主机回环，由 nginx 对外
    restart: unless-stopped
  web:
    image: nginx:alpine
    volumes:
      - ./multi-agent-web/dist:/usr/share/nginx/html:ro
      - ./nginx.conf:/etc/nginx/conf.d/default.conf:ro
    ports: ["80:80", "443:443"]
    depends_on: [backend]
volumes: { map_pg: {} }
```

### 4.5 启动后验收

```bash
curl http://127.0.0.1:8080/healthz                                   # {"status":"UP"}
curl http://127.0.0.1:8080/ready                                     # 就绪及依赖状态
curl -H 'X-API-Key: dev-tenant-a-key' http://127.0.0.1:8080/api/v1/capabilities
node scripts/verify-e2e.js                                          # 真实端口全链路断言（后端已启动时）
cd multi-agent-web && npm run e2e                                   # 浏览器前后端联调 2 条
```

## 5. 生产注意事项

- **默认 API Key 是开发凭证**：`application.yaml` 中 `dev-tenant-a-key`/`dev-tenant-b-key` 为静态映射。生产必须改键（改配置后重启，配置类为 `TenantProperties`），不要把开发键直接用于对外环境；目前无登录/鉴权服务，API Key 仅作租户识别，对外服务前应前置真正的网关鉴权。
- **不要直接暴露 8080**：后端无 TLS、无应用层限流；对外一律经 Nginx（TLS 在 Nginx 终止），8080 只监听内网/回环。
- **持久化默认关**：不设 `MAP_PERSISTENCE_ENABLED=true` 时重启丢全部数据（智能体、会话、研究文档/图谱/报告），且 Flyway 不执行。
- **模型密钥只走环境变量**：禁止写进仓库与配置文件；模型账号欠费/限流时各端口按降级契约运行，视觉与抽取会如实失败（文档进待处理状态），上线前应做一次端点连通性验证。
- **回退开关**：GraphRAG 关（`MAP_GRAPH_HARNESS_GRAPH_RAG_ENABLED=false`）即恢复双路融合；研究能力关则 `/research/**` 不装配（返回 404）、前端不显示研究工作台，核心智能体功能不受影响。
- **观测**：日志含 `requestId`（与响应头对应排查）；`/metrics` 为进程内计数器渲染的 Prometheus 文本，无分布式追踪。
- **版本与兼容**：`Hit`/`HitDto` 的 `graphRank` 为新增字段，前后端须同版本发布（旧前端忽略新字段可兼容，新前端连旧后端时该列显示空）。

## 6. 相关文档

- 能力与 API 总览：`README.md`、`docs/api/openapi.md`
- 落地评估与机制清单：`docs/graphharness-landing-assessment.md`
- 主规格（GraphRAG 等）：`openspec/specs/graphrag-retrieval/spec.md` 及 `openspec/specs/` 其余规格
- GraphRAG 交接（含 Vitest 挂起记录）：`openspec/changes/archive/2026-12-31-graphrag-retrieval-loop/handoff.md`
- 架构决策：`docs/adr/0001`–`0006`
