# EnerOS Deployment and Commissioning Plan
 
## 1. Introduction
 
### 1.1 Purpose
 
This document defines the planned process for preparing, deploying, configuring, testing, handing over, and accepting an EnerOS site, the field deployment of the modular energy operating system.
 
It combines the system architecture, hardware integration, data, security, and test requirements into a repeatable field process.
 
### 1.2 Related Documents
 
- [EnerOS Problem Statement](problem-statement.md)
- [EnerOS Product Concept](product-concept.md)
- [EnerOS Software Requirements Specification](software-requirements-specification.md)
- [EnerOS System Architecture Document](system-architecture-document.md)
- [EnerOS Hardware and Protocol Integration Plan](hardware-and-protocol-integration-plan.md)
- [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md)
- [EnerOS Security and Access Control Plan](security-and-access-control-plan.md)
- [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md)
- [EnerOS API and Interface Specification](api-and-interface-specification.md)
 
## 2. Deployment Objectives
 
Deployment shall:
 
- Establish a safe and repeatable installation process.
- Connect verified field assets to EnerOS Edge.
- Validate telemetry, scaling, polarity, and units.
- Verify local control and hardware boundaries.
- Verify WAN resilience and offline telemetry buffering.
- Verify Backend and UI visibility.
- Test alarms and operational handover.
- Produce complete configuration and acceptance evidence.
 
### 2.1 Operating-System Services and Deployment Areas
 
The table maps each operating-system service to the deployment areas of this plan that verify it. It adds no new requirements.
 
| Operating system service | EnerOS deployment area | Section |
|---|---|---|
| Device drivers and hardware abstraction | Network readiness, device reachability, Device Component configuration, and Channel mapping | 5.4, 8, 9 |
| Process scheduler | Controller state, Scheduler priority, and the conflict test, with one effective setpoint per controlled channel per control cycle | 9.3, 11.1, 11.4 |
| Memory and resource protection | Hardware-limit verification, safety boundary test, and the go-no-go blockers | 11.3, 19 |
| Persistent storage and recovery | Offline failover test, configuration export and backup, and commissioning evidence | 12, 15, 18 |
| System interfaces | Backend and UI verification, alarm test, and security commissioning | 13, 14 |
| Applications | Operating-mode tests, Time-of-Use schedule transition, and operator handover | 11.2, 16 |
 
## 3. Deployment Roles
 
### 3.1 Deployment Lead
 
The deployment lead shall:
 
- Coordinate field and technical activities.
- Ensure required approvals and prerequisites are complete.
- Maintain the commissioning schedule.
- Resolve blockers and escalations.
- Complete the commissioning sign-off record.
 
### 3.2 Electrical or Systems Engineer
 
The electrical or systems engineer shall:
 
- Verify equipment ratings and safety boundaries.
- Approve hardware configuration.
- Verify CT and meter orientation.
- Approve control test conditions.
- Escalate hardware faults according to site procedures.
 
### 3.3 EnerOS Commissioning Engineer
 
The EnerOS commissioning engineer shall:
 
- Configure Edge Components and Bridges.
- Verify protocol settings and Channel mappings.
- Test Controller and Scheduler behavior.
- Verify local and remote visibility.
- Export and secure the configuration snapshot.
 
### 3.4 Site Operator
 
The site operator shall:
 
- Receive operational handover.
- Verify dashboard and alarm access.
- Perform or witness routine recovery procedures.
- Record known operating limitations.
- Escalate incidents through approved channels.
 
## 4. Deployment Lifecycle
 
```text
Planning
  -> Site Readiness
  -> Physical Bring-Up
  -> Configuration
  -> Telemetry Verification
  -> Control Verification
  -> Offline Verification
  -> Backend and UI Verification
  -> Handover
  -> Acceptance
```
 
## 5. Pre-Deployment Requirements
 
### 5.1 Site Information
 
Before deployment, collect:
 
