# EnerOS Security and Access Control Plan
 
## 1. Introduction
 
### 1.1 Purpose
 
This document defines the security boundaries, access-control principles, credential handling, audit expectations, and risk controls for the EnerOS MVP, the modular energy operating system.
 
It applies to EnerOS Edge, EnerOS Backend, EnerOS UI, field-device communication, configuration, telemetry, and operational workflows.
 
### 1.2 Related Documents
 
- [EnerOS Problem Statement](problem-statement.md)
- [EnerOS Product Concept](product-concept.md)
- [EnerOS Software Requirements Specification](software-requirements-specification.md)
- [EnerOS System Architecture Document](system-architecture-document.md)
- [EnerOS Detailed Design Document](detailed-design-document.md)
- [EnerOS Hardware and Protocol Integration Plan](hardware-and-protocol-integration-plan.md)
- [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md)
- [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md)
 
## 2. Security Objectives
 
EnerOS security shall:
 
- Prevent unauthorized UI access.
- Restrict remote configuration and field setpoints.
- Protect Edge-to-Backend communication.
- Protect credentials and configuration snapshots.
- Preserve local safety authority at the Edge.
- Maintain auditable configuration and control events.
- Detect unauthorized or abnormal activity.
- Limit impact when one component or network is compromised.
- Preserve critical local control during WAN loss.
 
### 2.1 Operating-System Services and Security Areas
 
The table maps each operating-system service to the security areas of this plan that protect it. It adds no new requirements.
 
| Operating system service | EnerOS security area | Section |
|---|---|---|
| Device drivers and hardware abstraction | Edge-to-field-device boundary, field network protection, and vendor API credential handling | 4, 14.1, 16 |
| Process scheduler | Authorized field setpoints, with one effective setpoint per controlled channel per control cycle, and local safety authority | 10, 11.3 |
| Memory and resource protection | Hardware-limit validation, local safety authority, and security failure behavior | 8.2, 11.3, 20 |
| Persistent storage and recovery | Protected configuration snapshots, credential recovery, audit logs, and update and rollback management | 11.2, 16, 17, 18, 21 |
| System interfaces | Authentication, authorization, remote configuration security, transport security, and Backend and UI protection | 7, 8, 9, 12, 13, 15 |
| Applications | Role-based use of Controllers, schedules, and operating modes | 6, 8 |
 
## 3. Security Scope
 
### 3.1 In Scope
 
- User authentication and authorization.
- Backend and Edge identity.
- Edge-to-Backend transport security.
- UI-to-Backend access.
- Field-network access.
- Configuration and setpoint authorization.
- Credential storage and recovery.
- Logs and audit records.
- Certificate, token, or key handling where implemented.
- Offline operation under security constraints.
 
### 3.2 Implementation Constraint
 
Detailed authentication mechanisms, role models, encryption algorithms, certificate lifetimes, and password policies shall follow the capabilities available in the selected OpenEMS deployment and shall be finalized during implementation.
 
## 4. Trust Boundaries
 
EnerOS shall treat the following boundaries as security trust boundaries:
 
- Public or WAN network versus field network.
- Browser or mobile UI versus Backend.
- Backend versus EnerOS Edge.
- Edge software versus field-device protocol.
- Remote configuration versus local safety validation.
- Operator versus installer or fleet administrator.
- Configuration snapshot versus protected credential storage.
 
## 5. Security Architecture
 
```text
UI
  -> Authenticated and authorized session
  -> EnerOS Backend
  -> Authorized configuration or telemetry service
  -> Secure Edge connection
  -> Edge local validation
  -> Field-device boundary
```
 
EnerOS UI shall not write field registers directly. All supported remote control requests shall pass through Backend authorization and Edge validation.
 
## 6. System Actors
 
### 6.1 Facility and Energy Manager
 
Facility and energy managers shall be able to:
 
- View site status and history.
- View alarms and operating states.
- Review historical performance.
 
