# EnerOS Requirements Traceability Matrix
 
## 1. Introduction
 
### 1.1 Purpose
 
This document provides traceability between EnerOS requirements, product concepts, architecture, detailed design, implementation areas, test cases, deployment evidence, and release status for the EnerOS MVP, the first release of the EnerOS modular energy operating system.
 
### 1.2 Related Documents
 
- [EnerOS Problem Statement](problem-statement.md)
- [EnerOS Product Concept](product-concept.md)
- [EnerOS Software Requirements Specification](software-requirements-specification.md)
- [EnerOS System Architecture Document](system-architecture-document.md)
- [EnerOS Detailed Design Document](detailed-design-document.md)
- [EnerOS Hardware and Protocol Integration Plan](hardware-and-protocol-integration-plan.md)
- [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md)
- [EnerOS Security and Access Control Plan](security-and-access-control-plan.md)
- [EnerOS API and Interface Specification](api-and-interface-specification.md)
- [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md)
- [EnerOS Deployment and Commissioning Plan](deployment-and-commissioning-plan.md)
- [EnerOS Operations and Maintenance Manual](operations-and-maintenance-manual.md)
- [EnerOS Backup, Recovery, and Upgrade Plan](backup-recovery-and-upgrade-plan.md)
- [EnerOS Release and MVP Readiness Plan](release-and-mvp-readiness-plan.md)
 
### 1.3 Operating-System Services and Traceability Areas
 
The table maps each operating-system service to the requirement areas and Test and Acceptance Plan test cases that trace it. It adds no new requirements or test cases and mirrors SRS Section 2.1.
 
| Operating system service | EnerOS traceability area | Requirements | Test cases |
|---|---|---|---|
| Device drivers and hardware abstraction | Field protocol integration, Channel abstraction, and polling and telemetry quality | FR-01 to FR-22, NFR-04 | TC-FDI-01 to TC-FDI-11, TC-CH-01 to TC-CH-09, TC-NFR-04 |
| Process scheduler | Local polling and control, including one effective setpoint per controlled Channel per control cycle | FR-23 to FR-29, NFR-02, NFR-15 | TC-CTRL-01 to TC-CTRL-06, TC-NFR-02, TC-NFR-15 |
| Memory and resource protection | Hardware-limit enforcement, stale or invalid data handling, and safe state | FR-19, FR-20, FR-27, FR-29, FR-74, NFR-10, NFR-14 | TC-CH-04, TC-CTRL-03, TC-CTRL-06, TC-REC-06, TC-REC-07, TC-NFR-10, TC-NFR-14 |
| Persistent storage and recovery | Offline behavior, replay, configuration export and restore, secret recovery, Backend backup, and upgrade with rollback | FR-38 to FR-44, FR-63, FR-67, FR-70, FR-71, NFR-03, NFR-07, NFR-09 | TC-OFF-01 to TC-OFF-14, TC-COMM-03, TC-COMM-04, TC-COMM-08, TC-REC-01 to TC-REC-03, TC-REC-08 to TC-REC-12, TC-NFR-03, TC-NFR-07, TC-NFR-09 |
| System interfaces | Backend aggregation, UI operations, security, authorization, remote command expiry, audit records, credential replacement, and telemetry history export | FR-45 to FR-60, FR-68, FR-69, FR-72, FR-73, FR-75, NFR-11, NFR-12, NFR-16 | TC-BACK-01 to TC-BACK-07, TC-UI-01 to TC-UI-10, TC-CMD-01 to TC-CMD-11, TC-REC-04, TC-REC-05, TC-NFR-11, TC-NFR-12, TC-NFR-16 |
| Applications | Operating-mode Controllers and Time-of-Use scheduling | FR-30 to FR-37, NFR-06 | TC-MODE-01 to TC-MODE-07, TC-NFR-06 |
 
Commissioning requirements (FR-61 to FR-67) and operational requirements (NFR-13, NFR-17, NFR-18) span all six services. They are traced in Sections 3, 4, and 8.
 
