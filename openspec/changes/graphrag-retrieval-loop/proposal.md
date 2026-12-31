# Change: GraphRAG retrieval loop (graph recall channel)

## Why

`add-graph-harness-capability` (G2/G3) and `production-model-adapters` delivered
two independent halves: G2 hybrid retrieval (BM25 + vector + RRF) and G3 graph
build (LLM extraction → triple validation → human review → Louvain). The
approved graph is a side output — it never influences retrieval. The article's
"GraphRAG" stage is therefore only half-closed: text is found without the
graph, and the graph is built without being used for finding. This change
closes the loop with a third, graph-based recall channel fed only by
human-approved graph data.

Note on fidelity: the article specifies G2 (two-channel RRF) and G3 (graph
build) explicitly; it does not spell out a graph recall channel. This change
is recorded as an enhancement spec, not as a correction of either prior change.

## What Changes

- **Third recall channel.** `Ports.GraphRecallPort` recalls chunks by matching
  query entities against *approved* entities, expanding one relation hop, and
  scoring the chunks attached to matched/neighbour entities.
- **Three-channel RRF.** `HybridRetrievalService` fuses keyword, vector and
  graph ranks with the same RRF rule; `Hit` gains `graphRank` (0 = not
  recalled by the graph channel). The frontend mirrors the field.
- **Deterministic, model-free matching.** Entity matching is exact after
  normalisation (trim, case-fold, whitespace collapse), plus containment of
  the entity name in the query. No LLM call is added to the search path, so
  the cheap-progress-read rule (reads never trigger model work) is preserved.
- **Approved-only, tenant-scoped.** Only `Verdict.APPROVED` entities/relations
  participate; pending/rejected candidates and other tenants' graphs are
  invisible, matching the existing isolation contract.
- **Backward compatible default.** With no approved graph, or no entity match,
  the graph channel returns empty and fused scores are identical to the
  previous two-channel behaviour.

## Non-goals

- No change to extraction, triple validation, review, merge, or Louvain.
- No LLM-based query entity linking and no multi-hop (depth ≥ 2) expansion in
  this change; depth is configurable but capped at 2 and defaults to 1.
- No new graph database; the approved graph stays in `graph_candidate` and is
  read through the existing `ResearchStore.approvedGraph` seam.

## Impact

- Affected specs: new `graphrag-retrieval` delta on top of
  `graph-harness-research`; `HybridRetrievalService.Hit` and the search DTO
  gain one additive field (`graphRank`).
- Backward compatibility: additive only. Existing two-channel results are
  unchanged when the graph channel recalls nothing; no Flyway migration.
- Callers: frontend search table shows a graph-rank column; no request shape
  changes.