Write access shall be limited to operations authorized for the role.
 
### 6.2 System Installer or Commissioning Engineer
 
Commissioning users shall be able to:
 
- Configure a site Edge.
- Map and verify devices.
- Test telemetry and control.
- Export configuration snapshots.
- Enter site secrets on site, once their release is approved.
- Complete handover.
 
Commissioning authority shall be limited to approved environments and sites.
 
### 6.3 Site or Fleet Operator
 
Operators shall be able to:
 
- View live and historical data.
- Respond to alarms.
- Apply authorized setpoints or operating modes.
- Review configuration and controller state.
 
Operators shall not bypass Edge hardware boundaries.
 
### 6.4 Backend or Platform Administrator
 
Platform administrators shall manage:
 
- Backend service availability.
- Registered Edge identities.
- Platform-level configuration.
- User administration where supported.
- Approval of secret release and recovery, with a named backup approver.
- Audit and diagnostic records.
 
Administrative access shall be the most restricted role.
 
## 7. Authentication
 
### 7.1 UI Users
 
The EnerOS UI shall authenticate users before permitting access to live data, historical data, configuration, or control workflows.
 
Authentication shall:
 
- Reject unauthenticated requests.
- Establish a user session or equivalent access identity.
- Expire sessions according to implementation policy.
- Prevent credentials from being embedded in telemetry or field configuration.
 
### 7.2 Edge Identity
 
Each EnerOS Edge shall authenticate to the Backend using a unique or registered identity.
 
Edge identity shall:
 
- Be validated against the target site.
- Prevent an unregistered Edge from impersonating a site.
- Be recorded in telemetry and configuration audit logs.
- Support credential replacement or revocation.
 
### 7.3 Backend and UI Services
 
Backend services shall authenticate internal service access where service boundaries are deployed separately.
 
The UI shall use authorized Backend interfaces rather than direct database or Edge access.
 
## 8. Authorization
 
### 8.1 Recommended MVP Role Model
 
EnerOS may implement roles equivalent to:
 
| Role | View | Commission | Configuration | Control | Administration |
|---|---|---|---|---|---|
| Viewer | Yes | No | No | No | No |
| Operator | Yes | Limited | Limited | Authorized setpoints | No |
| Commissioning Engineer | Yes | Yes | Approved site configuration | Controlled test control | No |
| Fleet Manager | Yes | Approved sites | Approved | Approved | Limited |
| Platform Administrator | Yes | Administrative | Platform configuration | Platform-approved | Yes |
 
Exact role granularity shall use the capabilities of the selected OpenEMS deployment.
 
### 8.2 Authorization Rules
 
Authorization shall verify:
 
- Authenticated user identity.
- Assigned role.
- Target site.
- Target Edge.
- Target Component or Channel.
- Requested operation.
- Current system state.
 
Requests shall be denied when authorization, site scope, or hardware safety validation is incomplete.
 
### 8.3 Least Privilege
 
Users shall receive only the access necessary for their role.
 
Platform, site, and physical-control permissions shall remain separate where possible.
 
## 9. Remote Configuration Security
 
A remote configuration update shall:
 
1. Be submitted by an authorized UI user.
2. Identify target site and Edge.
3. Be validated by Backend.
4. Be recorded in audit history.
5. Be delivered to the target Edge.
6. Be validated against local configuration dependencies.
7. Be applied or rejected locally.
8. Return application or rejection state.
 
A remote update shall not bypass Edge hardware boundaries.
 
## 10. Field Setpoint Security
 
A field setpoint shall:
 
- Be authorized by the UI and Backend.
- Identify the target asset and Channel.
- Reach Edge through an authenticated transport.
- Be validated by the Scheduler and Controller configuration.
- Carry an expiry time and an end time.
- Be rejected by Edge if it has expired or its expiry cannot be checked.
- Be checked against configured hardware limits.
- Be converted into an accepted field-device command.
- Be logged with state and timestamps.
 
