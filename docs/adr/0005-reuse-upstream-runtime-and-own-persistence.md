# ADR-0005 接入上游运行时并自建持久化

- 状态：已接受
- 日期：2026-12-21

## 背景

Phase 0/1 交付后，本工程的 `TurnExecutor` 仍是 `DeterministicTurnExecutor`（确定性桩），
仓储也全是内存实现。要让产品真正可用，必须决定：运行时能力与持久化分别由谁实现。

核实上游（`agent-platform`）后的事实：

| 能力 | 上游现状 |
|---|---|
| 执行内核 | 有：`AgentRuntime.assemble(agentName, version)` / `invoke(...)` |
| 多智能体编排 | 有：`SubAgentExecutorPort` + `InProcessSubAgentExecutor`（生产实现，含超时/取消） |
| 模型接入 | 有：`ModelProviderPort`、`HttpModelProvider`、`FixedResponseModelProvider` |
| 工具调用 | 有：`McpToolGateway`、`McpToolInvokerAdapter` |
| 记忆 | 有：Working / ShortTerm / LongTerm / Episodic 四类能力 |
| RAG | 有：`PgVectorRetrieverAdapter`、`ChromaRetrieverAdapter`、`LocalLexicalRetrieverAdapter` |
| 定义/会话/事件存储 | **只有内存实现**：`InMemoryAgentDefinitionStore` 等 8 个 |

`agentos-platform` 侧：`agentos-spi` 只有 A2A/A2UI 契约；真正的实现类
（`AgentCardFactory`、`UiSurfaceRenderer` 等）位于 `agentos-agent-bridge`，
而该模块在 pom 中直接依赖 `agentos-ontology-bridge`。

## 决策

1. **运行时能力复用上游**，本工程不重写编排、模型、工具、记忆、RAG。
   `TurnExecutor` 由桩实现改为适配 `AgentRuntime` 的适配器。
2. **持久化由本工程自建**：PostgreSQL + Flyway，实现本工程的
   `AgentDefinitionRepository` / `AgentSessionRepository` 接口。
   理由：上游运行时存储同样是内存实现，没有可复用的持久化适配器；
   而租户隔离、版本不可变、会话事件序等约束由本工程定义，持久化必须忠于本工程的语义。
3. **A2A/A2UI 不引入 `agentos-agent-bridge`**，基于 `agentos-spi` 契约在本工程实现。

## 被否决的方案

| 方案 | 否决原因 |
|---|---|
| 在本工程重写编排/记忆/RAG | 上游已有 Port/Adapter 抽象，重写会产生两套语义与双份维护成本 |
| 复用上游 `PostgresExecutionUnitAdapter` 作为会话存储 | 它不是定义/会话/事件的存储实现，语义不匹配（见 ADR-0004 的存储边界） |
| 引入 `agentos-agent-bridge` / `agentos-app` 获得 A2A/A2UI | 二者都依赖 `agentos-ontology-bridge`，会把本体语义层拉进依赖树，违反 ADR-0001 与 ADR-0003 |
| 继续使用内存存储 | 进程重启即丢失数据，不满足产品可用性 |

## 后果

- 正向：依赖树保持 `ontology` 计数为 0；运行时行为与上游一致，无需重复维护；
  持久化完全忠于本工程的租户与版本语义。
- 代价：需要自行维护 PostgreSQL schema 与迁移脚本；
  上游 `AgentRuntime` 签名变化时需同步适配器（隔离在一个适配类内）。
- 验收：公开 REST 接口 + 契约测试；上游失败统一归一为既有错误信封。
