# Runtime Integration and Persistence Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把会话轮次从确定性桩改为真实上游 `AgentRuntime` 执行，并把定义/版本/会话/事件从内存存储换成 PostgreSQL 持久化，重启不丢数据。

**Architecture:** 保持既有端口不变（`TurnExecutor`、`AgentDefinitionRepository`、`AgentSessionRepository`）。新增两个适配层：`AgentRuntimeTurnExecutor` 把上游运行时收窄为本工程语义；`Jdbc*Repository` 以 Spring JDBC + Flyway 实现同一端口。内存实现保留给单元测试，两套仓储共用同一份契约测试。上游类型只出现在 `infrastructure` 内。

**Tech Stack:** Java 21、Spring Boot 3.3.5、Spring JDBC、PostgreSQL、Flyway、JUnit 5 + AssertJ、Testcontainers（JDBC 契约测试）。

**Spec:** `openspec/changes/runtime-integration-and-persistence/`（proposal / specs / design / tasks）

## Global Constraints

- 依赖树中 `ontology` 字样出现次数必须为 0（`mvn -q dependency:tree`）。
- `domain` 包内不得出现任何 Spring 注解；`api` 不得直接 import `infrastructure`。
- 布尔字段不加 `is` 前缀；不使用拼音命名；日期格式一律小写 `yyyy`。
- 所有仓储方法必须带 `TenantId`，不提供「无租户」重载。
- 版本一经写入不得更新或删除（只允许 INSERT）。
- 对外错误必须是既有 `ErrorResponse` 信封，不泄漏上游异常类型或堆栈。
- 禁止使用 `Executors.*` 工厂方法创建线程池。
- 每个任务结束必须 `mvn -q -Dtest=<TestClass> test` 绿灯后才提交。

## Review Focus

- 并发轮次：同一会话两个请求同时到达时，第二个必须得到 `SESSION_BUSY`，且运行时**不被调用**（最容易在换实现时丢掉）。
- 已终止会话：必须返回 `SESSION_TERMINATED` 且不调用运行时。
- 跨租户读取：用 B 租户的凭证请求 A 租户的定义/会话标识，必须 404 且响应体不含 A 的内容。
- 重启后事件顺序：`sequence` 必须严格递增且跨重启不重置（内存实现里是计数器，JDBC 里必须由数据库保证）。
- 运行时抛异常：必须有错误信封、日志含 `X-Request-Id`，且会话在失败后仍可继续使用（不能被卡在 busy 状态）。

---

### Task 1: 运行时适配器与错误归一

**Files:**
- Create: `src/main/java/com/example/border/map/infrastructure/session/AgentRuntimeTurnExecutor.java`
- Create: `src/test/java/com/example/border/map/infrastructure/session/AgentRuntimeTurnExecutorTest.java`
- Modify: `src/main/java/com/example/border/map/shared/error/ErrorCode.java`（新增 `RUNTIME_EXECUTION_FAILED(500)`）
- Modify: `src/test/java/com/example/border/map/api/error/ErrorCodeContractTest.java`

**Interfaces:**
- Consumes: `TurnExecutor`（既有端口）：
  `TurnResult execute(TurnRequest request)`，其中
  `TurnRequest(String tenantId, String definitionId, int versionNumber, String sessionId, String message)`，
  `TurnResult(String reply, String modelName)`。
- Produces: `AgentRuntimeTurnExecutor`，构造参数 `(AgentRuntime agentRuntime)`；
  常量 `public static final String IMPLEMENTATION_ID = "agent-runtime"`。
  上游抛出的任何异常、以及 `success=false` 的结果都转成
  `PlatformException(ErrorCode.RUNTIME_EXECUTION_FAILED, ...)`。

- [ ] **Step 1: 写失败测试**

