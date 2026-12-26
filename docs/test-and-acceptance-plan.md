# EnerOS Test and Acceptance Plan
 
## 1. Introduction
 
### 1.1 Purpose
 
This document defines the strategy, levels, environments, procedures, evidence, and acceptance criteria used to verify the EnerOS MVP, the first release of the EnerOS modular energy operating system.
 
It translates the EnerOS Software Requirements Specification into testable validation activities. It covers software behavior, field-device integration, local control, offline resilience, monitoring, commissioning, and operational recovery.
 
### 1.2 Related Documents
 
- [EnerOS Problem Statement](problem-statement.md)
- [EnerOS Product Concept](product-concept.md)
- [EnerOS Software Requirements Specification](software-requirements-specification.md)
- [EnerOS System Architecture Document](system-architecture-document.md)
- [EnerOS Detailed Design Document](detailed-design-document.md)
 
## 2. Test Objectives
 
EnerOS testing shall establish that:
 
- Supported field devices exchange telemetry and setpoints correctly.
- Telemetry signs, units, scaling, and states are correct.
- Edge control continues during WAN loss.
- Controllers respect hardware boundaries and priority rules.
- Conflicting Controllers do not issue incompatible commands.
- Each controlled channel receives exactly one effective setpoint per control cycle, with no conflicting writes.
- Buffered telemetry is replayed after reconnection.
- Backend and UI provide accurate live and historical data.
- Basic alarms and communication states are visible.
- A site can be commissioned using a repeatable process.
- MVP implementations can be traced to requirements.
 
## 3. Test Scope
 
### 3.1 In Scope
 
- EnerOS Edge device integration.
- Modbus, SunSpec, CAN, and applicable vendor API profiles.
- Channel normalization and quality states.
- Telemetry collection and polling.
- Scheduler and Controller behavior.
- Self-consumption, peak limiting, backup coordination, and ToU schedules.
- WAN disconnection and reconnection.
- Local telemetry buffering and replay.
- Backend ingestion and multi-site monitoring.
- UI live, historical, alarm, and control views.
- Telemetry history export.
- Configuration export and restore.
- Backend backup and restore, upgrade and rollback, audit records, credential replacement, and the safe state.
- Commissioning and operational troubleshooting.
 
### 3.2 Out of Scope for Initial MVP Testing
 
- Electrolyser-specific automation.
- Complex EV depot scheduling.
- Broad smart-appliance automation.
- Forecasting and machine-learning optimization.
- Market participation and tariff arbitrage.
- Billing and ERP integrations.
- Bespoke unsupported hardware drivers.
- Complex enterprise multi-tenancy and white-labeling.
 
## 4. Test Levels
 
### 4.1 Unit Testing
 
Unit testing shall verify individual Components, scaling functions, Channel mappings, Controller decisions, and Scheduler conflict resolution.
 
Examples include:
 
- Sign and unit conversion.
- Battery state-of-charge reserve handling.
- Grid-limit request calculation.
- Schedule period selection.
- Controller priority selection.
- Stale telemetry fallback.
- Buffer record ordering.
 
### 4.2 Component and Integration Testing
 
Integration testing shall verify interactions among Bridges, Device Components, Channels, Controllers, the Scheduler, local storage, and transport services.
 
Examples include:
 
- Device polling through a Bridge.
- Register-to-Channel mapping.
- Channel-to-setpoint mapping.
- Controller writes through a Device Component.
- Scheduler precedence across multiple Controllers.
- Backend telemetry ingestion.
- UI retrieval of live and historical telemetry.
 
### 4.3 System Testing
 
System testing shall verify the complete Edge, Backend, and UI flow under normal and abnormal conditions.
 
Examples include:
 
- Field device to UI telemetry flow.
- UI configuration request to Edge setpoint flow.
- WAN loss and offline control.
- Offline buffering and reconnection.
- Site communication and threshold alarms.
- Multi-site monitoring.
 
### 4.4 Pilot-Site Acceptance Testing
 
Pilot-site acceptance testing shall verify the complete deployed system against the actual site single-line diagram, asset inventory, communications, operating parameters, and safety conditions.
 
This testing shall include physical equipment observations, not only simulated or software-only checks.
 
## 5. Test Environments
 
### 5.1 Unit and Development Environment
 
The development environment shall provide:
 
- OpenEMS components and dependencies.
- Unit-test execution.
- Mock or simulated device values.
- Test configuration snapshots.
- Local logs and diagnostics.
 
