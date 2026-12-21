// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\registry\JdbcAgentDefinitionRepository.java
package com.example.border.map.infrastructure.registry;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.registry.AgentDefinition;
import com.example.border.map.domain.registry.AgentDefinitionRepository;
import com.example.border.map.domain.registry.AgentVersion;
import com.example.border.map.domain.shared.PageResult;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * 基于 JDBC 的智能体定义与版本仓储。
 *
 * <p>所有读取都在 SQL 里强制带租户条件，避免先查后过滤造成的越权读取；版本表只做插入，
 * 利用数据库主键保证不可变。游标的编码与内存实现一致，便于在两种存储之间平滑切换。</p>
 */
public class JdbcAgentDefinitionRepository implements AgentDefinitionRepository {

    private static final String KEY_SEPARATOR = "|";
    private static final String VERSION_ID_PREFIX = "version-";
    private static final int PAGE_SIZE_OVERFETCH = 1;

    private static final String SQL_SAVE_DEFINITION = """
            INSERT INTO agent_definition (id, tenant_id, name, description, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?)
            """;
    private static final String SQL_FIND_BY_ID = """
            SELECT id, tenant_id, name, description, created_at, updated_at
            FROM agent_definition WHERE tenant_id = ? AND id = ?
            """;
    private static final String SQL_FIND_BY_NAME = """
            SELECT id, tenant_id, name, description, created_at, updated_at
            FROM agent_definition WHERE tenant_id = ? AND name = ?
            """;
    private static final String SQL_LIST_FIRST_PAGE = """
            SELECT id, tenant_id, name, description, created_at, updated_at
            FROM agent_definition WHERE tenant_id = ?
            ORDER BY id ASC LIMIT ?
            """;
    private static final String SQL_LIST_AFTER_CURSOR = """
            SELECT id, tenant_id, name, description, created_at, updated_at
            FROM agent_definition WHERE tenant_id = ? AND id > ?
            ORDER BY id ASC LIMIT ?
            """;
    private static final String SQL_SAVE_VERSION = """
            INSERT INTO agent_version
                (definition_id, tenant_id, version_number, instruction, created_at)
            VALUES (?, ?, ?, ?, ?)
            """;
    private static final String SQL_FIND_VERSION = """
            SELECT definition_id, tenant_id, version_number, instruction, created_at
            FROM agent_version WHERE tenant_id = ? AND definition_id = ? AND version_number = ?
            """;
    private static final String SQL_NEXT_VERSION = """
            SELECT COALESCE(MAX(version_number), 0)
            FROM agent_version WHERE tenant_id = ? AND definition_id = ?
            """;

    private final JdbcTemplate jdbcTemplate;
    private final RowMapper<AgentDefinition> definitionMapper = this::mapDefinition;
    private final RowMapper<AgentVersion> versionMapper = this::mapVersion;

    /**
     * 用现成的 {@link JdbcTemplate} 构造仓储；契约测试也直接调用此构造器。
     *
     * @param jdbcTemplate Spring JDBC 模板，由数据源配置提供
     */
    public JdbcAgentDefinitionRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public AgentDefinition save(AgentDefinition definition) {
        try {
            jdbcTemplate.update(SQL_SAVE_DEFINITION,
                    definition.id(), definition.tenantId().value(), definition.name(), definition.description(),
                    Timestamp.from(definition.createdAt()), Timestamp.from(definition.updatedAt()));
        } catch (DuplicateKeyException exception) {
            // 唯一键同时覆盖主键与“租户+名称”，这里按契约统一映射为重名错误。
            if (findByName(definition.tenantId(), definition.name()).isPresent()) {
                throw new PlatformException(ErrorCode.DUPLICATE_AGENT_NAME,
                        "agent definition name already exists in tenant: " + definition.name());
            }
            throw new IllegalStateException("agent definition id already exists: " + definition.id(), exception);
        }
        return definition;
    }

    @Override
    public Optional<AgentDefinition> findById(TenantId tenantId, String id) {
        return jdbcTemplate.query(SQL_FIND_BY_ID, definitionMapper, tenantId.value(), id)
                .stream().findFirst();
    }