The traceability rules in this document protect one effective setpoint per controlled Channel per control cycle (FR-26), which is verified by TC-CTRL-02 and TC-NFR-15.
 
## 2. Status Definitions
 
| Status | Meaning |
|---|---|
| Planned | Requirement is allocated but implementation evidence is not complete. |
| Implemented | Implementation exists and requires verification. |
| Verified | Test evidence is complete and passed. |
| Deferred | Requirement is outside the current MVP. |
| Blocked | Implementation or verification cannot proceed until an open decision is resolved. |
 
## 3. Functional Traceability
 
| Requirement | Source | Design Area | Verification | Status |
|---|---|---|---|---|
| FR-01 | SRS | Edge Bridge and Inverter Device Component | TC-FDI-01 | Planned |
| FR-02 | SRS | BESS/BMS Device Component | TC-FDI-02 | Planned |
| FR-03 | SRS | Grid/load meter Device Component | TC-FDI-03 | Planned |
| FR-04 | SRS | Generator Device Component | TC-FDI-04 | Planned |
| FR-05 | SRS | Modbus TCP/RTU Bridge profiles | TC-FDI-05, TC-FDI-06 | Planned |
| FR-06 | SRS | SunSpec Bridge profile | TC-FDI-07 | Planned |
| FR-07 | SRS | CAN Bridge profile | TC-FDI-08 | Planned |
| FR-08 | SRS | Vendor API Bridge profile | TC-FDI-10 | Planned |
| FR-09 | SRS | Bridge and communication state | TC-FDI-09 | Planned |
| FR-10 | SRS | Device and protocol configuration model | TC-FDI-11 | Planned |
| FR-11 | SRS | Channel normalization | TC-CH-01 to TC-CH-03 | Planned |
| FR-12 | SRS | Sign conversion rules | TC-CH-01, TC-CH-02 | Planned |
| FR-13 | SRS | Standard telemetry Channels | TC-FDI-02, TC-FDI-03 | Planned |
| FR-14 | SRS | Scaling and unit conversion | TC-CH-03 | Planned |
| FR-15 | SRS | Writable setpoint Channels | TC-CH-05 | Planned |
| FR-16 | SRS | Device abstraction | TC-CH-06 | Planned |
| FR-17 | SRS | Edge polling cycle | TC-FDI-01, TC-NFR-03 | Planned |
| FR-18 | SRS | Control-critical poll profile | TC-CH-07 | Planned |
| FR-19 | SRS | Channel quality and stale state | TC-CH-04, TC-FDI-09 | Planned |
| FR-20 | SRS | Telemetry validation | TC-CH-03, TC-CH-04 | Planned |
| FR-21 | SRS | NTP time synchronization | TC-CH-08, TC-NFR-08 | Planned |
| FR-22 | SRS | Edge logging | TC-CH-09, TC-NFR-13 | Planned |
| FR-23 | SRS | Local Controller execution | TC-CTRL-01, TC-REC-09, TC-REC-11, TC-REC-12 | Planned |
| FR-24 | SRS | Scheduler | TC-CTRL-02 | Planned |
| FR-25 | SRS | Scheduler priority | TC-CTRL-02, TC-MODE-03 | Planned |
| FR-26 | SRS | Conflict resolution (one effective setpoint per controlled Channel per control cycle) | TC-CTRL-02, TC-NFR-15 | Planned |
| FR-27 | SRS | Hardware boundary enforcement | TC-CTRL-03 | Planned |
| FR-28 | SRS | Controller state model | TC-CTRL-04, TC-CTRL-05 | Planned |
| FR-29 | SRS | Hardware fault and escalation behavior | TC-CTRL-06, TC-REC-09 to TC-REC-12 | Planned |
| FR-30 | SRS | Self-consumption Controller | TC-MODE-01, TC-MODE-02 | Planned |
| FR-31 | SRS | Battery charge/discharge behavior | TC-MODE-01, TC-MODE-02 | Planned |
| FR-32 | SRS | Peak-limit Controller | TC-MODE-03 | Planned |
| FR-33 | SRS | Backup coordination Controller | TC-MODE-04 | Planned |
| FR-34 | SRS | Solar/battery/grid/generator coordination | TC-MODE-04, TC-MODE-05 | Planned |
| FR-35 | SRS | Time-of-Use Controller | TC-MODE-06 | Planned |
| FR-36 | SRS | Site-specific schedule configuration | TC-MODE-07 | Planned |
| FR-37 | SRS | Local schedule activation | TC-MODE-06, TC-MODE-07 | Planned |
| FR-38 | SRS | Local control independence | TC-OFF-01, TC-OFF-09, TC-CMD-06, TC-NFR-01 | Planned |
| FR-39 | SRS | Offline telemetry polling | TC-OFF-01, TC-OFF-09 | Planned |
| FR-40 | SRS | Persistent Edge telemetry buffer and overflow rule | TC-OFF-02, TC-OFF-09 | Planned |
| FR-41 | SRS | WAN reconnect and replay | TC-OFF-03, TC-OFF-04, TC-OFF-10, TC-OFF-12 | Planned |
| FR-42 | SRS | Historical reconciliation and storage confirmation | TC-OFF-04, TC-OFF-05, TC-OFF-10, TC-OFF-11, TC-OFF-13, TC-OFF-14, TC-REC-08 | Planned |
| FR-43 | SRS | Local configuration and schedules | TC-OFF-06, TC-CMD-09 | Planned |
| FR-44 | SRS | Buffer storage warning and overflow record | TC-OFF-08, TC-OFF-09 | Planned |
| FR-45 | SRS | Backend multi-Edge connection | TC-BACK-01 | Planned |
| FR-46 | SRS | Backend telemetry ingestion | TC-BACK-02 | Planned |
| FR-47 | SRS | Backend time-series storage | TC-BACK-03 | Planned |
| FR-48 | SRS | Edge online/offline state | TC-BACK-04 | Planned |
| FR-49 | SRS | Fleet alert evaluation | TC-BACK-05 | Planned |
| FR-50 | SRS | Remote configuration delivery | TC-BACK-06, TC-OFF-07, TC-CMD-08 to TC-CMD-10 | Planned |
| FR-51 | SRS | Backend UI data service | TC-BACK-07 | Planned |
| FR-52 | SRS | Web UI | TC-UI-07 | Planned |
| FR-53 | SRS | Mobile-responsive UI | TC-UI-08, TC-NFR-16 | Planned |
| FR-54 | SRS | Live power-flow view | TC-UI-01 | Planned |
| FR-55 | SRS | Equipment and communication status | TC-UI-03 | Planned |
| FR-56 | SRS | Historical chart view | TC-UI-02 | Planned |
| FR-57 | SRS | Alarm view | TC-BACK-05, TC-UI-03 | Planned |
| FR-58 | SRS | Authorized setpoint control | TC-UI-04, TC-UI-05 | Planned |
| FR-59 | SRS | Time-of-Use schedule UI | TC-UI-09 | Planned |
| FR-60 | SRS | Site reachability state | TC-UI-06 | Planned |
| FR-61 | SRS | Site configuration template | TC-COMM-01 | Planned |
| FR-62 | SRS | Asset and bridge mapping | TC-COMM-02 | Planned |
| FR-63 | SRS | Configuration export and restore | TC-COMM-03, TC-COMM-04 | Planned |
| FR-64 | SRS | Commissioning telemetry comparison | TC-COMM-07 | Planned |
| FR-65 | SRS | Meter sign and polarity validation | TC-COMM-05 | Planned |
| FR-66 | SRS | Commissioning checklist | TC-COMM-06 | Planned |
| FR-67 | SRS | Secret storage, export without secrets, and secret recovery | TC-COMM-03, TC-COMM-04, TC-COMM-08 | Planned |
| FR-68 | SRS | Remote command expiry, with no queueing or automatic resending | TC-CMD-02 to TC-CMD-05 | Planned |
| FR-69 | SRS | Remote setpoint end time | TC-CMD-01, TC-CMD-06, TC-CMD-07, TC-CMD-11 | Planned |
| FR-70 | SRS | Backend backup and restore | TC-REC-01, TC-REC-08 | Planned |
| FR-71 | SRS | Upgrade and rollback | TC-REC-02, TC-REC-03 | Planned |
| FR-72 | SRS | Audit records | TC-REC-04, TC-REC-05 | Planned |
| FR-73 | SRS | Credential replacement and revocation | TC-REC-01, TC-REC-03, TC-REC-05, TC-COMM-08 | Planned |
| FR-74 | SRS | Safe state for controlled assets | TC-REC-06, TC-REC-07, TC-CMD-05 | Planned |
| FR-75 | SRS | Telemetry history export | TC-UI-10 | Planned |
 
