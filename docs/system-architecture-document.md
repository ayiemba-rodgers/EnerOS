# EnerOS System Architecture Document
 
## 1. Introduction
 
### 1.1 Purpose
 
This document describes the high-level architecture of EnerOS for its minimum viable product (MVP). It defines system boundaries, principal components, deployment relationships, data flows, control responsibilities, and architectural constraints.
 
### 1.2 Scope
 
EnerOS is a modular energy operating system built on OpenEMS. It is the common layer between field energy equipment and the control applications that run on it. It consists of:
 
- **EnerOS Edge:** On-site real-time telemetry and control.
- **EnerOS Backend:** Centralized aggregation, persistence, and remote coordination.
- **EnerOS UI:** Web and mobile operator interfaces.
 
The architecture supports solar PV, battery storage, grid and load meters, and backup generators at commercial, industrial, and mini-grid sites.
 
### 1.3 Related Documents
 
- [EnerOS Problem Statement](problem-statement.md)
- [EnerOS Product Concept](product-concept.md)
- [EnerOS Software Requirements Specification](software-requirements-specification.md)
 
## 2. Architectural Goals
 
The EnerOS MVP architecture shall achieve:
 
- A common operating layer between field energy equipment and the control applications that run on it.
- Local-first operation for critical control.
- Vendor-neutral field-device integration.
- Deterministic scheduler and controller behavior.
- One effective setpoint per controlled channel per control cycle.
- Persistent telemetry buffering during WAN interruptions.
- Centralized monitoring across multiple sites.
- Modular addition of devices and control applications.
- Safe separation of local control and remote management.
- Repeatable deployment and configuration.
 
## 3. System Context
 
```text
                         Operators / Commissioning Engineers
                                       |
                                   EnerOS UI
                                       |
                                EnerOS Backend
                                      / | \
                                   Edge Edge Edge
                                     |   |   |
                                 Field Devices
```
 
Each site contains one EnerOS Edge instance that communicates with local field devices. The Backend connects multiple decentralized Edge instances and serves one or more UI clients.
 
## 4. Logical Architecture
 
```text
+---------------------------------------------------------------+
|                         EnerOS Backend                        |
|                                                               |
|  Multi-Edge Connection | Telemetry Storage | Fleet Alerts      |
|  Remote Configuration  | Site APIs        | Data Services     |
+-------------------------------+-------------------------------+
                                |
                           Secure WAN
                                |
+---------------------------------------------------------------+
|                          EnerOS Edge                          |
|                                                               |
|  Device Bridges | Channel Abstraction | Controller Scheduler  |
|  Local Storage  | Operating Modes     | Configuration         |
+-------------------------------+-------------------------------+
                                |
                         Local Field Bus
                                |
+---------------------------------------------------------------+
|                     Field-Device Assets                       |
|                                                               |
|  Inverters | BESS/BMS | Meters | Gensets | Other MVP Assets   |
+---------------------------------------------------------------+
```
 
### 4.1 Operating-System Services and Architecture Elements
 
The table maps each operating-system service to the architecture elements that provide it. It adds no new components.
 
| Operating system service | EnerOS architecture element | Section |
|---|---|---|
| Device drivers and hardware abstraction | Bridge Components, Device Components, and the Channel Registry | 5, 6, 8 |
| Process scheduler | Scheduler that ranks Controllers and resolves conflicts into one effective setpoint | 5.3, 7 |
| Memory and resource protection | Hardware boundary checks before field writes; stale or invalid Channel state never treated as live; safe state for controlled assets | 5.3, 7.1, 12.3, 12.5 |
| Persistent storage and recovery | Configuration Manager, Telemetry Buffer, and offline replay | 12, 15 |
| System interfaces | Backend, UI, and configuration interfaces with authorization and Edge validation | 9, 10, 11 |
| Applications | Controller Components for self-consumption, peak limiting, backup coordination, and Time-of-Use scheduling | 6.4 |
 
## 5. EnerOS Edge Architecture
 
EnerOS Edge runs on an industrial gateway or controller at the facility.
 
### 5.1 Principal Edge Components
 
