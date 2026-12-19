# EnerOS API and Interface Specification

## 1. Introduction

### 1.1 Purpose

This document defines the interface boundaries for EnerOS communication between UI, Backend, Edge, and field devices.

It specifies required operations, message concepts, states, error handling, and ownership boundaries without inventing final endpoint paths or transport technologies.

### 1.2 Related Documents

- [EnerOS Software Requirements Specification](eneros-software-requirements-specification.md)
- [EnerOS System Architecture Document](eneros-system-architecture-document.md)
- [EnerOS Detailed Design Document](eneros-detailed-design-document.md)
- [EnerOS Data and Telemetry Specification](eneros-data-and-telemetry-specification.md)
- [EnerOS Security and Access Control Plan](eneros-security-and-access-control-plan.md)
- [EnerOS Test and Acceptance Plan](eneros-test-and-acceptance-plan.md)

## 2. Interface Scope

EnerOS interfaces are divided into:

- Field-device interfaces.
- Edge-to-Backend interfaces.
- UI-to-Backend interfaces.
- Backend service interfaces.
- External integration interfaces, which are deferred unless required for the MVP.

## 3. Interface Principles

- The UI shall not access field devices directly.
- Backend shall mediate remote configuration and control.
- Edge shall validate and locally enforce all field commands.
- Field protocols shall remain isolated behind Bridge and Device Components.
- Live and historical telemetry shall preserve stable identifiers and timestamps.
- Configuration updates shall return explicit application or rejection state.
- Offline data shall retain original measurement timestamps.
- Interfaces shall distinguish invalid, stale, unavailable, and communication-failed values.

## 4. System Interface Diagram

```text
Browser / Mobile UI
        |
     UI API
        |
 EnerOS Backend
        |
 Edge Transport
        |
 EnerOS Edge
        |
 Field-Device Bridges
        |
 Physical Assets
```

## 5. Field-Device Interfaces

### 5.1 Supported Protocols

The MVP interface layer shall support protocols required by selected core hardware:

- Modbus TCP.
- Modbus RTU.
- SunSpec.
- CAN.
- Applicable vendor APIs.

### 5.2 Bridge Interface

Each Bridge shall expose:

- Configuration state.
- Connection state.
- Read and write operation.
- Timeout and retry state.
- Protocol-specific address or device identifier.
- Communication diagnostics.

### 5.3 Device Interface

Each Device Component shall expose:

- Readable telemetry Channels.
- Writable setpoint Channels.
- Device communication state.
- Asset status and fault state.
- Model and firmware metadata where available.

### 5.4 Field-Device Read Operation

A field read operation shall return:

- Source identifier.
- Raw or decoded value.
- Unit or scaling context.
- Timestamp.
- Read success or failure state.

### 5.5 Field-Device Write Operation

A field write operation shall receive:

- Target Device Component.
- Target Channel or setpoint.
- Normalized value.
- Source authorization context.
- Hardware limit context.

A successful write shall return:

- Accepted setpoint.
- Effective value.
- Write confirmation or readback state.
- Timestamp.

A rejected write shall return:

- Rejection reason.
- Applicable hardware limit.
- Controller or component state.
- Timestamp.

## 6. Edge-to-Backend Interface

### 6.1 Connection Operation

The Edge connection operation shall identify:

- Edge ID.
- Site ID.
- Edge software state.
- Available Components.
- Connection status.
- Authentication identity.

### 6.2 Telemetry Operation

The Edge shall send live telemetry records containing:

- Site ID.
- Edge ID.
- Component ID.
- Channel name.
- Measurement timestamp.
- Collection timestamp.
- Value.
- Unit.
- Quality state.
- Communication state.

### 6.3 Buffered Telemetry Operation

Buffered telemetry operations shall:

- Send records in chronological order.
- Preserve original timestamps.
- Include replay or sequence metadata.
- Return accepted record or sequence acknowledgement.
- Preserve unacknowledged records locally.

### 6.4 Configuration Operation

Backend shall deliver configuration operations containing:

- Configuration version.
- Target site and Edge.
- Configuration payload or reference.
- Requested activation state.
- Issue or change timestamp.

Edge shall return:

- Received state.
- Validation state.
- Activation or rejection state.
- Applied configuration version.
- Rejection reason where applicable.

### 6.5 State Operation

Edge shall report:

- Online/offline state.
- Local control state.
- Device communication state.
- Controller state.
- Scheduler state.
- Buffer warning or replay state.
- Persistent fault state.

### 6.6 Edge-to-Backend Error Handling

The transport shall distinguish:

- Authentication failure.
- Unknown site or Edge.
- Invalid telemetry record.
- Invalid configuration.
- Storage acknowledgement failure.
- Reconnection failure.
- Replay failure.

