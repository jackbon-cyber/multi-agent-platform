# Design: Production model adapters

## Decisions

| # | Decision | Why | Rejected |
|---|---|---|---|
| D1 | One `OpenAiCompatibleClient` (JDK HttpClient + Jackson) behind `EmbeddingPort`, `ExtractionPort`, `VisionDescriptionPort` | Endpoint already probed live (embeddings 1024-dim OK); vision needs `image_url` parts the upstream `ModelRequest` (plain strings) cannot express | Binding upstream `HttpModelProvider` only — no vision
| D2 | Embeddings persisted on the chunk (`research_chunk.embedding` JSON) | Recall after restart must not re-pay embedding cost or depend on endpoint uptime; chunk identity is deterministic | In-memory vector cache only |
| D3 | Remote vector channel falls back to the local char-bigram channel on `PortUnavailableException` | Search availability must not hinge on a third-party endpoint; fallback is visible in logs/config, and RRF ranks remain comparable | Fail search when model down |
| D4 | PDFBox 3.0.7 (already in local Maven repo) behind the existing `DocumentParser` port | Compressed/scanned-text PDFs are the common production case; port keeps degradation semantics | Hand-rolled FlateDecode extraction |
| D5 | Multi-level Louvain with fixed-seed node order | Matches article mechanism; deterministic for a fixed seed (spec), modularity-greedy label propagation is not Louvain | Keep label propagation |
| D6 | Worker is a `@Scheduled` poller over `listPendingTasks()` using the existing lease CAS + `applyStep` idempotency | Reuses the verified protocol; no new queue infrastructure; pause/cancel/stale-lease semantics unchanged | Thread-per-task executor |
| D7 | Model config via environment: `MAP_GRAPH_HARNESS_MODEL_*`; disabled by default | Secrets never in git; offline default preserved | Hardcoding the probed endpoint/key |

## Interfaces added

- `Ports.EmbeddingPort` — `List<double[]> embed(List<String> texts)`.
- `KnowledgeChunk.embedding` + `withEmbedding(double[])` — persisted vector.
- `ResearchStore.listPendingTasks()` — worker poll source (both stores).
- HTTP surface unchanged except frontend graph review calls already supported
  by `ResearchController` (`/graph/candidates`, `/review`, `/communities`).

## Failure model

- Endpoint non-2xx / timeout / malformed body → `PortUnavailableException`
  (message carries model key + status + truncated body, never the API key).
- Vision failure → `PENDING_DESCRIPTION`; PDF blank → `PENDING_PARSE`;
  extraction malformed JSON → empty result candidates only via validation path;
  embedding failure at ingest → chunk stored without vector, local channel serves.
- Worker step failure → task `FAILED` with current step recorded; lease expiry
  still allows takeover.

## Verification

- Stub-server unit tests for embedding parsing, extraction JSON tolerance,
  vision content parts, PDFBox round-trip, Louvain split, worker lifecycle.
- Live probe: real `/embeddings` call returns 1024-dim vectors (verified
  2026-12-31); chat/vision on that account currently returns `Arrearage`, so
  those adapters are proven against the stub contract and degrade as specified
  until the account is in good standing.
