# The Energy Operating System
 
EnerOS is a modular, local-first energy operating system built on OpenEMS. It is the common layer between field equipment and the control applications that run on it: it integrates field devices, schedules real-time site control, protects hardware limits, buffers telemetry during network outages, and provides centralized monitoring across multiple facilities.
 
This repository contains the EnerOS modules, the files that build them together with OpenEMS, and the documentation of the MVP. The documentation can also be read on the [docs site](https://ayiemba-rodgers.github.io/EnerOS/).
 
## Project Status
 
EnerOS is in development and is not ready for use at a site. Planning and design are finished, and the first modules are built. No pilot site is selected yet. The stages, gates, and work packages are in the [EnerOS Release and MVP Readiness Plan](docs/release-and-mvp-readiness-plan.md).
 
| Program | EnerOS modules built so far |
|---|---|
| Backend | Directory of sites, roles, and Edge keys; Edge gate; permission check; login; audit store; configuration delivery |
| Edge | Local access; configuration store; Channel quality; hardware limits; order and requests of the Controllers; site grid settings; self-consumption; grid limit; Time-of-Use schedule; clock check; log |
 
Not built yet: the EnerOS Controllers for Time-of-Use and backup coordination, the safe state, remote setpoints, the telemetry buffer, alarms, and the UI views.
 
## Repository Contents
 
| Folder | Contents |
|---|---|
| [`docs`](docs) | The 15 documents of the MVP and the docs site |
| [`modules`](modules) | Source code of the EnerOS modules |
| [`openems`](openems/README.md) | Module lists, build and test scripts, and the settings of each module. Start here to build EnerOS |
| [`keycloak`](keycloak) | Settings of the login service |
| [`ui`](ui) | EnerOS additions to the OpenEMS UI |
 
## Documentation
 
The documents in `docs/` are organized in their recommended reading and delivery order.
 
1. [EnerOS Problem Statement](docs/problem-statement.md)
2. [EnerOS Product Concept](docs/product-concept.md)
3. [EnerOS Software Requirements Specification](docs/software-requirements-specification.md)
4. [EnerOS System Architecture Document](docs/system-architecture-document.md)
5. [EnerOS Detailed Design Document](docs/detailed-design-document.md)
6. [EnerOS Test and Acceptance Plan](docs/test-and-acceptance-plan.md)
7. [EnerOS Hardware and Protocol Integration Plan](docs/hardware-and-protocol-integration-plan.md)
8. [EnerOS Data and Telemetry Specification](docs/data-and-telemetry-specification.md)
9. [EnerOS Security and Access Control Plan](docs/security-and-access-control-plan.md)
10. [EnerOS API and Interface Specification](docs/api-and-interface-specification.md)
11. [EnerOS Deployment and Commissioning Plan](docs/deployment-and-commissioning-plan.md)
12. [EnerOS Operations and Maintenance Manual](docs/operations-and-maintenance-manual.md)
13. [EnerOS Backup, Recovery, and Upgrade Plan](docs/backup-recovery-and-upgrade-plan.md)
14. [EnerOS Release and MVP Readiness Plan](docs/release-and-mvp-readiness-plan.md)
15. [EnerOS Requirements Traceability Matrix](docs/requirements-traceability-matrix.md)
 
## MVP Summary
 
The EnerOS MVP targets commercial, industrial, and mini-grid sites using:
 
- Solar PV
- Battery energy storage
- Grid and load meters
- Backup generators
- Local-first Edge control
- Central Backend aggregation
- Web and mobile operator interfaces
 
Core MVP capabilities include self-consumption, peak-demand limiting, basic backup coordination, Time-of-Use scheduling, offline telemetry buffering, centralized monitoring, and repeatable commissioning.
 
## Core Architecture
 
```text
Field Devices
  -> EnerOS Edge
  -> EnerOS Backend
  -> EnerOS UI
```
 
EnerOS Edge executes critical control locally. EnerOS Backend aggregates multi-site telemetry and relays authorized configuration. EnerOS UI presents live and historical status and operator workflows.
 
## Operating-System Services
 
EnerOS provides the services of an operating system for energy sites. The mapping below mirrors SRS Section 2.1 and adds no new requirements.
 
| Operating system service | EnerOS equivalent |
|---|---|
| Device drivers and hardware abstraction | Bridges, Device Components, and standardized Channels |
| Process scheduler | Scheduler priority, with one effective setpoint per controlled Channel per control cycle |
| Memory and resource protection | Hardware-limit enforcement, and stale or invalid data never treated as live |
| Persistent storage and recovery | Local telemetry buffer, replay, and configuration snapshots |
| System interfaces | Backend, UI, and authorized remote control |
| Applications | Controllers, such as self-consumption, peak limiting, backup coordination, and Time-of-Use |
 
## Documentation Status
 
The documentation set is complete for the MVP and is updated as modules are built. All 15 documents are aligned to the energy operating system framing of the Problem Statement, and every functional and non-functional requirement traces to at least one test case in the Test and Acceptance Plan. Exact hardware models, protocol mappings, numerical thresholds, performance targets, and implementation technology choices remain to be resolved during project implementation and pilot deployment.
 
## Scope Boundary
 
The MVP does not initially include specialized electrolyser or EV-depot automation, forecasting and machine-learning optimization, billing or ERP integration, market participation, bespoke legacy hardware drivers, or complex enterprise multi-tenancy. These are later applications that can run on the operating layer.
 
## Licence
 
Copyright (C) 2026 Ayiemba Rodgers
 
| Part of EnerOS | Licence |
|---|---|
| Edge and Backend code | [Eclipse Public License 2.0](LICENSE-EPL-2.0) (EPL-2.0) |
| UI code | [GNU Affero General Public License 3.0](LICENSE-AGPL-3.0) (AGPL-3.0) |
| Documentation: this README and everything in `docs/` | [Creative Commons Attribution 4.0 International](LICENSE-CC-BY-4.0) (CC BY 4.0) |
 
The code licences match those of OpenEMS, which EnerOS is built on: OpenEMS Edge and Backend are EPL-2.0, and OpenEMS UI is AGPL-3.0. OpenEMS code remains under the copyright of its owners, and its copyright and licence notices are kept wherever EnerOS uses it. UI code is never moved into Edge or Backend modules.