### 5.2 Integration Environment
 
The integration environment shall provide:
 
- Selected supported Edge hardware.
- A controlled field-bus or device simulator.
- Inverters, batteries, meters, and generator controllers where available.
- EnerOS Backend and UI instances.
- Test WAN disconnection controls.
- Configuration and alarm test paths.
 
### 5.3 Pilot-Site Environment
 
The pilot environment shall represent the deployed commercial, industrial, or mini-grid site.
 
It shall contain:
 
- Approved field devices.
- Verified electrical and network wiring.
- Recorded site operating limits.
- A commissioned EnerOS Edge gateway.
- Backend and UI connectivity.
- Safe authorization and escalation procedures.
 
## 6. Test Data and Fixtures
 
Test data shall cover:
 
- Normal solar, grid, load, battery, and generator states.
- Low and high battery state of charge.
- Grid import and export directions.
- Battery charge and discharge signs.
- Meter polarity and CT orientation scenarios.
- Communication timeout and stale telemetry.
- Invalid or out-of-range values.
- Schedule period transitions.
- Peak-limit conditions.
- Grid-loss and backup conditions.
- Concurrent Controller requests.
- Offline buffer and replay scenarios.
 
## 7. Functional Test Areas
 
### 7.1 Field-Device Integration
 
| Test ID | Test | Expected Result | Related Requirements |
|---|---|---|---|
| TC-FDI-01 | Poll a supported inverter | Telemetry reaches standardized Channels without communication failure. | FR-01, FR-11, FR-17 |
| TC-FDI-02 | Poll a supported battery or BMS | Battery telemetry and state of charge are available. | FR-02, FR-13 |
| TC-FDI-03 | Poll a grid/load meter | Grid and load values match physical meter measurements. | FR-03, FR-12 |
| TC-FDI-04 | Poll a backup generator controller and the generator meter | Generator status is available where supported. Generator active power and energy match the meter. | FR-04 |
| TC-FDI-05 | Test Modbus TCP communication | Bridge reads and writes configured data successfully. | FR-05 |
| TC-FDI-06 | Test Modbus RTU communication | Serial polling completes with valid register mapping. | FR-05 |
| TC-FDI-07 | Test SunSpec communication | Supported SunSpec data maps to Channels. | FR-06 |
| TC-FDI-08 | Test CAN communication | CAN telemetry and commands operate on supported hardware. | FR-07 |
| TC-FDI-09 | Disconnect a field device | Communication state changes, and the Channels of the device become communication failed. | FR-09, FR-19 |
| TC-FDI-10 | Test an applicable vendor API integration | Vendor API data maps to Channels and supported commands are accepted by the device. | FR-08 |
| TC-FDI-11 | Configure a field protocol and register mapping in an Edge component | The configured mapping is applied and the resulting Channel values match the source device values. | FR-10 |
 
### 7.2 Channel, Sign, and Telemetry Collection Validation
 
| Test ID | Test | Expected Result | Related Requirements |
|---|---|---|---|
| TC-CH-01 | Validate grid import/export signs | Import is positive and export is negative. | FR-12 |
| TC-CH-02 | Validate battery charge/discharge signs | Discharge is positive and charge is negative. | FR-12 |
| TC-CH-03 | Apply scaling and unit conversion | Values match physical meter or device readings. | FR-14 |
| TC-CH-04 | Introduce an invalid or stale value | Channel quality becomes invalid or stale. | FR-19, FR-20 |
| TC-CH-05 | Write an allowed setpoint | Value reaches the target device Channel. | FR-15 |
| TC-CH-06 | Replace vendor mapping | Controller behavior continues unchanged. | FR-16 |
| TC-CH-07 | Measure the polling interval for control-critical data on target hardware | Control-critical telemetry is collected at approximately one-second intervals where supported by the hardware. | FR-18 |
| TC-CH-08 | Check Edge clock synchronization and simulate an NTP outage | The Edge system clock synchronizes with NTP and recovers after the outage. | FR-21, NFR-08 |
| TC-CH-09 | Review Edge logs after device communication and control events | Device communication and control events are recorded in the system logs. | FR-22, NFR-13 |
 
### 7.3 Local Control
 
