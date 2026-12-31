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
import com.example.border.map.infrastructure.research.DeterministicCommunityDetector;
import com.example.border.map.infrastructure.research.DocxDocumentParser;
import com.example.border.map.infrastructure.research.InMemoryResearchStore;
import com.example.border.map.infrastructure.research.JdbcResearchStore;
import com.example.border.map.infrastructure.research.LocalRecallPorts;
import com.example.border.map.infrastructure.research.PdfTextDocumentParser;
import com.example.border.map.infrastructure.research.TextDocumentParser;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * GraphHarness 能力装配：仅 map.graph-harness.enabled=true 时生效。
 * 仓储仍按既有 map.persistence.enabled 在内存/JDBC 间互斥选择，与核心仓储同一开关。
 * 视觉与抽取默认是如实失败的端口实现，部署方绑定真实模型端口后替换。
 */
@Configuration
@ConditionalOnProperty(name = "map.graph-harness.enabled", havingValue = "true")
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

    @Bean
    public HybridRetrievalService hybridRetrievalService(ResearchStore store) {
        return new HybridRetrievalService(
                new LocalRecallPorts.Bm25KeywordRecallPort(store),
                new LocalRecallPorts.LocalVectorRecallPort(store),
                store);
    }

    @Bean
    public Ports.CommunityDetector communityDetector() {
        return new DeterministicCommunityDetector();
    }

    @Bean
    @Qualifier("researchVisionPort")
    public Ports.VisionDescriptionPort researchVisionPort() {
        return new Ports.UnavailableVisionPort();
    }

    @Bean
    @Qualifier("researchExtractionPort")
    public Ports.ExtractionPort researchExtractionPort() {
        return chunkText -> {
            throw new Ports.PortUnavailableException("extraction port not configured");
        };
    }

    @Bean
    public ResearchService researchService(ResearchStore store, ChunkingService chunking,
                                             HybridRetrievalService retrieval,
                                             ReportVerificationService verifier,
                                             GraphExtractionValidator graphValidator,
                                             @Qualifier("researchVisionPort") Ports.VisionDescriptionPort vision,
                                             @Qualifier("researchExtractionPort") Ports.ExtractionPort extraction,
                                             Clock clock) {
        return new ResearchService(store, chunking, retrieval, verifier, graphValidator,
                new TextDocumentParser(), new DocxDocumentParser(), new PdfTextDocumentParser(),
                vision, extraction, clock);
    }

}
