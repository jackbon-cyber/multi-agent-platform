// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\config\PlatformConfiguration.java
package com.example.border.map.config;

import com.example.border.map.domain.registry.AgentDefinitionRepository;
import com.example.border.map.infrastructure.registry.JdbcAgentDefinitionRepository;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 平台级装配。
 *
 * <p>时钟做成 bean 而不是到处 {@code Instant.now()}：版本创建时间、会话超时这些逻辑
 * 只有在测试里能控制时间才测得动。持久化仓储按开关切换，关闭时仍使用内存实现。</p>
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

    /**
     * 持久化开启时提供 JDBC 智能体定义仓储。
     *
     * <p>这里只装配定义仓储；会话仓储由另一任务负责，避免本次改动影响其装配路径。</p>
     *
     * @param jdbcTemplate Spring JDBC 模板
     * @return JDBC 定义仓储
     */
    @Bean
    @ConditionalOnProperty(name = "map.persistence.enabled", havingValue = "true")
    public AgentDefinitionRepository jdbcAgentDefinitionRepository(JdbcTemplate jdbcTemplate) {
        return new JdbcAgentDefinitionRepository(jdbcTemplate);
    }
}
