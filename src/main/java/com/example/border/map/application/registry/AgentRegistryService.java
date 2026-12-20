// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\registry\AgentRegistryService.java
package com.example.border.map.application.registry;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.domain.registry.AgentDefinition;
import com.example.border.map.domain.registry.AgentDefinitionRepository;
import com.example.border.map.domain.registry.AgentVersion;
import com.example.border.map.domain.shared.PageResult;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * 智能体注册用例。
 *
 * <p>版本号由仓储计算而不是由调用方传入：让客户端决定版本号，就能重放旧版本覆盖语义，
 * 也能通过跳号制造"中间版本不存在"的假象。</p>
 */
@Service
public class AgentRegistryService {

    private final AgentDefinitionRepository repository;
    private final Clock clock;

    public AgentRegistryService(AgentDefinitionRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * 创建定义并自动产生版本 1。
     *
     * @param tenantId    调用方租户
     * @param name        名称，租户内唯一
     * @param description 可选描述
     * @param instruction  首个版本的指令
     * @return 创建结果
     */
    public CreateResult create(TenantId tenantId, String name, String description, String instruction) {
        requireText(name, "name");
        requireText(instruction, "instruction");
        if (repository.findByName(tenantId, name).isPresent()) {
            throw new PlatformException(ErrorCode.DUPLICATE_AGENT_NAME, "agent definition name already exists");
        }

        Instant now = clock.instant();
        AgentDefinition definition = repository.save(
                new AgentDefinition(UUID.randomUUID().toString(), tenantId, name.trim(), description, now, now));
        AgentVersion version = appendVersion(tenantId, definition.id(), instruction);
        return new CreateResult(definition, version);
    }

    /**
     * 追加一个不可变版本。
     *
     * @param tenantId     调用方租户
     * @param definitionId 定义标识
     * @param instruction  指令
     * @return 新版本
     */
    public AgentVersion appendVersion(TenantId tenantId, String definitionId, String instruction) {
        requireText(instruction, "instruction");
        findDefinition(tenantId, definitionId);
        int nextNumber = repository.nextVersionNumber(tenantId, definitionId);
        AgentVersion version = new AgentVersion(UUID.randomUUID().toString(), definitionId, tenantId,
                nextNumber, instruction.trim(), clock.instant());
        return repository.saveVersion(version);
    }

    /**
     * 读取定义。
     *
     * @param tenantId 调用方租户
     * @param id       定义标识
     * @return 定义
     */
    public AgentDefinition findDefinition(TenantId tenantId, String id) {
        return repository.findById(tenantId, id)
                .orElseThrow(() -> new PlatformException(ErrorCode.AGENT_NOT_FOUND, "agent definition not found"));
    }

    /**
     * 读取指定版本。
     *
     * @param tenantId      调用方租户
     * @param definitionId  定义标识
     * @param versionNumber 版本号
     * @return 版本
     */
    public AgentVersion findVersion(TenantId tenantId, String definitionId, int versionNumber) {
        return repository.findVersion(tenantId, definitionId, versionNumber)
                .orElseThrow(() -> new PlatformException(ErrorCode.AGENT_NOT_FOUND, "agent version not found"));
    }

    /**
     * 分页列出。
     *
     * @param tenantId 调用方租户
     * @param cursor   游标
     * @param pageSize 页大小
     * @return 一页结果
     */
    public PageResult<AgentDefinition> list(TenantId tenantId, String cursor, int pageSize) {
        return repository.list(tenantId, cursor, pageSize);
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new PlatformException(ErrorCode.VALIDATION_FAILED, "missing required field: " + field);
        }
    }

    /**
     * 创建结果。
     *
     * @param definition 定义
     * @param version    首个版本
     */
    public record CreateResult(AgentDefinition definition, AgentVersion version) {
    }
}
