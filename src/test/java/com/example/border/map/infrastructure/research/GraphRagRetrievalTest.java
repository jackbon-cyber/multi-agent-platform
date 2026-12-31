// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\infrastructure\research\GraphRagRetrievalTest.java
package com.example.border.map.infrastructure.research;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.example.border.map.application.research.HybridRetrievalService;
import com.example.border.map.application.research.Ports;
import com.example.border.map.domain.research.GraphCandidate;
import com.example.border.map.domain.research.KnowledgeChunk;
import com.example.border.map.domain.shared.TenantId;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * GraphRAG 检索闭环契约测试：已批准图谱经实体匹配与一/二跳扩展召回邻居块，
 * 并与关键词、向量两路共同 RRF 融合；无图谱时与双路行为一致。
 */
@DisplayName("GraphRAG 图谱召回与三路融合")
class GraphRagRetrievalTest {

    private static final TenantId TENANT = new TenantId("tenant-a");
    private static final TenantId OTHER = new TenantId("tenant-b");
    private static final Instant NOW = Instant.parse("2026-12-31T00:00:00Z");

    private static KnowledgeChunk chunk(TenantId tenant, String id, String content) {
        return new KnowledgeChunk(id, tenant, "doc-graph", "", content, 0, content.length(), "text", "", 0);
    }

    private static GraphCandidate approvedEntity(String id, TenantId tenant, String chunkId, String name) {
        return GraphCandidate.entity(id, tenant, "task-1", chunkId, name, "DEVICE", "E1", NOW)
                .withVerdict(GraphCandidate.Verdict.APPROVED, List.of());
    }

    private static GraphCandidate approvedRelation(String id, TenantId tenant, String chunkId,
                                                   String source, String target) {
        return GraphCandidate.relation(id, tenant, "task-1", chunkId, source, target, "CONNECTED", "E1", NOW)
                .withVerdict(GraphCandidate.Verdict.APPROVED, List.of());
    }

    private static HybridRetrievalService retrieval(InMemoryResearchStore store, Ports.GraphRecallPort graph) {
        return new HybridRetrievalService(
                (tenantId, query, topK) -> List.of(),
                (tenantId, query, topK) -> List.of(),
                graph, store);
    }

    @Test
    @DisplayName("邻居块仅凭图谱召回：查询浪涌保护器召回电源块")
    void neighbourChunkRecalledThroughGraphOnly() {
        InMemoryResearchStore store = new InMemoryResearchStore();
        store.saveChunks(List.of(
                chunk(TENANT, "c1", "浪涌保护器安装在配电箱内，需核对接线端子。"),
                chunk(TENANT, "c2", "电源系统的接地电阻不应超过四欧姆，且需定期复测。")));
        store.saveCandidate(approvedEntity("e1", TENANT, "c1", "浪涌保护器"));
        store.saveCandidate(approvedEntity("e2", TENANT, "c2", "电源"));
        store.saveCandidate(approvedRelation("r1", TENANT, "c1", "浪涌保护器", "电源"));

        var port = new ApprovedGraphRecallPort(store, 1);
        var recalled = port.recall(TENANT.value(), "浪涌保护器的接线要求", 10);
        assertThat(recalled.stream().map(Ports.ScoredChunk::chunkId)).contains("c1", "c2");
        assertThat(recalled.get(0).chunkId()).isEqualTo("c1");
        assertThat(recalled.get(0).score()).isEqualTo(2.0);

        var hits = retrieval(store, port).search(TENANT, "浪涌保护器", 5);
        assertThat(hits.stream().map(h -> h.chunk().chunkId())).contains("c1", "c2");
        var neighbour = hits.stream().filter(h -> h.chunk().chunkId().equals("c2")).findFirst().orElseThrow();
        assertThat(neighbour.graphRank()).isGreaterThan(0);
        assertThat(neighbour.keywordRank()).isZero();
        assertThat(neighbour.fusedScore()).isCloseTo(1.0 / (HybridRetrievalService.RRF_K + neighbour.graphRank()), within(1e-9));
    }

    @Test
    @DisplayName("未审核与跨租户图谱数据永不召回")
    void unreviewedAndCrossTenantNeverRecall() {
        InMemoryResearchStore store = new InMemoryResearchStore();
        store.saveChunks(List.of(
                chunk(TENANT, "c1", "浪涌保护器安装在配电箱内。"),
                chunk(TENANT, "c2", "电源系统的接地电阻复测记录。"),
                chunk(OTHER, "c9", "电源系统的接地电阻复测记录。")));
        store.saveCandidate(approvedEntity("e1", TENANT, "c1", "浪涌保护器"));
        store.saveCandidate(GraphCandidate.entity("e2", TENANT, "task-1", "c2", "电源", "DEVICE", "E1", NOW));
        store.saveCandidate(approvedRelation("r1", TENANT, "c1", "浪涌保护器", "电源"));
        store.saveCandidate(approvedEntity("e9", OTHER, "c9", "浪涌保护器"));

        var port = new ApprovedGraphRecallPort(store, 1);
        var recalled = port.recall(TENANT.value(), "浪涌保护器", 10);
        assertThat(recalled.stream().map(Ports.ScoredChunk::chunkId)).containsExactly("c1");
    }

