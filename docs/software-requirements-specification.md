# EnerOS Software Requirements Specification

## 1. Introduction

### 1.1 Purpose

This Software Requirements Specification (SRS) defines the functional and non-functional requirements for the EnerOS minimum viable product (MVP).

It provides a common basis for product planning, implementation, testing, deployment, and project documentation.

### 1.2 Scope

EnerOS is a modular energy operating system built on OpenEMS. It is the common layer between field energy equipment and the control applications that run on it. It is composed of three principal software layers:

- **EnerOS Edge:** Performs local telemetry collection and real-time control.
- **EnerOS Backend:** Aggregates data, supports remote configuration, and provides fleet-level monitoring.
- **EnerOS UI:** Provides web and mobile views for status, history, configuration, and alarms.

The MVP targets commercial, industrial, and mini-grid sites using solar PV, battery storage, meters, and backup generators.

### 1.3 Related Documents

- [EnerOS Problem Statement](problem-statement.md)
- [EnerOS Product Concept](product-concept.md)

### 1.4 Definitions

- **Asset:** A physical energy system component, such as an inverter, meter, battery, or generator.
- **Bridge:** An OpenEMS component that communicates with field devices using a protocol.
- **Channel:** A standardized data point used for telemetry or control.
- **Controller:** A component that implements an energy-management strategy.
- **Edge:** The on-site EnerOS software runtime.
- **Backend:** The centralized server or cloud software used to aggregate sites and telemetry.
- **Scheduler:** The Edge component that determines controller execution and priority.
- **Effective setpoint:** The single value finally written to a controlled channel after Scheduler priority and hardware limits are applied.
- **Device profile:** A configuration that maps a supported device's protocol, registers, scaling, and limits to standardized Channels.
- **Operating layer:** The common layer of Channels, Scheduler, hardware limits, and local storage that sits between field equipment and Controllers.
- **WAN:** Wide-area network connectivity between an Edge and the Backend.
- **MVP:** The first release that establishes core hybrid-site control and monitoring.

## 2. Product Overview

EnerOS shall address fragmented, vendor-specific energy management by providing a common operating layer between field energy equipment and the control applications that run on it, standardizing field-device integration and coordinating energy assets through a local-first architecture.

EnerOS shall:

- Integrate distributed energy resources through supported communication protocols.
- Normalize vendor-specific readings into reusable channels.
- Schedule Controllers by priority and resolve conflicting requests into one effective setpoint per controlled channel.
- Enforce hardware limits before any field-device write.
- Execute critical control locally at the site.
- Continue operation during WAN disconnection.
- Buffer and synchronize telemetry during network interruptions.
- Aggregate multiple sites in a centralized Backend.
- Present live and historical data in a web and mobile UI.
- Support basic self-consumption, peak limiting, backup coordination, and time-of-use operation as Controllers on the operating layer.

### 2.1 Operating-System Services and Requirements

The table maps each operating-system service to the requirements that provide it. It adds no new requirements.

| Operating system service | EnerOS equivalent | Requirements |
|---|---|---|
| Device drivers and hardware abstraction | Bridges, device profiles, and standardized Channels | FR-01 to FR-16, NFR-04 |
| Process scheduler | Scheduler that ranks Controllers and resolves conflicts into one effective setpoint | FR-23 to FR-26, FR-28, NFR-02, NFR-15 |
| Memory and resource protection | Hardware limits enforced before field writes; stale or invalid data never treated as live; safe state for controlled assets | FR-19, FR-20, FR-27, FR-29, FR-74, NFR-10, NFR-14 |
| Persistent storage and recovery | Local storage of configuration, schedules, and telemetry; offline operation and replay; Backend backup, upgrade, and rollback | FR-38 to FR-44, FR-63, FR-70, FR-71, NFR-03, NFR-07 |
| System interfaces | Backend, UI, and configuration interfaces; secure and authorized remote changes; expiry of remote commands; audit records and credential replacement; telemetry history export | FR-45 to FR-60, FR-68, FR-69, FR-72, FR-73, FR-75, NFR-11, NFR-12 |
| Applications | Controllers for self-consumption, peak limiting, backup coordination, and time-of-use scheduling | FR-30 to FR-37, NFR-06 |