## 4. Non-Functional Traceability
 
| Requirement | Source | Design Area | Verification | Status |
|---|---|---|---|---|
| NFR-01 | SRS | Local-first control architecture | TC-NFR-01 | Planned |
| NFR-02 | SRS | Deterministic Scheduler | TC-NFR-02 | Planned |
| NFR-03 | SRS | Offline Edge resilience | TC-NFR-03 | Planned |
| NFR-04 | SRS | Channel and Component abstraction | TC-NFR-04 | Planned |
| NFR-05 | SRS | Reusable site templates | TC-NFR-05 | Planned |
| NFR-06 | SRS | Modular OpenEMS Components | TC-NFR-06 | Planned |
| NFR-07 | SRS | Persistent local buffer | TC-NFR-07 | Planned |
| NFR-08 | SRS | NTP and timestamp handling | TC-NFR-08, TC-CH-08 | Planned |
| NFR-09 | SRS | Backend history storage | TC-NFR-09 | Planned |
| NFR-10 | SRS | Stale and invalid telemetry handling | TC-NFR-10 | Planned |
| NFR-11 | SRS | Secure transport and credentials | TC-NFR-11, TC-COMM-08 | Planned |
| NFR-12 | SRS | Authentication and authorization | TC-NFR-12, TC-UI-05, TC-UI-09, TC-UI-10, TC-REC-07 | Planned |
| NFR-13 | SRS | Logs and diagnostics | TC-NFR-13, TC-CH-09, TC-COMM-08 | Planned |
| NFR-14 | SRS | Hardware boundary enforcement | TC-NFR-14 | Planned |
| NFR-15 | SRS | Conflict and oscillation prevention (one effective setpoint per controlled Channel per control cycle) | TC-NFR-15 | Planned |
| NFR-16 | SRS | Responsive UI | TC-NFR-16, TC-UI-07, TC-UI-08 | Planned |
| NFR-17 | SRS | Communication and threshold alerts | TC-NFR-17 | Planned |
| NFR-18 | SRS | Incident site and timestamp context | TC-NFR-18 | Planned |
 