## 7. UI-to-Backend Interface

### 7.1 Site Operations

The UI service shall support operations to:

- List accessible sites.
- Retrieve site summary.
- Retrieve site online state.
- Retrieve active asset and Component state.
- Retrieve configuration metadata.

### 7.2 Live Telemetry Operation

The UI shall retrieve live state containing:

- Latest Channel values.
- Latest timestamps.
- Value unit.
- Quality state.
- Communication state.
- Edge and site state.

### 7.3 Historical Telemetry Operation

The UI shall request historical values using:

- Site ID.
- Edge ID.
- Component ID.
- Channel name.
- Start timestamp.
- End timestamp.
- Optional aggregation or sampling parameters.

The response shall contain:

- Original timestamps.
- Values.
- Unit.
- Quality metadata.
- Missing or communication-gap state.

### 7.4 Alarm Operations

The UI shall support:

- Alarm listing.
- Alarm detail retrieval.
- Active alarm status.
- Alarm acknowledgement where implemented.
- Alarm site and timestamp context.

### 7.5 Configuration Operations

The UI shall support authorized operations to:

- View active configuration metadata.
- Submit operating mode updates.
- Submit supported setpoints.
- Submit Time-of-Use schedules.
- Export a configuration snapshot.
- View Edge application or rejection state.

## 8. Command Interface

### 8.1 Command Request

A command request shall contain:

- Command ID.
- Actor ID or authenticated system identity.
- Target site.
- Target Edge.
- Target Component.
- Target Channel or operating mode.
- Requested value or mode.
- Requested timestamp.
- Configuration version, where relevant.

### 8.2 Command Validation

Backend shall validate:

- Authentication.
- Authorization.
- Site and Edge scope.
- Target existence.
- Component writability.
- Command type support.
- Current configuration state.

### 8.3 Edge Validation

Edge shall validate:

- Configuration dependencies.
- Controller state.
- Hardware limits.
- Required telemetry validity.
- Scheduler and priority state.
- Device communication state.

### 8.4 Command Response

A command response shall include:

- Command ID.
- Accepted or rejected state.
- Effective value or mode.
- Rejection reason.
- Edge state.
- Timestamp.

### 8.5 Command States

Commands shall use explicit states:

- `PENDING`: Sent but not acknowledged.
- `VALIDATED`: Backend accepted and delivered.
- `APPLIED`: Edge applied the requested command.
- `REJECTED`: Edge or Backend rejected the command.
- `LIMITED`: Edge applied an allowed hardware-boundary value rather than the requested value.
- `EXPIRED`: The command is no longer valid.
- `OFFLINE`: Edge could not acknowledge due to loss of connectivity.

## 9. Configuration Interface

### 9.1 Configuration Package

A configuration package shall identify:

- Site.
- Edge.
- Configuration version.
- Asset inventory.
- Bridge definitions.
- Device mappings.
- Channel mappings.
- Controller configuration.
- Scheduler priority.
- Hardware boundaries.
- Schedule configuration.
- Export metadata.

### 9.2 Configuration Update States

- `PENDING_VALIDATION`
- `VALID`
- `INVALID`
- `DELIVERED`
- `ACTIVATING`
- `ACTIVE`
- `REJECTED`
- `SUPERSEDED`

### 9.3 Configuration Snapshot

A configuration snapshot shall:

- Use a stable version identifier.
- Include applied site configuration.
- Exclude credentials or protected secrets where possible.
- Record export timestamp.
- Support controlled restore.

## 10. Alarm and Event Interface

### 10.1 Alarm Record

An alarm record shall contain:

- Alarm ID.
- Site and Edge.
- Component or Channel.
- Alarm type.
- Severity.
- Active or resolved state.
- Trigger timestamp.
- Resolution timestamp.
- Diagnostic context.

### 10.2 Alarm Types

The MVP shall support interface records for:

- Communication failure.
- Threshold breach.
- Site offline.
- Controller fault or conflict.
- Telemetry stale or invalid.
- Local buffer warning.
- Persistent hardware or service fault.

Alarm notification channels and recipient routing shall be configurable.

## 11. Authentication and Authorization Interface

### 11.1 UI Authentication

The UI shall submit authentication credentials or a recognized identity to Backend.

Backend shall return:

- Authenticated state.
- Session or access context.
- Authorized site scope.
- Authorized roles.
- Session expiry or refresh requirement.

### 11.2 Authorization Check

Before command or configuration operations, Backend shall return or enforce:

- Allowed or denied state.
- Required role or permission.
- Target site scope.
- Rejection reason.

### 11.3 Edge Identity

The Edge-to-Backend interface shall verify:

- Edge ID.
- Registered credential or certificate.
- Target site association.
- Revocation or expired identity state.

## 12. Error Handling

### 12.1 Standard Error Categories