## 3. Users and Roles

### 3.1 Facility and Energy Manager

Facility and energy managers shall be able to view site performance, energy flows, historical trends, alarms, and operating state.

### 3.2 System Installer or Commissioning Engineer

System installers shall be able to configure devices and components, validate telemetry, test control behavior, test offline operation, and complete site handover.

### 3.3 Site or Fleet Operator

Site and fleet operators shall be able to monitor device health, respond to alarms, inspect historical data, and manage authorized operating parameters.

### 3.4 Platform Administrator

Platform administrators shall be able to manage users, roles, and Edge identity keys, and approve the release of site secrets.

The [EnerOS Security and Access Control Plan](security-and-access-control-plan.md), Section 8, defines the four MVP roles and the actions each role may perform.

## 4. System Context

```text
Field Devices
  -> EnerOS Edge
  -> EnerOS Backend
  -> EnerOS UI

EnerOS UI / Backend
  -> EnerOS Edge
  -> Field Devices
```

## 5. Functional Requirements

### 5.1 Field Device Integration

| ID | Requirement | Verification |
|---|---|---|
| FR-01 | EnerOS shall integrate supported inverters through the appropriate Edge bridge component. | Integration test with a supported inverter. |
| FR-02 | EnerOS shall integrate supported battery management systems or battery energy storage systems. | Integration test with supported battery hardware. |
| FR-03 | EnerOS shall integrate supported grid and load meters. | Meter telemetry compared with the physical meter. |
| FR-04 | EnerOS shall integrate supported backup generator controllers. | Generator telemetry and control test. |
| FR-05 | EnerOS shall support Modbus TCP and Modbus RTU communication where required by the core hardware. | Communication test against supported devices. |
| FR-06 | EnerOS shall support SunSpec communication where required by the core hardware. | SunSpec discovery and telemetry test. |
| FR-07 | EnerOS shall support CAN communication where required by the core hardware. | CAN telemetry and command test. |
| FR-08 | EnerOS shall support applicable vendor APIs where required by the core hardware. | Vendor API integration test. |
| FR-09 | EnerOS shall expose communication failure state for each integrated device. | Disconnect test. |
| FR-10 | EnerOS shall allow field protocols and register mappings to be configured in Edge components. | Configuration review and integration test. |

### 5.2 Device Abstraction and Channels

| ID | Requirement | Verification |
|---|---|---|
| FR-11 | EnerOS shall normalize field-device values into standardized Channels. | Inspect normalized telemetry against source values. |
| FR-12 | EnerOS shall represent active power with the OpenEMS sign convention: positive for grid import and battery discharge; negative for grid export and battery charge. | Polarity test. |
| FR-13 | EnerOS shall represent voltage, current, frequency, energy, and state of charge when supported by the field device. | Data mapping test. |
| FR-14 | EnerOS shall support scaling and unit conversion between vendor registers and normalized Channels. | Scaling test. |
| FR-15 | EnerOS shall support writable Channels for control setpoints and operating commands. | Write/read setpoint test. |
| FR-16 | EnerOS shall separate control algorithms from vendor-specific register implementations. | Configuration review and reuse test. |

### 5.3 Local Telemetry Collection

| ID | Requirement | Verification |
|---|---|---|
| FR-17 | EnerOS Edge shall poll configured field devices periodically. | Poll-cycle observation. |
| FR-18 | EnerOS Edge shall collect telemetry at approximately one-second intervals for control-critical data where supported by the hardware. | Timing test on target hardware. |
| FR-19 | EnerOS Edge shall detect stale, unavailable, or invalid telemetry. | Simulate communication loss. |
| FR-20 | EnerOS Edge shall validate telemetry scaling and units before publishing Channels. | Scaling and unit test. |
| FR-21 | EnerOS Edge shall synchronize its system clock with NTP. | Clock inspection and outage test. |
| FR-22 | EnerOS Edge shall record system logs for device communication and control events. | Log review. |

