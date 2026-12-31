// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\RemoteVectorRecallPort.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.application.research.Ports;
import com.example.border.map.domain.research.KnowledgeChunk;
import com.example.border.map.domain.research.ResearchStore;
import com.example.border.map.domain.shared.TenantId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 真实嵌入向量召回：对缺向量的块即时嵌入并持久化，按余弦排序。
 * 端点不可用时回退本地通道（显式记录日志），保证检索不因模型故障整体失败。
 */
public final class RemoteVectorRecallPort implements Ports.VectorRecallPort {

    private static final Logger LOG = LoggerFactory.getLogger(RemoteVectorRecallPort.class);

    private final ResearchStore store;
    private final Ports.EmbeddingPort embeddingPort;
    private final Ports.VectorRecallPort fallback;

    public RemoteVectorRecallPort(ResearchStore store, Ports.EmbeddingPort embeddingPort,
                                  Ports.VectorRecallPort fallback) {
        this.store = store;
        this.embeddingPort = embeddingPort;
        this.fallback = fallback;
    }

    @Override
    public List<Ports.ScoredChunk> recall(String tenantValue, String query, int topK) {
        TenantId tenantId = new TenantId(tenantValue);
        try {
            double[] queryVector = embeddingPort.embed(List.of(query)).stream()
                    .findFirst().orElse(null);
            if (queryVector == null || queryVector.length == 0) {
                return fallback.recall(tenantValue, query, topK);
            }
            List<KnowledgeChunk> chunks = store.listChunks(tenantId);
            List<KnowledgeChunk> missing = new ArrayList<>();
            for (KnowledgeChunk chunk : chunks) {
                if (chunk.embedding() == null || chunk.embedding().length == 0) {
                    missing.add(chunk);
                }
            }
            if (!missing.isEmpty()) {
                List<String> texts = missing.stream().map(KnowledgeChunk::content).toList();
                List<double[]> vectors = embeddingPort.embed(texts);
                List<KnowledgeChunk> updated = new ArrayList<>(missing.size());
                for (int i = 0; i < missing.size() && i < vectors.size(); i++) {
                    updated.add(missing.get(i).withEmbedding(vectors.get(i)));
                }
                store.saveChunks(updated);
            }
            Map<String, Double> scores = new HashMap<>();
            for (KnowledgeChunk chunk : store.listChunks(tenantId)) {
                double[] vector = chunk.embedding();
                if (vector == null || vector.length == 0) {
                    continue;
                }
                double cosine = cosine(queryVector, vector);
                if (cosine > 0) {
                    scores.put(chunk.chunkId(), cosine);
                }
            }
            return LocalRecallPorts.topKPublic(scores, topK);
        } catch (Ports.PortUnavailableException unavailable) {
            LOG.warn("embedding recall unavailable, falling back to local channel: {}",
                    unavailable.getMessage());
            return fallback.recall(tenantValue, query, topK);
        }
    }

    static double cosine(double[] a, double[] b) {
        int dimensions = Math.min(a.length, b.length);
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < dimensions; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0 || normB == 0) {
            return 0.0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}
