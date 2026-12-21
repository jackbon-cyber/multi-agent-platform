# Tasks

## 1. 运行时适配器

- [ ] 1.1 新增 `AgentRuntimeTurnExecutor`（`infrastructure/session/`），实现 `TurnExecutor`，内部调用上游 `AgentRuntime.assemble` / `invoke`
- [ ] 1.2 把上游异常、超时归一为 `PlatformException`（新增 `RUNTIME_EXECUTION_FAILED` 错误码并登记到契约测试）
- [ ] 1.3 `PlatformConfiguration` 条件装配：生产默认运行时适配器，测试可用确定性桩
- [ ] 1.4 单元测试：正常返回、上游抛异常、超时、会话终止与并发轮次不调用运行时

## 2. 持久化基础

- [ ] 2.1 新增依赖：Spring JDBC、PostgreSQL 驱动、Flyway（不引入任何 `ontology-*`）
- [ ] 2.2 Flyway 迁移脚本：`agent_definition`、`agent_version`、`agent_session`、`session_event` 四张表与索引
- [ ] 2.3 配置：数据源与迁移开关；未配置时回落到内存实现

## 3. 仓储实现

- [ ] 3.1 `JdbcAgentDefinitionRepository` 实现既有端口（含 `(tenant_id, name)` 唯一冲突映射为 `DUPLICATE_AGENT_NAME`）
- [ ] 3.2 `JdbcAgentSessionRepository` 实现既有端口（事件 `sequence` 每会话递增且跨重启不重置）
- [ ] 3.3 版本写入只允许 INSERT；查询全部带 `tenant_id` 条件
- [ ] 3.4 共享契约测试套件：同一套断言分别对内存实现与 JDBC 实现运行

## 4. 验证

- [ ] 4.1 集成测试：进程重启后定义、版本、会话、事件均可读且内容不变
- [ ] 4.2 集成测试：租户 A/B 互相不可见；跨租户按标识读取返回 404
- [ ] 4.3 集成测试：追加版本后旧版本内容不变
- [ ] 4.4 `mvn -q dependency:tree` 中 `ontology` 出现次数为 0
- [ ] 4.5 `node scripts/verify-e2e.js` 全流程通过
- [ ] 4.6 README 更新：数据库配置、迁移说明、如何切回内存模式

## 5. 文档与归档

- [ ] 5.1 `docs/api/openapi.md` 若新增错误码则同步
- [ ] 5.2 `openspec validate runtime-integration-and-persistence --strict` 通过
- [ ] 5.3 归档前运行 `verify-e2e.js` 并请用户确认