- Site name and location.
- Site timezone, such as `Africa/Nairobi`.
- Results of the data-protection checks in Section 17.4 of the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md).
- Site responsible person.
- Single-line diagram.
- Asset inventory.
- Device models and firmware.
- Rated capacities.
- Network and communication requirements.
- Grid and tariff information.
- Operating and hardware limits.
- Backup power requirements.
- Escalation contacts.
 
### 5.2 Asset Inventory
 
Record for each inverter, battery, meter, and generator:
 
- Manufacturer.
- Model.
- Serial number.
- Firmware version.
- Rated capacity.
- Communication protocol.
- Network address or bus ID.
- Supported commands and limits.
- Fault or protection behavior.
 
For each generator, also record the meter that measures its power and energy.
 
### 5.3 Tariff and Operating Parameters
 
Record:
 
- Grid import and export limits.
- Battery minimum and maximum state of charge.
- Battery charge and discharge limits.
- Generator start and stop rules.
- Time-of-Use periods.
- Peak-demand limits where required.
- Self-consumption configuration.
- Backup operating rules.
 
### 5.4 Network Readiness
 
Verify:
 
- Physical port availability.
- Ethernet or serial cabling.
- IP address and subnet settings.
- Modbus Unit IDs.
- Baud rates and bus termination.
- CAN settings where applicable.
- Outbound access to EnerOS Backend.
- NTP time synchronization availability.
- Local field network separation.
 
### 5.5 Edge Hardware Readiness
 
Verify:
 
- Industrial gateway or controller.
- Mounting and environmental suitability.
- Reliable backup or UPS power.
- Local persistent storage.
- Hardware watchdog enabled, where the gateway has one.
- Required serial or network interfaces.
- Remote access process.
- Credential protection.
 
## 6. Deployment Environment Preparation
 
### 6.1 Development and Factory Preparation
 
Before shipment or on-site work:
 
- Prepare a controlled Edge image or configuration package.
- Verify OpenEMS Edge components and dependencies.
- Prepare the site configuration template.
- Prepare hardware profile mappings.
- Verify that the Edge image and configuration template contain no site secrets.
- Verify configuration export and restore.
- Apply required security credentials.
- Replace all default passwords and apply the secure setup rule in Section 15.1 of the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md).
- Record software and firmware versions.
 
### 6.2 Factory Checks
 
Where possible, perform:
 
- Edge boot and startup test.
- Bridge configuration test.
- Simulated telemetry test.
- Local control loop test.
- WAN disconnection test.
- Buffer and replay test.
- Backend and UI connectivity test.
- Configuration export test.
 
## 7. Physical Installation
 
### 7.1 Edge Installation
 
Install the Edge gateway:
 
- Mount securely.
- Connect to backup or UPS power.
- Connect required field-network interfaces.
- Connect serial and CAN interfaces where used.
- Verify storage and system status.
- Apply controlled local or remote administrative access.
 
### 7.2 Field-Network Installation
 
For Ethernet networks:
 
- Verify cable type and link state.
- Confirm IP addresses and subnet masks.
- Verify gateway and DNS configuration.
- Verify outbound Backend connectivity.
 
For RS-485 networks:
 
- Verify A/B polarity.
- Verify termination.
- Verify bus sharing and Unit IDs.
- Verify serial baud and parity settings.
 
For CAN networks:
 
- Verify correct interface and bitrate.
- Verify bus termination.
- Verify node identity and frame handling.
 
## 8. Device Reachability Verification
 
From EnerOS Edge, verify:
 
- Ping or network reachability.
- Modbus read response.
- SunSpec discovery.
- CAN frame receipt.
- Vendor API availability where supported.
- Register or point read success.
- Write capability where required.
 
Every device with a communication failure shall remain under diagnostic review before control activation.
 
## 9. Edge Configuration
 
### 9.1 Load Site Template
 
Load:
 
