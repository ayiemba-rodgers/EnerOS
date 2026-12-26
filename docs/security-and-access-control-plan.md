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
 
User login, the user directory, and the secure setup rule are decided in Sections 7 and 15.1. The role list is decided in Section 8. Encryption algorithms, certificate lifetimes, and password policies shall be finalized during implementation.
 
### 3.3 OpenEMS Release Check
 
The default setup of the pinned OpenEMS release, 2026.12.0, does not meet NFR-11 or NFR-12. The table lists each gap and how EnerOS handles it.
 
| Gap in the default setup | EnerOS handling |
|---|---|
| The file and test directories give every user full access, and the file directory supplies no Edge keys to the Edge listener. | EnerOS directory module, Section 7.4 |
| Backend UI requests need the OpenEMS OAuth login component, which is written for Keycloak. | Keycloak login, Section 7.1 |
| The OpenEMS login form sends the user's password through Backend to Keycloak, and sends it a second time after a refused login. | Keycloak's own login page, Section 7.1 |
| With the Odoo directory, a replaced Edge key stays valid until Backend restarts. | Immediate rejection, Section 7.2 |
| OpenEMS listeners are not encrypted, and Edge accepts an unencrypted Backend address. | Secure setup rule, Section 15.1 |
| The OpenEMS websocket listeners open on every network interface, so they can be reached without going through the TLS proxy. | Secure setup rule, Section 15.1 |
| Edge and the admin consoles have known default passwords. | Secure setup rule, Section 15.1 |
| The optional REST and Modbus interfaces can write to devices with weaker access checks than the UI. | Secure setup rule, Section 15.1 |
| Repeated wrong passwords on the local Edge login are not slowed or blocked. | Open, Section 25 |
| Logging out of the local Edge UI does not end the session, and an open Backend connection is not checked again when its login expires. | Open, Section 25 |
| The four OpenEMS roles do not match Section 8.1. Full site configuration needs the Admin role, which can also run system commands. | Permission check, Section 8.4 |
| OpenEMS answers some UI requests itself, and uses its own request handler when no other module is bound to the UI connection. | Binding rule and directory module, Section 8.4 |
| Channel writes do not record the user, and no audit store covers logins and refused actions. | Open, Section 25 |
| The OAuth login component can write login codes and refresh tokens to the log. | Open, Section 25 |
| The lowest role can read the full Edge configuration, including secrets in fields that OpenEMS does not mark as passwords. | Open, Section 25 |
 
Each open item shall be closed before a pilot site is commissioned.
 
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
- Enter and end the safe state.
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
 
The EnerOS UI shall authenticate users before permitting access to live data, historical data, configuration, or control workflows. Keycloak shall provide the login for UI users connected to Backend.
 
These users shall enter their password only on Keycloak's own login page. The EnerOS UI and Backend shall not ask for, receive, or pass on their passwords, and Keycloak shall refuse a login that does not use its page.
 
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
 
When an Edge identity key is replaced or revoked, Backend shall reject the old key immediately, without a restart, and shall close any open connection that uses it.
 
### 7.3 Backend and UI Services
 
Backend services shall authenticate internal service access where service boundaries are deployed separately.
 
The UI shall use authorized Backend interfaces rather than direct database or Edge access.
 
### 7.4 EnerOS Directory Module
 
A separate EnerOS module on Backend shall hold:
 
- The registered sites and their Edges.
- The Edge identity keys.
- The role of each user on each site.
 
The module shall:
 
- Deny access when a user has no role on a site.
- Apply a changed or removed role without a Backend restart.
- Control the UI requests that do not pass through the permission check, as listed in Section 8.4.
- Record who changed a role or an Edge identity key, and when, without the key value.
 
Keycloak shall hold user accounts and passwords. The directory module shall not store user passwords.
 
## 8. Authorization
 
### 8.1 MVP Role Model
 
EnerOS shall have four roles. Each role is assigned to a user for each site. "Yes" allows the action on the assigned sites only, within site limits.
 
| Action | Viewer | Operator | Commissioning Engineer | Platform Administrator |
|---|---|---|---|---|
| View live data, history, and alarms | Yes | Yes | Yes | Yes |
| Export telemetry history | Yes | Yes | Yes | Yes |
| Respond to alarms | No | Yes | Yes | Yes |
| Change setpoints, operating modes, and schedules | No | Yes | Yes | No |
| Enter the safe state, and end it with a recorded reason | No | Yes | Yes | No |
| Configure devices and mappings, and export configuration snapshots | No | No | Yes | No |
| Restart the gateway, update its software, or change its network settings | No | No | Yes | No |
| Manage users, roles, and Edge identity keys | No | No | No | Yes |
| Approve the release of secrets | No | No | No | Yes, or the named backup approver |
| Run system commands on the gateway | No | No | No | No |
 