```java
// src/test/java/com/example/border/map/infrastructure/session/AgentRuntimeTurnExecutorTest.java
class AgentRuntimeTurnExecutorTest {

    @Test
    void returns_reply_from_runtime() {
        AgentRuntime runtime = stubRuntimeReturning(InvocationResult.success("hello from model"));
        AgentRuntimeTurnExecutor executor = new AgentRuntimeTurnExecutor(runtime);

        TurnExecutor.TurnResult result = executor.execute(
                new TurnExecutor.TurnRequest("tenant-a", "def-1", 2, "sess-1", "hi"));

        assertThat(result.reply()).isEqualTo("hello from model");
    }

    @Test
    void unsuccessful_result_becomes_platform_exception() {
        AgentRuntime runtime = stubRuntimeReturning(
                InvocationResult.failure("model unavailable"));
        AgentRuntimeTurnExecutor executor = new AgentRuntimeTurnExecutor(runtime);

        assertThatThrownBy(() -> executor.execute(
                new TurnExecutor.TurnRequest("tenant-a", "def-1", 1, "sess-1", "hi")))
                .isInstanceOf(PlatformException.class)
                .extracting(e -> ((PlatformException) e).errorCode())
                .isEqualTo(ErrorCode.RUNTIME_EXECUTION_FAILED);
    }

    @Test
    void runtime_failure_becomes_platform_exception() {
        AgentRuntime runtime = stubRuntimeThrowing(new IllegalStateException("upstream boom"));
        AgentRuntimeTurnExecutor executor = new AgentRuntimeTurnExecutor(runtime);

        assertThatThrownBy(() -> executor.execute(
                new TurnExecutor.TurnRequest("tenant-a", "def-1", 1, "sess-1", "hi")))
                .isInstanceOf(PlatformException.class)
                .extracting(e -> ((PlatformException) e).errorCode())
                .isEqualTo(ErrorCode.RUNTIME_EXECUTION_FAILED);
    }
}
```

`InvocationResult.failure(String error)` 若上游未提供该工厂，则直接
`new InvocationResult("", false, "model unavailable")`；以 `AgentInvoker.InvocationResult` 的真实声明为准。

- [ ] **Step 2: 运行测试确认失败**

Run: `mvn -q -Dtest=AgentRuntimeTurnExecutorTest test`
Expected: 编译失败，`AgentRuntimeTurnExecutor` 不存在。

- [ ] **Step 3: 实现**

```java
// src/main/java/com/example/border/map/infrastructure/session/AgentRuntimeTurnExecutor.java
public final class AgentRuntimeTurnExecutor implements TurnExecutor {

    public static final String IMPLEMENTATION_ID = "agent-runtime";

    /** 上游未返回模型名时的占位值 —— 本工程不臆造模型名。 */
    private static final String UNKNOWN_MODEL_NAME = "agent-runtime";

    private final AgentRuntime agentRuntime;

    public AgentRuntimeTurnExecutor(AgentRuntime agentRuntime) { ... }

    @Override
    public TurnResult execute(TurnRequest request) {
        try {
            // 上游签名：invoke(String agentName, String version, String sessionId, String input)
            // 没有 tenant 参数 —— 租户隔离仍由本工程的仓储层负责，不能指望上游。
            AgentInvoker.InvocationResult result = agentRuntime.invoke(
                    request.definitionId(),
                    String.valueOf(request.versionNumber()),
                    request.sessionId(),
                    request.message());
            if (!result.success()) {
                // 上游用 success=false 表达业务失败，而不是抛异常；必须显式判断。
                throw new PlatformException(ErrorCode.RUNTIME_EXECUTION_FAILED,
                        "agent runtime reported failure: " + result.error());
            }
            return new TurnResult(result.output(), UNKNOWN_MODEL_NAME);
        } catch (PlatformException alreadyMapped) {
            throw alreadyMapped;
        } catch (RuntimeException failure) {
            // 上游异常类型不属于本工程契约，统一收口为平台错误码，避免泄漏上游细节。
            // PlatformException 只有 (错误码, 说明) 两参构造，cause 通过 initCause 保留。
            PlatformException mapped = new PlatformException(ErrorCode.RUNTIME_EXECUTION_FAILED,
                    "agent runtime failed to execute turn");
            mapped.initCause(failure);
            throw mapped;
        }
    }
}
```

注意：`InvocationResult` 只有 `output`、`success`、`error` 三个字段，**没有模型名**，
所以 `TurnResult.modelName()` 返回固定占位值，不得伪造成具体模型名。
`AgentRuntime` 与 `AgentInvoker.InvocationResult` 均来自 `agent-platform-runtime` / `agent-platform-spi`。

- [ ] **Step 4: 运行测试确认通过**

Run: `mvn -q -Dtest=AgentRuntimeTurnExecutorTest test`
Expected: PASS（2 个用例）。

- [ ] **Step 5: 更新错误码契约测试**

在 `ErrorCodeContractTest` 中把 `RUNTIME_EXECUTION_FAILED` 加入期望清单，断言其 HTTP 状态为 500。

Run: `mvn -q -Dtest=ErrorCodeContractTest test`
Expected: PASS。

- [ ] **Step 6: 提交**