    @Test
    @DisplayName("无图谱时融合分与双路基线一致且 graphRank 为 0")
    void emptyGraphParity() {
        InMemoryResearchStore store = new InMemoryResearchStore();
        store.saveChunks(List.of(chunk(TENANT, "c1", "alpha device manual")));
        Ports.KeywordRecallPort keyword = (t, q, k) -> List.of(new Ports.ScoredChunk("c1", 1.0));
        Ports.VectorRecallPort vector = (t, q, k) -> List.of();
        var withGraph = new HybridRetrievalService(keyword, vector,
                new ApprovedGraphRecallPort(store, 1), store);
        var withoutGraph = new HybridRetrievalService(keyword, vector, store);

        var a = withGraph.search(TENANT, "alpha", 5);
        var b = withoutGraph.search(TENANT, "alpha", 5);
        assertThat(a).hasSize(1);
        assertThat(a.get(0).graphRank()).isZero();
        assertThat(a.get(0).fusedScore()).isEqualTo(b.get(0).fusedScore());
    }

    @Test
    @DisplayName("图谱端口不可用时降级为双路结果")
    void graphPortUnavailableDegrades() {
        InMemoryResearchStore store = new InMemoryResearchStore();
        store.saveChunks(List.of(chunk(TENANT, "c1", "alpha device manual")));
        Ports.GraphRecallPort broken = (t, q, k) -> {
            throw new Ports.PortUnavailableException("graph unavailable");
        };
        var service = new HybridRetrievalService(
                (t, q, k) -> List.of(new Ports.ScoredChunk("c1", 1.0)),
                (t, q, k) -> List.of(), broken, store);
        var hits = service.search(TENANT, "alpha", 5);
        assertThat(hits).hasSize(1);
        assertThat(hits.get(0).graphRank()).isZero();
    }

    @Test
    @DisplayName("深度钳制为 2：三跳外块不召回，二跳块分数最低")
    void depthClampedAtTwo() {
        InMemoryResearchStore store = new InMemoryResearchStore();
        store.saveChunks(List.of(
                chunk(TENANT, "ca", "节点甲说明。"),
                chunk(TENANT, "cb", "节点乙说明。"),
                chunk(TENANT, "cc", "节点丙说明。"),
                chunk(TENANT, "cd", "节点丁说明。")));
        store.saveCandidate(approvedEntity("ea", TENANT, "ca", "节点甲"));
        store.saveCandidate(approvedEntity("eb", TENANT, "cb", "节点乙"));
        store.saveCandidate(approvedEntity("ec", TENANT, "cc", "节点丙"));
        store.saveCandidate(approvedEntity("ed", TENANT, "cd", "节点丁"));
        store.saveCandidate(approvedRelation("r1", TENANT, "ca", "节点甲", "节点乙"));
        store.saveCandidate(approvedRelation("r2", TENANT, "cb", "节点乙", "节点丙"));
        store.saveCandidate(approvedRelation("r3", TENANT, "cc", "节点丙", "节点丁"));

        var depth1 = new ApprovedGraphRecallPort(store, 1).recall(TENANT.value(), "节点甲", 10);
        assertThat(depth1.stream().map(Ports.ScoredChunk::chunkId)).contains("ca", "cb").doesNotContain("cc", "cd");

        var clamped = new ApprovedGraphRecallPort(store, 99).recall(TENANT.value(), "节点甲", 10);
        assertThat(clamped.stream().map(Ports.ScoredChunk::chunkId)).contains("cc").doesNotContain("cd");
        var cc = clamped.stream().filter(s -> s.chunkId().equals("cc")).findFirst().orElseThrow();
        var cb = clamped.stream().filter(s -> s.chunkId().equals("cb")).findFirst().orElseThrow();
        assertThat(cc.score()).isLessThan(cb.score());
    }

    @Test
    @DisplayName("相同查询两次图谱排名完全一致")
    void deterministicGraphRanking() {
        InMemoryResearchStore store = new InMemoryResearchStore();
        store.saveChunks(List.of(
                chunk(TENANT, "c1", "浪涌保护器安装在配电箱内。"),
                chunk(TENANT, "c2", "电源系统的接地电阻复测记录。")));
        store.saveCandidate(approvedEntity("e1", TENANT, "c1", "浪涌保护器"));
        store.saveCandidate(approvedEntity("e2", TENANT, "c2", "电源"));
        store.saveCandidate(approvedRelation("r1", TENANT, "c1", "浪涌保护器", "电源"));

        var port = new ApprovedGraphRecallPort(store, 1);
        assertThat(port.recall(TENANT.value(), "浪涌保护器", 10))
                .isEqualTo(port.recall(TENANT.value(), "浪涌保护器", 10));
    }
}
