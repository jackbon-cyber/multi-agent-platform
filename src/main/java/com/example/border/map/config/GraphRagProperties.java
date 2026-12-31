// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\config\GraphRagProperties.java
package com.example.border.map.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * GraphRAG 图谱召回配置（map.graph-harness.graph-rag.*）。
 * enabled 默认 true：harness 开启时已批准图谱自动参与三路融合；
 * 关闭后退回关键词+向量双路。depth 钳制 1..2，避免无界遍历噪声。
 */
@ConfigurationProperties(prefix = "map.graph-harness.graph-rag")
public class GraphRagProperties {
    private boolean enabled = true;
    private int depth = 1;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public int getDepth() { return depth; }
    public void setDepth(int depth) { this.depth = Math.clamp(depth, 1, 2); }
}
