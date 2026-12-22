# Orchestration Strategies Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development. Work task-by-task under `tasks.md`; never dispatch parallel implementers.

**Goal:** Deliver configurable multi-agent orchestration (sequential / parallel / handoff) on top of the upstream `SubAgentExecutorPort`, with tenant-safe API, ordered session events, and console integration.

**Spec:** `openspec/changes/orchestration-strategies/`
**Design:** `openspec/changes/orchestration-strategies/design.md`
**ADR:** `docs/adr/0006-reuse-upstream-subagent-execution-port.md`

## Global constraints

- Upstream types only in `infrastructure`; `domain` has no Spring annotations; `api` never imports `infrastructure`.
- Strategy routing by injected map, never `if (strategy == X)`.
- All run operations take `TenantId`; cross-tenant access returns `SESSION_NOT_FOUND` with no data leak.
- No `ontology-*` dependencies; `mvn dependency:tree` must contain zero `ontology` matches.
- No magic values, no pinyin, no `is` prefix booleans; method bodies ≤ 80 lines; `yyyy` date pattern.
- Every task ends with its focused tests green before commit.

---

### Task 1: Domain and ports

**Files:** create `domain/orchestration/` types, `OrchestrationStrategy`, `SubAgentExecutionPort`; modify `domain/session/SessionEventType`; add unit tests.

- Define `StrategyId` (enum: `SEQUENTIAL`, `PARALLEL`, `HANDOFF`), `RunStatus` (enum), `SubTaskSpec` record (instruction, context, timeout), `SubTaskOutcome` record (taskId, output, timedOut, cancelled), `OrchestrationRequest` record (tenantId, sessionId, definitionId, versionNumber, strategyId, input), `OrchestrationRun` aggregate (runId, state, outcomes).
- Define `OrchestrationStrategy.execute(OrchestrationRequest, SubTaskDecomposition)` returning aggregated outcomes; define `SubTaskDecomposition.decompose(String input)` producing `List<SubTaskSpec>`.
- Define platform port `SubAgentExecutionPort.dispatch(SubTaskSpec)` returning a platform task handle, plus `await`, `cancel`.
- Add event types: `SUBTASK_DISPATCHED`, `SUBTASK_COMPLETED`, `SUBTASK_TIMED_OUT`, `SUBTASK_CANCELLED`, `HANDOFF_RECORDED`, `RUN_AGGREGATED`.
- Test: construction invariants (blank input, non-positive timeout), event type serialization round-trip, architecture guard.
- Verify: `mvn -q "-Dtest=OrchestrationDomainTest,ArchitectureGuardTest,ErrorCodeContractTest" test`.

### Task 2: Upstream execution adapter

**Files:** create `infrastructure/orchestration/UpstreamSubAgentExecutionAdapter`; modify `config/PlatformConfiguration`; add test.

- Map `SubTaskSpec` → upstream `SubAgentExecutionRequest` (instruction, immutable context, positive `Duration`).
- Call `SubAgentExecutorPort.dispatch`, keep returned `taskId`; `await` maps `timedOut` and output; `cancel` maps boolean result.
- Map upstream `SubAgentExecutionException` to `PlatformException(ErrorCode.RUNTIME_EXECUTION_FAILED, ...)` with `initCause`; no upstream type leaks.
- Register strategy implementations in a `Map<StrategyId, OrchestrationStrategy>` bean; the run service injects the map only.
- Test with a stub `SubAgentExecutorPort`: dispatch/await/cancel mapping, timeout result, exception normalization, empty task id rejection.
- Verify: `mvn -q "-Dtest=UpstreamSubAgentExecutionAdapterTest,StrategyRegistryTest" test`.

### Task 3: Strategies

**Files:** create `application/orchestration/strategy/SequentialStrategy`, `ParallelStrategy`, `HandoffStrategy`, `FixedSubTaskDecomposition`; add tests.

- Sequential: decompose input into ordered sub-tasks, dispatch one at a time, append aggregated outcome; on failure mark run failed and stop subsequent dispatch.
- Parallel: dispatch all sub-tasks via port, await each with its own timeout, aggregate in decomposition order; unfinished tasks become timed-out outcomes.
- Handoff: `FixedSubTaskDecomposition` produces two sub-tasks; context key `priorOutput` carries the first output; append `HANDOFF_RECORDED` before the second dispatch; missing prior output fails the run.
- All strategies emit events through an injected `OrchestrationEventWriter` port, not directly to repositories.
- Test: happy path + one failure path per strategy; verify no upstream types in application signatures.
- Verify: `mvn -q "-Dtest=SequentialStrategyTest,ParallelStrategyTest,HandoffStrategyTest" test`.

### Task 4: Application service and API

**Files:** create `application/orchestration/OrchestrationService`, `api/orchestration/OrchestrationController`, DTOs; add tests.

- Service: validate strategy id via map, verify session exists in tenant and is active, create run id, persist events via `AgentSessionRepository`, expose `start`, `status`, `cancel`.
- Error mapping: unknown strategy → `VALIDATION_FAILED`; cross-tenant or unknown session → `SESSION_NOT_FOUND`; terminated session → `SESSION_TERMINATED`; upstream failure → `RUNTIME_EXECUTION_FAILED`.
- API: `POST /api/v1/orchestrations` (start), `GET /api/v1/orchestrations/{id}` (status), `POST /api/v1/orchestrations/{id}/cancel`.
- DTOs only; no domain or upstream types in controller signature.
- Add capability advertisement via `/capabilities`.
- Test: `OrchestrationControllerTest` with MockMvc covering success, cross-tenant 404, validation, and event order.
- Verify: `mvn -q "-Dtest=OrchestrationServiceTest,OrchestrationControllerTest,CapabilityControllerTest" test`.

### Task 5: Console integration

**Files:** modify `multi-agent-web/src` API client, types, session page or new orchestration page, tests.

- Add TypeScript types matching DTOs and API client methods for start/status/cancel.
- Add a view: strategy selector, run input, status panel, event timeline sourced from session events.
- Test: Vitest component tests for selector/status/timeline and a Playwright E2E against a running backend.
- Verify: `cd multi-agent-web && npm test` and `npm run e2e`.

### Task 6: Integration verification

**Files:** modify `scripts/verify-e2e.js`, `README.md`.

- Add assertions for all three strategies, ordered event stream, cross-tenant 404, and no upstream error leakage.
- Document configuration, API usage, and console entry in README.
- Verify: `mvn -q clean verify`; `node scripts/verify-e2e.js` in memory mode and with `MAP_PERSISTENCE_ENABLED=true`; `mvn -q dependency:tree` zero `ontology`; frontend tests.