| Component | Responsibility |
|---|---|
| Bridge Components | Communicate with field devices using Modbus, SunSpec, CAN, or vendor APIs. |
| Device Components | Represent physical assets and map native registers or API values to Channels. |
| Channel Registry | Provides standardized live and writable values for telemetry and setpoints. |
| Controller Components | Implement self-consumption, peak limiting, backup, and schedule behavior. |
| Scheduler | Executes Controllers in a deterministic priority order. |
| Safe State Module | Holds an asset or site in its safe condition, and serves the local safe state page. |
| Configuration Manager | Loads and stores site configuration and operating parameters. |
| Telemetry Buffer | Stores live and historical telemetry during WAN loss. |
| Alarm and Event Store | Keeps alarms and events separately from the telemetry buffer. |
| Transport Client | Sends telemetry and configuration acknowledgements to Backend. |
| Local Diagnostics | Records communication, control, and system events. |
 
### 5.2 Edge Runtime Responsibilities
 
EnerOS Edge shall:
 
- Poll configured field devices.
- Normalize register and API values into Channels.
- Execute control cycles locally.
- Schedule Controllers according to configured priority.
- Resolve conflicting Controller requests into one effective setpoint per controlled channel per control cycle.
- Convert normalized setpoints into device-specific commands.
- Enforce local hardware and operating boundaries.
- Maintain local configuration and schedules.
- Buffer and replay telemetry.
- Continue operation if Backend or WAN connectivity fails.
 
### 5.3 Edge Control Loop
 
A typical control cycle is:
 
```text
1. Poll field devices
2. Update standardized Channels
3. Validate communication and channel state
4. Evaluate active Scheduler and Controllers
5. Resolve priorities and conflicting setpoints
6. Apply hardware boundaries
7. Write device-specific commands
8. Publish local status and diagnostics
9. Send available telemetry to Backend
```
 
The hardware polling and control cycle must remain deterministic for control-critical data.
 
## 6. OpenEMS Component Model
 
EnerOS uses OpenEMS Components as the implementation model.
 
### 6.1 Device Components
 
Device Components represent physical assets:
 
- Inverter.
- Battery management system.
- Battery energy storage system.
- Grid meter.
- Load meter.
- Backup generator controller.
 
### 6.2 Bridge Components
 
Bridge Components provide protocol access:
 
- Modbus TCP bridge.
- Modbus RTU bridge.
- SunSpec bridge.
- CAN bridge.
- Applicable vendor API bridge.
 
### 6.3 Service Components
 
Service Components provide supporting functions:
 
- Time-of-Use tariff service.
- Schedule service.
- Configuration service.
- Telemetry and alert support.
 
### 6.4 Controller Components
 
Controller Components implement operating strategies as applications on the operating layer:
 
- Self-consumption controller.
- Peak-demand or grid-limit controller.
- Backup and outage coordination controller.
- Time-of-Use schedule controller.
 
## 7. Scheduler and Priority Model
 
The Scheduler determines which Controllers run and in what order.
 
A conceptual priority order is:
 
1. Communication and asset protection checks.
2. Hardware boundary and safety controls.
3. Safe state.
4. Grid-limit and outage controls.
5. Generator and backup rules.
6. Operator setpoints.
7. Time-of-Use schedules.
8. Self-consumption and economic optimization.
 
The exact priority order for each controller shall be configurable and validated for every site. No operating Controller shall be placed above the safe state.
 
The Scheduler shall ensure that each controlled channel receives exactly one effective setpoint per control cycle, with no conflicting writes, when one active Controller supersedes another. Any unresolved conflict shall fail safely rather than force conflicting field writes.
 
### 7.1 Safe State
 
An authorized user can put one asset, or all controlled assets of a site, into the safe state. Automatic control of the asset stops, and the asset stays in its recorded safe condition until an authorized user ends the safe state.
 
- The safe state shall be held on Edge, so it does not depend on Backend or the WAN and survives a restart.
- It can be used from the UI through Backend, or on site from a local page served by Edge.
- It shall be a separate EnerOS module on top of the pinned OpenEMS release.
 
The [EnerOS Detailed Design Document](detailed-design-document.md), Section 8.4, defines the full behavior. The [EnerOS Security and Access Control Plan](security-and-access-control-plan.md), Section 8.6, defines access to the local page.
 
## 8. Device Abstraction and Data Model
 
### 8.1 Channel Concept
 
Each Device or Controller exposes standardized Channels.
 
Representative Channel categories include:
 
- Active power.
- Apparent power.
- Energy.
- Voltage.
- Current.
- Frequency.
- Battery state of charge.
- Grid mode.
- Communication state.
- Controller state.
- Writable setpoints.
 
