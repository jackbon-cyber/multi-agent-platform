// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\config\GraphHarnessConfiguration.java
package com.example.border.map.config;

import com.example.border.map.application.capability.GraphHarnessCapability;
import com.example.border.map.application.research.ChunkingService;
import com.example.border.map.application.research.GraphExtractionValidator;
import com.example.border.map.application.research.HybridRetrievalService;
import com.example.border.map.application.research.Ports;
import com.example.border.map.application.research.ReportVerificationService;
import com.example.border.map.application.research.ResearchService;
import com.example.border.map.domain.research.ResearchStore;
import com.example.border.map.infrastructure.research.DocxDocumentParser;
import com.example.border.map.infrastructure.research.InMemoryResearchStore;
import com.example.border.map.infrastructure.research.JdbcResearchStore;
import com.example.border.map.infrastructure.research.ApprovedGraphRecallPort;
import com.example.border.map.infrastructure.research.LocalRecallPorts;
import com.example.border.map.infrastructure.research.LouvainCommunityDetector;
import com.example.border.map.infrastructure.research.OpenAiCompatibleClient;
import com.example.border.map.infrastructure.research.PdfBoxPdfDocumentParser;
import com.example.border.map.infrastructure.research.PdfTextDocumentParser;
import com.example.border.map.infrastructure.research.RemoteModelPorts;
import com.example.border.map.infrastructure.research.RemoteVectorRecallPort;
import com.example.border.map.infrastructure.research.ResearchTaskWorker;
import com.example.border.map.infrastructure.research.TextDocumentParser;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * GraphHarness 能力装配：仅 map.graph-harness.enabled=true 时生效。
 * 仓储仍按既有 map.persistence.enabled 在内存/JDBC 间互斥选择，与核心仓储同一开关。
 * 视觉与抽取默认是如实失败的端口实现，部署方绑定真实模型端口后替换。
 */
@Configuration
@ConditionalOnProperty(name = "map.graph-harness.enabled", havingValue = "true")
@EnableConfigurationProperties({GraphHarnessModelProperties.class, GraphRagProperties.class})
@EnableScheduling
public class GraphHarnessConfiguration {

    /** 能力目录声明。 */
    @Bean
    public GraphHarnessCapability graphHarnessCapability() {
        return new GraphHarnessCapability();
    }

    /** JDBC 仓储（持久化开启）。 */
    @Bean
    @ConditionalOnProperty(name = "map.persistence.enabled", havingValue = "true")
    public ResearchStore jdbcResearchStore(JdbcTemplate jdbcTemplate, Clock clock) {
        return new JdbcResearchStore(jdbcTemplate, clock);
    }

    /** 内存仓储（持久化关闭，默认）。 */
    @Bean
    @ConditionalOnProperty(name = "map.persistence.enabled", havingValue = "false", matchIfMissing = true)
    public ResearchStore inMemoryResearchStore() {
        return new InMemoryResearchStore();
    }

    @Bean
    public ChunkingService chunkingService() {
        return new ChunkingService();
    }

    @Bean
    public GraphExtractionValidator graphExtractionValidator() {
        return new GraphExtractionValidator();
    }

    @Bean
    public ReportVerificationService reportVerificationService(ResearchStore store) {
        return new ReportVerificationService(store);
    }

    /** 真实模型客户端；仅模型启用时装配，密钥只来自环境变量配置。 */
    @Bean
    @ConditionalOnProperty(name = "map.graph-harness.model.enabled", havingValue = "true")
    public OpenAiCompatibleClient openAiCompatibleClient(GraphHarnessModelProperties properties) {
        Duration timeout = Duration.ofSeconds(Math.max(1, properties.getTimeoutSeconds()));
        return new OpenAiCompatibleClient(properties.getBaseUrl(), properties.getApiKey(), timeout);
    }

    @Bean
    public HybridRetrievalService hybridRetrievalService(
            ResearchStore store, GraphHarnessModelProperties properties, GraphRagProperties graphRagProperties,
            @Qualifier("researchEmbeddingPort") org.springframework.beans.factory.ObjectProvider<Ports.EmbeddingPort> embeddingProvider) {
        Ports.VectorRecallPort local = new LocalRecallPorts.LocalVectorRecallPort(store);
        Ports.VectorRecallPort vector = local;
        Ports.EmbeddingPort embedding = embeddingProvider.getIfAvailable();
        if (properties.isEnabled() && embedding != null) {
            vector = new RemoteVectorRecallPort(store, embedding, local);
        }
        // GraphRAG 第三路：只读已批准图谱；关闭时为空通道，双路行为不变。
        Ports.GraphRecallPort graphRecall = graphRagProperties.isEnabled()
                ? new ApprovedGraphRecallPort(store, graphRagProperties.getDepth())
                : Ports.emptyGraphRecall();
        return new HybridRetrievalService(
                new LocalRecallPorts.Bm25KeywordRecallPort(store), vector, graphRecall, store);
    }

