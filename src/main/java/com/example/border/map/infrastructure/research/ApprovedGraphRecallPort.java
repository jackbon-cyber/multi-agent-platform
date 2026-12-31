// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\ApprovedGraphRecallPort.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.application.research.Ports;
import com.example.border.map.domain.research.GraphCandidate;
import com.example.border.map.domain.research.ResearchStore;
import com.example.border.map.domain.shared.TenantId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 已批准图谱召回（GraphRAG 第三路）：确定性实体匹配 + 有界邻域扩展。
 * 只经 {@link ResearchStore#approvedGraph} 读取审核通过且同租户的候选，
 * 不调用任何模型；同分按 chunkId 排序，保证相同输入排名可复现。
 */
public final class ApprovedGraphRecallPort implements Ports.GraphRecallPort {

    private static final double DIRECT_SCORE = 2.0;
    private static final double NEIGHBOUR_SCORE = 1.0;
    private static final double SECOND_HOP_SCORE = 0.5;

    private final ResearchStore store;
    private final int depth;

    /**
     * @param store 研究仓储（图谱读取唯一入口）
     * @param depth 邻域扩展跳数，钳制到 1..2
     */
    public ApprovedGraphRecallPort(ResearchStore store, int depth) {
        this.store = store;
        this.depth = Math.clamp(depth, 1, 2);
    }

    @Override
    public List<Ports.ScoredChunk> recall(String tenantId, String query, int topK) {
        if (topK <= 0 || query == null || query.isBlank()) {
            return List.of();
        }
        TenantId tenant = new TenantId(tenantId);
        List<GraphCandidate> graph = store.approvedGraph(tenant).stream()
                .filter(c -> c.tenantId().equals(tenant)
                        && c.verdict() == GraphCandidate.Verdict.APPROVED)
                .toList();
        if (graph.isEmpty()) {
            return List.of();
        }
        String normalizedQuery = normalize(query);
        Map<String, Set<String>> chunksByEntity = new HashMap<>();
        Map<String, Set<String>> neighbours = new HashMap<>();
        Map<String, Set<String>> relationChunksByEntity = new HashMap<>();
        Set<String> matched = new HashSet<>();
        for (GraphCandidate candidate : graph) {
            if ("ENTITY".equals(candidate.kind())) {
                String key = normalize(candidate.entityName());
                if (key.isEmpty()) {
                    continue;
                }
                chunksByEntity.computeIfAbsent(key, k -> new HashSet<>()).add(candidate.chunkId());
                if (matches(normalizedQuery, key)) {
                    matched.add(key);
                }
            } else if ("RELATION".equals(candidate.kind())) {
                String source = normalize(candidate.sourceName());
                String target = normalize(candidate.targetName());
                if (source.isEmpty() || target.isEmpty() || source.equals(target)) {
                    continue;
                }
                neighbours.computeIfAbsent(source, k -> new HashSet<>()).add(target);
                neighbours.computeIfAbsent(target, k -> new HashSet<>()).add(source);
                relationChunksByEntity.computeIfAbsent(source, k -> new HashSet<>()).add(candidate.chunkId());
                relationChunksByEntity.computeIfAbsent(target, k -> new HashSet<>()).add(candidate.chunkId());
                if (matches(normalizedQuery, source)) {
                    matched.add(source);
                }
                if (matches(normalizedQuery, target)) {
                    matched.add(target);
                }
            }
        }
        if (matched.isEmpty()) {
            return List.of();
        }
        Map<String, Double> scores = new HashMap<>();
        // 直连实体块最高分；同块只保留最高跳居得分（BFS 首次命中即最近距离）。
        for (String entity : matched) {
            for (String chunkId : chunksByEntity.getOrDefault(entity, Set.of())) {
                scores.merge(chunkId, DIRECT_SCORE, Math::max);
            }
        }
        Set<String> frontier = new HashSet<>(matched);
        Set<String> visited = new HashSet<>(matched);
        for (int hop = 1; hop <= depth; hop++) {
            double hopScore = hop == 1 ? NEIGHBOUR_SCORE : SECOND_HOP_SCORE;
            Set<String> next = new HashSet<>();
            for (String entity : frontier) {
                for (String neighbour : neighbours.getOrDefault(entity, Set.of())) {
                    // 关系来源块随该跳一同召回；实体块为主要邻居证据。
                    for (String chunkId : relationChunksByEntity.getOrDefault(entity, Set.of())) {
                        scores.merge(chunkId, hopScore, Math::max);
                    }
                    if (visited.add(neighbour)) {
                        next.add(neighbour);
                    }
                    for (String chunkId : chunksByEntity.getOrDefault(neighbour, Set.of())) {
                        scores.merge(chunkId, hopScore, Math::max);
                    }
                }
            }
            frontier = next;
            if (frontier.isEmpty()) {
                break;
            }
        }
        List<Map.Entry<String, Double>> entries = new ArrayList<>(scores.entrySet());
        entries.sort(Comparator
                .<Map.Entry<String, Double>>comparingDouble(e -> e.getValue()).reversed()
                .thenComparing(e -> e.getKey()));
        return entries.stream()
                .limit(Math.min(topK, entries.size()))
                .map(e -> new Ports.ScoredChunk(e.getKey(), e.getValue()))
                .toList();
    }

    /** 规范化：去首尾空白、小写、合并连续空白，使匹配不依赖输入书写形式。 */
    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static boolean matches(String normalizedQuery, String normalizedEntity) {
        return !normalizedEntity.isEmpty() && normalizedQuery.contains(normalizedEntity);
    }

    /** 供测试与配置观测：钳制后的实际深度。 */
    public int depth() {
        return depth;
    }
}
