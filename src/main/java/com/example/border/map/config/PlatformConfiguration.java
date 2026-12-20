// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\config\PlatformConfiguration.java
package com.example.border.map.config;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 平台级装配。
 *
 * <p>时钟做成 bean 而不是到处 {@code Instant.now()}：版本创建时间、会话超时这些逻辑
 * 只有在测试里能控制时间才测得动。</p>
 */
@Configuration
@EnableConfigurationProperties(TenantProperties.class)
public class PlatformConfiguration {

    /**
     * 系统时钟，测试中可替换为固定时钟。
     *
     * @return UTC 时钟
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