### 8.2 Sign Convention
 
EnerOS shall use the OpenEMS sign convention:
 
- Positive grid power represents grid import.
- Negative grid power represents grid export.
- Positive battery power represents battery discharge.
- Negative battery power represents battery charge.
- Positive load power represents load consumption.
 
### 8.3 Telemetry Entity Model
 
A conceptual telemetry record shall identify:
 
- Site ID.
- Edge ID.
- Component ID.
- Channel name.
- Timestamp.
- Value.
- Unit.
- Data quality or communication state.
 
The [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md), Sections 8 and 9, defines the units and the full telemetry record. Database and time-series schemas shall be defined during implementation.
 
## 9. EnerOS Backend Architecture
 
The Backend is the central connection and aggregation layer for EnerOS Edge instances.
 
### 9.1 Backend Responsibilities
 
The Backend shall:
 
- Accept secure connections from registered Edge instances.
- Receive live and buffered historical telemetry.
- Store time-series site data.
- Track site availability and Edge connection state.
- Evaluate threshold and communication alerts.
- Serve site and fleet data to UI clients.
- Forward approved configuration and schedule changes to target Edge instances.
- Preserve remote control separation from local safety execution.
 
### 9.2 Backend Internal Layers
 
A suitable logical decomposition is:
 
| Layer | Responsibility |
|---|---|
| Edge Gateway | Connects and authenticates Edge instances. |
| Telemetry Ingestion | Validates and stores incoming telemetry. |
| Site Service | Represents site, asset, component, and channel state. |
| Alert Service | Evaluates communication and threshold conditions. |
| Configuration Service | Stores and forwards remote configuration. |
| History Service | Provides historical time-series queries and the telemetry history export. |
| UI/API Service | Provides web and mobile data access. |
| Audit and Diagnostics | Records important configuration and system events. |
 
Implementation frameworks and deployment technologies shall be selected during implementation.
 
## 10. EnerOS UI Architecture
 
The UI is a separate presentation layer.
 
### 10.1 UI Responsibilities
 
The UI shall:
 
- Display live site power flows.
- Display equipment status and communication state.
- Display historical Channel data.
- Export telemetry history.
- Display alarms and threshold states.
- Present active operating modes and schedules.
- Provide approved configuration workflows.
- Operate across web browsers and mobile devices.
 
### 10.2 UI Separation
 
The UI shall not directly control field devices. Configuration and commands shall pass through Backend authorization and Edge validation.
 
The UI must reflect local hardware limits and Edge-state information rather than assume that every remote request was accepted or applied.
 
## 11. Data Flow Architecture
 
### 11.1 Telemetry Flow
 
```text
Field Device
  -> Bridge Component
  -> Device Component
  -> Standardized Channel
  -> Edge Transport
  -> Backend Ingestion
  -> Time-Series Storage
  -> UI/API
```
 
### 11.2 Control Flow
 
```text
UI
  -> Backend Authorization and Configuration
  -> Edge Transport
  -> Configuration or Schedule Update
  -> Scheduler and Controllers
  -> Hardware Boundary Check
  -> Field-Device Bridge
  -> Physical Asset
```
 
Setpoint and operating mode commands follow the same path, but the Edge checks their expiry before they reach the Scheduler. Section 12.6 defines how they behave during a WAN outage.
 
### 11.3 Offline Telemetry Flow
 
```text
Field Device
  -> Edge Collection
  -> Local Buffer
  -> WAN Offline State
  -> WAN Reconnection
  -> Backend Replay
  -> UI Backfill
```
 
## 12. Offline and Failure Architecture
 
### 12.1 WAN Failure
 
When WAN connectivity is lost:
 
- Edge control shall continue locally.
- Edge shall continue collecting telemetry.
- Edge shall store telemetry locally.
- UI and Backend shall mark the site unavailable.
- Remote configuration shall remain unavailable until connectivity returns. Updates submitted during the outage shall wait in the Backend.
- Remote commands shall be refused, as defined in Section 12.6.
- The safe state shall stay available on site, as defined in Section 7.1.
 
### 12.2 WAN Recovery
 
When WAN connectivity returns:
 
- Edge shall reconnect to Backend.
- Buffered telemetry shall be replayed by the EnerOS buffer module. Edge shall keep each record until Backend confirms it is stored, and then for the period in Section 15.
- Backend shall store and expose reconciled historical data.
- Site connection state shall return to available.
- The active configuration at the Edge shall stay in force until a valid remote update is applied, as defined in Section 12.8.
 
