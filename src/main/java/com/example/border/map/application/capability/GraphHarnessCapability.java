// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\capability\GraphHarnessCapability.java
package com.example.border.map.application.capability;

/**
 * GraphHarness 研究能力的目录声明。仅在 map.graph-harness.enabled=true 时装配，
 * 与编排能力并列；关闭时 /capabilities 不出现该标识，前端入口隐藏（ADR-0003）。
 */
public class GraphHarnessCapability implements OptionalCapability {

    /** 稳定的能力标识。 */
    public static final String CAPABILITY_ID = "graph-harness-research";

    @Override
    public String capabilityId() {
        return CAPABILITY_ID;
    }

    @Override
    public String displayName() {
        return "GraphHarness research";
    }
}
