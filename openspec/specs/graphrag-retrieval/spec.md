# graphrag-retrieval Specification

## Purpose
GraphRAG retrieval loop: the human-approved graph participates in hybrid
retrieval as a third recall channel. Query entities are matched
deterministically against APPROVED entities (same tenant only), expanded over
a bounded relation neighbourhood (default 1 hop, clamped to 2), and fused
with the keyword and vector channels via the existing RRF rule. With no
approved graph, no entity match, or the channel disabled, fused results are
identical to the previous two-channel behaviour. Source change:
`graphrag-retrieval-loop` (archived 2026-12-31).

## Requirements

### Requirement: Graph recall channel over the approved graph

The system MUST provide a third recall channel that, given a tenant and a
query, returns chunks attached to approved entities named in the query and to
their relation neighbours. Matching MUST use only candidates whose verdict is
APPROVED and MUST be scoped to the requesting tenant. Entity matching MUST be
deterministic (normalised exact match, or approved entity name contained in
the query) and MUST NOT invoke any model.

#### Scenario: Neighbour chunk recalled through the graph only
- **WHEN** approved entities `浪涌保护器` and `电源` are related, the query names
  `浪涌保护器`, and the chunk mentioning `电源` shares no keywords or vector
  relevance with the query
- **THEN** that chunk appears in the graph channel results

#### Scenario: Unreviewed graph data never recalls
- **WHEN** an entity is only PENDING or REJECTED, or belongs to another tenant
- **THEN** it contributes no graph-channel results

### Requirement: Three-channel RRF fusion

Hybrid retrieval MUST fuse keyword, vector and graph ranks with
`RRF(d) = Σ 1/(k + rank_i(d))` over whichever channels recalled the chunk,
keeping the existing numeric/unit bonus. Every hit MUST expose its per-channel
ranks, including `graphRank` (0 when the graph channel did not recall it), so
fusion stays reproducible in tests.

#### Scenario: Graph recall changes the fused order
- **WHEN** a chunk is recalled only by the graph channel and another chunk is
  recalled by keyword channel at the same rank position
- **THEN** both receive the same RRF contribution for that rank and the unit
  bonus decides between them

#### Scenario: No graph means two-channel parity
- **WHEN** the tenant has no approved graph (or the channel is disabled)
- **THEN** fused scores are identical to the previous keyword+vector behaviour

### Requirement: Bounded deterministic neighbour expansion

Neighbour expansion MUST default to one relation hop, MUST be configurable
between 1 and 2 hops, and MUST score direct entity chunks above neighbour
chunks above second-hop chunks, breaking ties by chunkId. The same query
against the same graph MUST always produce the same graph ranking.

#### Scenario: Depth clamp
- **WHEN** depth is configured above 2
- **THEN** expansion still stops at 2 hops

#### Scenario: Deterministic graph ranking
- **WHEN** the same query is run twice against an unchanged approved graph
- **THEN** the graph channel returns identical chunk order and scores