### 12.3 Device Communication Failure
 
When a field device becomes unavailable:
 
- Edge shall mark relevant Channels stale or invalid.
- The UI and Backend shall show communication failure where received.
- Controllers shall fail safely if required telemetry is unavailable.
- EnerOS shall not repeatedly write commands based on stale data.
 
### 12.4 Controller Conflict
 
When Controllers request incompatible setpoints:
 
- The Scheduler shall evaluate priority order.
- The top-priority valid value shall become the single effective setpoint for the controlled channel.
- Conflicting lower-priority values shall not be written.
- Controller and conflict state shall remain visible for diagnosis.
 
### 12.5 Hardware Fault
 
When an asset reports a safety trip or persistent fault:
 
- Edge shall stop or modify relevant commands as required by the hardware and configuration.
- The UI shall receive fault context where available.
- EnerOS shall not repeatedly force-reset power electronics.
- Incident procedures shall escalate through the documented runbook.
 
### 12.6 Remote Commands During an Outage
 
A remote command is a setpoint, an operating mode change, or a safe state request sent through the Backend.
 
- Every command shall carry an expiry time.
- The Backend shall refuse commands for a site known to be offline. It shall not queue them.
- Commands shall never be resent automatically after reconnection.
- Edge shall reject any command that has expired or whose expiry it cannot check. The only exception is a request to enter the safe state, which Edge shall accept when it cannot check the expiry.
- Every remote setpoint shall carry an end time, which Edge enforces locally even without the WAN.
- An Edge restart shall end an active remote setpoint. Edge shall not restore it, and shall report it as ended.
 
Configuration and schedule updates may wait in the Backend, as defined in Section 12.8.
 
### 12.7 Edge Failure
 
Each site has one Edge, so local EnerOS control stops while the Edge is down. The MVP accepts this limit and has no standby Edge.
 
- The gateway shall restart an Edge service that stops or hangs, within a limit.
- A hardware watchdog shall restart a frozen gateway, where the gateway has one.
- Backend shall raise the site offline alarm when the connection is lost.
 
The [EnerOS Detailed Design Document](detailed-design-document.md), Sections 14.5 to 14.7, defines the restart rules and the acceptable downtime.
 
### 12.8 Conflicting Configuration Changes
 
A site can be changed on site while a remote configuration or schedule update waits in the Backend.
 
- Every applied change shall create a new configuration version, whether it was made on site, remotely, or by the software itself.
- A remote update shall be valid only if it is authorized, passes validation, and is based on the active version.
- The first applied change wins. Edge shall reject an update based on an older version, and EnerOS shall not merge or retry it.
- A change made on site needs no version check. It is applied as a new version.
- Edge itself shall refuse a remote configuration change that does not name the version it is based on.
- After reconnection, Edge shall report its active configuration before Backend delivers waiting updates.
 
The version check shall be a separate EnerOS module on Edge, because OpenEMS applies updates without comparing versions. The [EnerOS Detailed Design Document](detailed-design-document.md), Section 11.4, defines the full rule.
 
## 13. Security Architecture
 
### 13.1 Security Principles
 
The architecture shall:
 
- Separate UI operators from direct field-device access.
- Authenticate Backend and Edge connections.
- Restrict remote configuration and control operations.
- Use secure transport for Edge-to-Backend communication.
- Protect stored credentials and configuration snapshots.
- Log significant configuration and control events.
 
User login, the user directory, and the secure setup rule are defined in Section 13.3 and in the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md), Sections 7 and 15.1. The role list is defined in Section 8 of that plan. Certificate handling and audit storage shall be defined during implementation.
 
### 13.2 Trust Boundaries
 
Important trust boundaries are:
 
- WAN versus local field network.
- Backend versus Edge.
- UI user versus Backend service.
- Backend control command versus Edge safety validation.
- Edge software versus manufacturer-controlled hardware protection.
 
### 13.3 User Login and Directory
 
- **Login:** Keycloak shall authenticate UI users on its own login page, so that user passwords never pass through the EnerOS UI or Backend. It runs as a separate service beside EnerOS Backend.
- **Directory:** a separate EnerOS module on Backend shall hold the sites, the Edge identity keys, and the role of each user on each site. It shall use the OpenEMS interface for user and site data (`Metadata`), without changing OpenEMS code.
- **Permission check:** a separate EnerOS module on Backend shall check UI requests against the EnerOS role table before the OpenEMS request handler receives them. The UI connection shall stay closed without this module. The directory module shall control the requests that OpenEMS answers without that handler.
 
