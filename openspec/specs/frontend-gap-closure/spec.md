# frontend-gap-closure Specification

## Purpose
TBD - created by archiving change frontend-gap-closure. Update Purpose after archive.

## Requirements

### Requirement: Complete research workbench frontend capabilities
The workbench MUST support multipart file upload, chunk listing, original download, task heartbeat and apply-step, five-stage task progress, graph visualization, multi-field report editing with structured field errors, and streaming chat with clickable `[E]` citations. All calls MUST go through the typed API client and MUST handle errors via the shared error state.

#### Scenario: File upload and chunk inspection
- **WHEN** user uploads a file or ingests text
- **THEN** document appears in list with modality/status, chunks can be listed, and original can be downloaded

#### Scenario: Streaming chat citations are clickable
- **WHEN** user asks a question in chat
- **THEN** hits stream first, answer deltas append incrementally, and `[E]` markers render as buttons that open evidence

#### Scenario: Task stages derive deterministically
- **WHEN** task, candidates and report state are given
- **THEN** five stages plan/search/extract/review/report have deterministic done/current/todo states

#### Scenario: Report field errors show corrective action
- **WHEN** verification fails for a field
- **THEN** UI shows field name, code, message and corrective action from structured fieldErrors

#### Scenario: Graph visualization shows approved relations
- **WHEN** approved candidates and communities exist
- **THEN** SVG canvas shows nodes, labelled edges and community colours deterministically

### Requirement: Streaming chat endpoint
`POST /api/v1/research/chat/stream` MUST return `text/event-stream` with `hits`, `delta`, `done` events, MUST be tenant scoped, MUST NOT fabricate citations, and MUST degrade to evidence-grounded fallback text when no chat model is configured.

#### Scenario: No model configured still streams grounded answer
- **WHEN** chat model port is unavailable and hits exist
- **THEN** server streams hits then a delta containing existing `[E]` ids then done

#### Scenario: No hits streams empty-grounded notice
- **WHEN** search returns no hits
- **THEN** server streams a delta stating no evidence found and done with empty evidenceIds

### Requirement: Structured report field errors
Report DTOs MUST include `fieldErrors` with field, code, message and action, computed server-side from actual evidence existence, while legacy `errors` strings MUST remain present.

#### Scenario: Missing citation yields actionable field error
- **WHEN** a report field has no citations
- **THEN** fieldErrors contains code MISSING_CITATIONS with an add-citation action for that field

#### Scenario: Unknown citation yields actionable field error
- **WHEN** a report field cites a non-existent evidence id
- **THEN** fieldErrors contains code UNKNOWN_CITATION naming the bad id
