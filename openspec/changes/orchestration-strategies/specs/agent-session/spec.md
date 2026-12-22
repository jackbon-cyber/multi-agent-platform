# Spec Delta: Agent Session

## MODIFIED Requirements

### Requirement: Session event stream

The system MUST record each session's events in order, and a developer MUST be able to read them back. The event stream MUST also carry orchestration events—sub-task dispatch, completion, timeout, cancellation, handoff and final aggregation—alongside turn messages, using the same ordering and tenant-scoping guarantees.

#### Scenario: Reading events after turns

- **GIVEN** a session has run two turns
- **WHEN** a developer reads the session events
- **THEN** the events are returned in the order they occurred and include the user message and the assistant response for both turns

#### Scenario: Reading orchestration events

- **GIVEN** a session has run an orchestration with multiple sub-tasks
- **WHEN** a developer reads the session events
- **THEN** the events include dispatch before completion and end with the final aggregation, in occurrence order

#### Scenario: Events are tenant-scoped

- **GIVEN** a session belongs to tenant A
- **WHEN** a caller authenticated as tenant B requests that session's events
- **THEN** the system returns a not-found error code and no event content