Each controlled Channel shall have exactly one effective setpoint per control cycle. An authorized remote setpoint is a request to the Scheduler and shall not be written to the field device in parallel with another Controller's setpoint.
 
The UI shall not issue direct register writes to field devices.
 
## 11. Edge Security
 
### 11.1 Edge Hardening
 
EnerOS Edge shall:
 
- Use only required network interfaces and services.
- Store credentials and configuration securely.
- Restrict local administrative access.
- Preserve local logs.
- Apply gateway operating-system updates through a controlled process.
- Disable unnecessary test or debug access in deployed environments.
 
### 11.2 Local Configuration
 
Local configuration shall:
 
- Be protected against unauthorized editing.
- Be validated before activation.
- Remain available during WAN loss.
- Include hardware limits and safety configuration.
- Support controlled export and restore.
 
### 11.3 Local Safety Authority
 
Edge shall remain the final authority for critical local control.
 
A remote command or configuration update shall not:
 
- Override configured manufacturer limits.
- Override higher-priority safety Controllers.
- Write conflicting setpoints.
- Replace local fault or safety state.
- Require WAN round trips for critical protection.
- Take effect after its expiry time, or be resent automatically after an outage.
 
## 12. Backend Security
 
EnerOS Backend shall:
 
- Authenticate user sessions and Edge connections.
- Validate target site and Edge ownership.
- Restrict control and configuration operations.
- Store telemetry and configuration separately from direct UI field access.
- Protect stored credentials and configuration snapshots.
- Record authentication and authorization failures.
- Track configuration delivery and acknowledgement state.
 
## 13. UI Security
 
EnerOS UI shall:
 
- Require authentication.
- Request only authorized data and operations.
- Hide or disable unavailable control actions.
- Avoid exposing credentials or secret configuration values.
- Use Backend APIs for all data and control operations.
- Clearly show whether a site is reachable.
- Avoid displaying stale telemetry as live.
- Show operator actions and acknowledgement state.
 
## 14. Network Segmentation
 
### 14.1 Field Network
 
The field network shall:
 
- Contain inverters, meters, batteries, generator controllers, and Edge.
- Restrict unnecessary outbound access.
- Use the Edge as the primary protocol gateway.
- Avoid exposing field-device management interfaces to the public WAN.
 
### 14.2 WAN Network
 
WAN connectivity shall:
 
- Use secure transport to Backend.
- Support reconnect and replay behavior.
- Not be required for critical local control.
- Restrict Edge credentials to its registered identity.
 
### 14.3 Backhaul Options
 
Fiber, cellular, and Starlink backhaul shall be allowed subject to:
 
- Secure endpoint configuration.
- Accurate time synchronization.
- Outbound connectivity requirements.
- Appropriate network monitoring.
- Local fallback operation.
 
## 15. Transport Security
 
EnerOS Edge-to-Backend and UI-to-Backend communication shall use secure encrypted transport appropriate to the selected implementation.
 
The implementation shall define:
 
- Transport protocol.
- Certificate or key validation.
- Token or credential lifetime.
- Rotation process.
- Revoke or replace process.
- Failure behavior.
 
## 16. Credential Management
 
### 16.1 Credential Scope
 
Credentials may include:
 
- UI user credentials.
- Edge identity credentials.
- Backend service credentials.
- Vendor API credentials.
- Certificate private keys.
- Configuration export credentials.
 
### 16.2 Credential Handling
 
Credentials shall:
 
- Be stored securely.
- Not appear in normal logs or telemetry.
- Never be included in a configuration snapshot, even encrypted.
- Be restricted to necessary components.
- Be changed or revoked when compromised.
- Be recovered only through the process in Section 16.4.
 
### 16.3 Secret Storage
 