| Test ID | Test | Expected Result | Related Requirements |
|---|---|---|---|
| TC-CTRL-01 | Run local Controller cycle | Edge executes control without WAN. | FR-23, NFR-01 |
| TC-CTRL-02 | Run two conflicting Controllers with simultaneous requests | Scheduler applies exactly one effective priority setpoint per controlled channel per control cycle, with no conflicting writes. | FR-24 to FR-26 |
| TC-CTRL-03 | Apply a hardware limit | A command outside the limit is not written. | FR-27 |
| TC-CTRL-04 | Set Controller to automatic | Controller reports automatic and runs. | FR-28 |
| TC-CTRL-05 | Set Controller to off or manual | Controller does not issue automatic writes. | FR-28 |
| TC-CTRL-06 | Produce an asset safety fault | Relevant control stops or limits and an incident state is visible. | FR-29, NFR-14 |
 
### 7.4 Operating Modes
 
| Test ID | Test | Expected Result | Related Requirements |
|---|---|---|---|
| TC-MODE-01 | Excess PV with low grid demand | Self-consumption behavior charges battery or follows configured mode. | FR-30, FR-31 |
| TC-MODE-02 | Load demand exceeds PV | Battery or grid behavior follows configured rules. | FR-30, FR-31 |
| TC-MODE-03 | Grid demand reaches peak limit. Repeat with a generator running, once on-grid where the site allows it and once off-grid | Peak-limit Controller requests a safe corrective setpoint. Generator power does not count towards the limit, and the limit does not apply while the site is off-grid. | FR-32 |
| TC-MODE-04 | Grid loss is simulated | Backup coordination enters the configured outage state. | FR-33, FR-34 |
| TC-MODE-05 | Generator start condition occurs | Generator rule executes only within configured limits. | FR-34 |
| TC-MODE-06 | ToU period changes at a site whose timezone is not UTC. Repeat across a daylight saving change, using a simulated clock and a timezone that has one | Active schedule switches at the configured period in the site timezone, including after the daylight saving change. | FR-35, FR-37 |
| TC-MODE-07 | ToU schedule is reconfigured | New schedule applies locally after validation. | FR-36, FR-37 |
 
### 7.5 Offline Operation and Replay
 
| Test ID | Test | Expected Result | Related Requirements |
|---|---|---|---|
| TC-OFF-01 | Disconnect WAN from a running site | Local control and telemetry polling continue. | FR-38, FR-39 |
| TC-OFF-02 | Generate telemetry while WAN is offline | Every Channel with Backend history has records in persistent local storage at its configured buffer interval (default 5 minutes), with quality state. | FR-40 |
| TC-OFF-03 | Reconnect WAN | Edge reconnects and resumes synchronization. | FR-41 |
| TC-OFF-04 | Replay buffered telemetry | Backend receives chronological buffered records. | FR-41, FR-42 |
| TC-OFF-05 | View historical gap after replay | Historical charts show complete reconciled data. | FR-42 |
| TC-OFF-06 | Apply local schedule while offline | Schedule operates using stored configuration. | FR-43 |
| TC-OFF-07 | Reconnect and receive remote configuration | Edge acknowledges and applies valid authorized changes. | FR-50 |
| TC-OFF-08 | Fill the local buffer past its warning and alarm thresholds while WAN is offline | A storage warning is recorded at the warning threshold (default 80%), and a high-severity alarm is raised at the alarm threshold (default 95%). Records that the Backend has already acknowledged do not count towards either threshold. | FR-44 |
| TC-OFF-09 | Record alarms and events, fill the local buffer beyond its capacity while WAN is offline, then reconnect WAN | The oldest records are deleted first, new telemetry is still recorded, and local control continues without interruption. The lost time range is logged, reported to the Backend after reconnection, and shown as a gap in historical charts. All recorded alarms and events are preserved with their original timestamps and reach the Backend after reconnection. | FR-38, FR-39, FR-40, FR-44 |
| TC-OFF-10 | Interrupt the WAN during replay so that a storage acknowledgement is lost, then reconnect | The Edge keeps the unacknowledged records and sends them again. The Backend stores each record once and acknowledges it. Historical charts show no missing or duplicate values. | FR-41, FR-42 |
| TC-OFF-11 | Stop the Backend time-series database while the Edge stays connected, then restore it | The Backend does not acknowledge records it has not stored. The Edge keeps them and replays them after the database recovers, leaving no gap in historical charts. | FR-42 |
| TC-OFF-12 | Build up a large backlog while WAN is offline, reconnect over a limited connection, then raise an alarm and send a remote command during replay | Live telemetry resumes on reconnection, and the alarm and the command are handled without waiting for replay. Buffered records arrive in chronological order, and replay stays within the configured rate limit. | FR-41 |
| TC-OFF-13 | Replay a record for a Channel and interval that already has a stored record with a different sequence identifier and a different value | The Backend keeps the first stored record, acknowledges the new one, and logs the difference. The Edge does not send the new record again. | FR-42 |
| TC-OFF-14 | Replay buffered records for a period where some intervals already have live values and others have none | The Backend keeps the live values, stores buffered records only for the intervals with none, and acknowledges every record. Historical charts and exports show no interval twice. | FR-42 |
 
