// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\session\JdbcAgentSessionRepository.java
package com.example.border.map.infrastructure.session;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.session.AgentSession;
import com.example.border.map.domain.session.AgentSessionRepository;
import com.example.border.map.domain.session.SessionEvent;
import com.example.border.map.domain.session.SessionEventType;
import com.example.border.map.domain.session.SessionState;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * 基于 JDBC 的会话与事件仓储。
 *
 * <p>事件序号由数据库 MAX 计算，进程重启后不会重置；事件表通过会话表间接带租户，
 * 所有读取都用 JOIN 强制租户过滤。并发追加遇到主键冲突时有限重试，避免静默丢事件。</p>
 */
public class JdbcAgentSessionRepository implements AgentSessionRepository {

    private static final int MAX_SEQUENCE_RETRIES = 3;

    private static final String SQL_SAVE_SESSION = """
            INSERT INTO agent_session (id, tenant_id, definition_id, version_number, state, created_at)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT (id) DO UPDATE SET
                definition_id = EXCLUDED.definition_id,
                version_number = EXCLUDED.version_number,
                state = EXCLUDED.state,
                created_at = EXCLUDED.created_at
            """;
    private static final String SQL_FIND_SESSION = """
            SELECT id, tenant_id, definition_id, version_number, state, created_at
            FROM agent_session WHERE tenant_id = ? AND id = ?
            """;
    private static final String SQL_SESSION_EXISTS = """
            SELECT COUNT(*) FROM agent_session WHERE tenant_id = ? AND id = ?
            """;
    private static final String SQL_NEXT_SEQUENCE = """
            SELECT COALESCE(MAX(sequence), 0) + 1
            FROM session_event WHERE session_id = ?
            """;
    private static final String SQL_APPEND_EVENT = """
            INSERT INTO session_event (session_id, sequence, type, content, created_at)
            VALUES (?, ?, ?, ?, ?)
            """;
    private static final String SQL_FIND_EVENTS = """
            SELECT e.sequence, e.type, e.content, e.created_at
            FROM session_event e
            JOIN agent_session s ON s.id = e.session_id
            WHERE s.tenant_id = ? AND e.session_id = ?
            ORDER BY e.sequence ASC
            """;

    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;
    private final RowMapper<AgentSession> sessionMapper = this::mapSession;
    private final RowMapper<SessionEvent> eventMapper = this::mapEvent;

    /**
     * 构造仓储。
     *
     * @param jdbcTemplate Spring JDBC 模板
     * @param clock        事件时间来源，测试中可固定
     */
    public JdbcAgentSessionRepository(JdbcTemplate jdbcTemplate, Clock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
    }

    @Override
    public AgentSession save(AgentSession session) {
        jdbcTemplate.update(SQL_SAVE_SESSION,
                session.id(), session.tenantId().value(), session.definitionId(), session.versionNumber(),
                session.state().name(), Timestamp.from(session.createdAt()));
        return session;
    }

    @Override
    public Optional<AgentSession> findById(TenantId tenantId, String id) {
        return jdbcTemplate.query(SQL_FIND_SESSION, sessionMapper, tenantId.value(), id)
                .stream().findFirst();
    }

    @Override
    public SessionEvent appendEvent(TenantId tenantId, String sessionId, SessionEventType type, String content) {
        requireSessionInTenant(tenantId, sessionId);
        for (int attempt = 1; attempt <= MAX_SEQUENCE_RETRIES; attempt++) {
            Long sequence = jdbcTemplate.queryForObject(SQL_NEXT_SEQUENCE, Long.class, sessionId);
            long nextSequence = sequence == null ? 1L : sequence;
            Instant createdAt = clock.instant();
            try {
                jdbcTemplate.update(SQL_APPEND_EVENT,
                        sessionId, nextSequence, type.name(), content, Timestamp.from(createdAt));
                return new SessionEvent(nextSequence, type, content, createdAt);
            } catch (DuplicateKeyException conflict) {
                if (attempt == MAX_SEQUENCE_RETRIES) {
                    // 连续冲突说明并发超出预期；失败也不能静默丢事件。
                    throw new IllegalStateException(
                            "failed to allocate event sequence after " + MAX_SEQUENCE_RETRIES + " attempts",
                            conflict);
                }
            }
        }
        throw new IllegalStateException("unreachable event sequence state");
    }

    @Override
    public List<SessionEvent> events(TenantId tenantId, String sessionId) {
        return jdbcTemplate.query(SQL_FIND_EVENTS, eventMapper, tenantId.value(), sessionId);
    }

    private void requireSessionInTenant(TenantId tenantId, String sessionId) {
        Integer count = jdbcTemplate.queryForObject(SQL_SESSION_EXISTS, Integer.class,
                tenantId.value(), sessionId);
        if (count == null || count == 0) {
            // 跨租户会话标识与不存在的会话返回同一错误码，避免泄露资源存在性。
            throw new PlatformException(ErrorCode.SESSION_NOT_FOUND, "session not found: " + sessionId);
        }
    }

    private AgentSession mapSession(ResultSet resultSet, int rowNumber) throws SQLException {
        return new AgentSession(
                resultSet.getString("id"),
                new TenantId(resultSet.getString("tenant_id")),
                resultSet.getString("definition_id"),
                resultSet.getInt("version_number"),
                toInstant(resultSet.getTimestamp("created_at")),
                SessionState.valueOf(resultSet.getString("state")));
    }

    private SessionEvent mapEvent(ResultSet resultSet, int rowNumber) throws SQLException {
        return new SessionEvent(
                resultSet.getLong("sequence"),
                SessionEventType.valueOf(resultSet.getString("type")),
                resultSet.getString("content"),
                toInstant(resultSet.getTimestamp("created_at")));
    }

    private static Instant toInstant(Timestamp timestamp) throws SQLException {
        if (timestamp == null) {
            throw new SQLException("non-null timestamp column is null");
        }
        return timestamp.toInstant();
    }
}
