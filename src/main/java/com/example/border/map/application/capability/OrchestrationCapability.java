// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\capability\OrchestrationCapability.java
package com.example.border.map.application.capability;

import org.springframework.stereotype.Component;

/** 编排能力的目录声明，供 /capabilities 与前端特性开关使用。 */
@Component
public class OrchestrationCapability implements OptionalCapability {

    /** 稳定的能力标识，前端据此显示编排入口。 */
    public static final String CAPABILITY_ID = "multi-agent-orchestration";

    @Override
    public String capabilityId() {
        return CAPABILITY_ID;
    }

    @Override
    public String displayName() {
        return "Multi-agent orchestration";
    }
}