- Facility and energy managers shall be Viewers by default.
- A fleet manager is an Operator on several sites. There is no separate role.
- A Platform Administrator who does site work shall hold a second role on that site.
- The EnerOS directory module shall hold the role of each user on each site.
 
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
 
### 8.4 Permission Check
 
A separate EnerOS module on Backend shall check UI requests against the table in Section 8.1 before the OpenEMS request handler receives them, and shall refuse any action that the table does not allow. This is needed because the OpenEMS roles allow more than the EnerOS roles.
 
The module shall use an allow-list: a request without a rule is refused. Each new EnerOS feature that adds a UI request shall add its rule.
 
| EnerOS role | OpenEMS role on the site | What the permission check shall refuse |
|---|---|---|
| Viewer | Guest | Any change |
| Operator | Owner | Gateway restart and update, network settings, installing, changing, or deleting apps, and any configuration change other than the operating settings below |
| Commissioning Engineer | Admin | System commands |
| Platform Administrator | Guest | Any change to the site |
 
**Operator limits:** an Operator may change only approved operating settings, such as the mode, power setpoint, and schedule, on Controllers approved for the site. An Operator shall not rename a Component, or change the site timezone, charging from the grid, or the grid purchase limit. These changes need the Commissioning Engineer role.
 
**Configuration changes:** the check shall refuse every remote configuration change that does not name the version it is based on, for every role. This includes the requests of the OpenEMS settings pages and app centre. A Commissioning Engineer sends configuration changes as versioned updates. An Operator may send a versioned update only for the approved operating settings above.
 
**Binding rule:** the UI connection of Backend shall be bound to the permission check by its settings, so that OpenEMS cannot use its own request handler instead. While the module is missing or stopped, the UI connection shall stay closed. At start, the module shall check that the binding is set, and shall raise an alarm if it is not. Any other Backend interface that uses the same request handler shall stay off, or be bound in the same way.
 
**Requests outside the check:** OpenEMS answers some UI requests without the request handler. The directory module in Section 7.4 shall control them:
 
| Request | Rule |
|---|---|
| Live value, schedule, and system log subscriptions | Refused when the user has no role on the site. |
| List of sites | Shows only the sites on which the user has a role. |
| Adding a site with a setup password, and submitting a setup protocol | Refused. Access to a site is given only through a role. |
| Site settings, alert settings, and user details | Follow the table in Section 8.1. |
| User registration | Off. User accounts are created in Keycloak. |
 
The permission check is complete only when both modules pass their tests.
 
The check does not cover a login made directly on Edge. Local Edge logins shall be used only for commissioning and recovery. The local safe state page in Section 8.6 is not an Edge login and has its own check.
 
Both modules shall be tested against the pinned OpenEMS release before a pilot site is commissioned. The role tests, including the requests outside the check, shall be repeated for every change of the OpenEMS release.
 
### 8.5 Commissioning Access
 
The Commissioning Engineer role on a site shall end at handover. A Platform Administrator may grant it again for approved work, and shall remove it when the work is complete.
 
### 8.6 Local Safe State Page
 
FR-74 requires the safe state to work without the WAN, when Keycloak and the permission check on Backend cannot be reached. A separate EnerOS module on Edge shall therefore serve a local page that shows the safe state of each controlled asset, and lets an authorized user enter and end it. The page shall offer no other data, setting, or command.
 
Access to the page:
 
- Only an Operator or Commissioning Engineer of that site may use it.
- Each user shall sign in with a personal local credential, used only for this page. Shared credentials shall not be used.
- Edge shall store only a salted hash of each credential, and only for users of its own site.
- Edge shall receive the list of authorized users from Backend, and shall keep the last list for use without the WAN.
- A removed role or replaced credential shall take effect on Edge as soon as it is connected. During a WAN outage, a removed user can still use the page until the WAN returns. The MVP accepts this limit, because the page can only enter or end the safe state.
- Repeated wrong credentials shall be slowed down for that user, without blocking other users.
- A session shall end after a short time without activity.
 
The page shall be reachable only from the local site network, over an encrypted connection. It shall not be reachable from the WAN or the field-device network.
 
Each sign-in, refused sign-in, and request shall be recorded with the user, and sent to Backend after reconnection.
 
The page shall be written as EnerOS Edge code. It shall not reuse OpenEMS UI code, which has a different licence.
 
## 9. Remote Configuration Security
 
A remote configuration update shall:
 
1. Be submitted by an authorized UI user.
2. Identify target site and Edge.
3. Name the configuration version it is based on.
4. Be validated by Backend.
5. Be recorded in audit history.
6. Be delivered to the target Edge.
7. Be validated against local configuration dependencies and the active configuration version.
8. Be applied or rejected locally, as a whole.
9. Return application or rejection state.
 
