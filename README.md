# The Energy Operating System
 
EnerOS is a modular, local-first energy operating system built on OpenEMS. It is the common layer between field equipment and the control applications that run on it: it integrates field devices, schedules real-time site control, protects hardware limits, buffers telemetry during network outages, and provides centralized monitoring across multiple facilities.
 
This repository contains the EnerOS modules and the files that build them together with OpenEMS. The documentation of the MVP is in Notion, and access is by invitation.
 
## Project Status
 
EnerOS is in development and is not ready for use at a site. Planning and design are finished, and the first modules are built. No pilot site is selected yet. The stages, gates, and work packages are in the [EnerOS Release and MVP Readiness Plan](https://app.notion.com/p/43b81a5589b381eeb062fdb5610dfe4d).
 
| Program | EnerOS modules built so far |
|---|---|
| Backend | Directory of sites, roles, and Edge keys; Edge gate; permission check; login; audit store; configuration delivery |
| Edge | Local access; configuration store; Channel quality; hardware limits; order and requests of the Controllers; site grid settings; self-consumption; grid limit; Time-of-Use schedule; backup coordination; clock check; log |
 
Not built yet: the safe state, remote setpoints, the telemetry buffer, alarms, and the UI views.
 
## Repository Contents
 
| Folder | Contents |
|---|---|
| [`modules`](modules) | Source code of the EnerOS modules |
| [`openems`](openems/README.md) | Module lists, build and test scripts, and the settings of each module. Start here to build EnerOS |
| [`keycloak`](keycloak) | Settings of the login service |
| [`ui`](ui) | EnerOS additions to the OpenEMS UI |
| [`tests`](tests/README.md) | Test scripts for the complete chain and for long runs |
| [`assets`](assets) | EnerOS architecture diagram |
 
## Documentation
 
The 15 documents of the MVP are in Notion, in their recommended reading and delivery order. Notion holds the only current version.
 
1. [EnerOS Problem Statement](https://app.notion.com/p/43a81a5589b381198ad7fc6d6175c15d)
2. [EnerOS Product Concept](https://app.notion.com/p/43a81a5589b381e799b6c531f72accc3)
3. [EnerOS Software Requirements Specification](https://app.notion.com/p/43a81a5589b381519f71d0b0d3e0a4aa)
4. [EnerOS System Architecture Document](https://app.notion.com/p/43a81a5589b381b98ae5d5931110128e)
5. [EnerOS Detailed Design Document](https://app.notion.com/p/43a81a5589b38172b91de24a4365863d)
6. [EnerOS Test and Acceptance Plan](https://app.notion.com/p/43a81a5589b38188912ec58f4cad0922)
7. [EnerOS Hardware and Protocol Integration Plan](https://app.notion.com/p/43a81a5589b3816db17cea2f6b5fb0b9)
8. [EnerOS Data and Telemetry Specification](https://app.notion.com/p/43a81a5589b3817b8a9cfecfc665f780)
9. [EnerOS Security and Access Control Plan](https://app.notion.com/p/43b81a5589b3814b9110f8345fc801ee)
10. [EnerOS API and Interface Specification](https://app.notion.com/p/43b81a5589b381eca034cc49bb841cf3)
11. [EnerOS Deployment and Commissioning Plan](https://app.notion.com/p/43b81a5589b381b9846ed16ce28de9bd)
12. [EnerOS Operations and Maintenance Manual](https://app.notion.com/p/43b81a5589b38187919cfd450549e3b6)
13. [EnerOS Backup, Recovery, and Upgrade Plan](https://app.notion.com/p/43b81a5589b3816a9faef496227db15c)
14. [EnerOS Release and MVP Readiness Plan](https://app.notion.com/p/43b81a5589b381eeb062fdb5610dfe4d)
15. [EnerOS Requirements Traceability Matrix](https://app.notion.com/p/43b81a5589b381a29a5bd5db7731eabe)
 
## Earlier History
 
This repository continues an earlier one, which is now a private archive. Numbers such as "archive-129" in commit messages and "archive issue 129" in files refer to its issues and pull requests.
 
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
| Edge and Backend code, build files, and test scripts | [Eclipse Public License 2.0](LICENSE-EPL-2.0) (EPL-2.0) |
| UI code | [GNU Affero General Public License 3.0](LICENSE-AGPL-3.0) (AGPL-3.0) |
| Documentation, including this README and the diagrams | All rights reserved |
 
Until 1 January 2027, the documentation was published under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Copies from that time keep that licence.
 
The code licences match those of OpenEMS, which EnerOS is built on: OpenEMS Edge and Backend are EPL-2.0, and OpenEMS UI is AGPL-3.0. OpenEMS code remains under the copyright of its owners, and its copyright and licence notices are kept wherever EnerOS uses it. UI code is never moved into Edge or Backend modules.
