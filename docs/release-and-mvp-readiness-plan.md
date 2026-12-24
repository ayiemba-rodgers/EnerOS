# EnerOS Release and MVP Readiness Plan
 
## 1. Introduction
 
### 1.1 Purpose
 
This document defines the EnerOS MVP release scope, readiness gates, acceptance evidence, risk review, deployment criteria, and release decision process for the modular energy operating system.
 
### 1.2 Related Documents
 
- [EnerOS Problem Statement](problem-statement.md)
- [EnerOS Product Concept](product-concept.md)
- [EnerOS Software Requirements Specification](software-requirements-specification.md)
- [EnerOS System Architecture Document](system-architecture-document.md)
- [EnerOS Detailed Design Document](detailed-design-document.md)
- [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md)
- [EnerOS Hardware and Protocol Integration Plan](hardware-and-protocol-integration-plan.md)
- [EnerOS Deployment and Commissioning Plan](deployment-and-commissioning-plan.md)
- [EnerOS Operations and Maintenance Manual](operations-and-maintenance-manual.md)
- [EnerOS Backup, Recovery, and Upgrade Plan](backup-recovery-and-upgrade-plan.md)
 
## 2. MVP Release Objective
 
The EnerOS MVP shall establish dependable hybrid-site control and operational visibility for a defined pilot deployment.
 
The release shall prove:
 
- Supported field devices can be integrated.
- Telemetry is normalized and visible.
- Basic control modes operate locally.
- Critical control continues during WAN loss.
- Historical telemetry buffers and replays after reconnection.
- Backend supports multiple pilot sites.
- UI exposes live status, history, and alarms.
- Commissioning and incident procedures are repeatable.
- Configuration and recovery evidence is complete.
 
### 2.1 Operating-System Services and Release Areas
 
The table maps each operating-system service to the release areas of this plan that prove it. It adds no new requirements.
 
| Operating system service | EnerOS release area | Section |
|---|---|---|
| Device drivers and hardware abstraction | Core component readiness, hardware compatibility gate, and the compatibility matrix | 4.1, 5 (Gate 2) |
| Process scheduler | Scheduler priority, one effective setpoint per controlled channel per control cycle, and the conflicting-Controller stop-ship rule | 4.1, 6, 7 |
| Memory and resource protection | Hardware-limit enforcement, safety go/no-go approval, and stale or invalid data handling | 5 (Gate 5), 6, 9 |
| Persistent storage and recovery | Offline and recovery readiness gate, buffering and replay evidence, and configuration backup | 4.2, 5 (Gate 6) |
| System interfaces | Edge-to-Backend telemetry, Backend multi-site aggregation, UI views, and security and authorization tests | 4.2, 5 (Gates 3, 4), 7 |
| Applications | Core operating modes, Time-of-Use scheduling, and operational readiness | 3.1, 5 (Gates 3, 7) |
 
## 3. MVP Scope
 
### 3.1 Included
 
- Sites in Kenya only, as defined in Section 17.1 of the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md).
- OpenEMS-based EnerOS Edge, Backend, and UI.
- Solar PV, battery storage, grid/load meters, and backup generators.
- Modbus TCP, Modbus RTU, SunSpec, CAN, and applicable vendor APIs for core assets.
- Standardized Channels and device abstraction.
- Basic self-consumption mode.
- Peak-demand or grid-limit mode.
- Basic backup coordination mode.
- Time-of-Use scheduling.
- Local Edge control and Scheduler priority.
- WAN failover and local telemetry buffering.
- Backend multi-site telemetry aggregation.
- UI live power flow and historical monitoring.
- Telemetry history export.
- Basic communication and threshold alarms.
- Commissioning and handover workflow.
- Configuration export and known-good backup.
- Backend backup and restore, upgrade with rollback, audit records, credential replacement, and a safe state for controlled assets.
 
### 3.2 Excluded
 
- Electrolyser-specific automation.
- Complex EV depot scheduling.
- Broad smart-appliance automation.
- AI or machine-learning forecasting.
- Weather-driven optimization.
- Dynamic tariff arbitrage or market participation.
- Billing and ERP integration.
- Bespoke unsupported legacy hardware drivers.
- Complex enterprise multi-tenancy.
- Extensive white-labeling.
 