## 5. Scope Traceability
 
| Scope Item | Source | Implementation Area | Verification / Evidence | Status |
|---|---|---|---|---|
| EnerOS Edge MVP adaptation | Product Concept | Edge Components, drivers, local control | Integration and offline tests | Planned |
| EnerOS Backend MVP adaptation | Product Concept | Multi-Edge and telemetry services | Backend system tests | Planned |
| EnerOS UI MVP adaptation | Product Concept | Live, historical, alarm, and control views | UI tests | Planned |
| Inverter/BESS/meter/genset integration | SRS and Concept | Hardware profiles and bridges | Compatibility matrix | Planned |
| Self-consumption | SRS | Self-consumption Controller | TC-MODE-01, TC-MODE-02 | Planned |
| Peak limiting | SRS | Grid-limit Controller | TC-MODE-03 | Planned |
| Backup coordination | SRS | Backup Controller | TC-MODE-04, TC-MODE-05 | Planned |
| Time-of-Use schedule | SRS | Schedule/ToU Controller | TC-MODE-06, TC-MODE-07 | Planned |
| Offline buffering | SRS | Edge persistent buffer | TC-OFF-01 to TC-OFF-14 | Planned |
| Commissioning workflow | SRS | Deployment and commissioning plan | TC-COMM-01 to TC-COMM-08 | Planned |
| Recovery, audit, and safe state | SRS | Backup, security, and operations plans | TC-REC-01 to TC-REC-12 | Planned |
| Electrolyser automation | Product Concept | Deferred | Not required for MVP | Deferred |
| Complex EV depot scheduling | Product Concept | Deferred | Not required for MVP | Deferred |
| ML forecasting | Product Concept | Deferred | Not required for MVP | Deferred |
| Billing and ERP integration | Product Concept | Deferred | Not required for MVP | Deferred |
| Bespoke legacy drivers | Product Concept | Deferred | Compatibility gate | Deferred |
| Enterprise multi-tenancy | Product Concept | Deferred | Not required for MVP | Deferred |
 
