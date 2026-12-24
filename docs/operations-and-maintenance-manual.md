# EnerOS Operations and Maintenance Manual
 
## 1. Introduction
 
### 1.1 Purpose
 
This manual defines routine operation, monitoring, troubleshooting, maintenance, incident escalation, and handover responsibilities for EnerOS MVP deployments of the modular energy operating system.
 
### 1.2 Related Documents
 
- [EnerOS Problem Statement](problem-statement.md)
- [EnerOS Product Concept](product-concept.md)
- [EnerOS Software Requirements Specification](software-requirements-specification.md)
- [EnerOS Deployment and Commissioning Plan](deployment-and-commissioning-plan.md)
- [EnerOS Hardware and Protocol Integration Plan](hardware-and-protocol-integration-plan.md)
- [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md)
- [EnerOS Security and Access Control Plan](security-and-access-control-plan.md)
- [EnerOS API and Interface Specification](api-and-interface-specification.md)
 
## 2. Operational Responsibilities
 
### 2.1 Site Operator
 
The site operator shall:
 
- Monitor live and historical status.
- Review communication and threshold alarms.
- Confirm that local equipment remains in the approved state.
- Escalate persistent faults.
- Avoid unsafe manual resets or repeated restart actions.
- Preserve incident evidence and timestamps.
 
### 2.2 Facility Manager
 
The facility manager shall:
 
- Review energy performance and operating cost.
- Approve authorized operating changes.
- Coordinate electrical and operational maintenance.
- Ensure trained personnel have appropriate access.
- Maintain an escalation and handover record.
 
### 2.3 EnerOS Engineering Support
 
Engineering support shall:
 
- Diagnose Edge, Backend, UI, and configuration faults.
- Review logs and Channel state.
- Validate device mappings and scheduler behavior.
- Approve configuration and software changes.
- Escalate hardware manufacturer issues.
 
### 2.4 Operating-System Services and Operations Areas
 
The table maps each operating-system service to the operations areas of this manual that keep it running. It adds no new requirements.
 
| Operating system service | EnerOS operations area | Section |
|---|---|---|
| Device drivers and hardware abstraction | Device communication loss and telemetry sign and scale mismatch runbooks | 6.1, 6.2 |
| Process scheduler | Controller not dispatching and Controller conflict runbooks, with one effective setpoint per controlled channel per control cycle | 6.4, 6.5 |
| Memory and resource protection | Hardware safety trip runbook, daily sanity checks, and go-safe rules | 3, 6.6, 14 |
| Persistent storage and recovery | Site offline and Edge service failure runbooks, recovery procedures, maintenance, and configuration backup | 6.3, 6.7, 7, 8, 10 |
| System interfaces | Daily monitoring, routine operating tasks, alarm response, and escalation | 3, 4, 11 |
| Applications | Controller and schedule review, operating changes, and change management | 4, 6.4, 9 |
 
## 3. Daily Monitoring
 
Operators should check:
 
- Site online/offline state.
- Live power flows.
- Solar production.
- Battery state of charge and active power.
- Grid import/export state.
- Generator state where applicable.
- Controller operating mode and state.
- Communication failure status.
- Active alarms.
- WAN and Edge availability.
 
An unexpected value shall be compared with physical site readings before it is used for operational decisions.
 
## 4. Routine Operating Tasks
 
### 4.1 Review Site Status
 
1. Open the EnerOS UI.
2. Select the target site.
3. Confirm the site is online.
4. Review live power flows.
5. Review device and communication status.
6. Review active Controller and schedule state.
7. Review unresolved alarms.
 
### 4.2 Review Historical Performance
 
1. Select the target site and time period.
2. Select relevant Channels.
3. Check for communication gaps or invalid data.
4. Confirm sign and unit conventions.
5. Export the period as an Excel file from the history page in a web browser, if needed.
6. Record abnormal periods. The export does not show data quality states, so note invalid data separately. Its grid import also includes generator energy, so use the energy totals in EnerOS for periods when a generator ran.
 
### 4.3 Respond to an Alarm
 
1. Identify the alarm type and affected asset.
2. Confirm whether the alarm is active or resolved.
3. Check Edge, WAN, physical power, and wiring as applicable.
4. Follow the relevant incident runbook.
5. Record actions and timestamps.
6. Escalate unresolved faults.
 
## 5. Incident Severity
 
| Severity | Description | Initial Action |
|---|---|---|
| Critical | Safety hazard, hardware trip, loss of critical control, or persistent dispatch failure. | Stop affected control work and escalate immediately. |
| High | Device or site unavailable, offline control failure, core monitoring loss, or local buffer at its alarm threshold (default 95%). | Investigate promptly and isolate fault cause. |
| Medium | Degraded telemetry or one noncritical asset unavailable. | Monitor and schedule corrective work. |
| Low | Minor UI or reporting issue with no operational effect. | Log and resolve during normal maintenance. |
 
