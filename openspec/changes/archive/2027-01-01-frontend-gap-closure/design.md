# Design

## Chat streaming
`ResearchService.answerStream(question, topK)` returns hits; controller `POST /chat/stream` produces `text/event-stream`. It first searches (existing hybrid incl GraphRAG), emits `event: hits` with evidence ids, then streams answer. Answer source:
- If model chat port available (new `Ports.ChatAnswerPort`, `RemoteModelPorts.LlmChatPort` via OpenAiCompatibleClient.chat in chunks? Client has sync chat only). For streaming, add `OpenAiCompatibleClient.chatStream` using HttpClient BodyHandlers.ofLines parsing SSE `data:` delta content. If unavailable, emit one `delta` event built deterministically from top hits excerpts with `[E..]` markers ("model not configured" notice), never fabricate beyond sources.
- Events: `hits`, `delta` (multiple), `done` ({evidenceIds}), `error`.
- Frontend uses `fetch` + ReadableStream reader (not EventSource because X-API-Key header required), parses `event:`/`data:` lines incrementally, renders plain text with E-buttons extracted via regex `\[E\d+\]`.

## Structured report errors
`ReportVerificationService.verifyDetailed` returns `List<FieldError>` record (field, code=MISSING_CITATIONS|UNKNOWN_CITATION, message, action). `verify()` delegates to it and formats legacy strings. `ResearchService.submitReport` stores legacy errors; add `lastFieldErrors` transient? Simpler: verification result computed in submit, store errors strings containing actionable text (already). Controller submit/get recompute? Reports are persisted without fieldErrors column. Approach: `ResearchController.toReport` computes detailed errors by calling verifier on stored report (idempotent read, no model) and adds `fieldErrors`. That keeps schema unchanged. Tests assert DTO contains field/code/action.

## Five-stage task view
Backend worker steps are `search`,`extract`. Frontend defines stages `plan,search,extract,review,report` derived deterministically: plan done when task claimed (leaseOwner!=null), search done when appliedSteps contains search:, extract when extract:, review when candidates exist with APPROVED, report when report VERIFIED. Pure function `deriveStages(task,candidates,report)` in `src/lib/taskStages.ts` unit-tested.

## Graph visualization
`src/components/GraphCanvas.tsx`: pure SVG layout — nodes = approved candidate entities + relation endpoints, positioned deterministically (sorted, circle layout), edges with labels, node color by community map. Props (nodes,edges,communities,onNodeClick). Unit test renders node/edge labels.

## Upload/chunks/download/heartbeat
Client: `ingestResearchFile(file)` FormData POST /research/documents (no JSON content-type), `listResearchChunks(docId)`, `downloadOriginal(docId)` blob via fetch with API key, `heartbeatResearchTask`, `applyResearchStep`. Workbench: antd Upload (customRequest), chunk drawer table, download button, heartbeat in polling interval, buttons "应用步骤 search/extract".

## Report editor
Editable fields state: list of {name, content, citationIds[] from hits multiselect}. Buttons add field, remove field. On submit, create+submit, display structured fieldErrors grouped by field with action text and button to focus field (scroll/highlight). No backend change needed besides fieldErrors.