| Category | Description |
|---|---|
| Authentication | Identity could not be established or has expired. |
| Authorization | Identity lacks permission for the operation. |
| Validation | Request or configuration is malformed or incomplete. |
| Not Found | Target site, Edge, Component, or Channel does not exist. |
| Communication | Field device or WAN communication failed. |
| Hardware Limit | Requested value exceeds a configured limit. |
| Conflict | Scheduler or Controller state prevents the operation. |
| Offline | Target Edge cannot currently acknowledge the request. |
| Storage | Backend or local buffer storage failed. |
| Internal | Unexpected system processing failure. |

### 12.2 Error Response Fields

Interface error responses shall contain:

- Error category.
- Stable error code.
- Human-readable reason.
- Target identifier.
- Timestamp.
- Request or command ID.
- Safe next action where applicable.

## 13. Data Formatting

### 13.1 Timestamp Format

EnerOS interfaces shall use an unambiguous timestamp representation consistent with system configuration.

The backend shall preserve timezone context or use UTC with explicit conversion in UI presentation.

### 13.2 Numeric Values

Numeric values shall:

- Use the standardized EnerOS unit.
- Preserve source precision according to configuration.
- Apply sign and scaling before interface delivery.
- Be marked invalid or unavailable instead of returning misleading sentinel values.

### 13.3 Boolean and State Values

State values shall use explicit enumerations rather than implementation-dependent strings.

## 14. Idempotency and Duplicate Handling

Configuration and command operations shall use stable command or request identifiers.

Backend and Edge shall:

- Reject or safely recognize duplicate commands.
- Avoid repeated field writes for acknowledged operations where possible.
- Preserve the original command result for duplicate lookup.
- Prevent replayed telemetry from creating unintended duplicate records.

## 15. Offline Interface Behavior

When WAN is unavailable:

- UI configuration requests cannot be acknowledged until reconnection.
- Edge continues local control using stored configuration.
- Edge continues collecting telemetry and buffering records.
- Backend marks the site offline.
- Replayed commands and telemetry shall retain original timestamps and identifiers.

Offline behavior shall not allow stale UI state to appear as live telemetry.

## 16. Interface Versioning

EnerOS interfaces shall include or support version identification.

Versioning shall:

- Prevent incompatible Edge and Backend deployments from silently exchanging invalid data.
- Be documented for configuration and telemetry formats.
- Support backward-compatible migration where possible.
- Record an interface or software version in diagnostics.

## 17. Interface Security

Interfaces shall:

- Authenticate UI users.
- Authenticate Backend and Edge identities.
- Restrict commands and configuration to authorized roles.
- Encrypt transport according to deployment implementation.
- Prevent direct UI field writes.
- Avoid exposing credentials or secrets in responses.
- Log significant configuration and control operations.

## 18. Interface Test Cases

| Interface Test | Expected Result |
|---|---|
| Read live Channel | UI receives value, timestamp, unit, and quality. |
| Read historical Channel | Backend returns records for the requested period. |
| Submit authorized setpoint | Command reaches Edge and returns applied state. |
| Submit unauthorized setpoint | Backend rejects the command. |
| Submit limit-exceeding setpoint | Edge returns limited or rejected state. |
| Push buffered telemetry | Backend acknowledges replayed records. |
| Disconnect WAN | UI shows offline state and Edge continues locally. |
| Submit invalid configuration | Edge rejects with validation reason. |
| Replay duplicate telemetry | No unintended duplicate historical record is created. |
| Trigger communication alarm | Alarm response contains site, timestamp, and diagnostic context. |

## 19. Traceability

| Interface Area | SRS Requirements |
|---|---|
| Field-device interface | FR-01 to FR-16 |
| Telemetry interface | FR-17 to FR-22 |
| Control interface | FR-23 to FR-37 |
| Offline transport | FR-38 to FR-44 |
| Backend interface | FR-45 to FR-51 |
| UI interface | FR-52 to FR-60 |
| Configuration interface | FR-61 to FR-67 |
| Security and reliability | NFR-01 to NFR-18 |

## 20. Open Interface Decisions

The following interface decisions shall be completed during implementation:

- HTTP, WebSocket, message queue, or other transport selection.
- Exact API endpoint or service method names.
- Authentication and session protocol.
- API schema and serialization format.
- Edge-to-Backend protocol.
- Configuration payload format.
- API pagination and sampling format.
- Alarm notification mechanism.
- Interface version format.

## 21. Interface Summary

EnerOS interfaces shall separate field protocols, local Edge control, Backend aggregation and authorization, and UI presentation.

The API contract shall preserve identifiers, timestamps, units, quality, command state, acknowledgement, offline behavior, and security boundaries. Exact endpoint names and technologies shall be selected during implementation.
