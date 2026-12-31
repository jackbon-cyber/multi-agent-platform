# Tasks: frontend-gap-closure

- [x] 1.1 Spec artifacts + `openspec validate` clean.
- [x] 1.2 Backend: structured report fieldErrors (service+DTO) with unit tests (missing/unknown citation).
- [x] 1.3 Backend: chat stream port + SSE endpoint (hits/delta/done, fallback when no model) with unit/controller tests.
- [x] 1.4 OpenAI client streaming chat (`chatStream`) with stub-server test; wiring in configuration.
- [x] 1.5 Frontend client: file upload, chunks, download, heartbeat, apply-step, chat stream parser; unit tests.
- [x] 1.6 Frontend: taskStages pure function + tests; GraphCanvas component + test.
- [x] 1.7 Frontend workbench: upload, chunk drawer, download, heartbeat/apply-step, 5 stages, graph canvas, multi-field report editor, chat panel; component tests green.
- [x] 1.8 E2E: Playwright research spec (ingest→chat→graph review→report) against real backend; backend suite + frontend suite green.
- [x] 1.9 Docs sync (deployment.md, openapi), verify-e2e, archive change, push.