## 4. Release Stages
 
### 4.1 Release 1: Core Component Readiness
 
The first stage verifies:
 
- Edge installation and startup.
- Bridge and Device Components.
- Channel normalization.
- Core Controller execution.
- Scheduler priority.
- Local logging.
 
### 4.2 Release 2: Integrated System Readiness
 
The second stage verifies:
 
- Edge-to-Backend telemetry.
- Backend time-series storage.
- UI live and historical views.
- Remote configuration delivery.
- Alarm visibility.
- Offline buffering and replay.
 
### 4.3 Release 3: Pilot-Site Readiness
 
The third stage verifies:
 
- Physical asset compatibility.
- Meter polarity and scaling.
- Safe operating modes.
- WAN outage behavior.
- Commissioning checklist.
- Handover and operational evidence.
 
### 4.4 Release 4: MVP Acceptance
 
The final stage requires:
 
- Approved pilot hardware.
- Passed acceptance tests.
- Resolved critical and high defects.
- Configuration backup.
- Operational ownership.
- Escalation responsibility.
- Signed acceptance record.
 
### 4.5 Stages and Gates
 
A stage is a period of work. A gate is the check that approves moving on. A stage is complete when all of its gates are passed.
 
| Stage | Gates |
|---|---|
| Release 1: Core Component Readiness | Gate 0, Gate 1, Gate 2 |
| Release 2: Integrated System Readiness | Gate 3, Gate 4 |
| Release 3: Pilot-Site Readiness | Gate 5, Gate 6, Gate 7 |
| Release 4: MVP Acceptance | Gate 8 |
 
Release 2 verifies offline buffering and replay in the integrated system. Gate 6 confirms offline operation and recovery before pilot-site readiness is complete.
 
## 5. Readiness Gates
 
### Gate 0: Scope and Requirements Readiness
 
Required:
 
- Problem Statement approved.
- Product Concept approved.
- SRS approved.
- MVP scope and exclusions confirmed.
- Open implementation decisions recorded.
 
Exit evidence:
 
- Signed requirements baseline.
- Requirement identifiers assigned.
- Scope-change log established.
 
### Gate 1: Architecture and Design Readiness
 
Required:
 
- Architecture document approved.
- Detailed design approved.
- Interface and data contracts identified.
- Security boundaries reviewed.
- Component and Channel design complete enough for implementation.
 
Exit evidence:
 
- Design review record.
- Open-risk register.
- Implementation work breakdown.
 
### Gate 2: Hardware Compatibility Readiness
 
Required:
 
- Core asset models identified.
- Firmware compatibility recorded.
- Protocol profiles available.
- Required Channels and setpoints mapped.
- Communication and control tests planned.
 
Exit evidence:
 
- Compatibility matrix.
- Hardware integration test records.
- Supported or restricted status for each asset.
 
### Gate 3: Implementation Readiness
 
Required:
 
- Edge runtime implemented.
- Backend aggregation implemented.
- UI MVP views implemented.
- Core Controllers implemented.
- Configuration export available.
- Logging available.
 
Exit evidence:
 
- Build and version record.
- Unit and integration test evidence.
- Known-defect list.
 
### Gate 4: System Test Readiness
 
Required:
 
- Test environment available.
- Test data and fixtures available.
- Supported devices or simulators available.
- Backend and UI deployments available.
- WAN disruption test method available.
 
Exit evidence:
 
- Test execution record.
- Defect report.
- Test result summary.
 
### Gate 5: Pilot Commissioning Readiness
 
Required:
 
- Pilot site information complete.
- Single-line diagram and asset inventory approved.
- Hardware limits documented.
- Network and communication readiness confirmed.
- Responsible engineering approvers assigned.
- Hosting provider in Kenya chosen.
- Data-protection checks recorded, as defined in Section 17.4 of the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md).
 
Exit evidence:
 
- Commissioning checklist.
- Pre-deployment sign-off.
- Safety go/no-go approval.
 
### Gate 6: Offline and Recovery Readiness
 
Required:
 
- WAN loss test passed.
- Local control remained active.
- Telemetry buffering passed.
- Replay passed.
- Edge and configuration recovery procedures passed.
 