```bash
git add src/main/java/com/example/border/map/infrastructure/session/AgentRuntimeTurnExecutor.java \
        src/test/java/com/example/border/map/infrastructure/session/AgentRuntimeTurnExecutorTest.java \
        src/main/java/com/example/border/map/shared/error/ErrorCode.java \
        src/test/java/com/example/border/map/api/error/ErrorCodeContractTest.java
git commit -m "feat(session): execute turns through the upstream agent runtime"
```

---

### Task 2: 会话不变量在真实运行时下不被削弱

**Files:**
- Modify: `src/main/java/com/example/border/map/application/session/SessionService.java`
- Modify: `src/test/java/com/example/border/map/api/session/SessionControllerTest.java`

**Interfaces:**
- Consumes: Task 1 的 `AgentRuntimeTurnExecutor`（作为 `TurnExecutor` 注入）。
- Produces: 无新类型；保证 `runTurn` 在 `SESSION_BUSY` / `SESSION_TERMINATED` 时**不调用** `turnExecutor.execute`。

- [ ] **Step 1: 写失败测试**

在 `SessionControllerTest` 中用计数桩 `TurnExecutor`（记录调用次数）：

```java
@Test
void terminated_session_does_not_invoke_runtime() {
    CountingTurnExecutor counting = new CountingTurnExecutor();
    // 创建会话 -> 终止 -> 再发一轮
    // ...
    assertThat(counting.invocations()).isZero();
}
```

- [ ] **Step 2: 运行确认失败**

Run: `mvn -q -Dtest=SessionControllerTest test`
Expected: FAIL（若当前实现已在检查之后才调用，则测试应通过并作为回归保护；
若失败说明存在先调用后检查的路径，必须修）。

- [ ] **Step 3: 修正调用顺序**

`SessionService.runTurn` 中必须保持顺序：查会话 → 校验 active → 抢锁 → 调用 `turnExecutor.execute`
→ finally 释放锁。锁必须在 `try/finally` 中释放，保证运行时抛异常时不会被永久占用。

- [ ] **Step 4: 运行确认通过**

Run: `mvn -q -Dtest=SessionControllerTest test`
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
git commit -am "test(session): pin runtime-not-invoked invariants for busy and terminated sessions"
```

---

### Task 3: 持久化基础（依赖 + 迁移）

**Files:**
- Modify: `pom.xml`（新增 `spring-boot-starter-jdbc`、`org.postgresql:postgresql`、`org.flywaydb:flyway-core`、`org.flywaydb:flyway-database-postgresql`；测试范围 `org.testcontainers:postgresql`、`org.testcontainers:junit-jupiter`）
- Create: `src/main/resources/db/migration/V1__create_agent_tables.sql`
- Modify: `src/main/resources/application.yaml`

**Interfaces:**
- Produces: 四张表 `agent_definition`、`agent_version`、`agent_session`、`session_event`；配置项 `map.persistence.enabled`（默认 false，false 时使用内存实现）。

- [ ] **Step 1: 加依赖**

在 `pom.xml` 的 `<dependencies>` 中加入上述四项；版本由 `spring-boot-dependencies` 管理，
不得引入任何 `ontology-*` 或 `agentos-*` 之外的新上游。

- [ ] **Step 2: 写迁移脚本**

```sql
-- d:\myproject\multi-agent-platform\src\main\resources\db\migration\V1__create_agent_tables.sql
CREATE TABLE agent_definition (
    id           VARCHAR(64)  PRIMARY KEY,
    tenant_id    VARCHAR(64)  NOT NULL,
    name         VARCHAR(200) NOT NULL,
    description  VARCHAR(2000),
    created_at   TIMESTAMPTZ  NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_agent_definition_tenant_name UNIQUE (tenant_id, name)
);
CREATE INDEX idx_agent_definition_tenant ON agent_definition (tenant_id, id);

CREATE TABLE agent_version (
    definition_id  VARCHAR(64)  NOT NULL REFERENCES agent_definition (id),
    tenant_id      VARCHAR(64)  NOT NULL,
    version_number INTEGER      NOT NULL,
    instruction    TEXT         NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (definition_id, version_number)
);
CREATE INDEX idx_agent_version_tenant ON agent_version (tenant_id, definition_id);

