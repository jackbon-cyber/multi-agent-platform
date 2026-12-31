# Tasks: Production model adapters

- [x] 1.1 Spec artifacts (proposal/design/spec) + `openspec validate` clean.
- [x] 1.2 Config: `GraphHarnessModelProperties` (`map.graph-harness.model.*`),
  env-based secret, disabled by default; YAML placeholders only.
- [x] 1.3 Gateway: `OpenAiCompatibleClient` (embeddings + chat, timeouts,
  key-safe errors) + `HttpEmbeddingPort`.
- [x] 1.4 Persistence: `KnowledgeChunk.embedding`, Flyway `V3`, JDBC/InMemory
  round-trip; ingest embeds when configured, degrades without vector.
- [x] 1.5 Recall: `RemoteVectorRecallPort` cosine over persisted vectors with
  local-channel fallback; hybrid service wiring switch.
- [x] 1.6 Chat adapters: `LlmExtractionPort` (tolerant JSON) + `LlmVisionPort`
  (base64 image_url); unavailable ports stay the default when disabled.
- [x] 1.7 PDFBox `DocumentParser` replacing the Tj-only default in production
  wiring; blank PDF degrades to `PENDING_PARSE`.
- [x] 1.8 `LouvainCommunityDetector` (weighted multi-graph, fixed seed).
- [x] 1.9 `ResearchTaskWorker` scheduled poller (claim/heartbeat/steps/
  pause-cancel-lease-loss); `ResearchStore.listPendingTasks()` both stores.
- [x] 1.10 Frontend graph card: candidates table, approve/reject/merge,
  communities view; client review method.
- [x] 1.11 Tests: stub-server gateway tests, PDF round-trip, Louvain split,
  worker lifecycle, embedding persistence/fallback, disabled-default parity.
- [x] 1.12 Full suites green (`mvn -o test`, frontend test + build);
  live embedding probe recorded; docs (README/OpenAPI) updated.
