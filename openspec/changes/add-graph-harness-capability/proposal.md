# Change: Add GraphHarness capability (optional knowledge research capability)

## Why

MAP today can register agents, run sessions and orchestrate sub-agents, but it has no
knowledge layer: developers cannot ingest documents, retrieve evidence across sources,
build a reviewed knowledge graph, run a long research task that survives restarts, or
verify that a generated report cites real evidence. The GraphHarness article and images
(`docs/graphharness-landing-assessment.md`) describe exactly that missing engineering
loop — multimodal ingestion, hybrid retrieval, GraphRAG, a durable long-task harness,
an evidence chain and per-field report verification — with explicit, testable rules
(RRF fusion, triple graph validation, lease/heartbeat recovery, stable evidence ids,
report verification with a 3-attempt human-review gate).

## What Changes

- Add an **optional** capability `graph-harness` (identifier `graph-harness-research`),
  registered through the existing `OptionalCapability` catalog per ADR-0003. The core
  product (registry, sessions, orchestration) is unchanged when the capability is off.
- **Durable long-task harness (G4):** orchestration runs get a persisted lifecycle —
  claim with lease owner + heartbeat, pause/resume/cancel, and stale-lease recovery —
  replacing the in-memory run registry for this capability. Progress reads are cheap
  snapshot reads that never trigger model calls.
- **Multimodal ingestion (G1):** document upload → parse (PDF/DOCX/CSV/TXT/Markdown,
  images via a vision-description port) → heading-recursive chunking with table blocks
  kept intact (repeated headers) → chunk index. Vision failure degrades to
  "stored, pending description" and never blocks ingestion or fabricates text.
- **Hybrid retrieval (G2):** vector + keyword (BM25-style lexical) dual recall fused
  with RRF `Σ 1/(k + rank)`, plus a numeric/unit match bonus for parameter queries.
- **Evidence chain (G5):** stable evidence ids allocated idempotently by chunk id;
  an evidence view resolves id → source document, page, excerpt, score and origin.
- **GraphRAG (G3):** entity/relation extraction bounded per chunk, triple validation
  (structure, endpoints, evidence binding), graph build, Louvain community detection,
  and human review (approve/reject/merge) with lineage. Unverified candidates never
  enter the published graph.
- **Report verification (G6):** reports carry structured fields citing evidence ids;
  the server verifies every citation deterministically, locates the offending field
  with a correction action, allows at most 3 verification attempts, then routes to
  human review.

## Phasing (single change, three acceptance stages)

- **Stage 1 — thin vertical slice:** capability wiring + durable run lifecycle +
  text ingestion (TXT/Markdown/CSV) + hybrid retrieval + evidence chain + report
  verification, proven end-to-end on one real document set.
- **Stage 2 — full ingestion & graph:** PDF/DOCX parsing, image vision-description
  port, extraction with triple validation, graph store, Louvain communities,
  review/merge UI endpoints.
- **Stage 3 — hardening:** frontend pages (knowledge, graph, workbench, report),
  offline mock-contract server, live E2E invariants (poll latency, evidence URL bytes).

All three stages belong to this change; the change is not archived until Stage 3
acceptance passes. Stage boundaries are inspection points, not scope cuts.

## Non-goals

- No Python/FastAPI/Vue port of the article's stack; mechanisms are re-implemented in
  the existing Java/React stack.
- No business ontology in MAP core (ADR-0003): entity types are data supplied by the
  caller, not a built-in industry model.
- No external queue/broker: single-node deployment keeps the JDBC-backed queue +
  in-process workers, matching the article's stated scaling boundary.
- No chat-page free-form Q&A product surface beyond retrieval answers with citations
  needed to prove the verification loop.

## Impact

- Affected specs: new `graph-harness-research` capability spec; additive notes in
  `orchestration` (durable lifecycle) and `platform-api-contract` (new endpoints).
- Backward compatibility: capability is off by default
  (`map.graph-harness.enabled=false`); existing beans, endpoints and the in-memory
  default mode are untouched. Flyway adds new tables only (`V2__graph_harness.sql`).
- Callers: frontend gains a capability-gated "研究工作台" section; no existing page
  changes behavior when the capability is disabled.
