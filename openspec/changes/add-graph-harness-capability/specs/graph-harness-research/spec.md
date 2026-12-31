# graph-harness-research Specification

## ADDED Requirements

### Requirement: Optional capability gating

The system MUST expose GraphHarness research abilities only when capability
`graph-harness-research` is enabled (`map.graph-harness.enabled=true`). When disabled,
no GraphHarness beans are assembled, `/capabilities` does not list it, frontend hides
its entries, and all pre-existing registry/session/orchestration behavior is unchanged.
Tenant isolation MUST apply to every GraphHarness resource; cross-tenant ids return the
same not-found errors as non-existent ids.

#### Scenario: Disabled by default
- **WHEN** the platform starts with default configuration
- **THEN** `graph-harness-research` is absent from the capability catalog and no
  GraphHarness endpoint creates data

#### Scenario: Cross-tenant document access
- **WHEN** a developer of tenant B reads a document owned by tenant A
- **THEN** the system returns document-not-found and reveals no content

### Requirement: Multimodal ingestion with degradation

The system MUST ingest PDF, DOCX, CSV, TXT and Markdown documents and images.
Text MUST be chunked by heading recursion plus a fixed window with overlap; tables
MUST become standalone chunks that repeat their header row. Images MUST be converted
to a searchable text description through a vision port while retaining the original
file; a vision failure MUST mark the image as pending-description, MUST NOT fabricate
text, and MUST NOT block ingestion of other content. Every chunk MUST retain source
document, position and modality for evidence resolution.

#### Scenario: Text document ingestion
- **WHEN** a developer uploads a Markdown document with headings and a table
- **THEN** chunks are stored with heading paths, the table is a standalone chunk
  carrying its header, and each chunk can be resolved back to its source range

#### Scenario: Vision failure degrades gracefully
- **WHEN** the vision port fails for an uploaded image
- **THEN** the image is stored as pending-description, other document content is
  indexed normally, and no generated description text is fabricated

### Requirement: Hybrid retrieval with RRF fusion

The system MUST recall candidates through both a vector channel and a keyword channel
and MUST fuse them with Reciprocal Rank Fusion `RRF(d) = Σ 1/(k + rank_i(d))` using
ranks, not raw cross-channel scores. A numeric/unit match bonus MUST reward candidates
containing query numbers or units. Retrieval results MUST carry ranks and scores per
channel so fusion is reproducible in tests.

#### Scenario: Parameter query prefers exact unit match
- **WHEN** a query contains a model number and a voltage unit, and two chunks are
  semantically close but only one contains that unit value
- **THEN** the fused ranking places the unit-matching chunk first

#### Scenario: RRF is rank-based
- **WHEN** the same channel results are re-fused with different raw score scales
- **THEN** the fused order is identical because only ranks participate

### Requirement: Stable evidence chain

The system MUST allocate a stable evidence identifier idempotently per chunk: repeated
retrieval of the same chunk returns the same evidence id, including under concurrent
allocation. An evidence view MUST resolve an id to source document, page or position,
excerpt, channel scores and modality; unknown ids return evidence-not-found.

#### Scenario: Idempotent evidence allocation
- **WHEN** the same chunk is retrieved twice, concurrently or sequentially
- **THEN** both lookups return one identical evidence id

#### Scenario: Evidence resolves to source
- **WHEN** a developer resolves an evidence id from an answer citation
- **THEN** the response contains the originating document, position and original excerpt

### Requirement: Durable long-task harness lifecycle

Research tasks MUST be persisted with status, lease owner and heartbeat before
execution starts. A worker MUST claim a task by acquiring its lease and MUST refresh
the heartbeat while running; a task whose lease is stale and that is not in a terminal
state MUST be recoverable by another worker. The system MUST support pause, resume and
cancel. Progress queries MUST be snapshot reads that never invoke model or retrieval
work. Side-effecting steps MUST be guarded by idempotency keys so recovery never
duplicates their effects.

#### Scenario: Stale lease recovery
- **WHEN** a worker stops heartbeating past the lease TTL and a new worker polls
- **THEN** the new worker claims the task and execution continues from the persisted
  step state without duplicating completed side effects

#### Scenario: Cheap progress reads
- **WHEN** a developer polls task progress repeatedly during model execution
- **THEN** every poll returns persisted state only, with no model or retrieval call
  triggered by the read path

#### Scenario: Pause and resume
- **WHEN** a developer pauses a running research task and later resumes it
- **THEN** execution stops at a step boundary while paused and continues after resume;
  cancelling a terminal task is an idempotent no-op

### Requirement: Graph extraction validation and review

Entity and relation extraction MUST be bounded per chunk. A candidate MUST pass three
checks before entering the graph: structural validity, endpoint validity (both ends
exist in the chunk's entity set, no self-loops) and evidence binding (every entity and
relation cites real evidence). Passed candidates MUST be stored in a directed
multi-graph supporting multiple relation types between the same pair, and community
detection MUST be reproducible for a fixed seed. Graph changes MUST require human
review states (candidate → approved/rejected, merge duplicates) with lineage to the
originating chunk and run.

#### Scenario: Unsupported relation is rejected
- **WHEN** extraction proposes a relation whose endpoint entity was not extracted
  from the same chunk, or that cites no evidence
- **THEN** the candidate is rejected with the failed check named and never enters
  the published graph

#### Scenario: Duplicate entities merge with lineage
- **WHEN** a reviewer merges two entity nodes found to be the same entity
- **THEN** relations are re-pointed to the survivor and both origins remain in lineage

### Requirement: Per-field report verification

A report MUST consist of named fields whose claims cite evidence ids. Submission MUST
be verified server-side per field: a field without any citation is rejected; a
citation to a non-existent evidence id is rejected with the field name and correction
action. The server — never the client or the model — MUST own the attempt counter;
after 3 failed attempts the report MUST move to human review instead of being
auto-accepted. Only a fully verified report may reach the verified state.

#### Scenario: Missing citation rejected with location
- **WHEN** a report field containing a factual claim is submitted without citations
- **THEN** verification fails naming that field and the required correction

#### Scenario: Three attempts then human review
- **WHEN** a report fails verification three times
- **THEN** further auto-submission is refused and the report is routed to human review

#### Scenario: Verified report cites only real evidence
- **WHEN** a report passes verification
- **THEN** every citation in every field resolves through the evidence chain
