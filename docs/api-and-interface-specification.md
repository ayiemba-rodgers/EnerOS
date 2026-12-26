# EnerOS API and Interface Specification
 
## 1. Introduction
 
### 1.1 Purpose
 
This document defines the interface boundaries for EnerOS communication between UI, Backend, Edge, and field devices in the modular energy operating system.
 
It specifies required operations, message concepts, states, error handling, and ownership boundaries without inventing final endpoint paths or transport technologies.
 
### 1.2 Related Documents
 
- [EnerOS Problem Statement](problem-statement.md)
- [EnerOS Product Concept](product-concept.md)
- [EnerOS Software Requirements Specification](software-requirements-specification.md)
- [EnerOS System Architecture Document](system-architecture-document.md)
- [EnerOS Detailed Design Document](detailed-design-document.md)
- [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md)
- [EnerOS Security and Access Control Plan](security-and-access-control-plan.md)
- [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md)
 
## 2. Interface Scope
 
EnerOS interfaces are divided into:
 
- Field-device interfaces.
- Edge-to-Backend interfaces.
- UI-to-Backend interfaces.
- Backend service interfaces.
- External integration interfaces, which are deferred unless required for the MVP.
 
### 2.1 Operating-System Services and Interface Areas
 
The table maps each operating-system service to the interface areas of this specification that support it. It adds no new requirements.
 
| Operating system service | EnerOS interface area | Section |
|---|---|---|
| Device drivers and hardware abstraction | Bridge and Device Component interfaces, and field read and write operations | 5 |
| Process scheduler | Command validation and states, with one effective setpoint per controlled channel per control cycle, and the Conflict error category | 8, 12 |
| Memory and resource protection | Edge validation, hardware-limit rejection, and invalid, stale, and unavailable value handling | 3, 5.5, 8.3, 13.2 |
| Persistent storage and recovery | Buffered telemetry, configuration packages and snapshots, duplicate handling, and offline interface behavior | 6.3, 9, 14, 15 |
| System interfaces | Edge-to-Backend, UI-to-Backend, authentication and authorization, error handling, and interface security | 6, 7, 11, 12, 17 |
| Applications | Operating mode, setpoint and Time-of-Use schedule submission, and alarm operations | 7.4, 7.5, 8, 10 |
 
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
- Sequence or replay identifier, where required.
 
The Backend storage timestamp is added by the Backend when it stores or accepts the record. It is not sent by the Edge. The record structure shall follow the [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md).
 
### 6.3 Buffered Telemetry Operation
 
Buffered telemetry operations shall:
 
- Send records in chronological order.
- Preserve original timestamps.
- Include the buffer interval and sequence identifier.
- Return an acknowledgement for each record or sequence only after the Backend has stored it.
- Preserve unacknowledged records locally and send them again.
- Store a record that is sent again only once, and acknowledge it again.
- Acknowledge, without storing it, a record for a Channel and interval that already has a stored record or live values.
- Run alongside live telemetry, alarms and events, and command traffic without delaying them, within a replay rate limit configurable per site.
 
After a restore, the Backend shall send each Edge a resend request with the Site ID, the Edge ID, and the time the restored backup started. The Edge shall confirm the request and send again every kept record acknowledged at or after that time. The Backend shall hold the request for an offline Edge until it reconnects.
 
If the buffer overflow rule deleted unacknowledged records, or the Edge no longer holds records covered by a resend request, the Edge shall report each lost time range after reconnection. The report shall contain:
 
- Site ID and Edge ID.
- Start and end measurement timestamps of the deleted records.
- Reason for the loss.
 
The Edge shall keep the report until the Backend acknowledges it. The Backend shall store it, so historical charts show the range as a gap.
 
### 6.4 Configuration Operation
 
Backend shall deliver configuration operations containing:
 
- Update ID.
- Configuration version.
- Configuration version the update is based on.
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
- For an outdated update, the changes made since the version it is based on.
 