## 6. Incident Runbook
 
### 6.1 Device Communication Loss
 
**Symptoms**
 
- Communication Failed state.
- Stale or unavailable Channels.
- Missing telemetry in Edge or UI.
- NaN or invalid values.
 
**Steps**
 
1. Check affected device power.
2. Check link indicators and cable condition.
3. Verify RS-485 polarity and termination.
4. Verify Ethernet or CAN connectivity.
5. Confirm IP address, subnet, Unit ID, baud, or CAN configuration.
6. Check Edge Bridge and Component configuration.
7. Inspect Edge logs for timeouts or bus collisions.
8. Restore communication and verify Channel updates.
9. Review whether lower-priority control entered safe fallback.
 
**Escalation evidence**
 
- Site ID.
- Affected Component.
- Protocol parameters.
- Start and recovery timestamps.
- Edge logs.
- Physical wiring or device fault code.
 
### 6.2 Telemetry Mismatch or Inverted Power Signs
 
**Symptoms**
 
- Grid import/export appears reversed.
- Battery charge/discharge appears reversed.
- Values differ from physical meters by scale or sign.
 
**Steps**
 
1. Confirm the EnerOS OpenEMS sign convention.
2. Verify meter CT orientation and arrow direction.
3. Verify phase assignment.
4. Verify register scaling and word order.
5. Compare Edge and physical meter values.
6. Correct configuration only after safe approval.
7. Revalidate automatic control before enabling dispatch.
 
### 6.3 Site Offline in Backend
 
**Symptoms**
 
- Site appears disconnected.
- Historical telemetry stops.
- Live UI state is unavailable or stale.
 
**Steps**
 
1. Confirm local Edge operation first.
2. Verify Edge is executing local control.
3. Check cellular, fiber, or Starlink backhaul.
4. Check APN, SIM, DNS, and WAN routing.
5. Check Edge clock and NTP synchronization.
6. Verify Backend endpoint reachability.
7. Review local buffer and replay state. At the alarm threshold (default 95%), prioritize restoring WAN, because a full buffer deletes its oldest records first.
8. Restore WAN and verify buffered replay.
 
Do not restart or reset power electronics merely because Backend is offline if local Edge operation remains healthy.
 
### 6.4 Controller Not Dispatching
 
**Symptoms**
 
- Battery remains idle despite solar surplus or peak demand.
- Generator or backup mode does not activate.
- Controller state does not change as expected.
 
**Steps**
 
1. Confirm the Controller is enabled and automatic.
2. Verify required input Channels are valid.
3. Check battery state of charge and reserve limits.
4. Check inverter and grid limits.
5. Inspect Scheduler priority.
6. Check for a higher-priority conflicting Controller.
7. Review hardware and communication fault state.
8. Review Edge logs and effective setpoint state.
 
### 6.5 Controller Conflict or Oscillation
 
**Symptoms**
 
- Setpoints change rapidly.
- Battery or inverter behavior alternates.
- Multiple Controllers request incompatible values.
 
**Steps**
 
1. Put affected control into safe manual or off state if approved.
2. Review Scheduler priority.
3. Identify active Controllers and requested setpoints.
4. Review effective setpoint.
5. Verify hysteresis and boundary configuration.
6. Disable or adjust lower-priority control only through approved change control.
7. Re-enable one Controller at a time when safe.
 
Each controlled Channel shall have exactly one effective setpoint per control cycle. A Channel that shows incompatible setpoints from more than one Controller is a conflict incident.
 
### 6.6 Hardware Safety Trip
 
**Symptoms**
 
- Inverter, BMS, generator, or breaker reports a fault.
- Controller stops or limits dispatch.
- Fault code appears on the physical device.
 
**Steps**
 
1. Do not repeatedly reset power electronics.
2. Preserve the fault code and timestamps.
3. Inspect Edge logs and Channel state.
4. Verify whether EnerOS setpoints were outside configured limits.
5. Escalate to the equipment engineer or manufacturer.
6. Restore control only after the responsible engineer confirms safety.
 
### 6.7 Edge Service Failure
 
**Symptoms**
 
- No local polling or control state.
- Edge process unavailable.
- Site appears offline.
 
**Steps**
 
The gateway restarts an Edge service that stops or hangs automatically, up to three times in 15 minutes by default. Local control should be back within 5 minutes. If the service still fails, it stays stopped and the site has no EnerOS control until an engineer restarts it.
 
