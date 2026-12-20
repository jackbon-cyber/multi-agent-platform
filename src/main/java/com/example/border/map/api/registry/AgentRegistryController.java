// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\api\registry\AgentRegistryController.java
package com.example.border.map.api.registry;

import com.example.border.map.application.registry.AgentRegistryService;
import com.example.border.map.application.tenant.TenantContext;
import com.example.border.map.domain.registry.AgentDefinition;
import com.example.border.map.domain.registry.AgentVersion;
import com.example.border.map.domain.shared.PageResult;
import com.example.border.map.domain.shared.TenantId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 智能体注册与版本管理端点。
 *
 * <p>契约细节见 {@code docs/api/openapi.yaml}；这里只做参数校验与领域对象到 DTO 的转换，
 * 实体不直接序列化给客户端。</p>
 */
@RestController
@RequestMapping("/api/v1/agents")
public class AgentRegistryController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final AgentRegistryService registryService;

    public AgentRegistryController(AgentRegistryService registryService) {
        this.registryService = registryService;
    }

    /**
     * 创建定义。
     *
     * @param request 创建请求
     * @return 定义与首个版本
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreateAgentResponse create(@Valid @RequestBody CreateAgentRequest request) {
        AgentRegistryService.CreateResult result = registryService.create(
                TenantContext.require(), request.name(), request.description(), request.instruction());
        return new CreateAgentResponse(toDto(result.definition()), toDto(result.version()));
    }

    /**
     * 读取定义。
     *
     * @param id 定义标识
     * @return 定义
     */
    @GetMapping("/{id}")
    public AgentDefinitionDto find(@PathVariable String id) {
        return toDto(registryService.findDefinition(TenantContext.require(), id));
    }

    /**
     * 分页列出定义。
     *
     * @param cursor   游标
     * @param pageSize 页大小
     * @return 一页定义
     */
    @GetMapping
    public AgentPageResponse list(@RequestParam(required = false) String cursor,
                                  @RequestParam(required = false) Integer pageSize) {
        int effectiveSize = effectivePageSize(pageSize);
        PageResult<AgentDefinition> page = registryService.list(TenantContext.require(), cursor, effectiveSize);
        List<AgentDefinitionDto> items = page.items().stream().map(AgentRegistryController::toDto).toList();
        return new AgentPageResponse(items, page.nextCursor());
    }

    /**
     * 追加版本。
     *
     * @param id      定义标识
     * @param request 版本请求
     * @return 新版本
     */
    @PostMapping("/{id}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    public AgentVersionDto appendVersion(@PathVariable String id,
                                         @Valid @RequestBody CreateVersionRequest request) {
        TenantId tenantId = TenantContext.require();
        return toDto(registryService.appendVersion(tenantId, id, request.instruction()));
    }

    /**
     * 读取指定版本。
     *
     * @param id            定义标识
     * @param versionNumber 版本号
     * @return 版本
     */
    @GetMapping("/{id}/versions/{versionNumber}")
    public AgentVersionDto findVersion(@PathVariable String id, @PathVariable int versionNumber) {
        return toDto(registryService.findVersion(TenantContext.require(), id, versionNumber));
    }

    /**
     * 页大小上限是硬约束：没有上限时一个请求就能把整张表拉进内存。
     */
    private static int effectivePageSize(Integer requested) {
        if (requested == null) {
            return DEFAULT_PAGE_SIZE;
        }
        if (requested < 1) {
            throw new IllegalArgumentException("pageSize must be positive");
        }
        return Math.min(requested, MAX_PAGE_SIZE);
    }

    private static AgentDefinitionDto toDto(AgentDefinition definition) {
        return new AgentDefinitionDto(definition.id(), definition.name(), definition.description(),
                definition.createdAt(), definition.updatedAt());
    }

    private static AgentVersionDto toDto(AgentVersion version) {
        return new AgentVersionDto(version.versionNumber(), version.instruction(), version.createdAt());
    }

    /**
     * 创建请求。
     *
     * @param name        名称
     * @param description 可选描述
     * @param instruction 首个版本指令
     */
    public record CreateAgentRequest(
            @NotBlank @Size(max = 128) String name,
            @Size(max = 1024) String description,
            @NotBlank @Size(max = 32_768) String instruction) {
    }

    /**
     * 版本请求。
     *
     * @param instruction 指令
     */
    public record CreateVersionRequest(@NotBlank @Size(max = 32_768) String instruction) {
    }

    /**
     * 定义 DTO。
     *
     * @param id          标识
     * @param name        名称
     * @param description 描述
     * @param createdAt   创建时间
     * @param updatedAt   更新时间
     */
    public record AgentDefinitionDto(String id, String name, String description,
                                     Instant createdAt, Instant updatedAt) {
    }

    /**
     * 版本 DTO。
     *
     * @param versionNumber 版本号
     * @param instruction   指令
     * @param createdAt     创建时间
     */
    public record AgentVersionDto(int versionNumber, String instruction, Instant createdAt) {
    }

    /**
     * 创建响应。
     *
     * @param definition 定义
     * @param version    首个版本
     */
    public record CreateAgentResponse(AgentDefinitionDto definition, AgentVersionDto version) {
    }

    /**
     * 分页响应。
     *
     * @param items      本页条目
     * @param nextCursor 下一页游标
     */
    public record AgentPageResponse(List<AgentDefinitionDto> items, String nextCursor) {
    }
}
