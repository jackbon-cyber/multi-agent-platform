# console-session-debugging Specification

## Purpose
Lets a developer open a session against a specific agent version, send turns, read the event stream, and terminate the session from the console, so a conversation can be debugged without curl.

## Requirements

### Requirement: Session creation from the console

The developer MUST be able to pick a definition and a version and create a session, and the console MUST show which version the session is bound to.

#### Scenario: Creating a session

- **WHEN** the developer selects a definition and an existing version and confirms
- **THEN** the console creates the session and displays its identifier and bound version

#### Scenario: Unknown version

- **WHEN** the selected version does not exist
- **THEN** the console shows a not-found message and no session is created

### Requirement: Sending a turn

The developer MUST be able to send a message and see the reply, and MUST NOT be able to send an empty message.

#### Scenario: Successful turn

- **WHEN** the developer sends a non-empty message
- **THEN** the console shows the assistant reply for that turn

#### Scenario: Empty message

- **WHEN** the developer tries to send an empty or whitespace-only message
- **THEN** the send action is disabled or rejected with a field error, and no request is sent

#### Scenario: Busy session

- **WHEN** the backend reports that another turn is running in this session
- **THEN** the console shows a busy message and does not pretend the turn succeeded

### Requirement: Event stream display

The console MUST display the session events in order, preserving the sequence the backend recorded.

#### Scenario: Ordered events

- **GIVEN** a session has run turns
- **WHEN** the developer opens the event view
- **THEN** events appear ordered by their sequence number and each shows its type and content

#### Scenario: Terminated session

- **GIVEN** the session has been terminated
- **WHEN** the developer views it
- **THEN** the console shows the terminated state and prevents sending further turns

### Requirement: Session termination

The developer MUST be able to terminate a session, and repeating the action MUST not produce an error.

#### Scenario: Terminate

- **WHEN** the developer terminates an active session
- **THEN** the console shows the terminated state

#### Scenario: Terminate twice

- **WHEN** the developer terminates an already terminated session
- **THEN** the console shows the terminated state without an error
