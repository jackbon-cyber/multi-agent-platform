# GraphHarness 落地评估：通用架构还是业务平台？能否在 MAP 落地？

> 输入：微信公众号文章《万字拆解 GraphHarness：如何用 Deep Agents Harness 打造多模态 GraphRAG 与长任务 Agent 工程系统》全文抓取；`F:\GraphHarness的图片\` 7 张图本地 OCR（rapidocr-onnxruntime，逐图结果见 `D:\myproject\graph-harness-ocr\*.txt`）；`multi-agent-platform`（下称 MAP）源码盘点。
> 流程：spec-driven-flow-pro 模式 A，第 2 步（01 grill）前的材料评估。本文即 approaches 对比的输入，选型停顿点见 §6。

## 1. 结论先行

| 问题 | 结论 |
|---|---|
| GraphHarness 是通用架构还是业务平台？ | **两者都是，但以"通用工程架构 + 一个垂直业务实例"存在**：六层（交互/接入/知识处理/混合检索/图谱/Harness）+ 证据链 + 报告核验是通用方法论；其落地的业务实例是制造业设备技术合规报告（设备型号、标准编号、接线图、浪涌参数等话术硬编码在场景与示例里）。 |
| 能否直接落地使用（拿代码跑）？ | **不能直接拿代码用**。文章未给出源码仓库/许可证，技术栈为 Python+FastAPI+Vue3+MySQL+SiliconFlow 云模型，本地工作区亦无该代码（只有图片与文章）。可直接落地的是**架构与机制**（RRF 公式、三重校验、Lease+Heartbeat、E 编号幂等、逐字段核验等均有可复算的明确规则），须按我方栈重写实现。 |
| 多 Agent 系统（MAP）里能力可复用吗？ | **可复用且复用度高，但必须以"可选能力插件"形态接入**——MAP 的定位是"不内嵌业务本体"的开发者平台（见 `README.md`、`docs/adr/0003-ontology-as-optional-plugin.md`），GraphHarness 的知识/图谱/报告是领域能力，符合 ADR-0003 的插件边界，不应写进 MAP 核心域。 |
| 如果实现，本系统定义为？ | 见 §6 三个 approaches，推荐 A：在 MAP 内以 Java 原生可选能力实现 MVP 切片，复用上游 `agent-platform` 的 pgvector 索引/检索与执行租约模式；新建编排运行持久化（替代当前内存注册表）。 |

## 2. 文章与图片证据（OCR 交叉核对）

图片 OCR 与正文互相印证，无正文外的新增事实，关键增量信息：

| 图片 | 内容 | 与正文的增量 |
|---|---|---|
| 159 六层架构图 | Vue3 五路由 `/knowledge /chat /graph /workbench /report`；FastAPI 接入层；PDF/DOCX/CSV/TXT/MD + 图片；向量+BM25+RRF+数值单位匹配；MySQL 五库 | 每层标注"核心价值"：证据链可回查、图谱关系可审核、长任务可恢复、报告逐字段核验 |
| 160 混合检索流程图 | 向量 TopK(≈100) + BM25 TopK(≈100) + 图片语义 TopK(≈50) → RRF → 数值单位精排 | 给出各路 TopK 量级；图 OCR 出现 `0.95/0.92/0.89/0.85` 为示意分，非真实数据 |
| 161 执行链路图 | 多模态入库→混合检索→实体关系抽取→图谱校验构建→报告生成→报告核验 | 与 §3 六步一致 |
| 162 知识入库界面 | LIVE 后端；正文标题递归切分、表格独立成块重复表头、图片单独成块（模型描述检索、保留原图）、检索片段与抽取单元分离 | 界面确认"图片已描述/正文已索引"状态枚举 |
| 163 报告核验界面 | `E19/E20/E28` 角标；提交 `0/3`；"不通过会指出具体错误字段与修正动作"；且如实记录"截图证据非接线图、不以截图替代技术依据[E28]" | 证据链在界面上逐字段定位到原句 |
| 164 Harness 机制图 | `write_todos` 五阶段；MySQL 持久化 + 后台线程 + Lease & Heartbeat；进度查询不触发模型调用；Worker 异常自动重启 | 与正文 §4.4/§5.4 一致 |
| 165 完整链路图 | 多模态知识入库→Hybrid Retrieval→GraphRAG→Deep Agents Harness→Evidence Chain→Report Verification→Human Review | 全链路七段定版 |

本地 OCR 置信度说明：`rapidocr-onnxruntime` 对中文界面小字有错字（如"已素引"应为"已索引"），但架构名词、路由、公式、数字与正文一致；评估不依赖易错小字。

## 3. GraphHarness 能力拆解（可移植机制清单）

| # | 机制 | 规则要点（文章原文口径） | 通用性 |
|---|---|---|---|
| G1 | 多模态入库 | PDF/DOCX/CSV/TXT/MD 解析；标题递归切分+固定窗口+Overlap；表格独立切块、跨页补表头；图片经视觉模型生成描述后向量化、原图留存回查；视觉失败降级为"仅留存待处理"，不编造、不阻断 | 通用；设备参数话术为示例 |
| G2 | 混合检索 | 向量(BGE-M3,1024维)+BM25(零依赖、中文 Bigram 分词)+RRF `Σ1/(k+rank)` 融合+数值/单位匹配奖励(+0.08/命中)；SSE 流式回答，`[E编号]` 可点击回溯 | 通用；单位奖励为工程资料规则 |
| G3 | GraphRAG 构建 | LLM 抽取（单次≤12 实体/15 关系）→结构/端点/证据三重校验→NetworkX MultiDiGraph→Louvain(seed=42)社区发现→人工审核/合并/血缘；无证据不入图 | 通用机制；实体类型(设备/组件/标准/参数)为场景示例 |
| G4 | Deep Agents Harness | MySQL 持久队列+后台 Worker 线程；任务五阶段 `write_todos`；`lease_owner`+`heartbeat_at` 租约心跳；Pause/Resume/Cancel；状态与 Worker 活跃双检、异常自动重启；进度接口只读快照（轮询<3s 为验收线）；副作用步骤须幂等键/检查点 | **最通用、最有工程价值**（与业务无关） |
| G5 | 证据链 E 编号 | `ensure_evidence` 按 `chunk_id` 幂等分配稳定序号，并发兜底重查；证据视图含来源/页码/类型/原文/分值/表格结构/原图 | 通用 |
| G6 | 报告逐字段核验 | 四段报告（背景/方案/结论等）逐字段查引用存在性；无引用拒提交、错引用定位字段+修正动作；服务端计数、上限 3 次、超限转人工复核 | 通用；四段结构为场景示例 |
| G7 | 工程契约教训 | 资源不存在返 404 而非 `[]`（`None` vs `[]`）；中文文件名用 RFC5987 `filename*`；资源 URL 须验 Content-Type 不靠 200；任务 ID 服务端持久化不靠前端内存；Mock 须模拟真实状态语义 | 通用（八坑中六条与场景无关） |
| G8 | 测试体系 | 离线 pytest 25 + Live E2E 10（`GH_LIVE=1`）；前端 Vitest+ESLint；零依赖 Mock Server 22 路由/76 契约断言；`gh_` 前缀 9 表隔离；`GH_SEED=1` 冷启动种子 | 通用 |

## 4. 与 MAP 现状的匹配（复用盘点）

MAP 现状：Java 21 + Spring Boot 3.3.5，74 个 Java 文件（`src`），分层 `api→application→domain←infrastructure`（`ArchitectureGuardTest` 强制）；已有能力：Agent 注册/不可变版本、Session/Turn、事件流、编排策略（Sequential/Parallel/Handoff + `SubAgentExecutionPort` 异步派发/超时/取消）、租户服务端推导、跨租户 404、PostgreSQL 持久化（`@ConditionalOnProperty` 内存/JDBC 互斥）、React+AntD 控制台 + Playwright E2E；OpenSpec 已初始化（9 个主 specs，changes 仅剩 `archive/`）。

| GraphHarness 能力 | MAP/上游已有可复用 | 缺口（须新建） | 复用度 |
|---|---|---|---|
| G4 Harness 长任务 | `OrchestrationService` 已有派发/取消/策略路由；上游 `agent-platform` 有 `PgTurnLeaseStore`、`PgExecutionStore/PgOutboxStore` 等租约/执行单元持久化范式 | MAP 编排运行现存内存 `ConcurrentHashMap`（源码自注"V1 不做独立持久化"），无 Lease/Heartbeat/Pause/Resume/重启恢复；无持久化运行查询接口 | **高**：接口与策略层不动，新增持久化运行仓储 + 租约调度层即可 |
| G2 混合检索 | 上游 `PgVectorRetrieverAdapter`（向量）、`LocalLexicalRetrieverAdapter`（词法/BM25 类）、`PgVectorIndexerAdapter` 均已存在且有契约测试 | 无 RRF 融合层、无数值单位精排、无统一 `HybridRetriever` 端口在 MAP 侧的装配 | **高**：融合层为纯算法（RRF 公式明确），双路已齐 |
| G5 证据链 | 上游 `PgVectorProvenanceAdapter` 有溯源适配；MAP 有 SessionEvent 事件流可挂证据引用 | 无稳定 E 编号服务（`chunk_id` 幂等分配+并发兜底）、无证据视图 DTO | 中：须新建证据域，但与现有事件流同构 |
| G6 报告核验 | MAP 有 `PlatformException/ErrorCode` 结构化错误与 404 语义（正合 G7） | 无报告域、无逐字段核验规则、无提交计数/人工复核状态机 | 低（新建域），但规则完全明确、可直接编码 |
| G1 多模态入库 | 上游 pgvector 索引器可接收已切分 Chunk | 无 PDF/DOCX/CSV 解析与递归切分、无表格独立切块、无图片视觉描述管线（Java 侧需引入 PDFBox/Tika/POI 或经 HTTP 调视觉模型端口） | 低：工作量最大的一块 |
| G3 GraphRAG | `ontology-platform` 有对象/关系/规则模型，但 MAP 按 ADR-0003 **默认不引用**，仅可选插件 | 无实体抽取/三重校验/Louvain 社区/人工合并；Java 侧 Louvain 需选型（如 JGraphT 或自研度模块法） | 中：须以可选插件形态引入，不破边界 |
| 前端五页 | MAP 控制台（React+AntD）已有登录/API Key/编排运行页，E2E 已通 | 无知识库/图谱/工作台/报告四页 | 中：复用既有壳与 API Client 规范 |
| G8 测试 | MAP 有 Vitest/Playwright/契约测试与 `scripts/verify-e2e.js` | 无离线 Mock Server 契约层（可直接借鉴其 22 路由/76 断言设计） | 高 |

## 5. 风险与边界

1. **栈不一致是最大成本**：GraphHarness 为 Python 单体（`pipeline.py/retrieval.py/graph.py/harness.py/reports.py/llm.py`），MAP 为 Java 多模块。移植 = 按机制重写，不存在"拷代码"。语言无关的只有规则与算法（RRF、三重校验、Lease 语义、E 编号幂等、逐字段核验状态机）。
2. **模型依赖**：原文绑定 SiliconFlow 云端（DeepSeek 对话/抽取、BGE-M3 向量、Qwen3-VL 视觉）。落地须走 `agent-platform` 既有模型端口与配置键，密钥走环境变量；无模型时须有离线降级（对齐 G1 的"失败不编造不阻断"与 G8 的 Mock 契约模式）。
3. **MAP 定位约束**：知识/图谱/报告属业务语义，须按 ADR-0003 做可选能力（`OptionalCapability` 模式已有先例：`OrchestrationCapability`），默认关闭，未启用时核心行为零变化。
4. **图谱算法选型**：NetworkX+Louvain 在 Java 无等价一等公民，须在 design 阶段定型（JGraphT + 自研 Louvain 或调用 Python 边车服务——边车方案与 MAP"单 jar 启动"承诺冲突，不推荐）。
5. **范围纪律**（文章 §8 自述边界）：秒级闲聊/纯结构化查询不需要全套；MVP 应先落 G4+G2+G5+G6（长任务可恢复、混合检索可复算、引用可回查、报告可核验），G1 多模态与 G3 图谱社区发现列为第二阶段，避免一次吞六层。

## 6. Approaches（spec-driven-flow-pro 第 2 步停顿点，请用户选定）

| 方案 | 内容 | 优点 | 代价 | 适用 |
|---|---|---|---|---|
| **A（推荐）MAP Java 原生可选能力** | 在 MAP 内新增 `graph-harness` 可选能力包：持久化编排运行（Lease/Heartbeat/Pause/Resume）、RRF 混合检索端口、证据服务、报告核验；上游 `agent-platform` 提供向量/词法双路检索与模型调用；G1/G3 分期 | 复用上游全部既有适配与 MAP 编排/租户/版本语义；与现有发布流水线一致（单 jar）；符合 ADR-0003 | 须写 Java 版切分/Louvain；多模态解析工作量大 | 长期演进、团队 Java 栈 |
| B 独立 Python 工程复刻 | 按原文栈新建仓（FastAPI+Vue3+MySQL）完整复刻六层 | 与原文机制一一对应、算法库（NetworkX/Louvain)顺手 | AZ 与 MAP/Java 栈长期双栖、两套发布/鉴权/模型配置；重复造已有的编排与检索轮子 | 仅当目标是验证原文或对外交付 Python 产品 |
| C 仅做评估 + OpenSpec 规格 | 落盘本评估与一个 `openspec` 变更提案（proposal/specs/tasks），不写代码 | 零代码风险，先定契约后排期 | 无可运行物，价值止于文档 | 暂不定栈/先过评审 |

**选定后按 spec-driven-flow-pro 模式 A 继续**：01 grill 落 `GLOSSARY.md` 增补 + `docs/adr/` → 03 to-spec（`openspec-propose`）→ validate → 04 to-tickets → 05/06 实现（每任务 TDD + 双线审查）→ 08 全分支审查 → 09 归档前核验 → 10 handoff。

## 7. 自检（约束规则）

- [x] 已搜索可复用抽象：`*Service/*Repository/*Strategy/*Port` 于 MAP 与上游 `agent-platform` 均有现成者（§4），方案 A 为扩展而非新建平行接口；`OrchestrationStrategy` 策略接口已存在，G4 落地只扩展其实现，不堆 `if`。
- [x] 分层：新能力拟置于 MAP 既有 `domain/application/infrastructure/api` 分层内，Controller→Service→Repository 单向，不跨层直连。
- [x] 本评估不含 `@GlobalTransactional` 代码（无分布式事务代码产出，选型表与补偿说明不适用）；后续实现若跨服务写库再按 Seata 守则单独决策（AT 优先、发起方单点、参与方本地事务）。
- [x] 变更影响：方案 A 为新增可选能力包，默认不装配 → 不破坏既有接口与向后兼容；内存模式与 JDBC 模式沿用 `@ConditionalOnProperty` 互斥装配，旧部署不启用即无变化。方案 B 为新仓，无兼容问题但有运维双栖成本。
- [ ] 待用户确认：§6 选定方案（A/B/C）与 MVP 切片范围（G4+G2+G5+G6 先行是否认可）。
