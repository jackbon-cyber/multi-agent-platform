# agent-session Specification

## Purpose
Lets a developer open a conversation with a specific agent version, run turns against it, and read back the resulting event stream. It owns the lifecycle and the concurrency rules that keep one session's turns from interleaving.

## Requirements

### Requirement: Session creation bound to a version

A developer MUST be able to create a session that binds to a specific agent definition version. A session MUST NOT float to "latest": later versions do not change an existing session's behavior.

#### Scenario: Create a session

- **WHEN** a developer creates a session for definition `code-reviewer` version `2`
- **THEN** the system returns a session identifier and records the bound version as `2`

#### Scenario: Session is unaffected by a newer version

- **GIVEN** a session is bound to version `2`
- **WHEN** version `3` is published and the developer sends a turn on the existing session
- **THEN** the turn is executed with version `2`

#### Scenario: Reject a session for an unknown version

- **WHEN** a developer creates a session for a version that does not exist
- **THEN** the system returns a not-found error code and creates no session

### Requirement: Turn execution

A developer MUST be able to send a user message to a session and receive the agent's response for that turn.

#### Scenario: Successful turn

- **WHEN** a developer sends a non-empty user message to an active session
- **THEN** the system executes the turn and returns the assistant response together with a turn identifier

#### Scenario: Reject an empty message

- **WHEN** a developer sends an empty or whitespace-only message
- **THEN** the system rejects the request with a validation error code and does not record a turn

#### Scenario: Turn on a terminated session

- **GIVEN** a session has been terminated
- **WHEN** a developer sends a message to it
- **THEN** the system rejects the request with a conflict error code

### Requirement: Concurrent turn exclusion

Two turns MUST NOT execute concurrently inside the same session.

#### Scenario: Second concurrent turn is rejected

- **GIVEN** a turn is still executing in session `S`
- **WHEN** a second turn request arrives for `S`
- **THEN** the system rejects it with a busy error code rather than queuing or interleaving
- **THEN** the first turn completes normally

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

### Requirement: Session termination

A developer MUST be able to terminate a session. Termination is idempotent.

#### Scenario: Terminate once

- **WHEN** a developer terminates an active session
- **THEN** the session moves to a terminated state and subsequent turns are rejected

#### Scenario: Terminate twice

- **WHEN** a developer terminates an already terminated session
- **THEN** the system returns the terminated session state without an error
