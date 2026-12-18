# EnerOS Product Concept

## 1. Document Purpose

This document describes the proposed EnerOS product at a concept level. It explains what EnerOS is, the problem it addresses, the users it serves, the proposed system behavior, and the boundaries of the first release.

This concept does not define final APIs, database schemas, hardware compatibility, control algorithms, or numerical service-level targets. Those details belong in subsequent requirements and design documents.

Related document: [EnerOS Problem Statement](problem-statement.md).

## 2. Product Vision

EnerOS is a modular energy operating platform that monitors and coordinates distributed energy resources across commercial, industrial, and mini-grid facilities.

Its purpose is to provide one interoperable software system for site telemetry, local real-time control, centralized fleet monitoring, and reusable energy-management applications.

EnerOS will allow facilities to:

- View generation, storage, grid, loads, and backup assets in a unified interface.
- Coordinate assets according to local operating conditions and configured schedules.
- Continue essential control during internet outages.
- Support repeatable integration across different hardware vendors.
- Deploy reusable operating strategies across multiple sites.

## 3. Product Position

EnerOS is:

- A software platform built on OpenEMS.
- A distributed system with on-site, backend, and operator-interface components.
- A local-first energy-management system that prioritizes reliable site operation.
- A modular platform for integrating field devices and implementing control applications.
- A foundation for future forecasting, optimization, and external system integrations.

EnerOS is not initially:

- A bespoke programmable logic controller project for one site.
- A billing or settlement platform.
- A wholesale or ancillary energy-market participant.
- A general-purpose artificial-intelligence forecasting system.
- A complete smart-building or enterprise automation platform.

## 4. Target Users

### 4.1 Facility and Energy Managers

Facility and energy managers use EnerOS to understand site performance and operating cost.

Core needs:

- Unified visibility of energy flows.
- Monitoring of self-consumption and peak demand.
- Historical reporting.
- Reliable operation during grid disturbances.
- Visibility of faults and abnormal conditions.

### 4.2 System Installers and Commissioning Engineers

Installers and commissioning engineers use EnerOS to design, configure, test, and hand over sites.

Core needs:

- Repeatable asset configuration templates.
- Hardware abstraction through standard protocols and components.
- Clear telemetry and sign-convention verification.
- Offline failover testing.
- Configuration export and handover records.

### 4.3 Site and Fleet Operators

Operators use EnerOS to monitor and manage deployed facilities.

Core needs:

- Live equipment and power-flow status.
- Historical charts and device data.
- Fault detection and actionable alarms.
- Centralized monitoring across sites.
- Remote configuration and schedule management.

## 5. Product Objectives

The EnerOS MVP should achieve the following objectives:

1. **Reliable local operation:** Critical control continues without cloud connectivity.
2. **Vendor-neutral integration:** Device differences are isolated behind standardized components and channels.
3. **Unified operational visibility:** Operators can observe site and fleet status through one interface.
4. **Safe control coordination:** Controllers execute in a defined priority order and respect hardware limits.
5. **Tariff-aware operation:** Simple schedules and peak-limit rules can influence dispatch behavior.
6. **Resilient telemetry:** Field data is preserved during network outages and synchronized afterward.
7. **Repeatable deployment:** Supported sites can use configuration templates and standardized commissioning checks.
8. **Modular extensibility:** New devices and control applications can be added without replacing the core platform.

## 6. System Concept

EnerOS consists of three principal layers:

```text
Field Devices
     |
EnerOS Edge
     |
EnerOS Backend
     |
EnerOS UI
```

### 6.1 EnerOS Edge

EnerOS Edge runs on an industrial gateway or controller at the facility.

It is responsible for:

- Polling supported field devices.
- Connecting to Modbus TCP/RTU, SunSpec, CAN, and relevant vendor APIs.
- Normalizing vendor data into standardized channels.
- Reading and applying local operating modes and schedules.
- Executing controller and scheduler components.
- Translating high-level targets into safe field-device commands.
- Enforcing battery, inverter, grid, generator, and other hardware boundaries.
- Continuing operation during WAN loss.
- Buffering live and historical telemetry locally.
- Replaying buffered data when connectivity returns.

EnerOS Edge is the authoritative execution layer for critical real-time control.

### 6.2 EnerOS Backend

EnerOS Backend runs on server or cloud infrastructure.

It is responsible for:

- Connecting to decentralized EnerOS Edge instances.
- Aggregating live and historical telemetry.
- Storing time-series information.
- Evaluating fleet-level alarms and threshold conditions.
- Serving site and fleet data to user interfaces.
- Relaying approved configuration changes and schedules to target Edge instances.
- Supporting multi-site visibility and remote support.

### 6.3 EnerOS UI

EnerOS UI provides web and mobile operator interfaces.

It is responsible for:

- Showing live power flows and equipment status.
- Showing historical telemetry and trends.
- Presenting communication failures and threshold alarms.
- Allowing authorized users to change operating modes, setpoints, and schedules.
- Supporting commissioning and diagnostic workflows.
- Providing consistent views across different Edge configurations.

## 7. Data and Control Concept

### 7.1 Telemetry Flow