### 7.6 Backend and UI
 
| Test ID | Test | Expected Result | Related Requirements |
|---|---|---|---|
| TC-BACK-01 | Connect multiple Edge instances | Backend distinguishes and displays each site. | FR-45 |
| TC-BACK-02 | Send live telemetry | Backend receives and serves current values. | FR-46 |
| TC-BACK-03 | Query historical telemetry | Backend returns stored time-series data. | FR-47 |
| TC-BACK-04 | Disconnect an Edge | Backend and UI mark site offline. | FR-48 |
| TC-BACK-05 | Trigger threshold alert | Backend and UI show the configured alert. | FR-49, FR-57 |
| TC-BACK-06 | Send remote schedule update | Target Edge applies the update and acknowledges it. | FR-50 |
| TC-BACK-07 | Request live and historical data from the UI through the Backend | Backend serves current and historical values to the UI end to end. | FR-51 |
| TC-UI-01 | Open live power-flow view. Repeat with a generator running, then view the energy totals for that period | Solar, grid, battery, load, and generator values match site state. Grid power and grid import energy do not include the generator, whose power and energy are shown separately. | FR-54 |
| TC-UI-02 | Open historical chart on a device set to a different timezone from the site. Then select another timezone | Selected Channel and period display correctly. Times and daily totals use the site timezone by default, then the selected one, and the UI names the timezone in use. | FR-56 |
| TC-UI-03 | Trigger communication alarm | Alarm state is visible and actionable. | FR-55, FR-57 |
| TC-UI-04 | Submit authorized setpoint | Setpoint reaches Edge and returns state. | FR-58 |
| TC-UI-05 | Submit unauthorized setpoint | Change is rejected or not exposed. | NFR-12 |
| TC-UI-06 | View site while WAN is down | UI identifies offline state without showing stale data as live. | FR-48, FR-60 |
| TC-UI-07 | Open live site data in a supported web browser | Live site data is accessible and current in the browser. | FR-52, NFR-16 |
| TC-UI-08 | Open live and historical data on a mobile device | Live and historical data are accessible and usable on a mobile viewport. | FR-53, NFR-16 |
| TC-UI-09 | View and manage Time-of-Use schedules as an authorized user | Configured schedules are displayed and an authorized change is applied; an unauthorized user cannot change them. | FR-59, NFR-12 |
| TC-UI-10 | Export the history of an assigned site for a period with a known communication gap, once with each role. Then request an export for a site that is not assigned to the user | Each role receives an Excel file for the selected site and period. Its values match the stored history, its times are in the site timezone, and the gap is marked as missing or left out, never shown as zero. The export for the unassigned site is refused. | FR-75, NFR-12 |
 
### 7.7 Commissioning and Handover
 
| Test ID | Test | Expected Result | Related Requirements |
|---|---|---|---|
| TC-COMM-01 | Load a site configuration template | Device and protocol Components activate correctly. | FR-61 |
| TC-COMM-02 | Map a physical asset | Channel values correspond to the asset. | FR-62 |
| TC-COMM-03 | Export Edge configuration from a site with known test secrets. Repeat with a secret in a field that is not marked as a password | Snapshot contains the active configuration and names the secrets the site needs. No test secret appears in it, in plain or encrypted form. An export that would reveal a secret is blocked and names the field. | FR-63, FR-67 |
| TC-COMM-04 | Restore Edge configuration | Components that need a secret stay inactive until it is entered, and no masked value is stored as a secret. Edge then recovers mapped configuration and known operating state. | FR-63, FR-67 |
| TC-COMM-05 | Validate meter signs | UI direction matches physical flow. | FR-65 |
| TC-COMM-06 | Complete commissioning checklist | All commissioning checks have evidence and sign-off. | FR-66 |
| TC-COMM-07 | Compare live telemetry against physical meter and equipment values | Live telemetry matches configured physical meter and equipment values within the commissioning tolerance. | FR-64 |
| TC-COMM-08 | Replace an Edge gateway and recover its secrets | The Platform Administrator or the named backup approver approves the release. The new gateway connects with a new Edge identity key, and the Backend rejects the old key without a restart. The other secrets are entered on site and the components activate. The release and the entry are recorded without secret values. | FR-67, NFR-11, NFR-13 |
 
