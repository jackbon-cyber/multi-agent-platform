# Change: Production model adapters for GraphHarness

## Why

The `add-graph-harness-capability` change delivered the mechanisms (RRF fusion,
triple validation, lease lifecycle, evidence ids, per-field verification) but its
smart layer is ports with offline approximations: vision and extraction throw
`PortUnavailableException`, the vector channel is a local char-bigram cosine,
PDF parsing only reads uncompressed Tj streams, community detection is label
propagation, and there is no background worker executing research tasks.
That is a verified slice, not production-usable. This change binds the existing
ports to a real OpenAI-compatible model endpoint so the same mechanisms run on
real models, while keeping offline behaviour when no model is configured.

## What Changes

- **Model gateway (new infrastructure):** `map.graph-harness.model.*` configuration
  (base URL, API key from environment, chat/vision/embedding model keys, timeouts).
  A shared OpenAI-compatible HTTP client serves chat completions and embeddings.
  Failures surface as `PortUnavailableException` with status and truncated body,
  never including the API key.
- **Real embedding recall:** `EmbeddingPort` + `RemoteVectorRecallPort` call
  `/embeddings`, persist per-chunk vectors, and rank by cosine similarity.
  When the model is unavailable the port falls back to the local channel so
  search never hard-fails; degradation is explicit, not silent.
- **LLM extraction & vision:** `ExtractionPort` and `VisionDescriptionPort`
  implementations backed by chat completions. Extraction tolerates fenced or
  noisy JSON output; malformed output degrades to an empty extraction result.
  Vision sends base64 `image_url` content parts.
- **Production PDF parsing:** PDFBox-based `DocumentParser`; blank or unreadable
  PDFs still degrade to `PENDING_PARSE`.
- **Louvain community detection:** multi-level Louvain local-moving with a
  fixed-seed deterministic node order replacing the label-propagation default.
- **Background task worker:** a scheduled worker claims pending tasks with the
  existing lease protocol, heartbeats, runs search then extraction steps under
  idempotency keys, respects pause/cancel, and marks completion/failure.
- **Graph frontend:** candidates table with approve/reject/merge review and a
  communities view in the research workbench.

## Non-goals

- No change to fusion, validation, evidence, or verification semantics.
- No new provider SDK; the endpoint is spoken to over plain HTTP/JSON.
- No chat/SSE answer page; retrieval hits with citations remain the proof surface.
- No automatic retry storm: model errors fail the step visibly.

## Impact

- New capability delta `graph-harness-model-adapters` on top of
  `graph-harness-research`; additive only.
- Backward compatibility: with `map.graph-harness.model.enabled=false` (default)
  behaviour is byte-for-byte the previous offline behaviour. Flyway adds one
  nullable column (`V3__graph_harness_embedding.sql`).
- Callers: deployment sets `MAP_GRAPH_HARNESS_MODEL_ENABLED=true`,
  `MAP_GRAPH_HARNESS_MODEL_BASE_URL`, `MAP_GRAPH_HARNESS_MODEL_API_KEY`
  (environment only, never committed).