The telemetry path is:

```text
Field Devices -> EnerOS Edge -> EnerOS Backend -> EnerOS UI
```

Field devices expose their values through their native protocols and registers. EnerOS Edge reads those values, applies scaling and sign conventions, and publishes standardized channels such as power, energy, voltage, current, frequency, and battery state of charge.

EnerOS Backend receives live and historical telemetry, stores it, evaluates fleet-level alerts, and provides data to the UI.

### 7.2 Control and Configuration Flow

The control path is:

```text
EnerOS UI / Backend -> EnerOS Edge -> Field Devices
```

An operator or backend system requests an operating mode, setpoint, or schedule. EnerOS Edge schedules the applicable controllers, evaluates live state and safety boundaries, and sends commands to field devices.

The control hierarchy must ensure that:

- Safety and grid-limit controls take priority.
- Conflicting controllers cannot write incompatible setpoints.
- Controller state and enablement are visible to operators.
- A cloud command cannot override a local hardware safety boundary.
- The local site remains operational during WAN loss.

## 8. Core MVP Capabilities

### 8.1 Device and Telemetry Integration

The MVP should support integration of:

- Inverters.
- Battery management systems.
- Battery energy storage systems.
- Grid and load meters.
- Backup generators.
- Core supported protocols and bridge components.

The exact supported models and protocol implementations must be defined in a hardware compatibility specification.

### 8.2 Standardized Data Model

EnerOS should represent vendor-specific readings and setpoints as standardized channels.

Examples include:

- Active power.
- Apparent power.
- Energy.
- Voltage and current.
- Frequency.
- Battery state of charge.
- Grid mode.
- Communication or hardware status.

This abstraction is intended to separate controller logic from vendor register definitions.

### 8.3 Basic Operating Modes

The MVP should provide the following operating strategies:

- **Self-consumption:** Coordinate battery, grid, and local load behavior to reduce unnecessary grid import.
- **Peak-demand limiting:** Apply configured grid import or export limits during high-demand periods.
- **Simple backup coordination:** Coordinate available solar, battery, grid, and generator resources under configured outage rules.
- **Time-of-use scheduling:** Apply basic operating schedules during configured tariff periods.

Exact control equations, priority rules, hysteresis, and fallback behavior remain to be specified.

### 8.4 Monitoring and Diagnostics

The MVP should provide:

- Live power-flow views.
- Live and historical device channels.
- Communication failure state.
- Basic threshold alarms.
- Historical charts and telemetry exports.
- Fault context sufficient for operator or engineer escalation.

### 8.5 Offline Operation and Buffering

Critical local operation must continue when WAN connectivity is unavailable.

EnerOS Edge should:

- Continue local telemetry polling and control loops.
- Use locally stored schedules and configuration.
- Persist telemetry locally during outages.
- Resume synchronization when connectivity returns.
- Avoid unnecessary restart or reset behavior that could disrupt field equipment.

Buffer size, retention duration, replay ordering, and storage alerts must be defined later.

### 8.6 Commissioning and Handover

The MVP should support repeatable site commissioning through:

- Pre-deployment asset and network verification.
- Device and protocol configuration.
- Telemetry polarity and unit validation.
- Controller and scheduler testing.
- Offline failover testing.
- Backend and UI verification.
- Configuration backup and operator handover.

## 9. MVP User Workflows

### 9.1 Commission a Site

1. Record site assets, models, firmware, ratings, and network settings.
2. Prepare the Edge gateway and required power supply.
3. Install field-bus and network wiring.
4. Configure device components and communication parameters.
5. Verify telemetry values and sign conventions.
6. Configure operating modes and local limits.
7. Test control behavior within safe boundaries.
8. Disconnect WAN and verify offline operation.
9. Verify backend and UI data after reconnection.
10. Export the configuration and complete operator handover.

### 9.2 Operate a Site

1. Review live site energy flows and equipment state.
2. Review active operating mode and schedule.
3. Respond to communication or threshold alarms.
4. Apply authorized setpoints or operating changes.
5. Inspect historical telemetry for abnormal behavior.
6. Escalate hardware or persistent software faults using system logs.

### 9.3 Resolve a Field Incident

1. Identify the symptom and affected component.
2. Verify local Edge operation and field-device power.
3. Check physical wiring and communication parameters.
4. Verify telemetry scaling and sign conventions.
5. Check scheduler priority and controller enablement.
6. Test WAN backhaul and telemetry replay if the site appears offline.
7. Escalate unresolved hardware faults with site ID, timestamp, and logs.

## 10. Product Principles

- **Local-first execution:** Critical control never depends on cloud round trips.
- **Hardware abstraction:** Controllers operate on channels rather than vendor-specific registers.
- **Safe coordination:** Local safety boundaries and controller priority prevent conflicting commands.
- **Modularity:** Devices, bridges, services, schedulers, and controllers remain independently configurable.
- **Resilience:** Network interruption must not interrupt essential site operation.
- **Repeatability:** Reusable templates and applications reduce per-site engineering effort.
- **Observability:** Operators receive enough state and diagnostic context to act.
- **Focused scope:** Advanced automation is introduced only after the core control platform is reliable.

