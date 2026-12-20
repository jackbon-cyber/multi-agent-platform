// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\shared\TenantId.java
package com.example.border.map.domain.shared;

/**
 * 租户标识。
 *
 * <p>所有仓储方法都必须带上它：隔离是数据层的事实，而不是接口层的一次过滤，
 * 所以这里把它做成显式参数而不是可选的线程上下文。</p>
 *
 * @param value 租户的稳定标识
 */
public record TenantId(String value) {

    private static final String DEFAULT_TENANT = "default";

    /**
     * 校验并构造。
     *
     * @param value 租户标识，不可为空白
     * @throws IllegalArgumentException 当标识为 null 或空白
     */
    public TenantId {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("tenant id must not be blank");
        }
    }

    /**
     * 单租户部署下的默认租户。
     *
     * @return 默认租户标识
     */
    public static TenantId defaultTenant() {
        return new TenantId(DEFAULT_TENANT);
    }
}