### 5.4 Real-Time Control

| ID | Requirement | Verification |
|---|---|---|
| FR-23 | EnerOS Edge shall execute configured Controllers locally. | Local execution test. |
| FR-24 | EnerOS Edge shall use a Scheduler to determine Controller execution order and priority. | Priority-order test. |
| FR-25 | Safety and grid-limit Controllers shall have priority over lower-priority optimization Controllers. | Simulate conflicting requests. |
| FR-26 | EnerOS shall resolve conflicting Controller requests so that each controlled field-device setpoint receives exactly one effective setpoint per control cycle, with no conflicting writes. | Conflict test with simultaneous requests: verify one effective setpoint per channel per cycle and no conflicting writes. |
| FR-27 | EnerOS Edge shall enforce configured hardware limits while translating setpoints into field-device commands. | Boundary test. |
| FR-28 | EnerOS Edge shall report active, automatic, manual, or off state for each applicable Controller. | State observation test. |
| FR-29 | EnerOS Edge shall not repeatedly reset power electronics after a hardware safety trip or persistent service crash. | Fault escalation test. |

### 5.5 Operating Modes

| ID | Requirement | Verification |
|---|---|---|
| FR-30 | EnerOS shall provide a basic self-consumption mode. | Scenario test with grid, PV, load, and battery values. |
| FR-31 | EnerOS shall coordinate battery charge and discharge according to configured self-consumption rules. | Battery dispatch test. |
| FR-32 | EnerOS shall provide a peak-demand limiting or grid-limit mode. | Peak-limit scenario test. |
| FR-33 | EnerOS shall provide a basic backup or outage coordination mode for configured hybrid systems. | Simulated grid outage test. |
| FR-34 | EnerOS shall coordinate solar, battery, grid, and generator behavior according to the active backup configuration. | Hybrid control test. |
| FR-35 | EnerOS shall support basic Time-of-Use schedules. | Schedule transition test. |
| FR-36 | EnerOS shall allow operating schedules and parameters to be configured for each site. | Configuration and isolation test. |
| FR-37 | EnerOS shall apply active operating schedules locally after configuration is received. | Local schedule test. |

### 5.6 Offline Operation and Telemetry Buffering

| ID | Requirement | Verification |
|---|---|---|
| FR-38 | EnerOS Edge shall continue critical local control during WAN disconnection. | Temporarily disconnect WAN. |
| FR-39 | EnerOS Edge shall continue polling and publishing local telemetry during WAN disconnection. | Offline polling test. |
| FR-40 | EnerOS Edge shall preserve live and historical telemetry locally while the WAN is unavailable. When the local buffer is full, EnerOS Edge shall delete the oldest records first and continue recording new telemetry. | Offline buffering and buffer overflow tests. |
| FR-41 | EnerOS Edge shall resume telemetry synchronization after WAN reconnection. | Reconnection test. |
| FR-42 | EnerOS Edge shall backfill synchronized historical data in the Backend and UI after reconnection. It shall keep each buffered record until the Backend confirms that the record is stored, except when the overflow rule in FR-40 applies. After that confirmation, it shall keep the record for a configurable period, 7 days by default, and send it again if the Backend asks for it after a restore. | Historical-chart reconciliation, storage confirmation, and Backend restore tests. |
| FR-43 | EnerOS Edge shall continue using locally stored configuration and schedules during WAN loss. | Offline configuration test. |
| FR-44 | EnerOS shall alert the operator if local buffering approaches or reaches a storage constraint, and shall record the time range of any telemetry lost to buffer overflow. Records kept after the Backend has confirmed them shall not trigger the alert. | Storage threshold and buffer overflow tests. |

