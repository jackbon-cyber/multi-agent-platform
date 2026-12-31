// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\RemoteModelPorts.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.application.research.Ports;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;

/**
 * 真实模型端口实现：嵌入、抽取、视觉均经 {@link OpenAiCompatibleClient}。
 * 抽取对围栏/噪声 JSON 容错，解析失败返回空结果而非编造候选。
 */
public final class RemoteModelPorts {

    private RemoteModelPorts() {
    }

    /** HTTP 嵌入端口。 */
    public static final class HttpEmbeddingPort implements Ports.EmbeddingPort {
        private final OpenAiCompatibleClient client;
        private final String model;

        public HttpEmbeddingPort(OpenAiCompatibleClient client, String model) {
            this.client = client;
            this.model = model;
        }

        @Override
        public List<double[]> embed(List<String> texts) {
            if (texts == null || texts.isEmpty()) {
                return List.of();
            }
            return client.embed(model, texts);
        }
    }

    /** LLM 抽取端口：要求只输出 entities/relations JSON。 */
    public static final class LlmExtractionPort implements Ports.ExtractionPort {
        private static final String SYSTEM_PROMPT =
                "你是知识图谱抽取器。只输出一个 JSON 对象，不要输出任何解释或 Markdown。";
        private static final String USER_TEMPLATE =
                "从下面的文本片段中抽取实体与关系。最多 12 个实体、15 条关系。"
                + "关系端点必须出现在实体列表中，不得自环。\n"
                + "输出格式：{\"entities\":[{\"name\":\"\",\"type\":\"\"}],"
                + "\"relations\":[{\"source\":\"\",\"target\":\"\",\"type\":\"\"}]}\n"
                + "文本片段：\n%s";

        private final OpenAiCompatibleClient client;
        private final String model;
        private final ObjectMapper json = new ObjectMapper();

        public LlmExtractionPort(OpenAiCompatibleClient client, String model) {
            this.client = client;
            this.model = model;
        }

        @Override
        public Ports.Extraction extract(String chunkText) {
            String raw = client.chat(model, SYSTEM_PROMPT, USER_TEMPLATE.formatted(
                    chunkText == null ? "" : chunkText));
            JsonNode root = parseObject(raw);
            if (root == null) {
                return new Ports.Extraction(List.of(), List.of());
            }
            List<Ports.RawEntity> entities = new ArrayList<>();
            for (JsonNode node : root.path("entities")) {
                String name = node.path("name").asText("");
                if (!name.isBlank()) {
                    entities.add(new Ports.RawEntity(name, node.path("type").asText("")));
                }
            }
            List<Ports.RawRelation> relations = new ArrayList<>();
            for (JsonNode node : root.path("relations")) {
                String source = node.path("source").asText("");
                String target = node.path("target").asText("");
                if (!source.isBlank() && !target.isBlank()) {
                    relations.add(new Ports.RawRelation(source, target, node.path("type").asText("")));
                }
            }
            return new Ports.Extraction(entities, relations);
        }

        static JsonNode parseObject(String raw) {
            if (raw == null) {
                return null;
            }
            int start = raw.indexOf('{');
            int end = raw.lastIndexOf('}');
            if (start < 0 || end <= start) {
                return null;
            }
            try {
                return new ObjectMapper().readTree(raw.substring(start, end + 1));
            } catch (Exception decodeFailure) {
                return null;
            }
        }
    }

    /** LLM 流式问答端口：经 OpenAI 兼容 SSE，失败由服务层回退接地回答。 */
    public static final class LlmChatPort implements Ports.ChatAnswerPort {
        private final OpenAiCompatibleClient client;
        private final String model;

        public LlmChatPort(OpenAiCompatibleClient client, String model) {
            this.client = client;
            this.model = model;
        }

        @Override
        public List<String> streamChunks(String systemPrompt, String userPrompt) {
            return client.chatStream(model, systemPrompt, userPrompt);
        }
    }

    /** LLM 视觉描述端口。 */
    public static final class LlmVisionPort implements Ports.VisionDescriptionPort {
        private final OpenAiCompatibleClient client;
        private final String model;

        public LlmVisionPort(OpenAiCompatibleClient client, String model) {
            this.client = client;
            this.model = model;
        }

        @Override
        public String describe(String fileName, byte[] bytes) {
            return client.describeImage(model, fileName, bytes);
        }
    }
}