Exit evidence:
 
- Offline test report.
- Replay and reconciliation evidence.
- Recovery and rollback record.
 
### Gate 7: Operational Readiness
 
Required:
 
- Operators trained.
- Alarm notification route verified.
- Escalation responsibility established.
- Incident runbooks available.
- Configuration backup available.
 
Exit evidence:
 
- Handover record.
- Training record.
- Operational owner sign-off.
 
### Gate 8: MVP Acceptance
 
Required:
 
- All applicable SRS requirements tested.
- Critical and high defects resolved or accepted.
- Pilot acceptance criteria passed.
- Configuration snapshot exported.
- Remaining risks explicitly accepted.
 
Exit evidence:
 
- Acceptance record.
- Defect disposition.
- Release approval.
 
## 6. Release Criteria
 
The EnerOS MVP shall not be released when:
 
- Local critical control depends on WAN connectivity.
- Conflicting Controllers can issue incompatible setpoints, or a controlled Channel can receive more than one effective setpoint per control cycle.
- Hardware limits are not enforced or verified.
- Telemetry sign or scaling is unresolved.
- Offline buffering or replay fails.
- Secure identity and authorization are unresolved.
- Supported field assets cannot communicate reliably.
- Backend or UI cannot present accurate site state.
- Configuration cannot be exported or restored.
- A responsible operator or engineer is not assigned.
 
## 7. Release Acceptance Criteria
 
Release acceptance shall require:
 
- Supported assets report accurate telemetry.
- Grid and battery signs match physical behavior.
- Core operating modes execute against configured limits.
- Scheduler priority prevents conflicting writes, with exactly one effective setpoint per controlled Channel per control cycle.
- Edge control continues during WAN loss.
- Telemetry backfills after reconnection.
- Multiple pilot sites are visible in Backend and UI.
- Communication and threshold alarms are visible.
- A pilot site can be commissioned using the defined process.
- Configuration can be exported and restored.
- Security and authorization tests pass.
- Commissioning and operational evidence are complete.
 
## 8. Defect Acceptance Rules
 
| Severity | Release Requirement |
|---|---|
| Critical | Must be resolved; no acceptance. |
| High | Must be resolved or approved by authorized release authority with documented risk. |
| Medium | Can remain open only with documented workaround and owner. |
| Low | May be deferred under normal change control. |
 
## 9. Release Risk Review
 
The release authority shall review:
 
- Hardware compatibility.
- Safety and protection limits.
- WAN reliability.
- Buffer capacity.
- Controller priority.
- Data accuracy.
- Credential and access control.
- Backup and rollback readiness.
- Operator support availability.
- Scope pressure and deferred features.
 
## 10. Deployment Rollout
 
### 10.1 Initial Pilot
 
The initial rollout shall use:
 
- A controlled pilot site or sites.
- Approved core hardware.
- Complete commissioning evidence.
- Active engineering support.
- Controlled configuration changes.
- Continuous monitoring during the initial operating period.
 
### 10.2 Pilot Observation Period
 
During the initial period:
 
- Review communication reliability.
- Review Controller behavior.
- Review offline events.
- Review alarm volume and quality.
- Review telemetry accuracy.
- Review configuration stability.
- Record improvements and defects.
 
### 10.3 Multi-Site Expansion
 
Expansion shall begin only when:
 
- Pilot stability is demonstrated.
- Configuration templates are repeatable.
- Supported hardware profiles are complete.
- Operational responsibilities are established.
- Backend and UI support the target site count.
- Recovery and backup procedures are usable.
 
## 11. Release Evidence Package
 
The MVP release package shall include:
 
- Release scope and version.
- Requirements baseline.
- Architecture and design documents.
- Test and acceptance record.
- Compatibility matrix.
- Commissioning checklist evidence.
- Offline and recovery test evidence.
- Configuration snapshots.
- Known-defect list.
- Open-risk register.
- Operations handover record.
- Release approval.
 
## 12. Post-Release Activities
 
After release:
 
- Monitor pilot site behavior.
- Review incidents and alarms.
- Review performance and reliability.
- Review data quality and gaps.
- Collect operator feedback.
- Update the compatibility matrix.
- Improve configuration templates.
- Schedule defect and enhancement releases.
- Prepare the multi-site scaling gate.
 
