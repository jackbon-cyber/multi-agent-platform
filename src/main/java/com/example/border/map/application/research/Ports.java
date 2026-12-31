// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\research\Ports.java
package com.example.border.map.application.research;

import java.util.List;

/** 研究能力端口集合：解析、视觉、抽取、双路召回、社区发现均经端口隔离外部模型。 */
public final class Ports {

    private Ports() {
    }

    /** 视觉/解析端口不可用（降级信号，绝不编造内容）。 */
    public static class PortUnavailableException extends RuntimeException {
        public PortUnavailableException(String message) {
            super(message);
        }
    }

    /** 文档解析端口：返回纯文本与模态。 */
    public interface DocumentParser {
        ParsedText parse(String fileName, byte[] bytes);
    }

    /** 解析结果。 */
    public record ParsedText(String text, String modality) {
    }

    /** 图片视觉描述端口：成功返回描述文本，失败抛 PortUnavailableException。 */
    public interface VisionDescriptionPort {
        String describe(String fileName, byte[] bytes);
    }

    /** 默认无视觉能力实现：如实失败，走 PENDING_DESCRIPTION 降级。 */
    public static final class UnavailableVisionPort implements VisionDescriptionPort {
        @Override
        public String describe(String fileName, byte[] bytes) {
            throw new PortUnavailableException("vision port not configured");
        }
    }

    /** 抽取端口的原始实体。 */
    public record RawEntity(String name, String type) {
    }

    /** 抽取端口的原始关系。 */
    public record RawRelation(String source, String target, String type) {
    }

    /** 实体关系抽取端口。 */
    public interface ExtractionPort {
        Extraction extract(String chunkText);
    }

    /** 抽取原始结果。 */
    public record Extraction(List<RawEntity> entities, List<RawRelation> relations) {
    }

    /** 召回通道的单块得分。 */
    public record ScoredChunk(String chunkId, double score) {
    }

    /** 关键词召回端口（BM25）。 */
    public interface KeywordRecallPort {
        List<ScoredChunk> recall(String tenantId, String query, int topK);
    }

    /** 向量召回端口（部署可绑定真实向量库）。 */
    public interface VectorRecallPort {
        List<ScoredChunk> recall(String tenantId, String query, int topK);
    }

    /** 图谱召回端口（GraphRAG）：只读已批准图谱，按查询实体与关系邻域召回块。 */
    public interface GraphRecallPort {
        List<ScoredChunk> recall(String tenantId, String query, int topK);
    }

    /** 空图谱通道：图谱未启用或无已批准图谱时使用，保证双路融合行为不变。 */
    public static GraphRecallPort emptyGraphRecall() {
        return (tenantId, query, topK) -> List.of();
    }

    /** 文本嵌入端口：批量返回与输入等长等序的向量。 */
    public interface EmbeddingPort {
        List<double[]> embed(List<String> texts);
    }

    /** 流式问答端口：按系统/用户提示返回增量文本块；不可用时抛 PortUnavailableException，由服务层回退接地回答。 */
    public interface ChatAnswerPort {
        List<String> streamChunks(String systemPrompt, String userPrompt);
    }

    /** 社区发现端口：输入边列表，输出节点→社区标签。 */
    public interface CommunityDetector {
        java.util.Map<String, String> detect(List<String[]> edges, long seed);
    }
}