CREATE TABLE agent_session (
    id             VARCHAR(64) PRIMARY KEY,
    tenant_id      VARCHAR(64) NOT NULL,
    definition_id  VARCHAR(64) NOT NULL,
    version_number INTEGER     NOT NULL,
    state          VARCHAR(32) NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_agent_session_tenant ON agent_session (tenant_id, id);

CREATE TABLE session_event (
    session_id VARCHAR(64) NOT NULL REFERENCES agent_session (id),
    sequence   BIGINT      NOT NULL,
    type       VARCHAR(32) NOT NULL,
    content    TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (session_id, sequence)
);
```

`session_event` 的主键 `(session_id, sequence)` 是事件顺序的**数据库级保证**，
不依赖应用内计数器，因此跨重启不会重置。

- [ ] **Step 3: 配置**

```yaml
map:
  persistence:
    enabled: ${MAP_PERSISTENCE_ENABLED:false}
spring:
  datasource:
    url: ${MAP_DB_URL:jdbc:postgresql://localhost:5432/map}
    username: ${MAP_DB_USERNAME:map}
    password: ${MAP_DB_PASSWORD:map}
  flyway:
    enabled: ${map.persistence.enabled}
```

- [ ] **Step 4: 验证依赖边界与默认行为**

Run: `mvn -q dependency:tree | findstr /C:"ontology"` → 无输出（0 次）。
Run: `mvn -q clean verify` → 全绿（`map.persistence.enabled=false` 时仍走内存实现）。

- [ ] **Step 5: 提交**

```bash
git add pom.xml src/main/resources/db/migration/V1__create_agent_tables.sql src/main/resources/application.yaml
git commit -m "feat(persistence): add jdbc, postgres and flyway with the initial schema"
```

---

### Task 4: 定义与版本的 JDBC 仓储

**Files:**
- Create: `src/main/java/com/example/border/map/infrastructure/registry/JdbcAgentDefinitionRepository.java`
- Create: `src/test/java/com/example/border/map/infrastructure/registry/AgentDefinitionRepositoryContractTest.java`
- Modify: `src/main/java/com/example/border/map/config/PlatformConfiguration.java`（条件装配）
- Modify: `src/main/java/com/example/border/map/infrastructure/registry/InMemoryAgentDefinitionRepository.java`（加 `@ConditionalOnMissingBean`）

**Interfaces:**
- Consumes: `AgentDefinitionRepository` 端口（7 个方法，签名见源码）。
- Produces: `JdbcAgentDefinitionRepository(JdbcTemplate jdbc)`，游标编码与内存实现**完全一致**
  （Base64URL(`tenant|lastId`)，无填充），以便两套实现可通过同一套契约测试。

- [ ] **Step 1: 写契约测试（参数化两套实现）**

```java
// 同一套断言分别跑内存实现与 JDBC 实现
@ParameterizedTest
@MethodSource("implementations")
void definition_is_tenant_scoped(AgentDefinitionRepository repository) {
    AgentDefinition a = repository.save(newDefinition("tenant-a", "alpha"));
    assertThat(repository.findById(new TenantId("tenant-b"), a.id())).isEmpty();
    assertThat(repository.findById(new TenantId("tenant-a"), a.id())).isPresent();
}

@ParameterizedTest
@MethodSource("implementations")
void duplicate_name_in_same_tenant_is_rejected(AgentDefinitionRepository repository) {
    repository.save(newDefinition("tenant-a", "alpha"));
    assertThatThrownBy(() -> repository.save(newDefinition("tenant-a", "alpha")))
            .isInstanceOf(PlatformException.class)
            .extracting(e -> ((PlatformException) e).errorCode())
            .isEqualTo(ErrorCode.DUPLICATE_AGENT_NAME);
}

@ParameterizedTest
@MethodSource("implementations")
void version_is_immutable(AgentDefinitionRepository repository) {
    // saveVersion 两次同号 -> 第二次失败；旧版本内容不变
}
```

- [ ] **Step 2: 运行确认失败**

Run: `mvn -q -Dtest=AgentDefinitionRepositoryContractTest test`
Expected: 内存实现分支 PASS，JDBC 分支编译失败（类不存在）。

- [ ] **Step 3: 实现 JDBC 仓储**

关键点：
- 每个查询 `WHERE tenant_id = ?`，不做「先查后过滤」。
- `save` 捕获 `DuplicateKeyException` → 抛 `PlatformException(DUPLICATE_AGENT_NAME, ...)`。
- `saveVersion` 只 INSERT，冲突时抛 `IllegalStateException`（与内存实现语义一致）。
- `list` 用 `ORDER BY id LIMIT ?` + 与内存实现相同的游标编解码。
- `nextVersionNumber` 用 `SELECT COALESCE(MAX(version_number), 0) + 1 ... WHERE tenant_id = ? AND definition_id = ?`。

- [ ] **Step 4: 条件装配**

```java
@Bean
@ConditionalOnProperty(name = "map.persistence.enabled", havingValue = "true")
AgentDefinitionRepository jdbcAgentDefinitionRepository(JdbcTemplate jdbc) {
    return new JdbcAgentDefinitionRepository(jdbc);
}
```

并在 `InMemoryAgentDefinitionRepository` 上加 `@ConditionalOnMissingBean(AgentDefinitionRepository.class)`。

- [ ] **Step 5: 运行两套实现**

Run: `mvn -q -Dtest=AgentDefinitionRepositoryContractTest test`（JDBC 分支用 Testcontainers 起 PostgreSQL）
Expected: 全部 PASS。

- [ ] **Step 6: 提交**

```bash
git commit -am "feat(registry): add a postgres-backed agent definition repository"
```

---

### Task 5: 会话与事件的 JDBC 仓储

**Files:**
- Create: `src/main/java/com/example/border/map/infrastructure/session/JdbcAgentSessionRepository.java`
- Create: `src/test/java/com/example/border/map/infrastructure/session/AgentSessionRepositoryContractTest.java`
- Modify: `src/main/java/com/example/border/map/config/PlatformConfiguration.java`
- Modify: `src/main/java/com/example/border/map/infrastructure/session/InMemoryAgentSessionRepository.java`

**Interfaces:**
- Consumes: `AgentSessionRepository`（`save`、`findById`、`appendEvent`、`events`）。
- Produces: `JdbcAgentSessionRepository(JdbcTemplate jdbc)`；`appendEvent` 返回带真实 `sequence` 的 `SessionEvent`。

- [ ] **Step 1: 写契约测试**

```java
@ParameterizedTest
@MethodSource("implementations")
void events_keep_order_and_sequence_across_instances(AgentSessionRepository repository) {
    // append 三条 -> 新建一个仓储实例（模拟重启）-> 再 append 一条
    // 断言 sequence 严格递增且前三条内容不变
}
```

- [ ] **Step 2: 运行确认失败**

Run: `mvn -q -Dtest=AgentSessionRepositoryContractTest test`
Expected: JDBC 分支编译失败。

- [ ] **Step 3: 实现**

`appendEvent` 的序号由数据库保证：

```sql
INSERT INTO session_event (session_id, sequence, type, content, created_at)
SELECT ?, COALESCE(MAX(sequence), 0) + 1, ?, ?, ? FROM session_event WHERE session_id = ?
```

并先校验会话属于该租户（`SELECT 1 FROM agent_session WHERE id = ? AND tenant_id = ?`），
不属于则抛 `SESSION_NOT_FOUND` 语义的异常。

- [ ] **Step 4: 运行确认通过**

Run: `mvn -q -Dtest=AgentSessionRepositoryContractTest test`
Expected: PASS。

- [ ] **Step 5: 提交**

```bash
git commit -am "feat(session): add a postgres-backed session and event repository"
```

---

### Task 6: 重启不丢数据的端到端验证

**Files:**
- Create: `src/test/java/com/example/border/map/persistence/RestartDurabilityTest.java`
- Modify: `README.md`

**Interfaces:**
- Consumes: Task 4、5 的 JDBC 仓储。
- Produces: 无；验证性任务。

- [ ] **Step 1: 写测试**

```java
@Test
void data_survives_a_new_application_context() {
    // 用同一个数据源起两个 Spring 上下文：
    // 第一个写入 definition + version + session + 3 条 event 后关闭
    // 第二个重新启动后读取，断言内容与顺序完全一致
}
```

- [ ] **Step 2: 运行**

Run: `mvn -q -Dtest=RestartDurabilityTest test`
Expected: PASS。

- [ ] **Step 3: 更新 README**

补充：如何启用持久化（`MAP_PERSISTENCE_ENABLED=true` 与数据库变量）、如何跑迁移、
如何切回内存模式。

- [ ] **Step 4: 全量回归 + 依赖边界**

Run: `mvn -q clean verify` → 全绿。
Run: `mvn -q dependency:tree | findstr /C:"ontology"` → 无输出。

- [ ] **Step 5: 实时端到端**

Run: `node scripts/verify-e2e.js`（后端已启动）
Expected: `E2E PASSED`。

- [ ] **Step 6: 提交**

```bash
git commit -am "test(persistence): prove data survives a restart and document the configuration"
```