Edge shall refuse a remote configuration change that names no version, even if Backend has let it through. The [EnerOS Detailed Design Document](detailed-design-document.md), Section 11.4, defines the method.
 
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
 
Edge shall check the role again, so that a setpoint is refused even if the permission check in Section 8.4 fails. The request shall need at least the OpenEMS Owner role, which only the Operator and the Commissioning Engineer have on a site. The permission check shall allow the request only for the EnerOS setpoint Controller.
 
An Operator shall not change the settings of that Controller, such as the longest allowed setpoint. These changes need the Commissioning Engineer role.
 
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
- Follow the secure setup rule in Section 15.1.
 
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
- Take effect after its expiry time, or be resent automatically after an outage. The only exception is a request to enter the safe state while the Edge clock is not synchronized, because Edge cannot check its expiry.
 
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
 
### 15.1 Secure Setup Rule
 
Every EnerOS site and Backend shall follow this rule before commissioning:
 
- **Encrypted connections only:** Edge shall connect to Backend with `wss://` and shall refuse an unencrypted address. A TLS proxy shall stand in front of every Backend listener that is reachable over a network. Connections to the UI, the local Edge UI, and Keycloak shall also be encrypted.
- **Closed unencrypted ports:** the unencrypted ports behind the TLS proxy, including that of Keycloak, shall not be reachable from another machine. A firewall or a private network inside the Backend host shall block them.
- **Certificate checks:** an invalid or expired certificate, or one for another host, shall stop the connection.
- **Local admin consoles:** the OpenEMS admin consoles on Edge and Backend shall be reachable only from the machine itself.
- **No default passwords:** the passwords of all four local Edge users and of the admin consoles shall be replaced. The new passwords shall be unique to each site or Backend and handled as secrets under Section 16.
- **Write interfaces off:** the REST and Modbus write interfaces of Edge shall be off by default. One may be turned on only for a documented site need.
 
An unencrypted connection is allowed only between programs on the same machine or on a private network inside one Backend host. This rule does not cover field-device protocols, which are protected by the field network rules in Section 14.1.
 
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
 
### 17.1 Market and Applicable Rules
 
The MVP and its pilot sites are limited to Kenya. The data-protection and hosting rules shall be checked again before EnerOS is used in another country.
 
| Rule in Kenya | What it means for EnerOS |
|---|---|
| Data Protection Act, 2019, and Data Protection (General) Regulations, 2021 | Apply to personal data, such as user accounts and audit records. |
| ODPC Guidance Notes for Cross-border Data Transfers, 2026 | Storing personal data outside Kenya, or opening it from outside Kenya, is a transfer that needs a legal basis. |
| Data Protection (Registration of Data Controllers and Data Processors) Regulations, 2021 | Registration may be required, depending on annual turnover, number of employees, and sector. |
| Gazette Notice No. 1043 of 2022, and the critical information infrastructure regulations, 2024 | Power generation, transmission, distribution, and billing systems are listed as critical infrastructure. Critical information shall not leave Kenya without approval. Whether this covers a small private site is not confirmed. |
 
ODPC is the Office of the Data Protection Commissioner. This table supports design decisions and is not legal advice.
 
### 17.2 Hosting Location
 
- The Backend, its database, Keycloak, and their logs shall be hosted in a data centre in Kenya.
- Backend backups shall be stored in Kenya, in a different data centre from the Backend.
- Access to the Backend from outside Kenya shall be off by default. This includes the UI and administrator access.
- The Platform Administrator may approve access from outside Kenya case by case. The approval shall name the person, the reason, and the end date, and shall be recorded.
 
### 17.3 Personal Data
 
- EnerOS shall store only the personal data needed for login, roles, and audit records.
- Contact details collected for commissioning and support belong in the deployment records, not in the Backend.
- Meter data of individual households shall not be collected in the MVP unless the project owner approves it. Total readings for a site or feeder are allowed.
 
### 17.4 Checks Before the Pilot
 
The following shall be confirmed and recorded before a pilot site is commissioned:
 
- Whether registration with ODPC is required and, if so, that it is complete.
- Whether the site or the Backend counts as critical infrastructure, confirmed by a Kenyan lawyer or by the National Computer and Cybercrimes Co-ordination Committee (NC4).
- Who is responsible for the personal data as data controller, and who processes it on their behalf.
 
## 18. Audit and Logging
 
### 18.1 Security Events
 
EnerOS shall record significant events such as:
 
