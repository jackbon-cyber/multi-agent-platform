# Design: GraphRAG retrieval loop

## Decisions

| # | Decision | Why | Rejected |
|---|---|---|---|
| D1 | New `Ports.GraphRecallPort` as a third channel beside keyword/vector, fused by the existing RRF | Reuses the verified fusion rule; graph evidence becomes a rank, not an ad-hoc score boost | Post-hoc score bonus on hits (unranked, breaks RRF reproducibility) |
| D2 | Deterministic entity matching (normalised exact match + name-contained-in-query), no model call in the search path | Search reads must stay model-free and reproducible; G4 progress-read rule extends to search | LLM entity linking per query |
| D3 | Depth-1 neighbour expansion by default, configurable `1..2` | One hop already recovers the "connected equipment" case; depth 2 invites noise and needs evaluation data first | Unbounded traversal |
| D4 | Graph score decays by hop distance (direct = 2, neighbour = 1), ties broken by chunkId | Keeps ranking deterministic and explainable in `Hit` diagnostics | Raw relation counts as score |
| D5 | Only `APPROVED` candidates are read, via existing `ResearchStore.approvedGraph` | Review gate is the article's core anti-hallucination rule; no new store API needed | Reading pending candidates (leaks unreviewed LLM output into answers) |
| D6 | `graph.enabled` toggle under `map.graph-harness.graph-rag.*`, default on when the harness is on | Rollback is a config flip; parity with two-channel behaviour is the fallback state | Hard-wired always-on |

## How a chunk becomes graph-recalled

1. Load the tenant's approved graph (`approvedGraph`).
2. Match query entities: normalise both sides; an approved entity matches when
   its name equals a query token/phrase or is contained in the query text.
3. Direct chunks = `chunkId`s of matched entity candidates.
4. Neighbour chunks = `chunkId`s of approved relations touching a matched
   entity (either direction) plus the other endpoint entity's chunks.
   With depth 2, repeat once from the neighbour set.
5. Score: chunk attached to a matched entity = 2.0; neighbour-only = 1.0
   (depth-2-only = 0.5). Sort desc, then chunkId asc; apply topK.

## Interfaces added/changed

- `Ports.GraphRecallPort` — `List<ScoredChunk> recall(String tenantId, String query, int topK)`.
- `HybridRetrievalService.Hit` + `graphRank` (int, 0 = not graph-recalled);
  constructor gains the graph port (new overload keeps existing call sites).
- `ResearchController.HitDto` + `graphRank`; frontend `Hit` type + column.
- Config `map.graph-harness.graph-rag.enabled` (default true),
  `map.graph-harness.graph-rag.depth` (default 1, clamped 1..2).

## Failure model

- No approved graph / no match → empty channel, two-channel parity.
- Graph port throws `PortUnavailableException` → same degradation contract as
  vision/extraction: log once, continue with the other two channels.
- Cross-tenant or pending data can never enter the channel because the only
  read seam is the tenant-scoped `approvedGraph`.

## Verification

- Unit: neighbour chunk recalled despite zero lexical/vector overlap; graph
  rank lifts it above an otherwise-equal hit; empty graph = byte-identical
  fused scores to two-channel baseline; pending/rejected/other-tenant entities
  never match; depth-2 clamp; deterministic tie-breaking.
- Existing `ResearchCapabilityTest` hybrid-retrieval cases must stay green.
