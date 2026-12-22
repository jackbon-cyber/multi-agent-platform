# Tasks: Orchestration Strategies

## 1. Domain and ports

- [ ] 1.1 Add orchestration domain types (run request, sub-task, strategy id, run status, aggregated outcome) in `domain/orchestration` with tenant and version binding; verify with unit tests covering construction invariants.
- [ ] 1.2 Extend `SessionEventType` with orchestration event types and verify `ErrorCodeContractTest`/event serialization tests still pass.
- [ ] 1.3 Define `OrchestrationStrategy` and `SubAgentExecutionPort` in the domain layer with no Spring or upstream types; verify `ArchitectureGuardTest` passes.

## 2. Upstream execution adapter

- [ ] 2.1 Implement an infrastructure adapter from the platform sub-task port to upstream `SubAgentExecutorPort`; verify with a focused test that dispatch/result/timeout/cancel are mapped and upstream exceptions become platform errors.
- [ ] 2.2 Add strategy bean registration map keyed by strategy id; verify a test proves adding a strategy does not change the run service branching.

## 3. Strategies

- [ ] 3.1 Implement `sequential` strategy with ordered dispatch and aggregation; verify unit tests cover success and one failing sub-task.
- [ ] 3.2 Implement `parallel` strategy with bounded wait through per-task timeouts; verify unit tests cover concurrent dispatch, one timeout and aggregation ordering.
- [ ] 3.3 Implement `handoff` strategy with explicit prior-output context and handoff event; verify unit tests cover context propagation and a missing-prior-output failure.

## 4. Application service and API

- [ ] 4.1 Implement `OrchestrationService` to create runs, append events through `AgentSessionRepository`, query status, and cancel runs; verify unit tests cover tenant mismatch, terminated session, unknown strategy and event order.
- [ ] 4.2 Add REST endpoints to start, read and cancel an orchestration run behind the platform error envelope; verify `OrchestrationControllerTest` covers success, cross-tenant 404, and validation errors.
- [ ] 4.3 Advertise the orchestration capability through `/capabilities` and document the API contract in README; verify capability and contract tests pass.

## 5. Console integration

- [ ] 5.1 Add console API client methods and TypeScript types for orchestration runs; verify frontend unit tests pass.
- [ ] 5.2 Add an orchestration run view with strategy selection, run status and event timeline; verify Vitest component tests and a Playwright browser E2E pass against a running backend.

## 6. Integration verification

- [ ] 6.1 Add API-level E2E assertions for all three strategies, event ordering and cross-tenant isolation in `scripts/verify-e2e.js`; verify `E2E PASSED` with the backend running in memory and PostgreSQL modes.
- [ ] 6.2 Run full backend and frontend regression plus dependency boundary check; verify `mvn clean verify`, frontend tests and zero `ontology` occurrences in `mvn dependency:tree`.

## Workflow follow-up

- Run the full-branch review, then merge only after all tests are green.
- Archive the change with `openspec archive orchestration-strategies --json --yes` after verification and explicit approval.