### 5.7 Backend

| ID | Requirement | Verification |
|---|---|---|
| FR-45 | EnerOS Backend shall connect to multiple EnerOS Edge instances. | Two-or-more-site test. |
| FR-46 | EnerOS Backend shall receive live and historical telemetry from EnerOS Edge. | End-to-end telemetry test. |
| FR-47 | EnerOS Backend shall store time-series telemetry. | Query historical records. |
| FR-48 | EnerOS Backend shall display or expose site online and offline state. | Disconnect/reconnect test. |
| FR-49 | EnerOS Backend shall evaluate configured fleet-level threshold and communication alerts. | Trigger test alert. |
| FR-50 | EnerOS Backend shall deliver remote configuration and schedule updates to the target Edge instance. | Remote update test. |
| FR-51 | EnerOS Backend shall serve live and historical data to the EnerOS UI. | UI end-to-end test. |

### 5.8 User Interface

| ID | Requirement | Verification |
|---|---|---|
| FR-52 | EnerOS UI shall provide web access to live site data. | Browser test. |
| FR-53 | EnerOS UI shall provide mobile-friendly access to live and historical data. | Responsive device test. |
| FR-54 | EnerOS UI shall display live power-flow information. | Compare UI flow with physical state. |
| FR-55 | EnerOS UI shall display equipment status and communication state. | Fault and recovery test. |
| FR-56 | EnerOS UI shall display historical charts for selected Channels. | Historical query test. |
| FR-57 | EnerOS UI shall display communication and threshold alarms. | Trigger test alarms. |
| FR-58 | EnerOS UI shall permit authorized users to change supported setpoints and operating modes. | Authorized and unauthorized action test. |
| FR-59 | EnerOS UI shall permit authorized users to view and manage configured Time-of-Use schedules. | Schedule update test. |
| FR-60 | EnerOS UI shall indicate whether a site is currently reachable. | Disconnect/reconnect test. |
| FR-75 | EnerOS UI shall permit a user to export the telemetry history of an assigned site for a selected period as an Excel file. Missing values shall never be shown as zero. | History export test. |

The MVP shall use the history export of the pinned OpenEMS release for FR-75. The [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md) defines its content and accepted limits.

### 5.9 Configuration and Commissioning

| ID | Requirement | Verification |
|---|---|---|
| FR-61 | EnerOS shall allow an Edge configuration template to be loaded for a site. | Template deployment test. |
| FR-62 | EnerOS shall allow installer-defined mappings for each physical asset and communication bridge. | Configuration test. |
| FR-63 | EnerOS shall support export of the final Edge configuration snapshot, without secrets as defined in FR-67. | Export and restore test. |
| FR-64 | EnerOS shall allow comparison of live telemetry against configured physical meter and equipment values. | Commissioning test. |
| FR-65 | EnerOS shall support verification of meter sign conventions and communication polarity. | Telemetry polarity test. |
| FR-66 | EnerOS shall support a commissioning checklist covering device, network, control, offline, and handover checks. | Checklist review and pilot use. |
| FR-67 | EnerOS shall store the secrets of a site on its Edge with restricted access and shall never include them in a configuration snapshot, even encrypted. A snapshot shall name the secrets the site needs, and an export that would reveal a secret shall be blocked. After a restore or gateway replacement, EnerOS shall allow an authorized user to enter the secrets again. | Export inspection and credential recovery tests. |

### 5.10 Remote Commands

A remote command is a setpoint, an operating mode change, or a safe state request sent to EnerOS Edge through the Backend. Configuration and schedule updates are covered by FR-50.

