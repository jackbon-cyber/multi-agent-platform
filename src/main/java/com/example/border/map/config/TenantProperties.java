// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\config\TenantProperties.java
package com.example.border.map.config;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 租户与 API key 的静态映射配置。
 *
 * <p>阶段 0 不上认证服务，用配置表替代；等接入正式身份提供方时，只需替换
 * {@code ApiKeyTenantResolver} 的实现，其它层不受影响。</p>
 */
@ConfigurationProperties(prefix = "map.tenants")
public class TenantProperties {

    /** API key -> 租户 ID 的映射。 */
    private Map<String, String> apiKeys = new LinkedHashMap<>();

    public Map<String, String> getApiKeys() {
        return apiKeys;
    }

    public void setApiKeys(Map<String, String> apiKeys) {
        this.apiKeys = apiKeys == null ? new LinkedHashMap<>() : apiKeys;
    }
}
