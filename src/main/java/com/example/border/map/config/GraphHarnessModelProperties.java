// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\config\GraphHarnessModelProperties.java
package com.example.border.map.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * GraphHarness 真实模型配置（map.graph-harness.model.*）。
 * 密钥只经环境变量注入（MAP_GRAPH_HARNESS_MODEL_API_KEY），禁止写入版本库。
 * enabled=false（默认）时全部离线实现，与既有行为一致。
 */
@ConfigurationProperties(prefix = "map.graph-harness.model")
public class GraphHarnessModelProperties {
    private boolean enabled = false;
    private String baseUrl = "";
    private String apiKey = "";
    private String chatModel = "";
    private String visionModel = "";
    private String embeddingModel = "";
    private long timeoutSeconds = 30;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }
    public String getChatModel() { return chatModel; }
    public void setChatModel(String chatModel) { this.chatModel = chatModel; }
    public String getVisionModel() { return visionModel; }
    public void setVisionModel(String visionModel) { this.visionModel = visionModel; }
    public String getEmbeddingModel() { return embeddingModel; }
    public void setEmbeddingModel(String embeddingModel) { this.embeddingModel = embeddingModel; }
    public long getTimeoutSeconds() { return timeoutSeconds; }
    public void setTimeoutSeconds(long timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
}
