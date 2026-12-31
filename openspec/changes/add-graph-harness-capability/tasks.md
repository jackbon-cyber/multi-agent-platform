# Tasks: Add GraphHarness capability

## Stage 1 — thin vertical slice (capability + G4/G2/G5/G6 + text ingestion)

- [x] 1.1 Capability wiring: `GraphHarnessCapability` (`graph-harness-research`),
      `map.graph-harness.enabled` property (default false), `GraphHarnessConfiguration`
      assembling research beans only when enabled; capability absent from
      `/capabilities` when off. Acceptance: startup test in both modes.
- [x] 1.2 Domain: `KnowledgeDocument`, `KnowledgeChunk` (deterministic id),
      `Evidence` view, `ResearchTask` (lease/heartbeat/step state), `ResearchReport`
      + `ReportField`, graph candidate records. Pure Java, no Spring (guard-tested).
- [x] 1.3 Repositories: in-memory impls for all research ports + JDBC impls gated by
      existing `map.persistence.enabled`; Flyway `V2__graph_harness.sql` (new tables
      only). Acceptance: contract tests against in-memory; JDBC compile + migration
      applies on empty schema.
- [x] 1.4 Ingestion (text): `DocumentParser` port + text/markdown/CSV parser,
      heading-recursive chunker with overlap, table blocks standalone with repeated
      header. Acceptance: heading-path chunks; table chunk carries header; positions
      resolve to source ranges.
- [x] 1.5 Hybrid retrieval: `KeywordRecallPort` (BM25) + `VectorRecallPort`
      (deterministic local channel), `HybridRetrievalService` with RRF (k=60) and
      numeric/unit bonus (+0.08). Acceptance: unit-match chunk ranks first; RRF order
      invariant to raw score rescaling.
- [x] 1.6 Evidence service: idempotent allocation per `(tenant, chunkId)`, concurrent
      allocation returns one id; evidence view resolution. Acceptance: concurrency test.
- [x] 1.7 Task harness: create → claim (CAS lease) → heartbeat → pause/resume/cancel →
      stale-lease recovery; progress read touches repository only; applied-step
      idempotency keys. Acceptance: recovery without duplicating applied steps;
      terminal cancel is a no-op.
- [x] 1.8 Report verification: per-field citation checks, field-located errors,
      server-owned attempt counter, 3-attempt → human-review gate, verified state only
      when every citation resolves. Acceptance: missing-citation and bogus-id cases
      name the field; 4th auto-submit refused.
- [x] 1.9 API: `/api/v1/research/**` controllers + new `ErrorCode` entries; DTOs only
      (no entities exposed). Acceptance: MockMvc tests incl. cross-tenant 404s.
- [x] 1.10 Stage-1 E2E: one real document set travels ingest → search → evidence →
      task → verified report via `scripts/verify-e2e.js` extension or API test.

## Stage 2 — full ingestion & GraphRAG (G1 completion + G3)

- [x] 2.1 DOCX parser (zip/XML) and PDF parser port impl with `PENDING_PARSE`
      degradation; multipart upload accepts PDF/DOCX/images.
- [x] 2.2 `VisionDescriptionPort` + image chunking: description chunk indexed,
      original retained, failure → `PENDING_DESCRIPTION` without fabricated text.
- [x] 2.3 Extraction port + bounded candidates (≤12 entities / ≤15 relations per chunk);
      `GraphExtractionValidator` triple check (structure/endpoints/evidence);
      verdicts persisted as candidates, never auto-published.
- [x] 2.4 Graph store: directed multi-graph (parallel edges allowed), approved-only
      publication, `CommunityDetector` port with deterministic seeded impl.
- [x] 2.5 Review API: approve/reject candidate, merge duplicate entities with lineage,
      reverse relation direction; community query endpoint.
- [x] 2.6 Tests: unsupported-relation rejection, self-loop rejection, merge lineage,
      deterministic communities for fixed seed.

## Stage 3 — hardening (G8)

- [x] 3.1 Frontend: capability-gated 研究工作台 page (tasks list/poll/pause/resume/
      cancel, document upload, search with evidence drawers, report submit/verify);
      hidden entirely when capability absent.
- [x] 3.2 Zero-dependency mock contract server for research routes + contract
      assertions (adapted from article G8 pattern).
- [x] 3.3 Live invariants: progress poll does not trigger retrieval/model ports
      (spy assertion); evidence original-file endpoint returns real bytes with correct
      content type; RFC 5987 filenames for non-ASCII downloads.
- [x] 3.4 Full suite: `mvn test`, `npm test`, `npm run build`, browser E2E against
      running backend; update `docs/api/openapi.md`, README capability section.
- [x] 3.5 Archive readiness: `openspec validate`, handoff in assessment doc;
      archive only after user confirms (per flow discipline).