## 6. Architecture Traceability
 
| Architecture Area | Requirements | Design Document Section | Implementation Evidence |
|---|---|---|---|
| Field protocol integration | FR-01 to FR-10 | Architecture and Detailed Design | Hardware profile and bridge tests |
| Channel abstraction | FR-11 to FR-16 | Channel and Device design | Channel mapping evidence |
| Local polling and control | FR-17 to FR-29 | Edge control loop | Unit and system tests |
| Operating modes | FR-30 to FR-37 | Controller design | Scenario tests |
| Offline behavior | FR-38 to FR-44 | Offline failure architecture | WAN interruption tests |
| Backend aggregation | FR-45 to FR-51 | Backend architecture | Multi-Edge integration tests |
| UI operations | FR-52 to FR-60, FR-75 | UI design | Browser and mobile tests |
| Commissioning | FR-61 to FR-67 | Deployment architecture | Commissioning evidence |
| Remote commands | FR-68, FR-69 | Offline and failure architecture, Backend design | Command expiry and WAN interruption tests |
| Recovery, audit, and safe state | FR-70 to FR-74 | Deployment, security, and Backend design | Recovery, audit, and safe state tests |
| Security | NFR-11 to NFR-14 | Security architecture | Security test results |
| Reliability | NFR-01 to NFR-10 | Architecture and detailed design | Recovery and resilience tests |
| Operating-system services (Section 1.3) | SRS Section 2.1 | Architecture and Detailed Design | Test cases in Test and Acceptance Plan Section 7.8 |
 
## 7. Test Traceability Summary
 
| Test Category | Requirement Range | Test Document Section |
|---|---|---|
| Field integration | FR-01 to FR-10 | 7.1 Field-Device Integration |
| Channel, sign, and telemetry collection validation | FR-11 to FR-22 | 7.2 Channel, Sign, and Telemetry Collection Validation |
| Local control | FR-23 to FR-29 | 7.3 Local Control |
| Operating modes | FR-30 to FR-37 | 7.4 Operating Modes |
| Offline operation | FR-38 to FR-44 | 7.5 Offline Operation and Replay |
| Backend and UI | FR-45 to FR-60, FR-75 | 7.6 Backend and UI |
| Commissioning | FR-61 to FR-67 | 7.7 Commissioning and Handover |
| Operating-system services | Services listed in SRS Section 2.1 | 7.8 Operating-System Service Coverage |
| Remote commands | FR-68, FR-69 | 7.9 Remote Commands |
| Recovery, audit, and safe state | FR-70 to FR-74 | 7.10 Recovery, Audit, and Safe State |
| Non-functional behavior | NFR-01 to NFR-18 | 8. Non-Functional Test Areas |
 
