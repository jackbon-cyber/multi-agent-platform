# agent-registry Specification

## Purpose
Lets a developer register an agent definition inside a tenant, evolve it into immutable versions, and read back any specific version. It is the entry point every other capability depends on: sessions and releases always bind to a concrete version, never to "latest".

## Requirements

### Requirement: Agent definition creation

A developer MUST be able to create an agent definition scoped to their tenant. The definition carries a human-readable name, an instruction text, and an optional description.

#### Scenario: Create a definition successfully

- **WHEN** a developer with a valid credential posts a definition with name `code-reviewer` and a non-empty instruction
- **THEN** the system creates the definition under that developer's tenant and returns its identifier, name, and creation timestamp
- **THEN** the first version of the definition is created automatically with version number `1`

#### Scenario: Reject a blank name

- **WHEN** a developer posts a definition whose name is empty or whitespace only
- **THEN** the system rejects the request with a validation error code and does not persist anything

#### Scenario: Reject a duplicate name in the same tenant

- **WHEN** a developer posts a definition whose name already exists in their tenant
- **THEN** the system rejects the request with a conflict error code
- **THEN** the existing definition is left unchanged

### Requirement: Agent version immutability

Every change to a definition MUST produce a new immutable version. A version, once created, MUST NOT be altered or deleted.

#### Scenario: Publishing a new version

- **WHEN** a developer updates the instruction of an existing definition
- **THEN** the system creates version `2` with the new instruction
- **THEN** version `1` still returns its original instruction when read

#### Scenario: Reading a specific version

- **WHEN** a developer requests version `1` of a definition that currently has version `3`
- **THEN** the system returns version `1` content, not the latest

#### Scenario: Rejecting an unknown version

- **WHEN** a developer requests a version number that does not exist for that definition
- **THEN** the system returns a not-found error code

### Requirement: Tenant isolation for agent definitions

Agent definitions MUST be visible only inside the tenant that owns them. The tenant MUST be derived from the caller's credential by the server, and a client-supplied tenant value MUST NOT be trusted.

#### Scenario: Cross-tenant read is denied

- **GIVEN** tenant A owns definition `X` and tenant B has its own credential
- **WHEN** a caller authenticated as tenant B requests definition `X` by its identifier
- **THEN** the system returns a not-found error code and no part of `X` content
- **THEN** `X` remains readable by tenant A

#### Scenario: Client-supplied tenant header is ignored

- **WHEN** a caller authenticated as tenant B sends a request with a header claiming tenant A
- **THEN** the system resolves the tenant as B and applies B's visibility rules

### Requirement: Agent definition listing

A developer MUST be able to list the definitions in their tenant with pagination.

#### Scenario: Paged listing

- **GIVEN** the tenant has 25 definitions
- **WHEN** a developer lists with page size 10
- **THEN** the response contains 10 items and a cursor for the next page
- **THEN** following the cursor until exhausted yields exactly 25 distinct definitions

#### Scenario: Listing never crosses tenants

- **GIVEN** tenant A has 3 definitions and tenant B has 4
- **WHEN** a caller authenticated as tenant B lists definitions
- **THEN** the result contains exactly B's 4 definitions