The user directories supplied with OpenEMS 2026.12.0 shall not be used in a deployment. The file and test directories give every user full access, and the Odoo directory needs a separate business system.
 
The directory module shall cover only what the MVP needs. It shall not add multi-tenancy or complex role hierarchies.
 
## 14. Network and Deployment Architecture
 
```text
[ Field LAN / Serial Bus ]
          |
   [ EnerOS Edge Gateway ]
          |
  [ Cellular / Fiber / Starlink ]
          |
     [ EnerOS Backend ]
          |
 [ Web Browser / Mobile UI ]
```
 
The Edge gateway shall have:
 
- Local field network or serial interfaces.
- Outbound WAN connectivity.
- Sufficient backup power.
- Local persistent storage.
- NTP time synchronization.
 
The Backend may run on server or cloud infrastructure and shall be capable of connecting multiple decentralized Edge instances. For the MVP, it shall be hosted in Kenya, as defined in Section 17.2 of the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md).
 
OpenEMS does not encrypt its own network listeners. A TLS proxy shall therefore stand in front of every Backend listener that is reachable over a network, including the listener for Edge connections. The listeners open on every network interface, so their unencrypted ports shall also be blocked from other machines, as defined in Section 15.1 of the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md).
 
## 15. Data Storage Architecture
 
EnerOS shall use separate storage concepts:
 
- Edge configuration and local operating state.
- Edge telemetry buffer.
- Edge alarm and event store.
- Backend time-series telemetry.
- Backend site and configuration metadata.
- Backend directory of sites, Edge identity keys, and user roles.
- Backend alarm, event, and audit records.
- UI session and presentation state.
 
The Edge telemetry buffer shall be a separate EnerOS module on Edge, with a matching EnerOS module on Backend that stores and acknowledges replayed records. Neither shall change OpenEMS code. The OpenEMS resend function shall not be used to recover history, because it does not confirm storage or keep quality state.
 
After Backend confirms a record, Edge shall keep it for 7 days by default, configurable per site. If Backend is restored from a backup, its EnerOS module shall ask each Edge to send again the records stored since that backup.
 
The Edge alarm and event store shall be separate from the telemetry buffer and have its own reserved capacity, so a full buffer never deletes alarms or events. The [EnerOS Detailed Design Document](detailed-design-document.md), Section 10.5, defines its behavior.
 
Storage technology, capacity, and Backend retention shall be decided during implementation and deployment planning.
 
## 16. Deployment and Commissioning Model
 
A deployment shall follow:
 
1. Verify site asset inventory and rated parameters.
2. Verify communication interfaces.
3. Prepare the Edge gateway and power supply.
4. Connect field buses and LAN links.
5. Configure and map device Components.
6. Verify telemetry polarity and units.
7. Configure Controllers and Scheduler priority.
8. Test core operating modes and Controller conflict handling.
9. Test WAN loss and offline recovery.
10. Verify Backend and UI visibility.
11. Export configuration and complete handover.
 
## 17. Monitoring and Diagnostics Architecture
 
EnerOS shall provide diagnostic information at all layers:
 
- Edge system and communication logs.
- Edge Channel and Controller state.
- Backend site connection state.
- Backend alert state.
- UI equipment status and historical charts.
- Exportable configuration snapshots.
 
Diagnostics shall support the operational runbooks for communication loss, telemetry mismatch, offline operation, and controller conflicts.
 
## 18. Scalability and Extensibility
 
The architecture supports future growth through:
 
- Additional Edge instances.
- Additional Device and Bridge Components.
- Additional Controller modules.
- Additional Backend site and telemetry services.
- UI views for new assets and workflows.
- Future multi-site and tariff-aware capabilities.
 
Detailed capacity targets shall be derived from pilot deployment observations.
 
## 19. Architectural Risks and Mitigations
 