Edge shall apply an operation as a whole or not at all. If it receives the same update ID again, it shall return the original result and not apply the update twice. It shall refuse a remote configuration change that names no version it is based on.
 
Updates for an offline site may wait in the Backend and be delivered after reconnection. Edge shall reject an update based on a configuration version that is no longer active, and return the state `SUPERSEDED` with the active version.
 
After each reconnection, and after each change made on site or by the software itself, Edge shall report its active configuration version and configuration, without secrets. Backend shall not deliver waiting updates until it has received the report that follows a reconnection.
 
The [EnerOS Detailed Design Document](detailed-design-document.md), Section 11.4, defines the conflict rule.
 
### 6.5 State Operation
 
Edge shall report:
 
- Online/offline state.
- Local control state.
- Device communication state.
- Controller state.
- Scheduler state.
- Safe state of each controlled asset, with the entry ID, user, time, and place of the request.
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
- Timezone, where the request uses calendar dates or totals.
- Optional aggregation or sampling parameters.
 
The response shall contain:
 
- Original timestamps.
- Values.
- Unit.
- Quality metadata.
- Missing or communication-gap state.
 
The UI shall request a telemetry history export using:
 
- Site and Edge ID.
- Start date and end date.
- Timezone, with the site timezone as the default.
 
The MVP shall use the OpenEMS request `queryHistoricTimeseriesExportXlxs`. The Backend shall check that the site is assigned to the user, then return the Excel file. The [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md), Section 16.1, defines the content and accepted limits.
 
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
- Expiry timestamp.
- End timestamp, for setpoints.
- Configuration version, where relevant.
 
The expiry timestamp is the latest time at which Edge may accept the command. The default is 60 seconds after the requested timestamp, configurable per site. The end timestamp is when an applied setpoint stops and the Channel returns to local schedules and Controllers.
 
### 8.2 Command Validation
 
Backend shall validate:
 
- Authentication.
- Authorization.
- Site and Edge scope.
- Target existence.
- Component writability.
- Command type support.
- Current configuration state.
- Expiry timestamp, and end timestamp for setpoints.
- Site online state.
 
Backend shall refuse a command for a site known to be offline, using the Offline error category. It shall not queue commands.
 
### 8.3 Edge Validation
 
Edge shall validate:
 
- Expiry timestamp, against a synchronized Edge clock.
- End timestamp, for setpoints.
- Configuration dependencies.
- Controller state.
- Hardware limits.
- Required telemetry validity.
- Scheduler and priority state.
- Device communication state.
 
Each controlled Channel shall have exactly one effective setpoint per control cycle. A command accepted by the Edge is a request to the Scheduler, not a direct field write. Where Scheduler or Controller state prevents the command, the response shall use the Conflict error category.
 
Edge shall reject a command that has expired, using the Expired error category. If the Edge clock is not synchronized, Edge shall reject the command, using the Validation error category. A request to enter the safe state is the only exception, as defined in Section 8.6.
 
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
 
- `PENDING`: Backend sent the command and has no reply from Edge yet.
- `VALIDATED`: Edge accepted the command but has not applied it yet.
- `APPLIED`: Edge applied the requested command.
- `REJECTED`: Edge or Backend rejected the command.
- `LIMITED`: Edge applied an allowed hardware-boundary value rather than the requested value.
- `EXPIRED`: The command reached its expiry timestamp before Edge accepted it.
- `UNKNOWN`: The connection was lost before Edge reported the result.
- `ENDED`: An applied or limited setpoint reached its end timestamp and Edge returned the Channel to local control, a newer remote setpoint for the same Channel replaced it, its asset entered the safe state, or Edge restarted.
 
After reconnection, Edge shall report the actual result of each command shown as `UNKNOWN`. If Edge has no record of the command, Backend shall set it to `EXPIRED`.
 
`UNKNOWN` describes one command. It is separate from the online or offline state of the site.
 
Only these transitions are allowed:
 
