# Design: Orchestration Strategies

## Context

See `proposal.md` for motivation. Current platform already has tenant-scoped agent registry, version-bound sessions, an append-only event stream, a runtime-backed `TurnExecutor`, and PostgreSQL persistence behind `map.persistence.enabled`. Upstream `agent-platform-spi` exposes `SubAgentExecutorPort` with asynchronous `dispatch` / `awaitResult` / `cancel` and JDK-only request/result records; `agent-platform-adapter` provides in-process and fallback implementations. ADR-0006 fixes the boundary: execution stays upstream, product-level strategy and observability live here.

## Goals / Non-Goals

**Goals:**
- Route `sequential`, `parallel` and `handoff` runs through one strategy contract with no type conditional in the entry path.
- Preserve tenant isolation, bound event ordering, and the platform error envelope for every orchestration outcome.
- Make sub-task execution replaceable through the upstream port, including timeout and cancellation semantics.
- Expose runs through API and make the same data readable in the developer console.

**Non-Goals:**
- Reimplementing model invocation, tool calling, memory, or RAG.
- Implementing A2A / A2UI wire protocols in this change.
- Adding new infrastructure tables: run and sub-task state are projected into the existing session event stream.
- Changing turn-level concurrency rules in `SessionService`.

## Decisions

### 1. Strategy registry instead of type branches

**Decision:** Define an `OrchestrationStrategy` port in `domain/orchestration`; each strategy is a separate implementation selected by a Spring-injected map keyed by a stable strategy id. The run application service never checks `if (strategy == X)`.

**Alternatives:** (a) abstract base class with template method — rejected because multiple strategies would accumulate conditionals; (b) a single orchestrator with switch — rejected by architecture guard A3. Adding a strategy becomes one new class plus registration, with no change to the entry path.

### 2. Upstream port as the only execution boundary

**Decision:** An infrastructure adapter converts platform sub-task requests into `SubAgentExecutionRequest` and calls `SubAgentExecutorPort`. Results, timeout flags and task identifiers are converted back to platform types in the same adapter. Upstream types never appear in `domain` or `api`.

**Alternatives:** calling `AgentRuntime` per sub-agent — rejected because it loses the task handle, cancellation, and explicit timeout fields that the upstream orchestration port already defines.

### 3. Event stream as the run ledger

**Decision:** Add orchestration event types (`SUBTASK_DISPATCHED`, `SUBTASK_COMPLETED`, `SUBTASK_TIMED_OUT`, `SUBTASK_CANCELLED`, `HANDOFF_RECORDED`, `RUN_AGGREGATED`) to `SessionEventType`. Runs attach to an existing tenant-owned session; every state transition is appended through `AgentSessionRepository`, so the same persistence and cross-tenant filtering apply without a new table.

**Alternatives:** a separate `orchestration_run` table — rejected for this change because it duplicates lifecycle and tenant rules while the event stream already provides ordered, append-only storage. If query volume later demands indexed run summaries, a V2 migration can add a projection table without changing the spec.

### 4. Parallel strategy uses bounded concurrency

**Decision:** The parallel strategy dispatches all sub-tasks through the upstream port and waits with the per-task timeout carried in the request. The platform does not create its own thread pool; bounded concurrency is delegated to the upstream executor implementation. Aggregation waits for all dispatched handles and marks unfinished tasks as timed-out rather than blocking indefinitely.

**Alternatives:** direct `Executors.newFixedThreadPool` — rejected by code standard, and it would duplicate executor lifecycle management.

### 5. Handoff context is explicit

**Decision:** Handoff sub-tasks receive prior output through a named context entry, and the handoff source is written as an event before the next dispatch. The receiving strategy must not depend on implicit shared state.

### 6. Configuration, not hardcoded strategies

**Decision:** Strategy selection is exposed as configuration-backed registration via Spring beans; default strategy ids are constants. Frontend reads available strategies from the capabilities endpoint rather than maintaining a duplicated list.

## Risks / Trade-offs

- [Event stream growth] A long run can emit many events → cap sub-task count per run in the request DTO and rely on existing pagination for reads.
- [Upstream executor unavailable] `FallbackSubAgentExecutor` may report degraded capability → surface a documented platform error; never claim success.
- [Timeout semantics differ by implementation] Capability metadata declares cancellation support → the platform records cancellation outcome only when the executor confirms it; otherwise reports timeout.
- [Parallel aggregation ordering] Completion order is nondeterministic → emit aggregation after all sub-task events, and keep dispatch events in decomposition order.
- [Session conflict] Attaching a run to a terminated session must fail before any dispatch → reuse session state checks in the run service.

## Migration Plan

- Add event type enum values and strategy domain types; no schema change is required for V1.
- Roll out backend API with memory and PostgreSQL modes both using existing session/event repositories.
- Rollback by disabling the orchestration capability flag; existing runs remain readable as session events because no schema was removed.
- Frontend lands after backend contract tests pass; the console calls the new API only when the capability is advertised.

## Open Questions

None that would change the specs, approach, or task breakdown.
