// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\research\HybridRetrievalService.java
package com.example.border.map.application.research;

import com.example.border.map.application.research.Ports.ScoredChunk;
import com.example.border.map.domain.research.Evidence;
import com.example.border.map.domain.research.KnowledgeChunk;
import com.example.border.map.domain.research.ResearchStore;
import com.example.border.map.domain.shared.TenantId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 混合检索（G2 + GraphRAG）：关键词 + 向量 + 已批准图谱三路召回，RRF 按排名融合
 * （不比原始分值尺度），再加数值/单位匹配奖励——工程资料里参数差一个数字就是
 * 完全不同的结论（原文 +0.08）。图谱路只读审核通过数据且单路失败可降级，
 * 因此无图谱时融合结果与原双路行为一致。
 */
public final class HybridRetrievalService {

    /** RRF 平滑常数 k。 */
    public static final int RRF_K = 60;
    /** 单个命中数值/单位标记的奖励。 */
    public static final double UNIT_BONUS = 0.08;
    /** 奖励上限，避免堆词刷分。 */
    public static final double MAX_UNIT_BONUS = 0.24;

    /**
     * 融合命中。
     *
     * @param chunk       命中的块
     * @param evidence    稳定证据
     * @param keywordRank 关键词通道名次（0 表示未召回）
     * @param vectorRank  向量通道名次（0 表示未召回）
     * @param graphRank   图谱通道名次（0 表示未召回）
     * @param fusedScore  融合分（含单位奖励）
     */
    public record Hit(KnowledgeChunk chunk, Evidence evidence, int keywordRank, int vectorRank,
                      int graphRank, double fusedScore) {
    }

    private static final Pattern QUERY_TOKEN = Pattern.compile("[\\p{L}\\p{N}]+(?:\\.\\d+)?");

    private final Ports.KeywordRecallPort keywordRecall;
    private final Ports.VectorRecallPort vectorRecall;
    private final Ports.GraphRecallPort graphRecall;
    private final ResearchStore store;

    /** 双路构造（兼容既有调用方）：图谱通道为空，融合结果与原双路一致。 */
    public HybridRetrievalService(Ports.KeywordRecallPort keywordRecall,
                                  Ports.VectorRecallPort vectorRecall, ResearchStore store) {
        this(keywordRecall, vectorRecall, Ports.emptyGraphRecall(), store);
    }

    /** 三路构造（GraphRAG）：图谱端口不可用时检索降级为双路，不中断查询。 */
    public HybridRetrievalService(Ports.KeywordRecallPort keywordRecall,
                                  Ports.VectorRecallPort vectorRecall,
                                  Ports.GraphRecallPort graphRecall, ResearchStore store) {
        this.keywordRecall = keywordRecall;
        this.vectorRecall = vectorRecall;
        this.graphRecall = graphRecall == null ? Ports.emptyGraphRecall() : graphRecall;
        this.store = store;
    }

    /**
     * 融合检索并为每个命中分配（或取得）稳定证据号。
     *
     * @param tenantId 租户
     * @param query    查询
     * @param topK     返回上限
     * @return 按融合分降序的命中列表
     */
    public List<Hit> search(TenantId tenantId, String query, int topK) {
        int recallSize = Math.max(topK * 5, 50);
        Map<String, Integer> keywordRanks = ranks(keywordRecall.recall(tenantId.value(), query, recallSize));
        Map<String, Integer> vectorRanks = ranks(vectorRecall.recall(tenantId.value(), query, recallSize));
        Map<String, Integer> graphRanks = graphRanks(tenantId.value(), query, recallSize);
        Set<String> chunkIds = new LinkedHashSet<>();
        chunkIds.addAll(keywordRanks.keySet());
        chunkIds.addAll(vectorRanks.keySet());
        chunkIds.addAll(graphRanks.keySet());
        Set<String> bonusTokens = bonusTokens(query);
        List<Hit> hits = new ArrayList<>();
        for (String chunkId : chunkIds) {
            KnowledgeChunk chunk = store.chunkById(tenantId, chunkId).orElse(null);
            if (chunk == null) {
                continue;
            }
            int kr = keywordRanks.getOrDefault(chunkId, 0);
            int vr = vectorRanks.getOrDefault(chunkId, 0);
            int gr = graphRanks.getOrDefault(chunkId, 0);
            double score = rrf(kr) + rrf(vr) + rrf(gr) + unitBonus(chunk.content(), bonusTokens);
            Evidence evidence = store.ensureEvidence(tenantId, chunkId);
            hits.add(new Hit(chunk, evidence, kr, vr, gr, score));
        }
        hits.sort(Comparator.comparingDouble(Hit::fusedScore).reversed()
                .thenComparing(hit -> hit.chunk().chunkId()));
        return hits.size() <= topK ? hits : List.copyOf(hits.subList(0, topK));
    }

    /** 图谱通道名次；单路不可用时降级为空通道，避免图谱故障中断双路检索。 */
    private Map<String, Integer> graphRanks(String tenantId, String query, int recallSize) {
        try {
            return ranks(graphRecall.recall(tenantId, query, recallSize));
        } catch (Ports.PortUnavailableException unavailable) {
            return Map.of();
        }
    }

    /** RRF 单路贡献；rank=0 表示该路未召回，贡献 0。 */
    static double rrf(int rank) {
        return rank <= 0 ? 0.0 : 1.0 / (RRF_K + rank);
    }

    private static Map<String, Integer> ranks(List<ScoredChunk> scored) {
        Map<String, Integer> ranks = new HashMap<>();
        for (int i = 0; i < scored.size(); i++) {
            ranks.putIfAbsent(scored.get(i).chunkId(), i + 1);
        }
        return ranks;
    }

    private static Set<String> bonusTokens(String query) {
        Set<String> tokens = new LinkedHashSet<>();
        Matcher matcher = QUERY_TOKEN.matcher(query);
        while (matcher.find()) {
            tokens.add(matcher.group().toLowerCase(Locale.ROOT));
        }
        return tokens;
    }

    private static double unitBonus(String content, Set<String> tokens) {
        String lowered = content.toLowerCase(Locale.ROOT);
        int matched = 0;
        for (String token : tokens) {
            if (lowered.contains(token)) {
                matched++;
            }
        }
        return Math.min(MAX_UNIT_BONUS, matched * UNIT_BONUS);
    }
}