```text
Backend check
  -> PENDING     Backend sent the command
  -> REJECTED    Backend refused the command, and nothing was sent
 
PENDING
  -> VALIDATED   Edge accepted the command
  -> REJECTED    Edge refused the command
  -> EXPIRED     The expiry timestamp passed before Edge accepted the command
  -> UNKNOWN     The connection was lost before Edge replied
 
VALIDATED
  -> APPLIED     Edge applied the requested value or mode
  -> LIMITED     Edge applied an allowed hardware-boundary value
  -> REJECTED    Scheduler or Controller state prevented the command
  -> UNKNOWN     The connection was lost before Edge reported the result
 
UNKNOWN
  -> APPLIED, LIMITED, REJECTED, EXPIRED, or ENDED
                 Actual result after reconnection
 
APPLIED or LIMITED
  -> ENDED       A setpoint reached its end timestamp, was replaced by a
                 newer one, its asset entered the safe state, or Edge restarted
```
 
`REJECTED`, `EXPIRED`, and `ENDED` are final. `APPLIED` and `LIMITED` are final for operating mode changes. `APPLIED` is also final for safe state requests, which never use `LIMITED`.
 
A setpoint is replaced only when Edge applies the newer one, in full or limited. If the newer setpoint is rejected or expires, the active setpoint stays in effect until its own end timestamp. A replaced setpoint shall not resume when the newer one ends.
 
When a setpoint ends, Edge shall report the reason: end timestamp reached, replaced, safe state, or Edge restart.
 
Edge shall not restore a setpoint after a restart, even if its end timestamp has not passed.
 
### 8.6 Safe State Operation
 
The safe state is defined in the [EnerOS Detailed Design Document](detailed-design-document.md), Section 8.4. A safe state request shall contain the fields in Section 8.1, except those for a setpoint or operating mode, and:
 
- Action: enter or end.
- Target: one controlled asset, or all controlled assets of the site.
- Reason, required to end the safe state.
- Entry ID of each safe state to end.
 
Edge shall create an entry ID each time an asset enters the safe state.
 
A request sent through Backend is a command. Its expiry, validation, and states follow Sections 8.1 to 8.5, with these differences:
 
- It shall have no end timestamp.
- A request to enter shall not be refused because of stale telemetry, Controller state, or device communication state.
- If the Edge clock is not synchronized, Edge shall accept a request to enter without checking its expiry, and shall state this in the response. It shall reject a request to end.
- `APPLIED` for a request to enter means that automatic control has stopped. It does not mean that the safe condition is confirmed. The asset safe state reports that separately.
- A request to end shall be rejected with the Conflict category if the checks do not pass or the entry ID is no longer the active one.
- The response to a site request shall give the result for each asset. A request to end is `APPLIED` if at least one asset returned to automatic control, and `REJECTED` if none did.
 
Edge shall reject a setpoint or operating mode command for an asset in the safe state, using the Conflict category.
 
The local safe state page shall call the same Edge function without Backend. Its requests act at once, so they need no expiry timestamp and do not depend on a synchronized Edge clock. Edge shall authorize them as defined in the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md), Section 8.6. The page shall offer no other operation.
 
## 9. Configuration Interface
 
### 9.1 Configuration Package
 
A configuration package shall identify:
 
- Site.
- Edge.
- Site timezone.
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
 
- `PENDING_VALIDATION`: The update was submitted, and Backend has not finished validating it.
- `VALID`: Backend validated the update, and it waits for delivery.
- `INVALID`: Backend validation failed, and the update was not sent.
- `DELIVERED`: Edge received the update and has not finished its own checks.
- `ACTIVATING`: The update passed the Edge checks and is being applied.
- `ACTIVE`: Edge applied the update as a new configuration version.
- `REJECTED`: Edge refused the update or could not apply it, for any reason other than an outdated version.
- `SUPERSEDED`: The version the update is based on is no longer active. Edge did not apply the update, or undid it because of a delete made on site at the same time.
 
Only these transitions are allowed:
 
