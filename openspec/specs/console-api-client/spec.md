# console-api-client Specification

## Purpose
Provides one typed access layer between the console and the backend, so every page handles credentials, the error envelope, and response types the same way instead of re-inventing them.

## Requirements

### Requirement: Credential injection

Every API call MUST carry the configured API key, and the key MUST NOT be hard-coded in source files that get committed with a real secret.

#### Scenario: Key is attached

- **WHEN** any page calls the backend
- **THEN** the request carries the API key header expected by the backend

#### Scenario: Key is configurable

- **WHEN** the deployment changes the key
- **THEN** the value comes from configuration or the developer's saved input, not from a source edit

### Requirement: Error envelope parsing

The client MUST turn the backend's error envelope into a typed error carrying the code, message and request identifier, and pages MUST be able to render all three.

#### Scenario: Known backend error

- **WHEN** the backend responds with a documented error code
- **THEN** the client surfaces that code, message and request identifier to the page

#### Scenario: Unexpected failure

- **WHEN** the response is not a documented envelope, for example a proxy HTML page or a network failure
- **THEN** the client produces a generic error that still carries the HTTP status or the network failure reason, and the page does not crash

### Requirement: Typed request and response contracts

The client MUST declare types for every endpoint it consumes, mirroring the published OpenAPI contract.

#### Scenario: Type matches contract

- **WHEN** the backend changes a field name
- **THEN** the type declaration and the code consuming it fail to compile or the tests fail, rather than silently reading `undefined`

#### Scenario: No ad-hoc fetch in pages

- **WHEN** a page needs data
- **THEN** it goes through the client, and no page issues a raw request of its own
