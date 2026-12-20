# console-agent-management Specification

## Purpose
Lets a developer browse and manage agent definitions from a web console: see what exists, create one, and inspect or extend its immutable versions without hand-writing HTTP calls.

## Requirements

### Requirement: Agent list

The console MUST show the agent definitions of the current tenant, and MUST handle pagination instead of silently showing only the first page.

#### Scenario: Listing agents

- **WHEN** the developer opens the agent management page and the tenant has definitions
- **THEN** the console shows each definition's name, description and creation time
- **THEN** when more pages exist, the developer can load the next page and previously shown items are not duplicated

#### Scenario: Empty tenant

- **WHEN** the tenant has no definitions
- **THEN** the console shows an explicit empty state rather than a blank area or an error

### Requirement: Agent creation

The developer MUST be able to create a definition with a name and an instruction, and the console MUST reflect the newly created definition without a manual refresh.

#### Scenario: Successful creation

- **WHEN** the developer submits a non-empty name and instruction
- **THEN** the console sends the request, shows the created definition including its version 1, and the list contains it

#### Scenario: Duplicate name

- **WHEN** the backend answers that the name already exists in the tenant
- **THEN** the console shows a readable message for that error code and keeps the form input so the developer can rename

#### Scenario: Client-side validation

- **WHEN** the developer submits a blank name or blank instruction
- **THEN** the console prevents the request and marks the offending field

### Requirement: Agent version inspection and extension

The developer MUST be able to read a specific version and append a new one, and the console MUST make clear that old versions are immutable.

#### Scenario: Reading a version

- **WHEN** the developer selects a definition and a version number
- **THEN** the console shows that version's instruction and creation time

#### Scenario: Appending a version

- **WHEN** the developer submits a new instruction for an existing definition
- **THEN** the console shows the new version number and the previous versions still display their original instructions

#### Scenario: Unknown version

- **WHEN** the requested version does not exist
- **THEN** the console shows a not-found message instead of an empty panel