```text
PENDING_VALIDATION
  -> VALID         Backend validation passed
  -> INVALID       Backend validation failed
 
VALID
  -> DELIVERED     Edge received the update
 
DELIVERED
  -> ACTIVATING    The update passed the Edge checks
  -> REJECTED      Edge refused the update
  -> SUPERSEDED    The version it is based on is no longer active
 
ACTIVATING
  -> ACTIVE        Edge applied the update as a new version
  -> REJECTED      Edge could not apply the update, and the previous version stays active
  -> SUPERSEDED    A delete made on site at the same time was kept, and the update was undone
```
 
`INVALID`, `ACTIVE`, `REJECTED`, and `SUPERSEDED` are final. An update that was not applied shall not be sent again automatically.
 
These states describe an update, not the configuration of the site. An update stays `ACTIVE` after a later change replaces its version. The version currently in force is the active configuration version that Edge reports, as described in Section 6.4.
 
### 9.3 Configuration Snapshot
 
A configuration snapshot shall:
 
- Use a stable version identifier.
- Include applied site configuration.
- Never contain secrets, even encrypted.
- List the secrets the site needs by component and field name, without values.
- Record export timestamp.
- Support controlled restore, in which a component stays inactive until its secrets are entered.
 
An export that would reveal a secret shall be blocked and shall return the name of the field, not its value. Configuration reads shall never return a secret value.
 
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
- Safe condition not confirmed.
 
Alarm notification channels and recipient routing shall be configurable.
 
## 11. Authentication and Authorization Interface
 
### 11.1 UI Authentication
 
The UI shall send the user to Keycloak's own login page and shall not ask for a password itself. After the login, Keycloak returns the user to the UI with a short-lived login code. The UI shall pass this code to Backend, and Backend shall confirm the user's identity with Keycloak.
 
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
| Expired | The command reached its expiry timestamp before Edge accepted it. |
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
 
All timestamps in EnerOS interfaces shall be in UTC. Text timestamps shall use ISO 8601 with a `Z`, such as `2026-12-23T17:16:00Z`.
 
Where a request uses calendar dates or asks for daily, weekly, monthly, or yearly totals, it shall also name the timezone, such as `Africa/Nairobi`. The site timezone shall be the default.
 
The UI shall convert timestamps for display. The rules are defined in the [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md), Section 6.1.
 
### 13.2 Numeric Values
 
Numeric values shall:
 
- Use the unit of the Channel, such as W or Wh, as defined in the [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md), Section 8. The UI shall convert values for display.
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
- Prevent replayed telemetry from creating unintended duplicate records, using the rules in Section 14.3 of the [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md).
 
## 15. Offline Interface Behavior
 
When WAN is unavailable:
 
- UI configuration requests cannot be acknowledged until reconnection.
- Edge continues local control using stored configuration.
- Edge continues collecting telemetry and buffering records.
- Backend marks the site offline.
- Backend refuses new commands and does not queue them.
- The local safe state page stays available on site. Edge reports its requests after reconnection.
- Edge ends active remote setpoints at their end timestamps.
- Replayed telemetry shall retain original timestamps and identifiers.
- Commands shall never be replayed. Command results reported after reconnection shall retain original timestamps and identifiers.
 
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
 
Detailed security controls shall follow the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md).
 
## 18. Interface Test Cases
 
The table links each interface test to the corresponding test cases in the [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md).
 