    @Bean
    public Ports.CommunityDetector communityDetector() {
        return new LouvainCommunityDetector();
    }

    @Bean
    @Qualifier("researchVisionPort")
    public Ports.VisionDescriptionPort researchVisionPort(
            GraphHarnessModelProperties properties,
            org.springframework.beans.factory.ObjectProvider<OpenAiCompatibleClient> clientProvider) {
        OpenAiCompatibleClient client = clientProvider.getIfAvailable();
        if (properties.isEnabled() && client != null && !properties.getVisionModel().isBlank()) {
            return new RemoteModelPorts.LlmVisionPort(client, properties.getVisionModel());
        }
        return new Ports.UnavailableVisionPort();
    }

    @Bean
    @Qualifier("researchExtractionPort")
    public Ports.ExtractionPort researchExtractionPort(
            GraphHarnessModelProperties properties,
            org.springframework.beans.factory.ObjectProvider<OpenAiCompatibleClient> clientProvider) {
        OpenAiCompatibleClient client = clientProvider.getIfAvailable();
        if (properties.isEnabled() && client != null && !properties.getChatModel().isBlank()) {
            return new RemoteModelPorts.LlmExtractionPort(client, properties.getChatModel());
        }
        return chunkText -> {
            throw new Ports.PortUnavailableException("extraction port not configured");
        };
    }

    @Bean
    @Qualifier("researchEmbeddingPort")
    public Ports.EmbeddingPort researchEmbeddingPort(
            GraphHarnessModelProperties properties,
            org.springframework.beans.factory.ObjectProvider<OpenAiCompatibleClient> clientProvider) {
        OpenAiCompatibleClient client = clientProvider.getIfAvailable();
        if (properties.isEnabled() && client != null && !properties.getEmbeddingModel().isBlank()) {
            return new RemoteModelPorts.HttpEmbeddingPort(client, properties.getEmbeddingModel());
        }
        return texts -> {
            throw new Ports.PortUnavailableException("embedding port not configured");
        };
    }

    @Bean
    @Qualifier("researchChatPort")
    public Ports.ChatAnswerPort researchChatPort(
            GraphHarnessModelProperties properties,
            org.springframework.beans.factory.ObjectProvider<OpenAiCompatibleClient> clientProvider) {
        OpenAiCompatibleClient client = clientProvider.getIfAvailable();
        if (properties.isEnabled() && client != null && !properties.getChatModel().isBlank()) {
            return new RemoteModelPorts.LlmChatPort(client, properties.getChatModel());
        }
        return (systemPrompt, userPrompt) -> {
            throw new Ports.PortUnavailableException("chat port not configured");
        };
    }

    @Bean
    public ResearchService researchService(ResearchStore store, ChunkingService chunking,
                                             HybridRetrievalService retrieval,
                                             ReportVerificationService verifier,
                                             GraphExtractionValidator graphValidator,
                                             @Qualifier("researchVisionPort") Ports.VisionDescriptionPort vision,
                                             @Qualifier("researchExtractionPort") Ports.ExtractionPort extraction,
                                             @Qualifier("researchEmbeddingPort") Ports.EmbeddingPort embedding,
                                             @Qualifier("researchChatPort") Ports.ChatAnswerPort chat,
                                             GraphHarnessModelProperties properties,
                                             Clock clock) {
        Ports.DocumentParser pdfParser = properties.isEnabled()
                ? new PdfBoxPdfDocumentParser() : new PdfTextDocumentParser();
        Ports.EmbeddingPort embedPort = properties.isEnabled() ? embedding : null;
        Ports.ChatAnswerPort chatPort = properties.isEnabled() ? chat : null;
        return new ResearchService(store, chunking, retrieval, verifier, graphValidator,
                new TextDocumentParser(), new DocxDocumentParser(), pdfParser,
                vision, extraction, embedPort, chatPort, clock);
    }

    /** 后台 Worker；仅 worker.enabled=true 时装配，避免离线默认模式被轮询副作用污染。 */
    @Bean
    @ConditionalOnProperty(name = "map.graph-harness.worker.enabled", havingValue = "true")
    public ResearchTaskWorker researchTaskWorker(ResearchStore store, ResearchService service, Clock clock) {
        return new ResearchTaskWorker(store, service, clock);
    }

}