## 13. MVP to Phase 2 Decision
 
Transition to Phase 2 shall require:
 
- Stable pilot-site operation.
- Repeatable commissioning.
- Reliable local control.
- Effective telemetry replay.
- Usable multi-site monitoring.
- Basic tariff and demand-management capabilities.
- Operational ownership and escalation.
- Accepted implementation risks.
 
## 14. Traceability
 
| Release Area | SRS Requirements |
|---|---|
| Gate 0: scope and requirements baseline | Full SRS |
| Gate 2: hardware compatibility | FR-01 to FR-16 |
| Gates 3 and 4: implementation and system test | FR-01 to FR-75, NFR-01 to NFR-18 |
| Gate 5: pilot commissioning | FR-61 to FR-67, FR-74 |
| Gate 6: offline and recovery | FR-38 to FR-44, FR-63, FR-68 to FR-71, NFR-03, NFR-07, NFR-09 |
| Gate 7: operational readiness | FR-55 to FR-57, FR-66, FR-67, NFR-17, NFR-18 |
| Gate 8: MVP acceptance | All applicable SRS requirements |
| One effective setpoint per controlled Channel per control cycle | FR-26 |
| Operating-system services (Section 2.1) | SRS Section 2.1 |
 
### 14.1 Gates and Test Plan Cases
 
The table links each readiness gate to the test cases in the [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md) that provide its exit evidence.
 
| Gate | Test Plan Cases |
|---|---|
| Gate 2: hardware compatibility | TC-FDI-01 to TC-FDI-11, TC-CH-06, TC-NFR-04 |
| Gates 3 and 4: implementation and system test | Test cases of the full Test and Acceptance Plan, TC-FDI-01 to TC-NFR-18 |
| Gate 5: pilot commissioning | TC-COMM-01, TC-COMM-02, TC-COMM-05, TC-COMM-06, TC-COMM-07, TC-REC-06, TC-REC-07 |
| Gate 6: offline and recovery | TC-OFF-01 to TC-OFF-14, TC-CMD-01 to TC-CMD-11, TC-COMM-03, TC-COMM-04, TC-COMM-08, TC-REC-01 to TC-REC-03, TC-REC-08 to TC-REC-12, TC-NFR-01, TC-NFR-03, TC-NFR-07, TC-NFR-09 |
| Gate 7: operational readiness | TC-UI-03, TC-NFR-17, TC-NFR-18, TC-COMM-06 |
| Gate 8: MVP acceptance | All applicable test cases of the Test and Acceptance Plan |
 
## 15. Open Release Decisions
 
The following decisions shall be completed for release:
 
- Exact pilot hardware.
- Pilot site count.
- Hosting provider in Kenya.
- Release version and build numbering.
- Release approval authority.
- Numerical acceptance thresholds.
- Support owner and escalation route.
- Initial observation period.
- Multi-site entry criteria.
- Known limitation acceptance.
 
## 16. Release Checklist
 
- [ ] MVP scope and exclusions approved.
- [ ] SRS requirements approved.
- [ ] Architecture and detailed design approved.
- [ ] Core hardware compatibility verified.
- [ ] Unit and integration tests passed.
- [ ] System tests passed.
- [ ] Safety and hardware-limit tests passed.
- [ ] Offline control and replay tests passed.
- [ ] Backend multi-site test passed.
- [ ] UI live and historical tests passed.
- [ ] Security tests passed.
- [ ] Site commissioning completed.
- [ ] Configuration snapshot stored.
- [ ] Recovery test completed.
- [ ] Operators handed over.
- [ ] Critical and high defects resolved.
- [ ] Open risks accepted.
- [ ] Release approval recorded.
 
## 17. Release Summary
 
EnerOS MVP release shall proceed only after requirements, design, integration, system testing, pilot commissioning, offline resilience, security, operations, backup, and recovery readiness are demonstrated for the energy operating system.
 
The release decision shall protect local site safety and operational continuity, including one effective setpoint per controlled Channel per control cycle, while recording evidence and accepted limitations for the initial pilot deployment.
 