### 7.8 Operating-System Service Coverage
 
The table maps each operating-system service to the test cases that verify it. It adds no new test cases.
 
| Operating system service | Test cases |
|---|---|
| Device drivers and hardware abstraction | TC-FDI-01 to TC-FDI-11, TC-CH-01 to TC-CH-06, TC-NFR-04 |
| Process scheduler | TC-CTRL-01, TC-CTRL-02, TC-NFR-02, TC-NFR-15 |
| Memory and resource protection | TC-CH-04, TC-CTRL-03, TC-CTRL-06, TC-REC-06, TC-REC-07, TC-NFR-10, TC-NFR-14 |
| Persistent storage and recovery | TC-OFF-01 to TC-OFF-14, TC-COMM-03, TC-COMM-04, TC-COMM-08, TC-REC-01 to TC-REC-03, TC-REC-08 to TC-REC-12, TC-NFR-03, TC-NFR-07, TC-NFR-09 |
| System interfaces | TC-BACK-01 to TC-BACK-07, TC-UI-01 to TC-UI-10, TC-CMD-01 to TC-CMD-11, TC-REC-04, TC-REC-05, TC-NFR-11, TC-NFR-12 |
| Applications | TC-MODE-01 to TC-MODE-07, TC-NFR-06 |
 
### 7.9 Remote Commands
 
| Test ID | Test | Expected Result | Related Requirements |
|---|---|---|---|
| TC-CMD-01 | Send a setpoint with a valid expiry and end time, and keep WAN connected until the end time passes | The setpoint is applied. At its end time the Edge ends it, returns the Channel to local schedules and Controllers, and reports it as ended. | FR-69 |
| TC-CMD-02 | Deliver a command to the Edge after its expiry time | The Edge rejects the command as expired and writes nothing to the field device. | FR-68 |
| TC-CMD-03 | Submit a command while the site is known to be offline, then reconnect WAN | The Backend refuses the command and tells the operator. Nothing is delivered after reconnection. | FR-68 |
| TC-CMD-04 | Disconnect WAN after a command is sent but before the Edge replies, then reconnect. Repeat for a command that reached the Edge and one that did not | The result shows as unknown during the outage. A command that reached the Edge reports its original result without a second field write. A command that did not is marked expired and is not resent. | FR-68 |
| TC-CMD-05 | While the Edge clock is not synchronized, send a setpoint, an operating mode change, a request to enter the safe state, and a request to end it. Repeat with the Edge clock ahead of and behind the correct time | The Edge accepts only the request to enter the safe state, and records that its expiry was not checked. It rejects the other commands and reports the reason. | FR-68, FR-74 |
| TC-CMD-06 | Disconnect WAN while a remote setpoint is active | The Edge ends the setpoint at its end time and returns to local control without WAN. | FR-38, FR-69 |
| TC-CMD-07 | Restart the Edge while a remote setpoint is active, and bring it back after the end time. Repeat, and bring it back before the end time | The setpoint is not restored in either case, and the Channel returns to local control. The Edge reports the setpoint as ended because of the restart. | FR-69 |
| TC-CMD-08 | Submit two configuration updates while the site is offline, one of them based on an outdated configuration version, then reconnect WAN | The Edge validates and applies the current update, and rejects the outdated one as superseded. | FR-50 |
| TC-CMD-09 | While the site is offline, submit a remote configuration update and change a different setting on site, then reconnect WAN | The on-site change stays active under a new configuration version. The Edge reports it, rejects the remote update as superseded, and the update is not merged or sent again. The author sees what changed on site. | FR-43, FR-50 |
| TC-CMD-10 | With WAN connected, prepare two updates from the same configuration version and submit both. Repeat with one remote update and one change made on site: on-site change first, on-site change last, and on-site change and on-site delete while the update is being applied | Of two remote updates, only the first to reach the Edge is applied. The second is rejected as superseded, and the active configuration contains no part of it. An on-site change made first makes the remote update superseded. One made last is applied as the next version. One made while the update is being applied is refused, except a delete, which is kept while the update is undone and marked superseded. | FR-50 |
| TC-CMD-11 | While a remote setpoint is active, send a newer one for the same Channel that Edge rejects, then one that it applies. Let the applied one reach its end time before the end time of the first | The rejected setpoint changes nothing. The applied one takes effect with no return to local control in between, and the first is reported as ended because it was replaced. When the applied one ends, the Channel returns to local control and the first does not resume. | FR-69 |
 
