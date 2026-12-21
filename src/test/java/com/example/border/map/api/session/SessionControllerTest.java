// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\api\session\SessionControllerTest.java
package com.example.border.map.api.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.application.registry.AgentRegistryService;
import com.example.border.map.application.session.SessionService;
import com.example.border.map.application.session.TurnExecutor;
import com.example.border.map.domain.registry.AgentDefinition;
import com.example.border.map.domain.registry.AgentDefinitionRepository;
import com.example.border.map.domain.registry.AgentVersion;
import com.example.border.map.domain.session.AgentSession;
import com.example.border.map.domain.session.AgentSessionRepository;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 会话与轮次端点的 Web 层测试。
 *
 * <p>覆盖 spec 中 agent-session 的关键场景：版本绑定不漂移、并发互斥、终止幂等、
 * 事件有序、跨租户不可见。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("会话与轮次端点")
class SessionControllerTest {

    private static final String TENANT_A_KEY = "dev-tenant-a-key";
    private static final String TENANT_B_KEY = "dev-tenant-b-key";

    /** 定义名在租户内唯一，而内存仓储跨用例共享，因此每次生成一个新名字。 */
    private static final java.util.concurrent.atomic.AtomicInteger NAME_SEQUENCE =
            new java.util.concurrent.atomic.AtomicInteger();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AgentDefinitionRepository repository;

    @Autowired
    private AgentSessionRepository sessionRepository;

    @Test
    @DisplayName("创建会话后可执行一轮并读到有序事件")
    void runsTurnAndReadsEvents() throws Exception {
        String sessionId = createSession("turn-agent", 1);

        mockMvc.perform(post("/api/v1/sessions/{id}/turns", sessionId)
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":"hello"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").isNotEmpty());

        String eventsBody = mockMvc.perform(get("/api/v1/sessions/{id}/events", sessionId)
                        .header("X-API-Key", TENANT_A_KEY))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode events = objectMapper.readTree(eventsBody).path("events");

