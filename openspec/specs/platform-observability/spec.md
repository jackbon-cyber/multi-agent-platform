# platform-observability Specification

## Purpose
Gives operators and developers a machine-readable view of whether the platform is alive, whether it can serve traffic, and what it has been doing. It also gives every request a correlation identifier so a failure can be traced end to end.

## Requirements

### Requirement: Liveness endpoint

The system MUST expose a liveness endpoint that reports the process itself is running, independent of downstream dependencies.

#### Scenario: Process is up

- **WHEN** a client calls the liveness endpoint
- **THEN** the system responds with a success status even if downstream dependencies are unavailable

### Requirement: Readiness endpoint

The system MUST expose a readiness endpoint that reports whether it can serve traffic, and it MUST reflect downstream dependency state.

#### Scenario: All dependencies healthy

- **WHEN** a client calls the readiness endpoint and all required dependencies are reachable
- **THEN** the system responds with a success status

#### Scenario: A dependency is down

- **GIVEN** a required dependency is unreachable
- **WHEN** a client calls the readiness endpoint
- **THEN** the system responds with a non-success status and names the unavailable dependency in the body
- **THEN** the liveness endpoint still responds successfully

### Requirement: Metrics endpoint

The system MUST expose metrics in a machine-parseable text format, covering at minimum request counts and latency by route and outcome.

#### Scenario: Metrics after traffic

- **GIVEN** several requests have been served, including at least one failure
- **WHEN** a client reads the metrics endpoint
- **THEN** the output contains per-route request counts and latency observations, and the failure is counted under an error outcome
- **THEN** the output is valid for a standard text-based scrape format

#### Scenario: Label cardinality is bounded

- **WHEN** requests arrive with many distinct user-supplied values such as agent names
- **THEN** those values do not appear as metric labels, so the number of distinct label combinations stays bounded

### Requirement: Request correlation identifier

Every response MUST carry a correlation identifier, and it MUST be logged with any error produced while handling that request.

#### Scenario: Client supplies an identifier

- **WHEN** a client sends a request with a correlation identifier
- **THEN** the response echoes the same identifier

#### Scenario: Server generates an identifier

- **WHEN** a client sends a request without a correlation identifier
- **THEN** the system generates one and returns it in the response

#### Scenario: Identifier appears in error output

- **WHEN** a request fails
- **THEN** the error response body contains the same correlation identifier that the response header carries
