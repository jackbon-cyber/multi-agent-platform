# runtime-execution Specification

## Purpose
Defines how a session turn is delegated to the real agent runtime and how its outcome and failures are surfaced to the developer, so the product can execute genuine model-backed turns instead of a deterministic stub.

## Requirements

### Requirement: Turn delegated to the runtime

A turn MUST be executed by the configured agent runtime rather than a deterministic stub. The runtime MUST receive the session's bound definition and version, the tenant, the session identifier and the user message. The runtime implementation MUST be replaceable without changing the session capability's behavior.

#### Scenario: Turn runs against the bound version

- **WHEN** a developer sends a message to a session bound to version 2 of a definition
- **THEN** the runtime is invoked with that definition, version 2, the tenant, the session identifier and the message

#### Scenario: Stub is not the production runtime

- **WHEN** the application starts with its default production configuration
- **THEN** the turn executor in use is the runtime-backed implementation, not the deterministic stub

### Requirement: Turn result surfaced to the developer

The developer MUST receive the assistant reply produced by the runtime for that turn, and the reply MUST be recorded in the session event stream as an assistant message.

#### Scenario: Reply returned and recorded

- **WHEN** the runtime returns a reply for a turn
- **THEN** the reply is returned in the turn response and appended to the session's event stream as an assistant message

### Requirement: Upstream failure normalized to the error envelope

Any runtime failure MUST be returned as the platform's standard error envelope. A runtime that is unavailable, times out, or fails during execution MUST NOT leak its own exception type, stack trace or internal message to the caller, and MUST NOT be reported as a successful turn.

#### Scenario: Runtime times out

- **WHEN** the runtime exceeds the configured timeout for a turn
- **THEN** the response uses the standard error envelope with a documented platform error code, and no assistant message is appended to the event stream

#### Scenario: Runtime throws during execution

- **WHEN** the runtime raises an exception while executing a turn
- **THEN** the response uses the standard error envelope, the failure is logged with the request correlation identifier, and the session remains usable for later turns

### Requirement: Tenant and session invariants hold during execution

Delegating to the runtime MUST NOT weaken existing session guarantees: the tenant MUST still be derived from the caller's credential, a terminated session MUST still reject turns, and two turns MUST NOT run concurrently within one session.

#### Scenario: Concurrent turn still rejected

- **WHEN** a second turn is submitted while the first is still executing in the same session
- **THEN** the second turn is rejected with the session-busy error and the runtime is not invoked for it

#### Scenario: Terminated session still rejects

- **WHEN** a turn is submitted to a terminated session
- **THEN** the turn is rejected with the session-terminated error and the runtime is not invoked
