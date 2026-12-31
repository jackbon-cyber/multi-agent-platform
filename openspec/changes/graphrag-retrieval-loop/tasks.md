# Tasks: GraphRAG retrieval loop

- [x] 1.1 Spec artifacts (proposal/design/spec) + `openspec validate` clean.
- [x] 1.2 `Ports.GraphRecallPort` + `ApprovedGraphRecallPort` (approved-only,
  tenant-scoped, normalised matching, hop-decayed scoring, chunkId tie-break).
- [x] 1.3 `HybridRetrievalService`: third channel in RRF, `Hit.graphRank`,
  constructor overload; two-channel parity when graph recalls nothing.
- [x] 1.4 Config `map.graph-harness.graph-rag.enabled` / `.depth` (default
  true / 1, clamped 1..2); wiring in `GraphHarnessConfiguration`.
- [x] 1.5 API + frontend: `HitDto.graphRank`, TS `Hit.graphRank`, search
  table graph-rank column.
- [x] 1.6 Tests: neighbour-only recall, fused-order change, empty-graph
  parity, pending/rejected/cross-tenant exclusion, depth clamp,
  determinism; full backend suite green (119 run, 9 skipped).
- [x] 1.7 Verify (`openspec verify-change`) then archive-ready handoff.