1. Verify Edge power and gateway status.
2. Check gateway storage and system resources.
3. Check Edge process or service state, and whether the restart limit was reached.
4. Review startup logs and the recorded restarts.
5. If the limit was reached, find the cause, then follow Section 7.1.
6. Restore local configuration after validation.
7. Verify local control and Channels before reconnecting remote operation.
 
If the service recovered by itself, review the recorded restarts and report repeated failures.
 
## 7. Recovery Procedures
 
### 7.1 Restart an Edge Service
 
The gateway may restart a failed Edge service automatically, within the restart limit, without approval. The [EnerOS Detailed Design Document](detailed-design-document.md), Sections 14.5 and 14.6, defines this rule. Any restart or reset of power electronics needs approval from the responsible engineer.
 
A restart by a person, including a restart after the limit was reached, shall occur only when:
 
- Local configuration is backed up.
- Hardware limits are known.
- The responsible engineer approves the restart.
- Persistent fault or crash conditions are recorded.
 
After restart:
 
1. Verify Edge service state.
2. Verify device communication.
3. Verify Channel quality.
4. Verify Controller state.
5. Verify hardware limits.
6. Verify WAN and telemetry synchronization.
 
### 7.2 Restore a Configuration
 
1. Confirm the backup is approved and current.
2. Validate site and Edge identity.
3. Restore configuration in a controlled state.
4. Have the Commissioning Engineer enter the site secrets, once their release is approved. The snapshot does not contain them, and components that need them stay inactive until then.
5. Verify Channel mappings.
6. Verify Controller and Scheduler state.
7. Test telemetry and control within safe limits.
8. Export the restored configuration version.
 
### 7.3 Recover from WAN Outage
 
1. Confirm local control is active.
2. Check WAN and DNS/NTP state.
3. Restore network connectivity.
4. Allow Edge to reconnect and replay buffered data.
5. Verify no duplicate or missing historical records.
6. Confirm site returns to online state.
7. Check the result of any remote command sent around the time of the outage. Commands are not resent, so issue a new one if it is still needed.
8. Check for configuration updates marked as superseded. Compare each one with the change made on site, and issue a new update if it is still needed.
 
### 7.4 After a Backend Restore
 
Local control continues during a Backend restore. After the Platform Administrator restores the Backend:
 
1. Confirm each site returns to online state.
2. Allow each Edge to send again the telemetry stored since the backup.
3. Check historical charts for gaps from the time of the backup onwards, and report any gap.
4. Report any configuration or user change made since the backup, because it may need to be made again.
 
## 8. Routine Maintenance
 
### 8.1 Daily
 
- Review site online state.
- Review active alarms.
- Review power-flow state.
- Review controller and communication state.
 
### 8.2 Weekly
 
- Review communication reliability.
- Review repeated alarm patterns.
- Review telemetry gaps.
- Review local storage and buffer state against the warning (default 80%) and alarm (default 95%) thresholds, and review any logged buffer overflow.
- Review recent configuration changes.
 
### 8.3 Monthly
 
- Verify backup power state.
- Review Edge system logs.
- Check gateway storage utilization.
- Review system time synchronization.
- Review credential and account status.
- Verify configuration snapshot currency.
- Review deferred hardware or firmware updates.
 
### 8.4 Before Firmware or Software Changes
 
- Record current software and firmware versions.
- Export configuration snapshots.
- Review vendor compatibility information.
- Test in a suitable environment or noncritical stage.
- Schedule maintenance approval.
- Verify rollback procedure.
- Revalidate telemetry and control after the change.
 
## 9. Change Management
 
Configuration or software changes shall include:
 
- Change request.
- Target site and Edge.
- Current and proposed configuration.
- Hardware limit impact.
- Test and rollback plan.
- Responsible approver.
- Execution timestamp.
- Verification evidence.
 
Unplanned changes shall be treated as incidents until documented.
 
## 10. Configuration Backup
 
Operators shall preserve:
 
- Final Edge configuration snapshot.
- Known-good configuration versions.
- Site asset inventory.
- Protocol and network settings.
- Channel mappings.
- Hardware limits.
- Controller and Scheduler priority.
- Handover records.
 
Credentials shall be protected and shall not be distributed in ordinary operational logs or documents.
 
## 11. Escalation Matrix
 
| Issue | First Response | Escalate To |
|---|---|---|
| UI display issue | Verify site and network state | EnerOS support |
| Communication loss | Check physical and protocol state | EnerOS integration engineering |
| Meter sign or scaling mismatch | Verify CT and mapping | Commissioning engineer |
| Controller conflict | Check Scheduler and Controller state | Controls engineering |
| Hardware fault code | Preserve fault code and logs | Electrical engineer or manufacturer |
| Backend outage | Check Edge and WAN state | Backend operations |
| Security concern | Preserve logs and restrict access | Security responsible person |
 
