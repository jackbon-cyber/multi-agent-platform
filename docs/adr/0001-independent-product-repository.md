# ADR-0001：独立仓库，以 Maven 依赖复用上游能力

- 状态：已接受
- 日期：2026-12-20

## 背景

需要交付一个面向开发者的通用多智能体产品（注册、编排、调试、评测、发布、观测）。已有三个工程：

- `agent-platform`：智能体运行时（`AgentRuntime`、`SessionManager`、`AgentAssembler`、能力注册表、记忆、沙箱、技能）。
- `ontology-platform`：业务语义层（对象、关系、规则、动作、指标）。
- `agentos-platform`：本体与智能体之间的语义桥 + 企业控制面。其 `POSITIONING.md` 与 ADR 明确把它限定为"本体-智能体集成控制面"，不是通用智能体产品。

## 决策

新建独立仓库 `multi-agent-platform`（groupId `com.example.border`，包根 `com.example.border.map`），通过 Maven 依赖引用：

- `agent-platform-spi` / `agent-platform-core` / `agent-platform-runtime` / `agent-platform-starter`
- `agentos-spi`（A2A 的 `AgentCard`/`AgentSkill`、A2UI 的 `UiSurface`/`UiComponent` 契约）

**不引用 `ontology-platform`**，也不把 `agentos-platform` 的业务代码抄进来。

## 理由

1. **边界干净**：`agentos-platform` 的定位是本体桥接控制面，把通用产品塞进去会让它的定位失效，也让通用产品的用户被迫理解本体概念。
2. **生命周期独立**：通用产品迭代节奏与本体桥接完全不同，同仓会互相拖慢发布。
3. **不重复造轮子**：A2A/A2UI 契约已在 `agentos-spi` 中实现并通过测试（A2A 14/14、A2UI 19/19 任务完成），直接依赖即可，无需重写。
4. **可组合**：本体将来若需要，作为一个**可选插件**接入，而不是核心依赖。

## 放弃的方案

| 方案 | 放弃原因 |
|---|---|
| B：放在 `agentos-platform` 内，用 `@ConditionalOnProperty` 隔离 | 与 `agentos-platform` 的既有 ADR/定位冲突；编译期仍耦合本体模块；一个仓库两种产品定位。 |
| C：复制 `agentos-spi` 的 A2A/A2UI 代码到新工程 | 代码重复，两份契约会漂移；上游修复无法自动获得。 |

## 后果

- 新工程需要自己承担：构建、CI、发布、文档、租户模型与 API 层。
- 上游版本升级需要显式跟进（`agentplatform.version` / `agentos.version` 属性）。
- 若将来 `agentos-spi` 的契约变更，需要同步升级依赖版本并回归。