- EnerOS Edge shall hold only the secrets of its own site, with restricted access.
- The recovery copy shall be kept in an access-controlled password manager or vault outside EnerOS. EnerOS does not provide a vault in the MVP.
- The vault shall limit access to approved people and record each access.
- The recovery copy shall be updated whenever a secret is created, changed, or revoked.
- Secrets shall not be sent by email or chat, or written in tickets, logs, or handover documents.
 
The Edge identity key is the exception. It is replaced and never recovered, so it needs no recovery copy.
 
### 16.4 Secret Recovery
 
| Step | Responsible |
|---|---|
| Approve the release of the secrets for a named site and reason | Platform Administrator, or the named backup approver when the Platform Administrator is unavailable |
| Issue a new Edge identity key and revoke the old one, when a gateway is replaced | Platform Administrator |
| Enter the secrets on site | Commissioning Engineer |
| Reissue any secret that may have been exposed, instead of reusing it | Owner of the affected account or service, at the request of the Platform Administrator |
 
Each deployment shall name its Platform Administrator and one backup approver before handover.
 
The approval, release, and entry shall each be recorded with the person, site, time, and secret name, without the value.
 
## 17. Data Security
 
EnerOS shall protect:
 
- Time-series telemetry.
- Site and asset metadata.
- Configuration snapshots.
- Alarm and event records.
- Audit logs.
- Handover records.
 
Backend authorization shall limit access to authorized sites and roles.
 
Stored telemetry shall remain traceable to site, Edge, component, Channel, and timestamp.
 
## 18. Audit and Logging
 
### 18.1 Security Events
 
EnerOS shall record significant events such as:
 
- Authentication success and failure.
- Authorization denial.
- Edge registration or connection.
- Configuration activation or rejection.
- Setpoint or operating-mode change.
- Controller state change.
- Hardware limit rejection.
- Credential revocation or rotation.
- Secret entry, by name only.
- Configuration export, including an export blocked because it would reveal a secret.
 
### 18.2 Audit Record Contents
 
An audit record shall identify:
 
- Timestamp.
- Actor or system identity.
- Site and Edge.
- Component or Channel.
- Operation.
- Result.
- Relevant reason or rejection state.
 
### 18.3 Log Protection
 
Logs shall:
 
- Avoid secrets and credentials.
- Be available for incident diagnosis.
- Preserve site and timestamp context.
- Be protected from unauthorized modification.
 
## 19. Incident Response
 
Security incidents shall include:
 
- Suspected unauthorized access.
- Compromised Edge credential.
- Unexpected configuration change.
- Unexpected field setpoint write.
- Backend or UI compromise.
- Vendor API credential exposure.
- Repeated login or authorization failure.
 
The response shall:
 
1. Preserve local safe operation.
2. Revoke or isolate affected credentials.
3. Identify the affected site and Edge.
4. Capture logs and timestamps.
5. Restore a verified configuration.
6. Rotate credentials where required.
7. Validate field hardware state.
8. Document and review the incident.
 
## 20. Security Failure Behavior
 
### 20.1 Authentication Failure
 
When UI authentication or Edge identity fails:
 
- Deny data or control operations.
- Record the failure.
- Prevent unregistered Edges from submitting accepted telemetry.
- Prevent configuration delivery to unverified identities.
 
### 20.2 Authorization Failure
 
When a user lacks authorization:
 
- Reject the operation.
- Provide a non-sensitive rejection state.
- Record the attempted action.
- Do not expose unauthorized configuration values.
 
### 20.3 WAN Loss
 
WAN loss shall:
 
- Not remove Edge safety controls.
- Not expose remote field-control paths.
- Continue local operation using local configuration.
- Prevent new unvalidated remote changes.
- Resume secure communication after reconnect.
 
### 20.4 Backend Unavailable
 
Backend failure shall not grant local users direct write authority beyond the existing Edge interface and operational responsibilities.
 
## 21. Vulnerability and Update Management
 
EnerOS shall maintain:
 
