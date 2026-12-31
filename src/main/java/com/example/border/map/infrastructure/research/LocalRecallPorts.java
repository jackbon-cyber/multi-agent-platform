// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\LocalRecallPorts.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.application.research.Ports;
import com.example.border.map.domain.research.KnowledgeChunk;
import com.example.border.map.domain.research.ResearchStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 本地双路召回（离线确定性实现）：关键词通道为 BM25（中文 Bigram 增强），
 * 向量通道为字符 n-gram TF 余弦近似。部署可绑定真实向量库实现替换后者（design D2）。
 */
public final class LocalRecallPorts {

    private LocalRecallPorts() {
    }

    /** 中文 Bigram + 英文单词切分（零外部依赖，规则可复算）。 */
    static Set<String> tokenize(String text) {
        Set<String> tokens = new HashSet<>();
        String lowered = text.toLowerCase(Locale.ROOT);
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < lowered.length(); i++) {
            char c = lowered.charAt(i);
            if (Character.isLetterOrDigit(c) && c < 128) {
                word.append(c);
            } else {
                if (word.length() > 0) {
                    tokens.add(word.toString());
                    word.setLength(0);
                }
                if (c >= 0x4E00 && c <= 0x9FFF && i + 1 < lowered.length()) {
                    char next = lowered.charAt(i + 1);
                    if (next >= 0x4E00 && next <= 0x9FFF) {
                        tokens.add("" + c + next);
                    }
                }
            }
        }
        if (word.length() > 0) {
            tokens.add(word.toString());
        }
        return tokens;
    }

    /** BM25 关键词召回。 */
    public static class Bm25KeywordRecallPort implements Ports.KeywordRecallPort {
        private static final double K1 = 1.5;
        private static final double B = 0.75;

        private final ResearchStore store;

        public Bm25KeywordRecallPort(ResearchStore store) {
            this.store = store;
        }

        @Override
        public List<Ports.ScoredChunk> recall(String tenantValue, String query, int topK) {
            var tenantId = new com.example.border.map.domain.shared.TenantId(tenantValue);
            List<KnowledgeChunk> chunks = store.listChunks(tenantId);
            if (chunks.isEmpty()) {
                return List.of();
            }
            Set<String> queryTokens = tokenize(query);
            Map<String, Integer> docFreq = new HashMap<>();
            Map<String, Set<String>> chunkTokens = new HashMap<>();
            Map<String, Integer> chunkLengths = new HashMap<>();
            double totalLength = 0;
            for (KnowledgeChunk chunk : chunks) {
                Set<String> tokens = tokenize(chunk.content());
                chunkTokens.put(chunk.chunkId(), tokens);
                chunkLengths.put(chunk.chunkId(), Math.max(1, chunk.content().length()));
                totalLength += chunk.content().length();
                for (String token : tokens) {
                    docFreq.merge(token, 1, Integer::sum);
                }
            }
            double avgLength = Math.max(1.0, totalLength / chunks.size());
            int totalDocs = chunks.size();
            Map<String, Double> scores = new HashMap<>();
            for (KnowledgeChunk chunk : chunks) {
                double score = 0.0;
                Set<String> tokens = chunkTokens.get(chunk.chunkId());
                int length = chunkLengths.get(chunk.chunkId());
                for (String token : queryTokens) {
                    if (!tokens.contains(token)) {
                        continue;
                    }
                    int df = docFreq.getOrDefault(token, 0);
                    double idf = Math.log(1.0 + (totalDocs - df + 0.5) / (df + 0.5));
                    double tf = 1.0;
                    score += idf * (tf * (K1 + 1.0)) / (tf + K1 * (1.0 - B + B * length / avgLength));
                }
                if (score > 0) {
                    scores.put(chunk.chunkId(), score);
                }
            }
            return topK(scores, topK);
        }
    }

    /** 向量召回（本地近似）：字符 bigram TF 向量余弦。 */
    public static class LocalVectorRecallPort implements Ports.VectorRecallPort {
        private final ResearchStore store;

        public LocalVectorRecallPort(ResearchStore store) {
            this.store = store;
        }

        @Override
        public List<Ports.ScoredChunk> recall(String tenantValue, String query, int topK) {
            var tenantId = new com.example.border.map.domain.shared.TenantId(tenantValue);
            Map<String, Double> queryVector = ngrams(query);
            Map<String, Double> scores = new HashMap<>();
            for (KnowledgeChunk chunk : store.listChunks(tenantId)) {
                Map<String, Double> docVector = ngrams(chunk.content());
                double cosine = cosine(queryVector, docVector);
                if (cosine > 0) {
                    scores.put(chunk.chunkId(), cosine);
                }
            }
            return topK(scores, topK);
        }

        private static Map<String, Double> ngrams(String text) {
            Map<String, Double> vector = new HashMap<>();
            String lowered = text.toLowerCase(Locale.ROOT);
            for (int i = 0; i + 1 < lowered.length(); i++) {
                vector.merge(lowered.substring(i, i + 2), 1.0, Double::sum);
            }
            return vector;
        }

        private static double cosine(Map<String, Double> a, Map<String, Double> b) {
            double dot = 0.0;
            double normA = 0.0;
            double normB = 0.0;
            for (double v : a.values()) {
                normA += v * v;
            }
            for (double v : b.values()) {
                normB += v * v;
            }
            for (Map.Entry<String, Double> entry : a.entrySet()) {
                dot += entry.getValue() * b.getOrDefault(entry.getKey(), 0.0);
            }
            if (normA == 0 || normB == 0) {
                return 0.0;
            }
            return dot / (Math.sqrt(normA) * Math.sqrt(normB));
        }
    }

    /** 供真实向量召回复用同一确定性排序（分数降序、同分按 chunkId）。 */
    public static List<Ports.ScoredChunk> topKPublic(Map<String, Double> scores, int topK) {
        return topK(scores, topK);
    }

    private static List<Ports.ScoredChunk> topK(Map<String, Double> scores, int topK) {
        List<Map.Entry<String, Double>> entries = new ArrayList<>(scores.entrySet());
        entries.sort((left, right) -> {
            int byScore = Double.compare(right.getValue(), left.getValue());
            return byScore != 0 ? byScore : left.getKey().compareTo(right.getKey());
        });
        Map<String, Ports.ScoredChunk> out = new LinkedHashMap<>();
        for (int i = 0; i < Math.min(topK, entries.size()); i++) {
            out.put(entries.get(i).getKey(),
                    new Ports.ScoredChunk(entries.get(i).getKey(), entries.get(i).getValue()));
        }
        return List.copyOf(out.values());
    }
}
