# Spec Delta: Orchestration

## Purpose

Defines how a developer starts and observes a multi-agent orchestration run, how tasks are decomposed and delegated to sub-agents, and how outcomes, handoffs, failures and tenant boundaries are surfaced through the product API.

## ADDED Requirements

### Requirement: Orchestration run creation

A developer MUST be able to start an orchestration run for one agent definition version by supplying a strategy and an input task. The run MUST be bound to the caller's tenant and the selected version. An unknown strategy, version, or tenant mismatch MUST be rejected without creating a run.

#### Scenario: Start a sequential run
- **WHEN** a developer starts a run with strategy `sequential` for an existing definition version
- **THEN** the system returns a run identifier and records the bound tenant and version

#### Scenario: Reject an unknown strategy
- **WHEN** a developer starts a run with a strategy that is not configured
- **THEN** the system returns a validation error and creates no run

### Requirement: Strategy dispatch without type branches

The system MUST support `sequential`, `parallel` and `handoff` strategies through a common strategy contract. Adding a strategy MUST NOT require changing the run-creation path with a type conditional. Every strategy MUST delegate actual sub-agent execution through the configured upstream sub-agent execution port.

#### Scenario: Strategies are selected by contract
- **WHEN** a developer starts runs with each configured strategy
- **THEN** each run is routed to its own strategy implementation and sub-agent execution goes through the shared execution port

#### Scenario: Sub-agent task identity is preserved
- **WHEN** a strategy dispatches a sub-task
- **THEN** the resulting sub-task identifier is returned and can be used to track or cancel that sub-task

### Requirement: Task decomposition and context isolation

The system MUST decompose the run input into independent sub-tasks with explicit instruction, context and timeout. Context from one tenant or run MUST NOT be visible to another tenant or run.

#### Scenario: Decompose into sub-tasks
- **WHEN** a run is started with an input that the strategy decomposes into multiple sub-tasks
- **THEN** each sub-task carries its own instruction, context and timeout

#### Scenario: Cross-tenant run isolation
- **WHEN** a developer from tenant B queries or cancels a run owned by tenant A
- **THEN** the system returns the same not-found error as for a non-existent run and reveals no tenant A data

### Requirement: Handoff continuity

A handoff strategy MUST pass the originating sub-task's output into the next sub-task's context and record the handoff source on the run event stream. A handoff MUST NOT silently drop the originating task's result.

#### Scenario: Handoff carries prior output
- **WHEN** one sub-agent hands off to another sub-agent
- **THEN** the receiving sub-task's context contains the originating output and the handoff is recorded as an event

### Requirement: Run status and outcome observability

A developer MUST be able to query a run's current status and final aggregated outcome. Sub-task dispatch, completion, timeout, cancellation and final aggregation MUST be represented in the session event stream in the order they occurred.

#### Scenario: Query run status
- **WHEN** a developer reads a run that has completed
- **THEN** the response contains the final status and the aggregated outcome

#### Scenario: Ordered orchestration events
- **WHEN** a run dispatches multiple sub-tasks and aggregates their results
- **THEN** the run's events are returned in occurrence order with dispatch before completion and aggregation last

### Requirement: Failure and timeout normalization

A sub-agent timeout, cancellation or execution failure MUST be recorded as a specific orchestration outcome and MUST NOT be presented as a successful aggregation. Errors from the upstream executor MUST be normalized to the platform error envelope without leaking upstream types or stack traces.

#### Scenario: Timed-out sub-task
- **WHEN** a sub-task exceeds its configured timeout
- **THEN** the run records a timeout outcome and does not present that sub-task's result as successful

#### Scenario: Upstream failure envelope
- **WHEN** the sub-agent execution port reports a failure
- **THEN** the API returns the standard platform error envelope and no upstream exception detail