| ID | Requirement | Verification |
|---|---|---|
| FR-68 | Every remote command shall carry an expiry time, 60 seconds after the request by default and configurable per site. EnerOS shall not queue commands for an offline site or resend them automatically, and EnerOS Edge shall reject any command that has expired or whose expiry it cannot check. The only exception is a request to enter the safe state, which EnerOS Edge shall accept when it cannot check the expiry. | Expired, offline, and reconnection command tests. |
| FR-69 | Every remote setpoint shall carry an end time. When it is reached, EnerOS Edge shall end the setpoint and return the Channel to local schedules and Controllers, without requiring the WAN. | Setpoint end time and WAN loss tests. |

### 5.11 Recovery, Audit, and Safe State

| ID | Requirement | Verification |
|---|---|---|
| FR-70 | EnerOS shall support backup and restore of Backend data: telemetry history, the site and Edge directory, user accounts and roles, configuration history, and alarm and audit records. The Backend shall be backed up at least once a day. After a restore, the Backend shall ask each Edge to send again the telemetry stored since the backup. Backup and restore of the Edge configuration are covered by FR-63. | Backend backup and restore test. |
| FR-71 | EnerOS shall support a controlled upgrade of Edge, Backend, and UI, and a rollback to the previous release and the known-good configuration when an upgrade fails. After an upgrade or a rollback, automatic control shall resume only after configuration, communication, and hardware limits are verified. | Upgrade and rollback tests. |
| FR-72 | EnerOS shall keep an audit record of logins, refused actions, configuration changes, configuration exports, remote commands, and changes to roles and credentials. Each record shall state who acted, what was done, the site, the time, and the result, shall never contain a secret value, and shall be protected from modification. | Audit record review. |
| FR-73 | EnerOS shall allow an authorized user to replace or revoke each credential it uses. EnerOS Backend shall reject a replaced or revoked Edge identity key immediately. A restore or rollback shall not make a revoked credential valid again. | Credential replacement and revocation tests. |
| FR-74 | EnerOS shall allow an authorized user to put a controlled asset, or all controlled assets of a site, into a safe state, with or without the WAN. In the safe state, EnerOS shall stop automatic control of the asset and leave it in the safe condition recorded for that asset. Automatic control shall resume only when an authorized user ends the safe state. | Safe state tests with and without WAN. |

## 6. Non-Functional Requirements

Where a numerical target is not yet available in the knowledge base, the requirement shall establish the expected behavior without inventing a final service-level value.

| ID | Requirement | Verification |
|---|---|---|
| NFR-01 | EnerOS Edge control shall execute locally and shall not require WAN round trips for critical protection and dispatch. | Disconnect critical WAN and verify control. |
| NFR-02 | EnerOS shall use a deterministic Controller scheduling mechanism. | Review Scheduler and repeated execution test. |
| NFR-03 | EnerOS shall continue edge operation across expected network interruptions. | Offline failover test. |
| NFR-04 | EnerOS shall isolate device-specific protocol and register implementation from reusable control logic. | Architecture and code review. |
| NFR-05 | EnerOS shall support configuration reuse across similar sites. | Deploy template to another target site. |
| NFR-06 | EnerOS shall be extensible with new modular Components. | Component integration test. |
| NFR-07 | EnerOS shall preserve data locally during WAN loss. | Buffer and replay test. |
| NFR-08 | EnerOS shall synchronize accurate timestamps with connected telemetry. | NTP and historical timestamp test. |
| NFR-09 | EnerOS Backend shall store and serve historical telemetry for analysis and reporting. | Data retention and query test. |
| NFR-10 | EnerOS shall display communication or invalid data states rather than misleading stale values as current. | Stale telemetry test. |
| NFR-11 | EnerOS telemetry transfer and remote configuration shall use secure connections. | Transport and credential review. |
| NFR-12 | EnerOS shall restrict configuration changes and field commands to authorized users. | Role and permission test. |
| NFR-13 | EnerOS shall provide sufficient logs to diagnose communication and controller failures. | Incident log review. |
| NFR-14 | EnerOS shall operate within the hardware limits supplied or configured for connected assets. | Safety boundary test. |
| NFR-15 | EnerOS shall avoid oscillation or conflicting commands across Controllers. | Long-duration control test. |
| NFR-16 | EnerOS shall remain usable with common web browsers and mobile devices. | Responsive and browser testing. |
| NFR-17 | EnerOS shall provide alerts for communication loss, threshold conditions, and offline sites. | Alarm trigger tests. |
| NFR-18 | EnerOS shall support troubleshooting and escalation with site ID and timestamps. | Incident process test. |