### 7.10 Recovery, Audit, and Safe State
 
| Test ID | Test | Expected Result | Related Requirements |
|---|---|---|---|
| TC-REC-01 | Back up the Backend, restore it to a clean environment, and reconnect an Edge | Telemetry history, the site and Edge directory, user accounts and roles, configuration history, and alarm and audit records match the backup. An Edge identity key revoked before the restore is still rejected, including one revoked after the backup was taken. | FR-70, FR-73 |
| TC-REC-02 | Upgrade Edge, Backend, and UI to a newer approved release | The configuration and the buffered telemetry are kept. Automatic control resumes only after configuration, communication, and hardware limits are verified. | FR-71 |
| TC-REC-03 | Make an upgrade fail, then roll back | The previous release and the known-good configuration are active again. A credential revoked before the rollback stays invalid. Automatic control resumes only after verification. | FR-71, FR-73 |
| TC-REC-04 | Perform each type of action listed in FR-72, including a failed login and a refused action, then try to change an audit record | Each action has a record with the user or system identity, action, site, time, and result. No secret value appears. The change to the audit record is refused. | FR-72 |
| TC-REC-05 | Replace one credential of each type that EnerOS uses, and revoke an Edge identity key while its Edge is connected | The replacements work and the old credentials do not. The Backend closes the open connection and rejects the old key without a restart. Each change is recorded without the value. | FR-72, FR-73 |
| TC-REC-06 | Put one asset, then the whole site, into the safe state from the UI. Repeat from the local safe state page with the WAN disconnected, and with one device disconnected | EnerOS stops automatic control of the selected assets, and each one is in its recorded safe condition. Assets that were not selected stay under control. The asset with the disconnected device is shown as unconfirmed, not as safe, and an alarm is raised. Requests made without the WAN appear in the Backend after reconnection. | FR-74 |
| TC-REC-07 | Restart the Edge while the safe state is active, then try to end the safe state as an unauthorized user, as an authorized user without a reason, and as an authorized user with a reason. Do this from the UI and from the local safe state page. Repeat with one device disconnected | The safe state is still active after the restart. The unauthorized attempt and the attempt without a reason are refused. Automatic control resumes only after the authorized user ends the safe state with a reason. The asset with the disconnected device stays in the safe state. Each attempt is recorded with the user. | FR-74, NFR-12 |
| TC-REC-08 | Back up the Backend, let connected Edges store more telemetry, and replay one outage that began before the backup. Restore the backup with one Edge offline, then reconnect it. Repeat with a kept period shorter than the age of the backup | Each Edge sends again the records stored since the backup, including the replayed ones. The offline Edge does so after it reconnects. Each record is stored once with its original timestamp, and historical charts show no gap. No remote command is repeated. In the repeat, the range the Edge no longer holds is reported and shown as a gap. | FR-42, FR-70 |
| TC-REC-09 | Make the Edge service stop unexpectedly. Repeat with one device disconnected, and with the safe state active | The gateway restarts the service without approval and records the restart. Each asset returns to automatic control only after its hardware limits, communication, and Channels are verified. The asset with the disconnected device stays out of automatic control and an alarm is raised. An active safe state stays active. No power electronics are reset. The restart appears in the Backend. Except for the asset with the disconnected device, and while no safe state is active, local control is back within 5 minutes of the failure. | FR-23, FR-29 |
| TC-REC-10 | Make the Edge service stop repeatedly until it passes the restart limit, then restart the gateway. Repeat with a different limit configured for the site | The service restarts up to the limit (default three times in 15 minutes), then stays stopped, also after the gateway restarts. The limit event is recorded, and the Backend raises the site offline alarm. The service runs again only after an approved restart. No power electronics are reset. | FR-29 |
| TC-REC-11 | Stop the control cycle of a running Edge service without stopping the service. Repeat with a service that does not finish starting, and with a different detection time configured for the site | The gateway detects the hang after the configured time (default 60 seconds), restarts the service, and records the cause. The restart counts towards the restart limit. Local control is back within 5 minutes of the failure. No power electronics are reset. | FR-23, FR-29 |
| TC-REC-12 | On a gateway with a hardware watchdog, freeze the operating system. Repeat after the restart limit was reached | The hardware watchdog restarts the gateway. The Edge service starts, and each asset returns to automatic control only after its checks pass. In the repeat, the Edge service stays stopped. No power electronics are reset. | FR-23, FR-29 |
 