## 11. MVP Scope Boundaries

### 11.1 Included in the MVP

- EnerOS Edge adaptation for core OpenEMS hardware.
- EnerOS Backend adaptation for multi-site telemetry and configuration.
- EnerOS UI customization for the MVP operating workflows.
- Solar PV, battery, meter, and backup generator integration.
- Modbus, SunSpec, CAN, and applicable vendor API support for core assets.
- Basic self-consumption, peak-limiting, backup, and ToU behavior.
- Live and historical monitoring.
- Basic alarms and communication diagnostics.
- Local buffering and replay.
- Commissioning and handover workflows.

### 11.2 Deferred Beyond the MVP

- Electrolyser-specific automation.
- Complex EV depot charger scheduling.
- Broad smart-appliance orchestration.
- Forecasting and machine-learning optimization.
- Dynamic tariff optimization or market arbitrage.
- Utility billing and ERP synchronization.
- Wholesale or ancillary-market integration.
- Bespoke drivers for obscure legacy hardware.
- Complex enterprise multi-tenancy and white-labeling.

## 12. Assumptions

- The MVP will use OpenEMS Edge, Backend, and UI as the foundational engine.
- Target hardware includes inverters, battery systems, meters, and backup generators.
- Supported field devices expose accessible protocols and data registers.
- Edge gateways have sufficient power, storage, memory, and network interfaces for local buffering.
- Critical controller execution can run independently of WAN connectivity.
- Operators have sufficient access to perform physical commissioning and recovery.
- Hardware manufacturers provide safe operating limits and supported control interfaces.
- Internet backhaul is intermittent rather than guaranteed for real-time critical control.
- The first release serves pilot commercial, industrial, and mini-grid deployments rather than every energy asset type.

## 13. Dependencies

- OpenEMS Edge, Backend, and UI capabilities and licensing constraints.
- Field-device protocols and firmware behavior.
- Industrial gateway hardware and operating-system support.
- Time synchronization through NTP.
- Secure network backhaul and backend endpoints.
- Tariff and operating parameters supplied by the facility.
- Commissioning personnel with electrical and systems knowledge.
- Accessible site drawings, asset inventories, and hardware limits.

## 14. Key Risks

- **Vendor variability:** Similar devices may expose incompatible telemetry or control behavior.
- **Communication loss:** Wiring, bus collisions, or backhaul failures can interrupt operations or create stale data.
- **Unsafe dispatch:** Incorrect priority or setpoint handling can conflict with hardware protection limits.
- **Incorrect telemetry mapping:** Sign or scaling errors can produce misleading dashboards and dispatch decisions.
- **Edge resource exhaustion:** Insufficient storage or memory can prevent telemetry buffering or service recovery.
- **Unclear hardware boundaries:** Missing manufacturer limits could make local control unsafe.
- **Connectivity assumptions:** Outages may invalidate assumptions about cloud-dependent control or configuration.
- **Scope expansion:** Advanced applications can delay the reliability work needed for the MVP.

## 15. Open Decisions for Requirements Analysis

The following items require validation before detailed requirements or implementation:

- Exact core hardware models and firmware versions.
- Exact supported communication protocols for each asset.
- Telemetry polling and control-cycle targets.
- Telemetry latency and clock-tolerance requirements.
- Offline buffer capacity and retention period.
- Backend availability and data-retention targets.
- Authentication, authorization, audit, and encryption requirements.
- Alarm definitions and notification channels.
- Controller priority and conflict-resolution rules.
- Battery reserve, inverter limit, generator, and grid operating boundaries.
- Numerical self-consumption, peak-shaving, and backup acceptance criteria.
- MVP pilot-site count and simultaneous Edge capacity.
- Ownership for safety, incident response, and 24-hour operational support.

## 16. Success Criteria

The EnerOS MVP concept will be considered successful when:

- A pilot site can operate core control locally during WAN failure.
- Telemetry continues to be collected and buffered during WAN failure.
- Buffered telemetry is reconciled after connectivity returns.
- PV, battery, meter, and generator channels are represented consistently.
- Core operating modes respect configured hardware boundaries.
- One UI presents live status and historical data for a pilot site.
- Multiple pilot sites can report to a common backend.
- Basic communication and threshold alarms reach the expected operators.
- A supported site can be commissioned using a repeatable checklist and configuration template.
- The implementation remains modular enough to add supported devices and controllers without rewriting core logic.

Final success requires measurable targets defined in the subsequent MVP readiness and requirements documents.

## 17. Concept Summary

EnerOS is proposed as a local-first, modular energy-management platform built on OpenEMS. It separates real-time site execution from backend aggregation and operator interaction so that critical energy operations continue despite WAN outages.

Its MVP will integrate core distributed energy assets, expose standardized telemetry and control channels, execute basic self-consumption, peak-limiting, backup, and schedule logic locally, and provide fleet-level monitoring through a unified interface.

Advanced optimization, specialized load orchestration, external integrations, and enterprise governance will be considered after the core MVP demonstrates reliable local control and repeatable deployment.