        assertThat(events).hasSize(3);
        assertThat(events.get(0).path("type").asText()).isEqualTo("SESSION_CREATED");
        assertThat(events.get(1).path("type").asText()).isEqualTo("USER_MESSAGE");
        assertThat(events.get(2).path("type").asText()).isEqualTo("ASSISTANT_MESSAGE");
        assertThat(events.get(1).path("sequence").asLong())
                .isLessThan(events.get(2).path("sequence").asLong());
    }

    @Test
    @DisplayName("会话绑定版本后，发布新版本不改变其行为")
    void sessionKeepsBoundVersion() throws Exception {
        String definitionId = createDefinition("pinned-agent");
        String sessionId = createSessionFor(definitionId, 1);

        // 发布版本 2
        mockMvc.perform(post("/api/v1/agents/{id}/versions", definitionId)
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"instruction":"v2"}
                                """))
                .andExpect(status().isCreated());

        String reply = mockMvc.perform(post("/api/v1/sessions/{id}/turns", sessionId)
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":"hi"}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(objectMapper.readTree(reply).path("reply").asText())
                .as("会话仍应使用绑定的版本 1")
                .contains("version=1");
    }

    @Test
    @DisplayName("空消息返回 400 且不记录轮次")
    void rejectsEmptyMessage() throws Exception {
        String sessionId = createSession("empty-msg-agent", 1);

        mockMvc.perform(post("/api/v1/sessions/{id}/turns", sessionId)
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":"   "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        String eventsBody = mockMvc.perform(get("/api/v1/sessions/{id}/events", sessionId)
                        .header("X-API-Key", TENANT_A_KEY))
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(eventsBody).path("events")).hasSize(1);
    }

    @Test
    @DisplayName("终止后发送消息返回 409")
    void turnAfterTerminateIsRejected() throws Exception {
        String sessionId = createSession("terminated-agent", 1);
        mockMvc.perform(post("/api/v1/sessions/{id}/terminate", sessionId).header("X-API-Key", TENANT_A_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("TERMINATED"));

        mockMvc.perform(post("/api/v1/sessions/{id}/turns", sessionId)
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":"still there?"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_TERMINATED"));
    }

    @Test
    @DisplayName("重复终止是幂等的")
    void terminateIsIdempotent() throws Exception {
        String sessionId = createSession("idempotent-agent", 1);
        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(post("/api/v1/sessions/{id}/terminate", sessionId).header("X-API-Key", TENANT_A_KEY))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.state").value("TERMINATED"));
        }
    }

    @Test
    @DisplayName("跨租户读取会话事件返回 404")
    void crossTenantEventReadIsNotFound() throws Exception {
        String sessionId = createSession("cross-tenant-session-agent", 1);

        mockMvc.perform(get("/api/v1/sessions/{id}/events", sessionId).header("X-API-Key", TENANT_B_KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/sessions/{id}/events", sessionId).header("X-API-Key", TENANT_A_KEY))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("未知版本创建会话返回 404")
    void unknownVersionCreateIsNotFound() throws Exception {
        String definitionId = createDefinition("unknown-version-agent");

        mockMvc.perform(post("/api/v1/sessions")
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"definitionId\":\"" + definitionId + "\",\"versionNumber\":99}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("AGENT_NOT_FOUND"));
    }

    @Test
    @DisplayName("同一会话的并发轮次被拒绝为 SESSION_BUSY")
    void concurrentTurnsAreRejectedAsBusy() throws Exception {
        // 用可控的执行器把第一个轮次卡住，才能稳定复现"同一会话两轮重叠"，
        // 依赖真实时序的测试会随机通过（见 SessionServiceConcurrencyTest 的说明）。
        CountDownLatch firstTurnStarted = new CountDownLatch(1);
        CountDownLatch releaseFirstTurn = new CountDownLatch(1);
        TurnExecutor blocking = request -> {
            firstTurnStarted.countDown();
            try {
                // 长超时而非无超时：本机负载高时 10 秒不够，但无超时会在闩锁异常时让构建永久挂起。
                releaseFirstTurn.await(5, TimeUnit.MINUTES);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            return new TurnExecutor.TurnResult("done", "blocking");
        };
        SessionService service = new SessionService(sessionRepository,
                new AgentRegistryService(repository, Clock.systemUTC()), blocking, Clock.systemUTC());

        AgentDefinition definition = repository.save(new AgentDefinition("busy-def", new TenantId("tenant-a"),
                "busy-agent-" + NAME_SEQUENCE.incrementAndGet(), null, java.time.Instant.now(), java.time.Instant.now()));
        repository.saveVersion(new AgentVersion("busy-v1", definition.id(), new TenantId("tenant-a"), 1, "x",
                java.time.Instant.now()));
        AgentSession session = service.create(new TenantId("tenant-a"), definition.id(), 1);

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            pool.submit(() -> service.runTurn(new TenantId("tenant-a"), session.id(), "first"));
            assertThat(firstTurnStarted.await(10, TimeUnit.SECONDS)).isTrue();

            assertThatThrownBy(() -> service.runTurn(new TenantId("tenant-a"), session.id(), "second"))
                    .isInstanceOf(PlatformException.class)
                    .extracting(exception -> ((PlatformException) exception).errorCode())
                    .isEqualTo(ErrorCode.SESSION_BUSY);

            releaseFirstTurn.countDown();
        } finally {
            releaseFirstTurn.countDown();
            pool.shutdown();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    @DisplayName("已终止会话再次发轮次时不会调用运行时")
    void terminatedSessionDoesNotInvokeRuntime() throws Exception {
        CountingTurnExecutor counting = new CountingTurnExecutor(
                request -> new TurnExecutor.TurnResult("unexpected", "counting"));
        SessionService service = newService(counting);

        AgentSession session = service.create(new TenantId("tenant-a"), createDefinitionWithVersion("terminated-runtime-agent"), 1);
        service.terminate(new TenantId("tenant-a"), session.id());

        assertThatThrownBy(() -> service.runTurn(new TenantId("tenant-a"), session.id(), "hello"))
                .isInstanceOf(PlatformException.class)
                .extracting(exception -> ((PlatformException) exception).errorCode())
                .isEqualTo(ErrorCode.SESSION_TERMINATED);
        assertThat(counting.invocations()).isZero();
    }

    @Test
    @DisplayName("并发轮次被拒绝时不会再次调用运行时")
    void busySessionDoesNotInvokeRuntime() throws Exception {
        // 第一个轮次被闩锁卡住，第二个轮次必须立刻以 SESSION_BUSY 拒绝，且运行时调用次数仍为 1。
        CountDownLatch firstTurnStarted = new CountDownLatch(1);
        CountDownLatch releaseFirstTurn = new CountDownLatch(1);
        CountingTurnExecutor counting = new CountingTurnExecutor(request -> {
            firstTurnStarted.countDown();
            try {
                // 长超时而非无超时：放行由 finally 保证，但无超时会让构建在闩锁异常时永久挂起。
                releaseFirstTurn.await(5, TimeUnit.MINUTES);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            return new TurnExecutor.TurnResult("done", "counting");
        });
        SessionService service = newService(counting);
        AgentSession session = service.create(new TenantId("tenant-a"), createDefinitionWithVersion("busy-runtime-agent"), 1);

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            pool.submit(() -> service.runTurn(new TenantId("tenant-a"), session.id(), "first"));
            assertThat(firstTurnStarted.await(10, TimeUnit.SECONDS)).isTrue();

            assertThatThrownBy(() -> service.runTurn(new TenantId("tenant-a"), session.id(), "second"))
                    .isInstanceOf(PlatformException.class)
                    .extracting(exception -> ((PlatformException) exception).errorCode())
                    .isEqualTo(ErrorCode.SESSION_BUSY);
            assertThat(counting.invocations()).isEqualTo(1);
        } finally {
            releaseFirstTurn.countDown();
            pool.shutdown();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    @DisplayName("运行时抛异常后会话仍可继续使用")
    void failedTurnReleasesSessionLock() throws Exception {
        CountingTurnExecutor counting = new CountingTurnExecutor(request -> {
            if (request.message().equals("boom")) {
                throw new IllegalStateException("runtime exploded");
            }
            return new TurnExecutor.TurnResult("recovered", "counting");
        });
        SessionService service = newService(counting);
        AgentSession session = service.create(new TenantId("tenant-a"), createDefinitionWithVersion("failing-runtime-agent"), 1);

        assertThatThrownBy(() -> service.runTurn(new TenantId("tenant-a"), session.id(), "boom"))
                .isInstanceOf(IllegalStateException.class);

        // 锁必须在 finally 中释放，否则上一轮的异常会让会话永久卡在 busy。
        assertThat(service.runTurn(new TenantId("tenant-a"), session.id(), "retry").reply())
                .isEqualTo("recovered");
        assertThat(counting.invocations()).isEqualTo(2);
    }

    private SessionService newService(TurnExecutor turnExecutor) {
        return new SessionService(sessionRepository,
                new AgentRegistryService(repository, Clock.systemUTC()), turnExecutor, Clock.systemUTC());
    }

    /** 记录调用次数的桩：不变量是"没被调用"，必须能数清楚。 */
    private static final class CountingTurnExecutor implements TurnExecutor {

        private final TurnExecutor delegate;
        private final java.util.concurrent.atomic.AtomicInteger invocations =
                new java.util.concurrent.atomic.AtomicInteger();

        private CountingTurnExecutor(TurnExecutor delegate) {
            this.delegate = delegate;
        }

        @Override
        public TurnResult execute(TurnRequest request) {
            invocations.incrementAndGet();
            return delegate.execute(request);
        }

        private int invocations() {
            return invocations.get();
        }
    }

    /** 直接经仓储创建定义与版本 1，返回定义标识，便于绕过 Web 层直接驱动服务。 */
    private String createDefinitionWithVersion(String name) {
        String uniqueName = name + "-" + NAME_SEQUENCE.incrementAndGet();
        AgentDefinition definition = repository.save(new AgentDefinition("def-" + uniqueName, new TenantId("tenant-a"),
                uniqueName, null, java.time.Instant.now(), java.time.Instant.now()));
        repository.saveVersion(new AgentVersion("version-" + uniqueName, definition.id(), new TenantId("tenant-a"), 1,
                "instruction", java.time.Instant.now()));
        return definition.id();
    }

    private String createDefinition(String name) throws Exception {
        // Spring 上下文在同一测试类内共享，内存仓储跨用例保留；名称必须唯一，否则会撞上唯一约束。
        String uniqueName = name + "-" + NAME_SEQUENCE.incrementAndGet();
        String body = mockMvc.perform(post("/api/v1/agents")
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + uniqueName + "\",\"instruction\":\"v1\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).path("definition").path("id").asText();
    }

    private String createSession(String definitionName, int versionNumber) throws Exception {
        return createSessionFor(createDefinition(definitionName), versionNumber);
    }

    private String createSessionFor(String definitionId, int versionNumber) throws Exception {
        String body = mockMvc.perform(post("/api/v1/sessions")
                        .header("X-API-Key", TENANT_A_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"definitionId\":\"" + definitionId + "\",\"versionNumber\":" + versionNumber + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).path("id").asText();
    }
}