    @Override
    public Optional<AgentDefinition> findByName(TenantId tenantId, String name) {
        return jdbcTemplate.query(SQL_FIND_BY_NAME, definitionMapper, tenantId.value(), name)
                .stream().findFirst();
    }

    @Override
    public PageResult<AgentDefinition> list(TenantId tenantId, String cursor, int pageSize) {
        requirePositivePageSize(pageSize);
        String lastId = cursor == null ? null : decodeCursor(cursor, tenantId);
        List<AgentDefinition> definitions = lastId == null
                ? jdbcTemplate.query(SQL_LIST_FIRST_PAGE, definitionMapper, tenantId.value(), pageSize)
                : jdbcTemplate.query(SQL_LIST_AFTER_CURSOR, definitionMapper, tenantId.value(), lastId, pageSize);
        String nextCursor = definitions.size() < pageSize || definitions.isEmpty()
                ? null : encodeCursor(definitions.get(definitions.size() - 1).id(), tenantId);
        return new PageResult<>(definitions, nextCursor);
    }

    @Override
    public AgentVersion saveVersion(AgentVersion version) {
        try {
            jdbcTemplate.update(SQL_SAVE_VERSION,
                    version.definitionId(), version.tenantId().value(), version.versionNumber(),
                    version.instruction(), Timestamp.from(version.createdAt()));
        } catch (DuplicateKeyException exception) {
            // 版本写入后不可覆盖：同号重写直接拒绝，避免旧内容被悄悄改变。
            throw new IllegalStateException(
                    "version already exists and is immutable: " + version.versionNumber(), exception);
        }
        return version;
    }

    @Override
    public Optional<AgentVersion> findVersion(TenantId tenantId, String definitionId, int versionNumber) {
        return jdbcTemplate.query(SQL_FIND_VERSION, versionMapper,
                        tenantId.value(), definitionId, versionNumber)
                .stream().findFirst();
    }

    @Override
    public int nextVersionNumber(TenantId tenantId, String definitionId) {
        Integer currentMax = jdbcTemplate.queryForObject(SQL_NEXT_VERSION, Integer.class,
                tenantId.value(), definitionId);
        return (currentMax == null ? 0 : currentMax) + 1;
    }

    private static void requirePositivePageSize(int pageSize) {
        if (pageSize < 1) {
            throw new IllegalArgumentException("page size must be positive");
        }
    }

    /**
     * 游标里带租户，因此把别的租户的游标拿过来会被判为非法，而不是悄悄返回错位数据。
     */
    private static String decodeCursor(String cursor, TenantId tenantId) {
        String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        String expectedPrefix = tenantId.value() + KEY_SEPARATOR;
        if (!decoded.startsWith(expectedPrefix)) {
            throw new IllegalArgumentException("cursor does not belong to this tenant");
        }
        String lastId = decoded.substring(expectedPrefix.length());
        if (lastId.isBlank() || lastId.contains(KEY_SEPARATOR)) {
            throw new IllegalArgumentException("cursor is malformed");
        }
        return lastId;
    }

    private static String encodeCursor(String lastId, TenantId tenantId) {
        String raw = tenantId.value() + KEY_SEPARATOR + lastId;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private AgentDefinition mapDefinition(ResultSet resultSet, int rowNumber) throws SQLException {
        return new AgentDefinition(
                resultSet.getString("id"),
                new TenantId(resultSet.getString("tenant_id")),
                resultSet.getString("name"),
                resultSet.getString("description"),
                toInstant(resultSet.getTimestamp("created_at")),
                toInstant(resultSet.getTimestamp("updated_at")));
    }

    private AgentVersion mapVersion(ResultSet resultSet, int rowNumber) throws SQLException {
        return new AgentVersion(
                VERSION_ID_PREFIX + resultSet.getInt("version_number"),
                resultSet.getString("definition_id"),
                new TenantId(resultSet.getString("tenant_id")),
                resultSet.getInt("version_number"),
                resultSet.getString("instruction"),
                toInstant(resultSet.getTimestamp("created_at")));
    }

    private static Instant toInstant(Timestamp timestamp) throws SQLException {
        if (timestamp == null) {
            throw new SQLException("non-null timestamp column is null");
        }
        return timestamp.toInstant();
    }
}