- Authentication success and failure.
- Authorization denial.
- Edge registration or connection.
- Configuration activation or rejection.
- Setpoint or operating-mode change.
- Safe state entry, end, and refused request, from the UI or the local page.
- Controller state change.
- Hardware limit rejection.
- Credential revocation or rotation.
- Secret entry, by name only.
- Configuration export, including an export blocked because it would reveal a secret.
 
A telemetry history export is not recorded as an audit event. It contains only data that the user can already view. A refused export is recorded as an authorization denial.
 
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
- Keep the local safe state page available to authorized users on site.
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
 
- UI users authenticate successfully on Keycloak's own login page.
- Unauthorized users cannot access protected functions.
- The Commissioning Engineer role on the site is removed at handover.
- Edge connects with registered identity.
- The secure setup rule in Section 15.1 is met.
- The UI connection of Backend is bound to the permission check, as defined in Section 8.4.
- The hosting rule in Section 17.2 is met, and the checks in Section 17.4 are recorded.
- Backend rejects unregistered Edge identities.
- Remote setpoints require authorization.
- Edge rejects setpoints outside hardware boundaries.
- At least one Operator of the site has signed in to the local safe state page, and entered and ended the safe state with the WAN disconnected.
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
| Login that does not use Keycloak's own page | Keycloak refuses the login. | TC-NFR-12 |
| Unauthorized role action | Any action that Section 8.1 does not allow is rejected. | TC-UI-05, TC-UI-09, TC-NFR-12 |
| Permission check missing or stopped | The UI connection is closed, and no UI request reaches the OpenEMS request handler or Edge. | TC-NFR-12 |
| Unauthorized safe state request, from the UI or the local page | Request is refused and recorded, and the safe state does not change. | TC-REC-07 |
| Default password on Edge or an admin console | Login is refused. | TC-NFR-12 |
| Unencrypted connection to Backend | Connection is refused. | TC-NFR-11 |
| Port scan of the Backend host from another machine | No unencrypted port behind the TLS proxy can be reached. | TC-NFR-11 |
| Unregistered Edge identity | Backend rejects connection or telemetry. | No dedicated test case yet |
| Field setpoint outside limit | Edge rejects or limits the setpoint. | TC-CTRL-03, TC-NFR-14 |
| Direct UI field write | UI cannot access field-device writes directly. | No dedicated test case yet |
| Credential exposure review | Credentials are absent from logs and exports. | TC-COMM-03, TC-NFR-11 |
| Secret recovery after gateway replacement | Release is approved, the old Edge identity key is rejected, and no secret value is recorded. | TC-COMM-08 |
| Unauthorized configuration export | Export is denied or restricted. | TC-NFR-12 |
| Telemetry history export for an unassigned site | Export is refused. | TC-UI-10 |
| Certificate or identity failure | Secure connection fails safely. | TC-NFR-11, TC-COMM-08 |
| Audit event review | Relevant action, actor, site, and timestamp are recorded. | TC-REC-04, TC-NFR-13 |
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
| Audit records | FR-72 |
| Telemetry history export | FR-75 |
| Credential replacement and revocation | FR-73 |
| Safe state access | FR-74 |
| Remote command expiry and end time | FR-68, FR-69 |
| Alarm and fault observability | FR-55 to FR-57 |
| One effective setpoint per controlled Channel per control cycle | FR-26 |
| Operating-system services (Section 2.1) | SRS Section 2.1 |
 
## 25. Open Security Decisions
 
The following decisions shall be completed during implementation:
 
- Method for rejecting a revoked Edge key immediately, because the OpenEMS Edge listener reads the key list only when it connects.
- Limit on repeated wrong passwords at the local Edge login.
- Method for ending sessions at logout and at login expiry.
- Method for keeping login codes, tokens, and unmarked secrets out of logs and configuration views.
- Password and session policy.
- Method for issuing and replacing the local credentials for the safe state page, and for sending their hashes to Edge.
- Limit on wrong credentials and the session time for the safe state page.
- Edge identity and certificate model.
- Transport encryption settings.
- Audit storage and retention, including the user who made each Channel write.
- Credential rotation procedure.
- Vendor API credential handling.
- Method for protecting secrets stored on the Edge.
- Choice of password manager or vault for recovery copies.
- Platform administrator responsibilities.
- Security event notification route.
- Hosting provider and the two data centres in Kenya, to be chosen before the pilot.
- Method for blocking access from outside Kenya.
 
## 26. Security Summary
 
EnerOS shall implement a least-privilege, local-first security model for the energy operating system. UI users interact through Backend authorization, Backend communicates with registered Edge identities, and Edge remains the final validator of local hardware safety and control, applying one effective setpoint per controlled Channel per control cycle.
 
The system shall protect credentials and configuration, log significant actions, segment field and WAN networks, and preserve safe local operation during communication loss.
 