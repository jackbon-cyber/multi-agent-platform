# platform-persistence Specification

## Purpose
Defines how agent definitions, their immutable versions, sessions and session events survive process restarts, while preserving the tenant isolation, version immutability and event ordering guarantees the platform already promises.

## Requirements

### Requirement: Data survives a process restart

Agent definitions, their versions, sessions and session events MUST be stored durably. After the application process restarts, a developer MUST be able to read back everything created before the restart, unchanged.

#### Scenario: Definition readable after restart

- **WHEN** a developer creates a definition with version 1, the process restarts, and the developer lists definitions
- **THEN** the same definition appears with the same identifier and the same version 1 instruction

#### Scenario: Session events readable after restart

- **WHEN** a session has recorded several events, the process restarts, and the developer reads the session's events
- **THEN** all events are returned in their original order with their original content

### Requirement: Storage adapter is replaceable

The durable storage implementation MUST be selected by configuration and MUST honor the same repository contracts as the in-memory implementation, so that both pass an identical contract test suite.

#### Scenario: Same contract for both adapters

- **WHEN** the repository contract test suite is run against the in-memory adapter and against the durable adapter
- **THEN** both runs pass every assertion without test-specific branching

#### Scenario: Configuration selects the adapter

- **WHEN** the application starts with durable storage configured
- **THEN** the repositories in use are the durable ones, and no data is held only in process memory

### Requirement: Tenant isolation preserved in storage

Every stored record MUST be scoped to a tenant, and a read MUST NOT return another tenant's records. The tenant MUST be derived from the caller's credential, never from a request parameter or stored client-supplied value.

#### Scenario: Cross-tenant read returns not found

- **WHEN** tenant B requests a definition identifier that belongs to tenant A
- **THEN** the response is not-found and does not disclose tenant A's content

#### Scenario: Listing is tenant scoped

- **WHEN** tenant A and tenant B each create definitions and then list them
- **THEN** each tenant sees only its own definitions

### Requirement: Version immutability preserved in storage

A stored version MUST NOT be altered or deleted once written. Appending a new version MUST leave every earlier version's content unchanged.

#### Scenario: Earlier version unchanged after append

- **WHEN** version 2 is appended to a definition
- **THEN** reading version 1 returns exactly the instruction it had before the append

### Requirement: Event order preserved in storage

Events recorded for a session MUST be returned in the order they were recorded, with a stable per-session sequence that does not reset across restarts.

#### Scenario: Order stable across restart

- **WHEN** events are recorded, the process restarts, and more events are recorded
- **THEN** reading the session returns the earlier events first, followed by the later ones, with strictly increasing sequence numbers

### Requirement: Schema is versioned by migrations

The database schema MUST be created and evolved only through versioned migration scripts, so that an existing deployment can be upgraded without manual steps and without losing data.

#### Scenario: Migrations apply on startup

- **WHEN** the application starts against an empty database
- **THEN** the schema is created by the migrations and the application becomes ready

#### Scenario: Re-running migrations is safe

- **WHEN** the application starts against a database that already has the current schema
- **THEN** no migration is re-applied and no data is modified