- Site configuration.
- Site timezone, in the EnerOS configuration and in the Edge operating system.
- Asset Components.
- Bridge Components.
- Channel mappings.
- Controller Components.
- Scheduler configuration.
- Operating schedules.
- Hardware limit references.
 
### 9.2 Configure Device Components
 
Configure:
 
- Asset model and firmware profile.
- Protocol parameters.
- Register or API mappings.
- Scaling and sign conversion.
- Communication timeout.
- Writable setpoints.
- Data-quality behavior.
 
### 9.3 Validate Configuration
 
Before activation, confirm:
 
- Required Channels exist.
- Component identifiers are unique.
- Controller dependencies exist.
- Setpoint Channels are writable.
- Safety limits are present.
- The site timezone in the configuration matches the timezone of the Edge operating system.
- No duplicate incompatible setpoint write exists.
- Credentials and secrets are protected.
 
## 10. Telemetry Commissioning
 
### 10.1 Read Telemetry
 
Verify live readings for:
 
- Grid active power.
- Load active power.
- PV active power.
- Battery active power and state of charge.
- Generator state, active power, and energy.
- Voltage.
- Current.
- Frequency.
- Energy.
 
### 10.2 Validate Sign Convention
 
Confirm:
 
- Grid import is positive.
- Grid export is negative.
- Battery discharge is positive.
- Battery charge is negative.
- Load consumption is positive.
- PV generation is reported as positive production.
- Generator power is positive, and the utility grid meter does not include it.
 
Where readings disagree with physical measurements:
 
1. Confirm CT and meter orientation.
2. Confirm phase assignment.
3. Check register scaling.
4. Check byte and word order.
5. Update and revalidate the mapping.
 
### 10.3 Validate Units and Scaling
 
Cross-check:
 
- kW and kVA values.
- kWh values.
- Voltage and current.
- Frequency.
- State of charge percentage.
- Source device precision.
 
## 11. Control Commissioning
 
Control commissioning shall only proceed after hardware limits and safety responsibilities are confirmed.
 
### 11.1 Controller State Verification
 
Verify:
 
- Controller is active, automatic, manual, or off as intended.
- Scheduler priority is correct.
- Required input Channels are valid.
- Hardware limits are active.
- No conflicting setpoints are requested.
 
### 11.2 Operating-Mode Tests
 
Test:
 
- Self-consumption mode.
- Peak-demand or grid-limit mode.
- Backup coordination mode.
- Time-of-Use schedule transition at the correct site time.
 
Tests shall use safe, controlled conditions and observed equipment response.
 
### 11.3 Safety Boundary Test
 
Verify:
 
- Grid limits cannot be exceeded by lower-priority requests.
- Battery reserve limits are respected.
- Battery charge/discharge limits are respected.
- Inverter limits are respected.
- Generator operating rules are respected.
- Safety or protection faults stop or limit dispatch as configured.
 
### 11.4 Conflict Test
 
Activate or simulate conflicting Controller requests and verify:
 
- Scheduler selects the intended priority.
- Lower-priority requests do not write conflicting setpoints.
- Effective setpoint is visible.
- No controller oscillation occurs.
 
Each controlled Channel shall have exactly one effective setpoint per control cycle.
 
## 12. Offline Failover Test
 
### 12.1 Pre-Test State
 
Before disconnecting WAN:
 
- Record the local system state.
- Confirm local telemetry is updating.
- Confirm control is operating normally.
- Confirm local configuration and schedules are active.
- Confirm sufficient local storage is available.
 
### 12.2 WAN Disconnection
 
Temporarily disconnect WAN and verify:
 
- Local Edge control remains active.
- Local polling continues.
- Telemetry is buffered locally.
- The Edge executes schedules and Controllers.
- Backend and UI mark the site offline.
 
### 12.3 WAN Reconnection
 
Restore WAN and verify:
 
