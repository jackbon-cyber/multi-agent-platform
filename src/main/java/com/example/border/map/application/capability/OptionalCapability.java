// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\capability\OptionalCapability.java
package com.example.border.map.application.capability;

/**
 * 可插拔能力契约。
 *
 * <p>主应用只依赖这个接口；本体或其它语义能力以独立模块提供实现，
 * 因此主应用的依赖树里不会出现本体模块（见 ADR-0003）。</p>
 */
public interface OptionalCapability {

    /**
     * 能力标识，用于 API 查询与前端特性开关。
     *
     * @return 稳定标识
     */
    String capabilityId();

    /**
     * 面向人的名称。
     *
     * @return 显示名称
     */
    String displayName();
}
