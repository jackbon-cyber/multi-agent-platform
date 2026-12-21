# platform-api-contract Specification

## Purpose
Defines the shared conventions every HTTP endpoint in the product follows, so a client can handle success and failure uniformly: one error envelope, stable error codes, a correlation identifier, pagination, and documented idempotency.

## Requirements

### Requirement: Uniform error envelope

Every failed request MUST return a single error envelope shape containing a stable machine-readable code, a human-readable message, and the request correlation identifier. The shape MUST be identical across all endpoints.

#### Scenario: Validation failure

- **WHEN** a client sends a request with an invalid field
- **THEN** the response contains a code identifying a validation failure, a message naming the offending field, and the request identifier
- **THEN** the response uses a client-error HTTP status

#### Scenario: Unknown resource

- **WHEN** a client requests a resource identifier that does not exist in its tenant
- **THEN** the response contains a not-found code and the request identifier
- **THEN** the body reveals nothing about whether the resource exists in another tenant

#### Scenario: Internal failure

- **GIVEN** an unexpected exception occurs while handling a request
- **WHEN** the client receives the response
- **THEN** the body contains an internal-error code and the request identifier
- **THEN** the body contains no stack trace, class name, or SQL fragment

### Requirement: Stable error codes

Error codes MUST be a fixed, documented set. The same condition MUST always map to the same code, and codes MUST NOT be reused for different conditions.

#### Scenario: Same condition, same code

- **WHEN** two different endpoints both reject a blank required field
- **THEN** both responses carry the same validation error code

#### Scenario: Codes are not free text

- **WHEN** any error response is produced
- **THEN** its code comes from the documented set rather than an exception message

### Requirement: Disabled capability signalling

When an optional capability is not enabled in the deployment, the system MUST report that explicitly instead of failing generically.

#### Scenario: Optional capability not enabled

- **GIVEN** the deployment has no optional semantic-context plugin configured
- **WHEN** a client calls an endpoint that depends on it
- **THEN** the response carries a dedicated "not enabled" error code
- **THEN** the response is not an internal error and the failure is not a null dereference

### Requirement: Pagination convention

List endpoints MUST use one consistent pagination convention with an explicit page size and an opaque cursor.

#### Scenario: Page size is bounded

- **WHEN** a client requests a page size above the documented maximum
- **THEN** the system either rejects it with a validation code or clamps it to the maximum, and the behavior is documented
- **THEN** the response never contains more items than the documented maximum

#### Scenario: Invalid cursor

- **WHEN** a client supplies a malformed or foreign cursor
- **THEN** the system rejects it with a validation code rather than returning arbitrary results

### Requirement: Idempotent creation

Creation endpoints that accept a client-supplied idempotency key MUST NOT create duplicates when the same request is retried.

#### Scenario: Retried creation

- **WHEN** a client sends the same create request twice with the same idempotency key
- **THEN** exactly one resource exists and the second response refers to the same resource identifier as the first

#### Scenario: Same key, different payload

- **WHEN** a client reuses an idempotency key with a different payload
- **THEN** the system rejects the request with a conflict code instead of silently overwriting