## 7. MVP Scope

### 7.1 In Scope

- Sites in Kenya only, as defined in Section 17.1 of the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md).
- OpenEMS-based Edge, Backend, and UI customization.
- Inverters, BESS, grid/load meters, and backup gensets.
- Modbus TCP/RTU, SunSpec, CAN, and applicable vendor APIs for core assets.
- Standardized telemetry and control Channels.
- Local self-consumption, peak limiting, basic backup coordination, and ToU schedules.
- Live and historical monitoring.
- Telemetry history export.
- Basic communication and threshold alarms.
- Persistent local buffering and post-reconnection synchronization.
- Site commissioning and handover workflows.
- Backend backup and restore, upgrade with rollback, audit records, credential replacement, and a safe state for controlled assets.
- Multi-site Backend aggregation.

### 7.2 Out of Scope

The following are applications that can run on the operating layer once core reliability, interoperability, and local control are proven:

- Deep specialized-load automation, including electrolysers.
- Complex EV depot charging orchestration.
- Broad smart-appliance automation.
- AI or machine-learning forecasting.
- Weather-driven optimization.
- Automated tariff arbitrage or market participation.
- Billing or ERP integrations.
- Bespoke drivers for obscure or niche hardware.
- Complex enterprise multi-tenancy and extensive white-labeling.

## 8. External Interfaces

### 8.1 Field-Device Interfaces

EnerOS Edge shall interface with supported field devices through local protocols, including Modbus TCP, Modbus RTU, SunSpec, CAN, and vendor APIs where applicable.

### 8.2 Backend Interface

EnerOS Edge shall send live and historical telemetry securely to EnerOS Backend and receive configuration and schedule updates for its site, and remote commands as defined in Section 5.10.

### 8.3 User-Interface Interface

EnerOS Backend shall provide live and historical data to the EnerOS UI. The UI shall operate in web browsers and mobile-friendly environments.

## 9. Data Requirements

EnerOS shall support telemetry representing:

- Active power.
- Battery state of charge.
- Grid and load power.
- Solar generation power.
- Voltage.
- Current.
- Frequency.
- Energy.
- Grid mode.
- Communication state.
- Controller state.
- Active setpoints.

The [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md) defines the telemetry record, the units, and how long the Edge keeps telemetry. Storage format and Backend retention shall be defined during implementation.

## 10. Safety and Operational Constraints

- EnerOS shall not issue field commands outside configured hardware boundaries.
- EnerOS shall prioritize safety and grid-limit control over optimization control.
- EnerOS shall stop or escalate rather than repeatedly force-reset power electronics after persistent faults.
- Edge control shall remain effective during WAN disconnection.
- Telemetry sign and scaling shall be validated during commissioning.
- Final hardware limits and safety settings shall be recorded for each site.
- EnerOS deployments shall respect the grid-connection and electrical safety requirements that apply to each site.

## 11. Assumptions and Dependencies

- EnerOS MVP uses OpenEMS Edge, Backend, and UI as foundational components.
- Core pilot hardware includes solar, battery, inverter, meter, and backup generator assets.
- Supported devices expose usable communication protocols and register or API data.
- Edge gateways have UPS or backup power, local storage, and outbound network connectivity.
- NTP is available or otherwise configured for accurate system time.
- Field hardware provides sufficient limits and control interfaces for safe automation.
- Tariff and operating parameters are supplied and validated per site.
- Commissioning personnel verify physical wiring, telemetry, control behavior, and offline failover.
- Grid-connection and electrical safety requirements applicable to each deployment are identified before commissioning.

