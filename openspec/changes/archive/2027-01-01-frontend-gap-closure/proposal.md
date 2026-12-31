# Change: Close frontend gaps against article capabilities

## Why

Article frontend capabilities are only partially present: no file upload UI, no chunk/original download UI, no heartbeat/apply-step usage, no graph visualization, no five-stage task view, report editor only auto-generates one field, and no streaming chat with clickable citations. Backend mostly provides the data but Chat/SSE answering is absent and report verification does not return structured field errors.

## What Changes

- Frontend client + workbench: multipart file upload, chunk list drawer, original download, heartbeat on polling, apply-step buttons, five-stage task progress (plan/search/extract/review/report), SVG graph visualization from approved candidates + communities, multi-field report editor with per-field citation multiselect and structured error display with corrective actions, chat panel using fetch streaming.
- Backend: `POST /api/v1/research/chat/stream` SSE endpoint that searches, streams model answer tokens (or evidence-grounded fallback when model disabled), emits `[E]` citation markers clickable in frontend, with unit tests using fake ports. Extend report verification to structured `FieldErrorDto{field,code,message,action}` while keeping legacy `errors` strings backward-compatible.
- E2E: new Playwright research spec covering upload/text ingest, chat stream, graph review, report verification through real backend.
- Docs: update `docs/deployment.md` capability table and `docs/api/openapi.md` if present.

## Non-goals

- No change to RRF, extraction validation, lease semantics, storage schema.
- No dedicated vector DB; keep existing ports.
- No change to five-route URLs; keep single workbench page but complete its capabilities. Route names are not a functional requirement.

## Impact

- Additive API: chat stream + report `fieldErrors` array (new, optional). Existing report `errors` retained.
- Frontend types extended additively.
- Backward compatible: old clients ignore new fields.