## 8. Non-Functional Test Areas
 
| Test ID | Test | Expected Result | Related Requirements |
|---|---|---|---|
| TC-NFR-01 | Disconnect WAN during control cycle | Critical control continues locally. | NFR-01 |
| TC-NFR-02 | Run repeated control cycles | Scheduler behavior remains deterministic. | NFR-02 |
| TC-NFR-03 | Repeat offline test for extended period | Edge remains operational and local buffering remains usable. | NFR-03 |
| TC-NFR-04 | Replace a device implementation | Controller logic remains unchanged. | NFR-04 |
| TC-NFR-05 | Deploy a similar site template | Configuration reuse works with site-specific values. | NFR-05 |
| TC-NFR-06 | Add a modular Component | Core system remains operational. | NFR-06 |
| TC-NFR-07 | Restart Edge with buffered data | Stored configuration and records recover safely. | NFR-07 |
| TC-NFR-08 | Compare system time and telemetry timestamps, and inspect stored and exchanged timestamps | Time values remain synchronized and accurate. Stored and exchanged timestamps are in UTC. | NFR-08 |
| TC-NFR-09 | Query data after reconnection | Backend retains historical records. | NFR-09 |
| TC-NFR-10 | Introduce stale telemetry | UI does not present stale values as live current values. | NFR-10 |
| TC-NFR-11 | Inspect transport and credentials. Try an unencrypted connection to Backend, and a connection with an invalid certificate. Scan the ports of the Backend host from another machine | Telemetry and configuration use secure connections and protected credentials. The unencrypted connection and the invalid certificate are refused. The scan finds no unencrypted port behind the TLS proxy. | NFR-11 |
| TC-NFR-12 | Log in on Keycloak's own page, then try a login that sends the password to Keycloak without using that page. Test unauthorized access, including default passwords, a user with no role on the site, each action that the role table does not allow for each role, a Commissioning Engineer after handover, access to the admin consoles from another machine, and the REST and Modbus write interfaces. Repeat the role tests for the UI requests that do not pass through the permission check. Then start Backend without the permission check, and stop the check while a user is connected | The login on Keycloak's page works, and the other login is refused. Unauthorized configuration and commands are rejected. Default passwords do not work, the admin consoles cannot be reached, and write interfaces without a documented need are off. Without the permission check, the UI connection is closed and open sessions end. | NFR-12 |
| TC-NFR-13 | Review logs after a fault | Logs identify site, Channel, timestamp, and failure context. | NFR-13 |
| TC-NFR-14 | Attempt command beyond hardware limit | Command is rejected or limited locally. | NFR-14 |
| TC-NFR-15 | Run conflicting Controllers over repeated cycles | No oscillation occurs, and each controlled channel receives one effective setpoint per cycle with no incompatible setpoint writes. | NFR-15 |
| TC-NFR-16 | Open UI on browser and mobile viewports | Views remain usable and information is readable. | NFR-16 |
| TC-NFR-17 | Trigger communication and threshold alarms | Alerts reach the defined test route or configured alert view. | NFR-17 |
| TC-NFR-18 | Complete incident escalation | Logs include site ID and timestamp. | NFR-18 |
 
## 9. Safety Test Procedure
 
Safety tests shall be performed only after hardware limits and physical operating rules are documented for the test site.
 
The test procedure shall:
 
1. Isolate or simulate the controlled asset where possible.
2. Verify backup power and normal recovery procedures.
3. Record hardware-rated limits and operational boundaries.
4. Test the safety or grid-limit Controller first.
5. Introduce a conflicting lower-priority request.
6. Verify that no unsafe setpoint reaches the field device.
7. Restore the system to a known safe state.
8. Capture logs and timestamps.
9. Sign off with the responsible commissioning engineer.
 
