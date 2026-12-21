// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\config\PlatformConfiguration.java
package com.example.border.map.config;

import com.example.border.map.domain.registry.AgentDefinitionRepository;
import com.example.border.map.domain.session.AgentSessionRepository;
import com.example.border.map.infrastructure.registry.InMemoryAgentDefinitionRepository;
import com.example.border.map.infrastructure.registry.JdbcAgentDefinitionRepository;
import com.example.border.map.infrastructure.session.InMemoryAgentSessionRepository;
import com.example.border.map.infrastructure.session.JdbcAgentSessionRepository;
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

    /**
     * 持久化关闭（默认）时使用内存实现。
     *
     * <p>两个互斥 bean 都在同一个配置类里声明：把它们分别放在组件扫描类与配置类上
     * 会让条件判断受扫描顺序影响，默认关闭时可能出现两个 bean 都不存在的启动失败。</p>
     *
     * @return 内存定义仓储
     */
    @Bean
    @ConditionalOnProperty(name = "map.persistence.enabled", havingValue = "false", matchIfMissing = true)
    public AgentDefinitionRepository inMemoryAgentDefinitionRepository() {
        return new InMemoryAgentDefinitionRepository();
    }

    /** 持久化开启时提供 JDBC 会话仓储。 */
    @Bean
    @ConditionalOnProperty(name = "map.persistence.enabled", havingValue = "true")
    public AgentSessionRepository jdbcAgentSessionRepository(JdbcTemplate jdbcTemplate, Clock clock) {
        return new JdbcAgentSessionRepository(jdbcTemplate, clock);
    }

    /** 持久化关闭（默认）时使用内存会话仓储。 */
    @Bean
    @ConditionalOnProperty(name = "map.persistence.enabled", havingValue = "false", matchIfMissing = true)
    public AgentSessionRepository inMemoryAgentSessionRepository(Clock clock) {
        return new InMemoryAgentSessionRepository(clock);
    }
}