## 8. Deployment Traceability
 
| Deployment Activity | Related Requirements | Required Evidence |
|---|---|---|
| Pre-deployment asset and network verification | FR-01 to FR-10 | Asset inventory and network checklist |
| Telemetry commissioning | FR-11 to FR-22 | Meter, sign, unit, and scaling evidence |
| Control commissioning | FR-23 to FR-37 | Controller and Scheduler test evidence |
| Offline commissioning | FR-38 to FR-44 | WAN failure and replay evidence |
| Backend and UI handover | FR-45 to FR-60, FR-75 | Live and historical verification |
| Configuration handover | FR-61 to FR-67 | Exported snapshot and sign-off |
| Safety acceptance | FR-74, NFR-14, NFR-15 | Boundary, conflict, and safe state test evidence |
| Operational handover | NFR-13, NFR-17, NFR-18 | Training and escalation record |
 
## 9. Release Traceability
 
| Release Gate | Requirements Covered | Evidence Required |
|---|---|---|
| Scope and requirements | All MVP requirements | Approved SRS and scope baseline |
| Architecture and design | All architecture requirements | Design review record |
| Hardware compatibility | FR-01 to FR-10 | Compatibility matrix and integration tests |
| Implementation | FR-01 to FR-75 | Build and component test evidence |
| System test | FR-01 to FR-75, NFR-01 to NFR-18 | Passed test cases and defect disposition |
| Pilot commissioning | FR-61 to FR-67, FR-74 | Commissioning checklist and sign-off |
| Offline and recovery | FR-38 to FR-44, FR-68 to FR-71 | Offline, replay, and recovery evidence |
| Operational acceptance | FR-55 to FR-60, FR-75, NFR-13 to NFR-18 | Handover and operations record |
| MVP acceptance | All applicable requirements | Release approval and release evidence package |
 
## 10. Open Traceability Decisions
 
The following items require implementation or pilot evidence before a requirement can be marked verified:
 
- Exact core hardware compatibility list.
- Vendor-specific protocol mappings.
- Numerical poll and control-cycle targets.
- Controller numerical thresholds and hysteresis.
- Battery, inverter, generator, and grid operating boundaries.
- Offline duration and buffer depth.
- Backend availability and retention targets.
- Authentication and role implementation.
- Alarm notification mechanism.
- UI and mobile acceptance evidence.
- Pilot KPI thresholds.
 
## 11. Matrix Maintenance
 
The matrix shall be updated when:
 
- A requirement is added, changed, or removed.
- A design decision changes requirement interpretation.
- A test case is added, changed, or removed.
- An implementation artifact is added or renamed.
- A defect changes acceptance status.
- A requirement is deferred or accepted as a documented limitation.
- The operating-system services mapping in Section 1.3 changes in SRS Section 2.1.
 
## 12. Matrix Status Summary
 
| Category | Count | Verified | Planned | Deferred | Blocked |
|---|---:|---:|---:|---:|---:|
| Functional requirements | 75 | 0 | 75 | 0 | 0 |
| Non-functional requirements | 18 | 0 | 18 | 0 | 0 |
| Deferred scope items | 6 | 0 | 0 | 6 | 0 |
 
The initial status is planned because implementation and acceptance evidence have not yet been produced.
 
## 13. Traceability Summary
 
The EnerOS MVP shall maintain bidirectional traceability across:
 
- Problem and product rationale for the energy operating system.
- Software requirements and operating-system services.
- Architecture and detailed design.
- Hardware and protocol profiles.
- Data and API contracts.
- Security controls.
- Test cases and evidence.
- Commissioning and operational records.
- Release readiness and acceptance.
 
Every requirement shall trace to at least one test case, including one effective setpoint per controlled Channel per control cycle (FR-26), which is verified by TC-CTRL-02 and TC-NFR-15.
 
No MVP requirement should be marked verified until implementation and test evidence are available and reviewed.
 