EnerOS shall never be used to repeatedly force-reset power electronics after a safety trip or persistent fault.
 
## 10. Incident and Recovery Tests
 
### 10.1 Device Communication Loss
 
Test steps:
 
1. Disconnect or isolate a field device.
2. Confirm communication failure state.
3. Verify physical or network troubleshooting indicators.
4. Restore the communication path.
5. Verify Channel recovery and stale-state clearing.
 
### 10.2 Telemetry Mismatch
 
Test steps:
 
1. Introduce a known sign or scaling mismatch.
2. Verify the mismatch against the physical meter.
3. Correct CT orientation or register mapping.
4. Verify corrected Channel values in UI.
 
### 10.3 Offline Site
 
Test steps:
 
1. Disconnect WAN while local equipment remains active.
2. Verify local control and telemetry.
3. Generate enough buffered telemetry for replay verification.
4. Reconnect WAN.
5. Verify gap backfill and site return to online state.
 
### 10.4 Conflicting Controllers
 
Test steps:
 
1. Activate two Controllers requesting incompatible setpoints.
2. Verify Scheduler priority.
3. Verify effective setpoint in logs or UI.
4. Verify exactly one effective setpoint per controlled channel per control cycle and no conflicting field write.
 
## 11. Acceptance Criteria
 
EnerOS MVP acceptance shall require:
 
- All applicable SRS functional requirements have passed test cases.
- All critical security and safety requirements have passed targeted testing.
- Supported core assets report accurate telemetry to the UI.
- Telemetry sign and scaling match validated physical measurements.
- Core operating modes execute against configured site parameters.
- Each controlled channel receives exactly one effective setpoint per control cycle, with no conflicting writes, in the conflict test cases.
- Hardware-boundary conditions are enforced.
- Edge control continues during WAN interruption.
- Persistent telemetry buffering and replay work after reconnection.
- Multiple Edge instances report independently to Backend.
- Basic communication and threshold alarms are visible.
- Commissioning, configuration export, handover, and troubleshooting evidence are complete.
- The outcome measures defined in the Problem Statement are measured against the recorded pilot baseline, once their targets are confirmed.
- Critical failures are logged with site, Channel, or timestamp context.
- Remaining open items are documented and accepted as non-blocking where applicable.
 
## 12. Requirements Traceability
 
Each requirement shall be linked to:
 
- One or more test case IDs.
- A test environment.
- An implementation or configuration element.
- Test evidence.
- A pass, fail, or blocked status.
 
A requirement may be accepted only after test evidence is reviewed and approved.
 
## 13. Defect Severity
 
| Severity | Description | Acceptance Impact |
|---|---|---|
| Critical | Can cause unsafe control, hardware damage, loss of critical control, or data loss. | Blocks acceptance. |
| High | Prevents core MVP operation or a major user workflow. | Blocks acceptance until resolved. |
| Medium | Degrades monitoring or operation but has a practical workaround. | Requires documented disposition. |
| Low | Minor presentation or usability issue. | May be deferred under approval. |
 
## 14. Test Evidence
 
Test evidence shall include:
 
- Test case identifier.
- Execution date and environment.
- Configuration and software version.
- Device model and firmware information.
- Before-and-after logs.
- Screenshots or exported UI views where appropriate.
- Telemetry and setpoint records.
- Defect references.
- Tester and reviewer sign-off.
 
## 15. Entry and Exit Criteria
 
### 15.1 Entry Criteria
 
- SRS and architecture documents are available.
- Test hardware and supported devices are available.
- Test configuration is controlled.
- Backend and UI deployments are reachable.
- Commissioning and safety responsibilities are assigned.
 
### 15.2 Exit Criteria
 
- All critical and high defects are resolved or explicitly accepted.
- Pilot-site acceptance checks are complete.
- Requirements are traced to passed tests.
- Offline and replay tests are complete.
- Hardware and operational sign-off is complete.
 
## 16. Open Test Decisions
 
The following values shall be established during implementation or pilot preparation:
 
- Exact core hardware test matrix.
- Poll and timeout profiles.
- Simulated or physical pilot conditions.
- Numeric offline duration and buffer depth.
- Numeric latency and availability targets.
- Exact alarm conditions and notification routes.
- Pilot KPI thresholds.
- Test and production environment separation.
 
These decisions shall not prevent initial test implementation, scenario definition, or simulator-based verification.
 