- Edge reconnects to Backend.
- Buffered records replay chronologically.
- Backend acknowledgement occurs.
- Historical gaps backfill in UI.
- Site state returns to online.
- Live telemetry resumes normally.
 
## 13. Backend and UI Verification
 
### 13.1 Backend
 
Verify:
 
- Site appears in Backend.
- Edge identity is registered.
- Telemetry is received and stored.
- Site online state is correct.
- Configuration delivery works.
- Basic alarms can be triggered.
 
### 13.2 UI
 
Verify:
 
- Live power flow matches the actual site.
- Equipment status is correct.
- Historical charts populate.
- Times are shown in the site timezone, and the timezone is named.
- Communication states are visible.
- Alarm test paths work.
- Authorized configuration controls operate correctly.
 
### 13.3 Alarm Test
 
Trigger a safe test communication or threshold alarm and verify:
 
- Backend records the alarm.
- UI displays active status.
- Configured notification route receives the event if implemented.
- Resolution state clears after recovery.
 
## 14. Security Commissioning
 
Verify:
 
- UI authentication works on Keycloak's own login page.
- Unauthorized users cannot change configuration or setpoints.
- Edge uses registered identity.
- Secure transport is active, and unencrypted connections are refused.
- A port scan from another machine finds no unencrypted port behind the TLS proxy.
- No default password works on Edge or the admin consoles.
- The admin consoles cannot be reached from another machine.
- The Backend and its backups are hosted in Kenya, and access from outside Kenya is off unless approved.
- The REST and Modbus write interfaces are off, or the site need is documented.
- Credentials are protected.
- Configuration export contains no secrets and names the secrets the site needs.
- Site secrets are stored in the approved vault.
- The Platform Administrator and backup approver are named.
- Audit events are recorded.
- The Commissioning Engineer role on the site is removed at handover.
 
## 15. Configuration Export and Backup
 
At the end of commissioning:
 
1. Stop or freeze further configuration changes.
2. Export the active Edge configuration snapshot.
3. Record configuration version and timestamp.
4. Store the snapshot in the approved location.
5. Confirm that the snapshot contains no secrets and that the vault holds the current recovery copy of each secret it names, except the Edge identity key.
6. Record software and firmware versions.
7. Record test evidence and sign-off.
 
## 16. Operational Handover
 
Handover shall include:
 
- Site overview and single-line diagram.
- Active operating mode and schedule.
- Dashboard and alarm access.
- Communication and offline behavior.
- Routine monitoring responsibilities.
- Escalation contacts.
- Incident runbook.
- Configuration backup location.
- Vault location and the named approvers for secret recovery, without any secret values.
- Known site limitations.
 
The facility manager or operator shall confirm that they understand:
 
- How to view live and historical data.
- How to recognize offline and fault states.
- Which actions require authorized engineering support.
- How to use the troubleshooting runbook.
 
## 17. Acceptance Sign-Off
 
Acceptance shall require:
 
- Pre-deployment checks complete.
- Physical and network checks complete.
- Telemetry polarity and scaling validated.
- Controller and Scheduler behavior validated.
- Hardware boundaries documented and verified.
- Offline failover and replay passed.
- Backend and UI visibility verified.
- Alarm test passed.
- Security checks passed.
- Configuration exported and protected.
- Operator handover complete.
 
## 18. Commissioning Evidence
 
Each deployment shall retain:
 
- Commissioning checklist.
- Asset inventory.
- Device model and firmware record.
- Protocol and network settings.
- Channel mapping record.
- Meter polarity evidence.
- Control test record.
- Offline test record.
- Backend and UI verification record.
- Alarm test record.
- Configuration snapshot.
- Sign-off record.
 
## 19. Failed Commissioning or Go-No-Go
 
The site shall not be accepted for active control when:
 
