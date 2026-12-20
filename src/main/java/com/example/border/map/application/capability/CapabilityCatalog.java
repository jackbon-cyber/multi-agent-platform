// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\capability\CapabilityCatalog.java
package com.example.border.map.application.capability;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * 可选能力的目录。
 *
 * <p>可选能力（例如语义上下文/本体插件）通过 Spring 注入的列表登记。
 * 主应用不知道任何具体实现，插件模块只要提供 bean 就会被收录。</p>
 */
@Service
public class CapabilityCatalog {

    /** 能力标识到名称的标准约定，前端据此隐藏入口。 */
    public static final String SEMANTIC_CONTEXT = "semantic-context";

    private final List<OptionalCapability> capabilities;

    public CapabilityCatalog(List<OptionalCapability> capabilities) {
        this.capabilities = List.copyOf(capabilities);
    }

    /**
     * 是否已启用某能力。
     *
     * @param capabilityId 能力标识
     * @return 启用时返回 true
     */
    public boolean isEnabled(String capabilityId) {
        return find(capabilityId).isPresent();
    }

    /**
     * 列出已启用的能力标识。
     *
     * @return 已启用能力
     */
    public List<String> enabledCapabilityIds() {
        return capabilities.stream().map(OptionalCapability::capabilityId).sorted().toList();
    }

    private Optional<OptionalCapability> find(String capabilityId) {
        return capabilities.stream().filter(item -> item.capabilityId().equals(capabilityId)).findFirst();
    }
}