| Risk | Mitigation |
|---|---|
| Field protocol variability | Use bridge and device Components behind standardized Channels. |
| Conflicting controller commands | Use the Scheduler, priority order, one effective setpoint per controlled channel, and hardware boundary checks. |
| WAN loss | Keep control, schedules, and telemetry buffering local to Edge. |
| Edge failure stops local control at the site | Restart a stopped or hung Edge service automatically, use a hardware watchdog where the gateway has one, and set an acceptable downtime. No standby Edge in the MVP. |
| A remote update overwrites a change made on site | Reject updates that are not based on the active configuration version. |
| Buffered telemetry lost during replay | Use the EnerOS buffer module, which keeps each record until Backend confirms it is stored. |
| Telemetry lost when Backend is restored from an older backup | Back up Backend at least daily, keep confirmed records on Edge for 7 days by default, and send them again after the restore. |
| Remote commands delayed by an outage | Give every command an expiry time and every remote setpoint an end time, with no queueing or automatic resending. |
| Incorrect telemetry mapping | Validate sign, units, scaling, and physical meter values during commissioning. |
| Stale telemetry | Mark communication and Channel state invalid and prevent unsafe dispatch. |
| Security exposure | Use a Backend-mediated control path and secure Edge transport. |
| Unsafe OpenEMS default settings | Apply the secure setup rule in the Security and Access Control Plan, Section 15.1, before commissioning. |
| Vendor firmware differences | Treat compatibility as an integration profile and retain model/firmware-specific mappings. |
| OpenEMS changes between monthly releases | Build on one pinned OpenEMS release and move the pin only under the rule in Section 20.1. |
| Scope growth | Preserve MVP boundaries and defer advanced optimization and integrations. |
 
## 20. Technology and Design Constraints
 
The architecture shall remain based on:
 
- OpenEMS Edge for the on-site runtime.
- OpenEMS Backend for centralized aggregation.
- OpenEMS UI for operator presentation.
- Modular Components, Bridges, Channels, Controllers, and Schedulers.
- Local-first execution for critical control.
- Standardized field protocols and vendor API integration profiles.
 
Specific programming languages, frameworks, databases, message transports, and gateway operating systems shall follow the pinned OpenEMS release and the project's implementation decisions.
 
### 20.1 OpenEMS Release and EnerOS Modules
 
EnerOS shall be built on one pinned OpenEMS release for Edge, Backend, and UI: **2026.12.0**, commit `126d9dbe7`.
 
- EnerOS features shall live in separate EnerOS modules on top of the pinned release.
- Changes to OpenEMS code shall be a last resort, and each one shall be recorded in the Decisions Log.
- Where EnerOS needs a modified copy of OpenEMS UI code, that code shall stay in the UI and shall not be moved into Edge or Backend modules.
- The pin shall move only for a security fix or for a feature EnerOS needs. Each move shall be recorded in the Decisions Log.
- Edge, Backend, and UI shall move to a new release together, following the software upgrade process in the [EnerOS Backup, Recovery, and Upgrade Plan](backup-recovery-and-upgrade-plan.md), Section 14.
- Before the pin moves, the OpenEMS behavior that EnerOS design rules depend on shall be checked again in the new release, including the resend function, the watchdog signal, the marking of secret fields, and the login, role, and Edge key checks.
 
## 21. Requirements Traceability
 
| Architecture Area | Related SRS Requirements |
|---|---|
| Edge device and protocol integration | FR-01 to FR-10 |
| Channels and telemetry abstraction | FR-11 to FR-22 |
| Controller and Scheduler behavior | FR-23 to FR-37 |
| Offline operation and buffering | FR-38 to FR-44 |
| Backend aggregation | FR-45 to FR-51 |
| UI monitoring and control | FR-52 to FR-60, FR-75 |
| Commissioning | FR-61 to FR-67 |
| Remote commands | FR-68, FR-69 |
| Recovery, audit, and safe state | FR-70 to FR-74 |
| Resilience and local-first behavior | NFR-01 to NFR-18 |
| Operating-system services (Section 4.1) | SRS Section 2.1 |
 
## 22. Architecture Summary
 
EnerOS shall use a distributed three-tier architecture based on OpenEMS, forming a modular energy operating system:
 
- Edge performs real-time polling, normalization, scheduling, control, local buffering, and hardware-boundary enforcement, and resolves conflicts into one effective setpoint per controlled channel.
- Backend aggregates Edge telemetry, evaluates fleet alerts, stores history, and relays remote configuration.
- UI presents live and historical status and provides authorized control workflows.
 
The architecture keeps critical control at the site, separates vendor-specific integration behind standardized Channels, and establishes clear trust boundaries between local devices, Edge, Backend, and UI.
 