## 12. Operational Log Template
 
```text
Incident ID:
Site:
Edge:
Reported at:
Resolved at:
Severity:
Symptom:
Affected Component or Channel:
Physical or network state:
Logs reviewed:
Actions taken:
Configuration changed:
Result:
Escalation:
Responsible engineer:
```
 
## 13. Shift Handover Checklist
 
- Active alarms reviewed.
- Offline sites identified.
- Ongoing incidents documented.
- Pending maintenance identified.
- Recent configuration changes reviewed.
- Hardware fault codes recorded.
- Escalation actions assigned.
- No unsafe control state left unexplained.
 
## 14. Go-Safe Rules
 
If an incident creates uncertainty about:
 
- Hardware limits.
- Field telemetry.
- Scheduler behavior.
- Controller state.
- Inverter or BMS protection.
- Generator start or stop state.
 
Then stop affected automatic control until verified. Preserve data and escalate to the responsible engineering team.
 
## 15. Traceability
 
| Operations Area | SRS Requirements |
|---|---|
| Monitoring and diagnostics | FR-55 to FR-57 |
| Historical performance review (Section 4.2) | FR-56, FR-75 |
| Offline operation | FR-38 to FR-44 |
| Communication loss | FR-09, FR-19 |
| Controller operation | FR-23 to FR-37 |
| Hardware safety | FR-27 to FR-29 |
| Commissioning and handover | FR-61 to FR-67 |
| Remote commands after an outage | FR-68, FR-69 |
| Safe state (Sections 6.5 and 14) | FR-74 |
| Logging and observability | NFR-13, NFR-18 |
| One effective setpoint per controlled Channel per control cycle | FR-26 |
| Operating-system services (Section 2.4) | SRS Section 2.1 |
 
### 15.1 Operations Procedures and Test Plan Cases
 
The table links each operations procedure to the test cases in the [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md) that exercise the same behavior.
 
| Operations procedure | Section | Test Plan Cases |
|---|---|---|
| Daily monitoring and alarm response | 3, 4.1, 4.3 | TC-UI-01, TC-UI-03, TC-BACK-05, TC-NFR-17 |
| Historical performance review | 4.2 | TC-UI-02, TC-UI-10, TC-BACK-03 |
| Device communication loss | 6.1 | TC-FDI-09, TC-CH-04 |
| Telemetry mismatch or inverted signs | 6.2 | TC-CH-01 to TC-CH-03, TC-COMM-05 |
| Site offline in Backend | 6.3 | TC-BACK-04, TC-OFF-01, TC-OFF-03, TC-UI-06, TC-CH-08 |
| Controller not dispatching | 6.4 | TC-CTRL-04, TC-CTRL-05, TC-MODE-01 to TC-MODE-05 |
| Controller conflict or oscillation | 6.5 | TC-CTRL-02, TC-NFR-15 |
| Hardware safety trip | 6.6 | TC-CTRL-03, TC-CTRL-06, TC-NFR-14 |
| Go-safe rules | 14 | TC-REC-06, TC-REC-07 |
| Edge service failure and restart | 6.7, 7.1 | TC-NFR-07, TC-REC-09 to TC-REC-12 |
| Restore a configuration | 7.2 | TC-COMM-04 |
| Recover from WAN outage | 7.3 | TC-OFF-03 to TC-OFF-05, TC-OFF-10 to TC-OFF-14, TC-CMD-04, TC-CMD-09, TC-NFR-09 |
| After a Backend restore | 7.4 | TC-REC-01, TC-REC-08 |
| Buffer and storage review | 8.2, 8.3 | TC-OFF-08, TC-OFF-09 |
| Logs and incident escalation | 11, 12 | TC-CH-09, TC-NFR-13, TC-NFR-18 |
 
## 16. Open Operational Decisions
 
The following shall be established per deployment:
 
- Alarm notification route.
- On-call responsibility.
- Escalation response target.
- Configuration approval authority.
- Approved maintenance window.
- Software and firmware update policy.
- Backup retention responsibility.
- Restart limit and hang detection time for the Edge service, if the site needs values other than the defaults.
- Acceptable downtime for an Edge failure that needs an engineer.
 
## 17. Operations Summary
 
EnerOS operation shall combine routine status review, alarm response, controlled recovery, preventive maintenance, and formal change management, keeping the energy operating system running safely after handover.
 
Operators shall preserve hardware safety, avoid repeated reset actions, treat any Channel with more than one effective setpoint as a conflict incident, and escalate unresolved equipment or control faults with complete site, timestamp, and log context.
 