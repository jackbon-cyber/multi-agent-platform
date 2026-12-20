// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\registry\AgentDefinitionRepository.java
package com.example.border.map.domain.registry;

import com.example.border.map.domain.shared.PageResult;
import com.example.border.map.domain.shared.TenantId;
import java.util.Optional;

/**
 * 智能体定义与版本的持久化契约。
 *
 * <p>每个方法都强制接收 {@link TenantId}，刻意不提供"无租户"重载：
 * 一旦存在这样的重载，就一定会有人在某条后台路径上调用它，隔离随即失效。</p>
 */
public interface AgentDefinitionRepository {

    /**
     * 保存定义。
     *
     * @param definition 待保存定义
     * @return 保存后的定义
     */
    AgentDefinition save(AgentDefinition definition);

    /**
     * 按标识与租户查找定义。
     *
     * @param tenantId 调用方租户
     * @param id       定义标识
     * @return 命中时返回定义；不属于该租户时返回空
     */
    Optional<AgentDefinition> findById(TenantId tenantId, String id);

    /**
     * 按名称与租户查找定义，用于唯一性校验。
     *
     * @param tenantId 调用方租户
     * @param name     定义名称
     * @return 命中时返回定义
     */
    Optional<AgentDefinition> findByName(TenantId tenantId, String name);

    /**
     * 分页列出租户内的定义。
     *
     * @param tenantId 调用方租户
     * @param cursor   上一页返回的游标，首页传 null
     * @param pageSize 页大小
     * @return 一页结果
     */
    PageResult<AgentDefinition> list(TenantId tenantId, String cursor, int pageSize);

    /**
     * 追加一个版本。
     *
     * @param version 待保存版本
     * @return 保存后的版本
     */
    AgentVersion saveVersion(AgentVersion version);

    /**
     * 按定义与版本号查找版本。
     *
     * @param tenantId     调用方租户
     * @param definitionId 定义标识
     * @param versionNumber 版本号
     * @return 命中时返回版本；不属于该租户时返回空
     */
    Optional<AgentVersion> findVersion(TenantId tenantId, String definitionId, int versionNumber);

    /**
     * 计算下一个版本号。
     *
     * @param tenantId     调用方租户
     * @param definitionId 定义标识
     * @return 下一个可用版本号，从 1 开始
     */
    int nextVersionNumber(TenantId tenantId, String definitionId);
}