## 12. User Workflows

### 12.1 Commission a Site

1. Verify asset inventory and rated parameters.
2. Confirm communication interfaces and network settings.
3. Prepare and power the Edge gateway.
4. Configure field-device Components and Channels.
5. Validate telemetry polarity and units.
6. Configure operating modes and local limits.
7. Test Controller behavior and conflict handling.
8. Test offline operation and telemetry buffering.
9. Verify Backend and UI visibility.
10. Export configuration and complete handover.

### 12.2 Operate a Site

1. Review live power flows and equipment status.
2. Review alarms and communication state.
3. Review active operating mode and schedule.
4. Apply authorized configuration changes.
5. Review historical trends.
6. Escalate persistent faults with logs and timestamps.

### 12.3 Troubleshoot a Site

1. Check field-device power and physical wiring.
2. Verify network and protocol parameters.
3. Check Edge logs and Channel values.
4. Verify telemetry sign and scaling.
5. Check Scheduler priority and Controller state.
6. Check WAN and offline buffer recovery.
7. Escalate unresolved equipment faults to engineering.

## 13. Acceptance Criteria

The EnerOS MVP shall be considered acceptable when:

- Supported core devices report live telemetry to EnerOS UI through Edge and Backend.
- Telemetry signs and units match validated physical measurements.
- Core operating modes execute against configured site parameters.
- Safety and grid-limit behavior cannot be overridden by lower-priority optimization control.
- Each controlled channel receives exactly one effective setpoint per control cycle, with no conflicting writes, in the conflict test cases.
- Edge control continues during WAN disconnection.
- Buffered telemetry synchronizes after reconnection.
- Multiple sites appear and report independently in the Backend and UI.
- Communication and threshold alarms can be triggered and routed for verification.
- A site can be commissioned using the defined checklist.
- The final Edge configuration can be exported and handed over.
- The outcome measures defined in the Problem Statement (commissioning effort, device onboarding effort, grid import, peak demand, diesel use, and outage endurance) are measured against the recorded pilot baseline, once their targets are confirmed.
- All MVP functional requirements are traced to implementation and test evidence.

## 14. Traceability

Requirements in this SRS shall be traced to:

- Problem statement outcomes.
- Product concept objectives.
- Software architecture decisions.
- OpenEMS Components and configurations.
- Implementation modules.
- Test plans and test cases.
- Commissioning evidence.
- Deployment records.

## 15. Open Technical Decisions

The following detailed decisions shall be resolved during architecture and detailed design:

- Exact core hardware compatibility list.
- Exact protocol and firmware mappings for each asset.
- Poll interval and control-cycle tuning for each hardware profile.
- Numeric offline buffer capacity and retention period.
- Backend availability and historical-data retention targets.
- Authentication, authorization, audit, and encryption implementation details.
- Exact alarm conditions and notification routes.
- Controller-specific priority and fallback behavior.
- Default and maximum duration of remote setpoints, and whether remote operating mode changes also need an end time.
- Numeric battery, inverter, generator, and grid operating boundaries.
- Safe condition of each controlled asset, and the step-by-step procedure for entering and ending the safe state.
- Numerical acceptance thresholds for pilot performance.
- Pilot site type, baseline data, and targets for the Problem Statement outcome measures.
- Grid-connection and electrical safety requirements for each deployment.

These decisions are implementation details, not blockers to defining the MVP requirements.

## 16. Requirements Summary

The EnerOS MVP shall provide a local-first, modular energy operating system that connects supported field devices to a centralized monitoring system while preserving real-time site control during connectivity loss.

It shall provide standardized telemetry, controller scheduling with one effective setpoint per controlled channel, hardware-limit enforcement, basic energy-management control, multi-site monitoring, offline buffering, commissioning support, and modular extensibility. Advanced forecasting, specialized automation, billing, market participation, and enterprise governance are deferred beyond the MVP.