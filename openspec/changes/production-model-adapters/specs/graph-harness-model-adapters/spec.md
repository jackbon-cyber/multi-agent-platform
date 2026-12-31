# graph-harness-model-adapters Specification

## ADDED Requirements

### Requirement: Real model gateway binding

When `map.graph-harness.model.enabled=true`, the vision, extraction and
embedding ports MUST call the configured OpenAI-compatible endpoint
(`/chat/completions`, `/embeddings`) with the configured API key from
environment. Model failures MUST surface as port-unavailable errors that name
the model and status without ever containing the API key. When the model is
disabled, behaviour MUST be identical to the offline implementation.

#### Scenario: Embedding endpoint returns real vectors
- **WHEN** an embedding request is sent to the configured endpoint
- **THEN** the caller receives one vector per input text, in input order

#### Scenario: Model failure never leaks credentials
- **WHEN** the endpoint returns a non-2xx response
- **THEN** the raised error names the model/status and contains no API key

### Requirement: Persisted real-embedding recall

Ingestion MUST embed chunk content through the embedding port when configured
and persist the vector on the chunk. Vector recall MUST rank by cosine
similarity over persisted vectors, embedding any chunk that lacks one.
If embedding is unavailable, recall MUST fall back to the local channel
instead of failing the search.

#### Scenario: Semantic match outranks lexical-only match
- **WHEN** two chunks share few keywords with the query but one is semantically related
- **THEN** the real-embedding channel ranks the related chunk in its top results

#### Scenario: Endpoint down degrades to local recall
- **WHEN** the embedding endpoint is unavailable during search
- **THEN** search still returns results from the local channel

### Requirement: LLM extraction and vision over chat completions

Extraction MUST request bounded entities/relations as JSON from the chat
model, tolerate fenced or noisy output, and feed the existing triple
validation. Vision MUST send the image as a base64 `image_url` content part
and return the model description text. Malformed model output MUST NOT
fabricate candidates; vision failure MUST degrade to pending-description.

#### Scenario: Extraction JSON is parsed and validated
- **WHEN** the chat model returns fenced JSON with entities and relations
- **THEN** candidates are persisted through triple validation as before

#### Scenario: Vision returns real description
- **WHEN** an image is ingested with the vision model enabled
- **THEN** a description chunk is indexed and the original bytes retained

### Requirement: Production PDF parsing

PDF ingestion MUST extract text from compressed content streams using PDFBox.
A PDF yielding no text MUST degrade to pending-parse without fabricated text.

#### Scenario: Compressed PDF text is extracted
- **WHEN** a normal compressed PDF produced by a standard writer is uploaded
- **THEN** its text is chunked and searchable

### Requirement: Louvain community detection

Community detection MUST implement multi-level Louvain local moving on the
approved directed multi-graph (parallel edges aggregated as weights) and MUST
be reproducible for a fixed seed.

#### Scenario: Partition respects graph structure
- **WHEN** two dense triangles are joined by a single bridge edge
- **THEN** each triangle forms one community and the communities differ

### Requirement: Background research task worker

When `map.graph-harness.worker.enabled=true`, a scheduled worker MUST claim
pending tasks via the lease protocol, refresh heartbeats, execute search and
extraction steps guarded by idempotency keys, respect pause/cancel/lost
lease, and persist terminal state. Progress reads MUST remain snapshot-only.

#### Scenario: Worker completes a pending task end-to-end
- **WHEN** a pending research task exists and the worker polls
- **THEN** the task reaches COMPLETED with search and extraction steps applied once

#### Scenario: Worker honours cancellation
- **WHEN** a task is cancelled while the worker is between steps
- **THEN** the worker stops and does not mark the task completed