- Hardware limits are unknown or unverified.
- Meter polarity or scaling is unresolved.
- Safety or grid-limit control fails testing.
- Controller conflicts cannot be resolved.
- Offline control or buffering fails.
- Field communication is unreliable.
- Configuration cannot be exported or restored.
- Authorization or credential protection is unresolved.
- The responsible engineer cannot approve safe operation.
 
Monitoring-only or controlled observation may be used if approved, but automatic control shall remain disabled until the blockers are resolved.
 
## 20. Post-Deployment Activities
 
After handover:
 
- Monitor initial operating behavior.
- Review alarm and communication state.
- Validate control stability over operating cycles.
- Record unexpected field behavior.
- Update configuration under change control.
- Export updated configuration after approved changes.
- Complete follow-up acceptance review.
 
## 21. Traceability
 
| Deployment Area | SRS Requirements |
|---|---|
| Pre-deployment and asset readiness | FR-01 to FR-10 |
| Telemetry validation | FR-11 to FR-22 |
| Control validation | FR-23 to FR-37 |
| Offline failover | FR-38 to FR-44 |
| Backend and UI | FR-45 to FR-60, FR-75 |
| Configuration and handover | FR-61 to FR-67 |
| Audit records and credentials | FR-72, FR-73 |
| Safe state | FR-74 |
| Safety and resilience | NFR-01 to NFR-18 |
| One effective setpoint per controlled Channel per control cycle | FR-26 |
| Operating-system services (Section 2.1) | SRS Section 2.1 |
 
### 21.1 Commissioning Checks and Test Plan Cases
 
The table links each commissioning area to the test cases in the [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md) that provide its test procedure and evidence.
 
| Commissioning area | Section | Test Plan Cases |
|---|---|---|
| Device reachability and Edge configuration | 8, 9 | TC-FDI-01 to TC-FDI-11, TC-COMM-01, TC-COMM-02 |
| Telemetry sign, scaling, and units | 10 | TC-CH-01 to TC-CH-03, TC-COMM-05, TC-COMM-07 |
| Controller, Scheduler, and safety boundaries | 11.1, 11.3, 11.4 | TC-CTRL-01 to TC-CTRL-06, TC-REC-06, TC-REC-07, TC-NFR-14, TC-NFR-15 |
| Operating modes and Time-of-Use schedules | 11.2 | TC-MODE-01 to TC-MODE-07 |
| Offline failover | 12 | TC-OFF-01 to TC-OFF-14, TC-NFR-01, TC-NFR-03 |
| Backend and UI verification | 13.1, 13.2 | TC-BACK-01 to TC-BACK-07, TC-UI-01, TC-UI-02, TC-UI-06 |
| Alarm test | 13.3 | TC-UI-03, TC-BACK-05, TC-NFR-17 |
| Security commissioning | 14 | TC-UI-05, TC-REC-04, TC-NFR-11, TC-NFR-12, TC-NFR-13 |
| Configuration export, backup, and secret recovery | 15 | TC-COMM-03, TC-COMM-04, TC-COMM-08 |
| Handover, acceptance, and evidence | 16, 17, 18 | TC-COMM-06, TC-NFR-18 |
 
## 22. Open Deployment Decisions
 
The following deployment details shall be completed for each site:
 
- Exact hardware and firmware versions.
- Exact protocol and network settings.
- Numerical operating limits.
- Controller priority profile.
- Gateway hardware and storage profile.
- Acceptable downtime for an Edge failure that needs an engineer.
- WAN backhaul type.
- Backend and UI credentials.
- Notification and alarm route.
- On-site operator responsibilities.
- Engineering escalation path.
 
## 23. Deployment Summary
 
EnerOS deployment shall use a controlled lifecycle from site planning through handover and acceptance, bringing the energy operating system into service on a real site.
 
It shall verify physical assets, protocol settings, telemetry sign and scaling, safe local control with one effective setpoint per controlled Channel per control cycle, offline resilience, Backend and UI visibility, security, configuration backup, and operator handover before acceptance.
 