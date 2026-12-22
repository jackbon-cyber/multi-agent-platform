# 术语表（GLOSSARY）

本表只收录本项目里"跨角色叫法可能不一致"或"本工程重新定义过"的词。一个词一旦在此定死，proposal / specs / design / tasks / 代码命名必须一致。

## 平台与边界

| 术语 | 定义 |
|---|---|
| **Multi-Agent Platform（MAP）** | 本工程。面向开发者的通用多智能体产品：注册、编排、调试、评测、发布、观测多智能体系统。不内嵌任何业务本体。 |
| **Developer（开发者）** | 本产品的用户。拥有租户下的智能体定义、会话、发布版本。 |
| **Tenant（租户）** | 隔离单元。所有持久化数据与 API 访问都归属于某个租户；租户由服务端从凭证推导，不采信客户端自报。 |
| **Ontology（本体）** | 业务语义模型（对象、关系、规则）。本工程**默认不装配**，仅在显式启用插件时接入。 |

## 上游构件（以 Maven 依赖引用，不复制代码）

| 术语 | 定义 |
|---|---|
| **Agent Runtime** | `agent-platform` 提供的执行内核：`AgentRuntime`、`SessionManager`、`AgentAssembler`、能力注册表。 |
| **AgentOS SPI** | `agentos-platform` 的 `agentos-spi` 模块，提供 A2A（`AgentCard`、`AgentSkill`）与 A2UI（`UiSurface`、`UiComponent`）契约。 |

## 本工程自己的概念

| 术语 | 定义 |
|---|---|
| **Agent Definition（智能体定义）** | 开发者声明的一个智能体：名称、指令、模型绑定、工具与子智能体声明。可变，带版本。 |
| **Agent Version（智能体版本）** | 定义的一次不可变快照。会话与发布都指向具体版本，不指向"最新"。 |
| **Session（会话）** | 一次与智能体的持续交互上下文，持有事件流。 |
| **Turn（轮次）** | 会话内一次用户输入 → 智能体响应的完整闭环。并发轮次在同一会话内互斥。 |
| **Orchestration（编排）** | 把一个任务拆给多个智能体（规划 → 派发 → 汇合）的过程。 |
| **Sub-agent（子智能体）** | 由主智能体在执行中派发的智能体。 |
| **Release（发布）** | 把一个 Agent Version 部署到某个环境（如 dev / staging / prod）的动作。 |
| **Environment（环境）** | 发布的目标槽位，带独立的流量与配置。 |
| **Evaluation（评测）** | 对智能体或编排结果的可重复打分：数据集 + 判定器 + 报告。 |
| **Trace（链路）** | 一次请求跨智能体、跨工具调用的完整调用记录。 |
| **Workbench（控制台）** | 开发者使用的 Web 界面。 |
| **Runtime Adapter（运行时适配器）** | 把上游 `AgentRuntime` 收窄为本工程 `TurnExecutor` 语义的适配类。上游签名变化只影响它。 |
| **Persistent Repository（持久化仓储）** | 以 PostgreSQL 实现的本工程仓储，替代 `InMemory*` 实现；接口不变，租户与版本语义由本工程定义。 |
| **Storage Migration（存储迁移）** | Flyway 管理的数据库 schema 变更脚本。 |
| **Orchestration Strategy（编排策略）** | 决定任务如何分解、派发给哪些子智能体、以及如何汇合结果的可替换规则；以接口 + 多个实现暴露。 |
| **Handoff（交接）** | 一个智能体把当前任务的部分或全部上下文转交给另一个智能体继续执行的动作；必须记录来源与结果归属。 |
| **Task Decomposition（任务分解）** | 把用户输入拆解为可独立派发的子任务集合；每个子任务带独立的指令、上下文与超时。 |
| **Sub-agent Execution Port（子智能体执行端口）** | 上游 `agent-platform` 提供的 `SubAgentExecutorPort`：异步派发、带超时的结果回收、可取消；本平台只消费该端口，不重建执行器。 |

## 命名规约

- 布尔字段不加 `is` 前缀：`deleted`、`enabled`、`published`。
- 不使用拼音或拼音英文混排。
- Maven groupId：`com.example.border`；根 artifactId：`multi-agent-platform`；Java 包根：`com.example.border.map`。
