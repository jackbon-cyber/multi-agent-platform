# Design: GraphHarness capability

## Context

MAP is a generic developer product (agent registry, sessions, orchestration) that by
ADR-0003 must not embed business semantics in its core. The GraphHarness mechanisms
(assessment: `docs/graphharness-landing-assessment.md`) are therefore added as an
optional capability, assembled only when `map.graph-harness.enabled=true`, following
the existing `OptionalCapability` / `@ConditionalOnProperty` patterns. No existing bean
or endpoint changes when disabled.

## Decisions

| # | Decision | Why | Alternative rejected |
|---|---|---|---|
| D1 | New sub-domain `research` inside existing layers (`domain/research`, `application/research`, `infrastructure/research`, `api/research`) | Reuses tenant, error-code, JDBC and capability conventions; `ArchitectureGuardTest` keeps domain pure | Separate Maven module — premature; capability wiring already supports later extraction |
| D2 | Retrieval ports are local deterministic channels (BM25 lexical + char-bigram TF cosine "vector" channel) behind `KeywordRecallPort`/`VectorRecallPort` | MAP does not depend on `agent-platform-adapter` (pgvector); ports let a deployment bind real embedding search later without touching fusion | Direct pgvector dependence — breaks module boundary and offline tests |
| D3 | RRF `k=60`, unit bonus `+0.08` per matched number/unit token, both `static final` constants | Article's exact rule; rank-only fusion is reproducible in unit tests | Score-blending — incomparable scales |
| D4 | Evidence id allocated per tenant by repository (`ensureEvidence`): in-memory `AtomicLong` per tenant, JDBC `INSERT ... ON CONFLICT (tenant_id, chunk_id) DO NOTHING` + reselect with sequence retry | Idempotency under concurrency is the whole point of E-numbers | DB sequence per call — same chunk would get new ids on retry |
| D5 | Task lease/heartbeat in repository layer: `tryClaim` is a compare-and-set update (`lease_owner IS NULL OR heartbeat_at < staleBefore`), `heartbeat` only by owner | Mirrors upstream `PgTurnLeaseStore` pattern; recovery is a poll, not a listener | Scheduler framework — new dependency for a poll loop |
| D6 | DOCX parsed with JDK zip+XML text extraction; PDF via a parser port whose default impl extracts uncompressed text streams and otherwise degrades to `PENDING_PARSE` | No new parsing dependency in stage 1/2; failure never fabricates text (article G1 degradation rule) | PDFBox/Tika now — dependency decision deferred to stage 2 review; degradation path makes it safe |
| D7 | Vision and extraction are ports; defaults are no-op ports that throw `PortUnavailableException`, mapped to pending states | Keeps offline determinism; real model binding is deployment config | Calling a cloud vision API from tests |
| D8 | Community detection: deterministic label propagation with fixed-seed tie-breaking, exposed as `CommunityDetector` port | Java has no Louvain in current dependency tree; port allows real Louvain later; reproducibility (spec) is satisfied by deterministic ordering | Pulling JGraphT + hand-rolled Louvain in stage 2 |
| D9 | Report verification is a pure application service over `EvidenceRepository` | Server-owned attempt counter and field-located errors must be unit-testable without HTTP | Validating in controller/JS — article §5.5 shows client-owned counters leak |

## Data model (Flyway `V2__graph_harness.sql`, new tables only)

- `research_document(id, tenant_id, file_name, modality, status, created_at)`
- `research_chunk(chunk_id, tenant_id, document_id FK, heading_path, content,
  position_start, modality, table_header, chunk_index)` — `chunk_id` deterministic:
  UUIDv5-style name UUID of `tenant|document|index`.
- `research_evidence(tenant_id, chunk_id, evidence_number, evidence_id,
  UNIQUE(tenant_id, chunk_id), UNIQUE(tenant_id, evidence_number))`
- `research_task(task_id, tenant_id, question, status, current_step, lease_owner,
  heartbeat_at, applied_step_keys TEXT, created_at, updated_at)`
- `research_report(report_id, tenant_id, title, status, verification_attempts,
  fields_json, errors_json, created_at, updated_at)`
- `graph_candidate(id, tenant_id, run_id, chunk_evidence_id, kind, payload_json,
  verdict, reasons, created_at)` and `graph_node`/`graph_edge` for approved graph
  (multi-edge: no unique pair constraint).

## API (all under `/api/v1/research`, tenant from `X-API-Key` as everywhere)

- `POST /documents` (multipart: file) → ingestion result with chunk count/status
- `GET /documents`, `GET /documents/{id}/chunks`
- `POST /search` {query, topK} → fused hits with evidence ids + per-channel ranks
- `GET /evidence/{evidenceId}` → evidence view
- `POST /tasks`, `GET /tasks/{id}` (snapshot only), `POST /tasks/{id}/claim`,
  `POST /tasks/{id}/heartbeat`, `POST /tasks/{id}/pause|resume|cancel`
- `POST /tasks/{id}/extract` → candidates + verdicts; `GET /graph/communities`;
  `POST /graph/candidates/{id}/review` {decision, mergeTargetId?}
- `POST /reports`, `POST /reports/{id}/submit` → verification verdict per field

Errors reuse `ErrorCode` (new codes: `RESEARCH_DOCUMENT_NOT_FOUND`,
`EVIDENCE_NOT_FOUND`, `RESEARCH_TASK_NOT_FOUND`, `REPORT_NOT_FOUND`,
`CAPABILITY_NOT_ENABLED` already exists for the disabled-integration case).

## Risks

- PDF text extraction quality (D6) — mitigated by pending-state degradation and the
  parser port; real PDF support likely needs PDFBox in a follow-up change.
- In-memory repositories are the default (existing MAP convention); durability claims
  apply to the JDBC mode, which the live E2E stage must exercise.