| Interface Test | Expected Result | Test Plan Cases |
|---|---|---|
| Read live Channel | UI receives value, timestamp, unit, and quality. | TC-BACK-02, TC-BACK-07, TC-UI-01 |
| Read historical Channel | Backend returns records for the requested period. | TC-BACK-03, TC-UI-02 |
| Export telemetry history | Backend returns an Excel file for an assigned site and refuses an unassigned site. | TC-UI-10 |
| Submit authorized setpoint | Command reaches Edge and returns applied state. | TC-UI-04, TC-CH-05 |
| Submit unauthorized setpoint | Backend rejects the command. | TC-UI-05, TC-NFR-12 |
| Submit limit-exceeding setpoint | Edge returns limited or rejected state. | TC-CTRL-03, TC-NFR-14 |
| Deliver expired command | Edge returns expired state and writes nothing. | TC-CMD-02, TC-CMD-05 |
| Submit command to offline site | Backend refuses the command and does not deliver it later. | TC-CMD-03 |
| Reconnect with an unknown command result | Edge reports the original result and the command is not run again. | TC-CMD-04 |
| Reach setpoint end timestamp | Edge returns the Channel to local control. | TC-CMD-01, TC-CMD-06, TC-CMD-07 |
| Restart Edge while a setpoint is active | Edge does not restore the setpoint, and reports it as ended, with the reason. | TC-CMD-07 |
| Replace an active setpoint with a newer one | Edge applies the newer setpoint and reports the earlier one as ended, with the reason. | TC-CMD-11 |
| Enter and end the safe state, from the UI and from the local page | Edge stops and resumes automatic control of the selected assets only, and reports the state of each one. | TC-REC-06, TC-REC-07 |
| Deliver outdated configuration update | Edge rejects the update as superseded and returns the active version and the changes since. | TC-CMD-08 to TC-CMD-10 |
| Push buffered telemetry | Backend acknowledges replayed records after storing them. | TC-OFF-04, TC-OFF-10 to TC-OFF-12 |
| Request a resend after a Backend restore | Edge sends again the records acknowledged since the backup, and Backend stores each one once. | TC-REC-08 |
| Report a lost time range | Backend stores the range and historical charts show a gap. | TC-OFF-09 |
| Disconnect WAN | UI shows offline state and Edge continues locally. | TC-OFF-01, TC-BACK-04, TC-UI-06 |
| Export a configuration that holds secrets | Snapshot names the secrets without values, or the export is blocked. | TC-COMM-03 |
| Submit invalid configuration | Edge rejects with validation reason. | No dedicated test case yet |
| Replay duplicate telemetry | No unintended duplicate historical record is created. | TC-OFF-10, TC-OFF-13, TC-OFF-14 |
| Trigger communication alarm | Alarm response contains site, timestamp, and diagnostic context. | TC-UI-03 |
 
## 19. Traceability
 
| Interface Area | SRS Requirements |
|---|---|
| Field-device interface | FR-01 to FR-16 |
| Telemetry interface | FR-17 to FR-22 |
| Control interface | FR-23 to FR-37 |
| Offline transport | FR-38 to FR-44 |
| Backend interface | FR-45 to FR-51 |
| UI interface | FR-52 to FR-60, FR-75 |
| Configuration interface | FR-61 to FR-67 |
| Command expiry and end time | FR-68, FR-69 |
| Audit, credential, and safe state operations | FR-72 to FR-74 |
| Security and reliability | NFR-01 to NFR-18 |
| One effective setpoint per controlled Channel per control cycle | FR-26 |
| Operating-system services (Section 2.1) | SRS Section 2.1 |
 
## 20. Open Interface Decisions
 
The following interface decisions shall be completed during implementation:
 
- Transport for interfaces other than the Edge-to-Backend connection, which uses `wss://`.
- Exact API endpoint or service method names.
- Session handling after the Keycloak login, including logout and login expiry.
- API schema and serialization format.
- Edge-to-Backend message protocol.
- Configuration payload format.
- API pagination and sampling format.
- Alarm notification mechanism.
- Interface version format.
 
## 21. Interface Summary
 
EnerOS interfaces shall separate field protocols, local Edge control, Backend aggregation and authorization, and UI presentation, forming the system-interface layer of the energy operating system.
 
The API contract shall preserve identifiers, timestamps, units, quality, command state, acknowledgement, offline behavior, and security boundaries, and shall result in one effective setpoint per controlled Channel per control cycle. Exact endpoint names and technologies shall be selected during implementation.
 