- Gateway software update procedures.
- Backend software update procedures.
- UI dependency update procedures.
- OpenEMS and operating-system patch processes.
- Device firmware compatibility records.
- A configuration backup before upgrades.
- A rollback process.
- Evidence of tested updates.
 
Updates shall not be applied blindly to field hardware or control software while operating critical loads.
 
## 22. Security Commissioning Checks
 
Before handover, verify:
 
- UI users authenticate successfully.
- Unauthorized users cannot access protected functions.
- Edge connects with registered identity.
- Backend rejects unregistered Edge identities.
- Remote setpoints require authorization.
- Edge rejects setpoints outside hardware boundaries.
- Credentials are protected.
- Configuration snapshots contain no secrets.
- A Platform Administrator and a backup approver are named, and the recovery copy is in the vault.
- Logs capture configuration and control events.
- Offline operation remains safe.
- Recovery and credential replacement procedures are documented.
 
## 23. Security Test Cases
 
The table links each security test to the corresponding test cases in the [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md).
 
| Test | Expected Result | Test Plan Cases |
|---|---|---|
| Unauthenticated UI access | Protected data and control are denied. | TC-NFR-12 |
| Unauthorized role action | Configuration or setpoint is rejected. | TC-UI-05, TC-UI-09, TC-NFR-12 |
| Unregistered Edge identity | Backend rejects connection or telemetry. | No dedicated test case yet |
| Field setpoint outside limit | Edge rejects or limits the setpoint. | TC-CTRL-03, TC-NFR-14 |
| Direct UI field write | UI cannot access field-device writes directly. | No dedicated test case yet |
| Credential exposure review | Credentials are absent from logs and exports. | TC-COMM-03, TC-NFR-11 |
| Secret recovery after gateway replacement | Release is approved, the old Edge identity key is rejected, and no secret value is recorded. | TC-COMM-08 |
| Unauthorized configuration export | Export is denied or restricted. | TC-NFR-12 |
| Certificate or identity failure | Secure connection fails safely. | No dedicated test case yet |
| Audit event review | Relevant action, actor, site, and timestamp are recorded. | TC-NFR-13 |
| WAN loss | Local safety control continues and remote control is unavailable. | TC-CTRL-01, TC-CMD-03, TC-CMD-06 |
| Expired or delayed command | Edge rejects the command and nothing is written to the field device. | TC-CMD-02, TC-CMD-04, TC-CMD-05 |
 
## 24. Traceability
 
| Security Area | SRS Requirements |
|---|---|
| Secure telemetry | NFR-11 |
| Restricted configuration and control | NFR-12 |
| Local hardware safety | NFR-14 |
| Diagnostic logging | NFR-13 |
| Offline continuity | FR-38 to FR-44 |
| Secret storage, export, and recovery | FR-63, FR-67 |
| Remote command expiry and end time | FR-68, FR-69 |
| Alarm and fault observability | FR-55 to FR-57 |
| One effective setpoint per controlled Channel per control cycle | FR-26 |
| Operating-system services (Section 2.1) | SRS Section 2.1 |
 
## 25. Open Security Decisions
 
The following decisions shall be completed during implementation:
 
- Authentication technology.
- User role list and permissions.
- Password and session policy.
- Edge identity and certificate model.
- Transport encryption settings.
- Audit storage and retention.
- Credential rotation procedure.
- Vendor API credential handling.
- Method for protecting secrets stored on the Edge.
- Choice of password manager or vault for recovery copies.
- Platform administrator responsibilities.
- Security event notification route.
 
## 26. Security Summary
 
EnerOS shall implement a least-privilege, local-first security model for the energy operating system. UI users interact through Backend authorization, Backend communicates with registered Edge identities, and Edge remains the final validator of local hardware safety and control, applying one effective setpoint per controlled Channel per control cycle.
 
The system shall protect credentials and configuration, log significant actions, segment field and WAN networks, and preserve safe local operation during communication loss.
 