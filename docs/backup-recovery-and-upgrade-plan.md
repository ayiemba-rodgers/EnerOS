# EnerOS Backup, Recovery, and Upgrade Plan
 
## 1. Introduction
 
### 1.1 Purpose
 
This document defines how EnerOS protects configuration and telemetry, recovers from software or network failures, and performs controlled upgrades of the modular energy operating system.
 
### 1.2 Related Documents
 
- [EnerOS Problem Statement](problem-statement.md)
- [EnerOS Product Concept](product-concept.md)
- [EnerOS Software Requirements Specification](software-requirements-specification.md)
- [EnerOS Deployment and Commissioning Plan](deployment-and-commissioning-plan.md)
- [EnerOS Operations and Maintenance Manual](operations-and-maintenance-manual.md)
- [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md)
- [EnerOS Security and Access Control Plan](security-and-access-control-plan.md)
- [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md)
 
## 2. Recovery Objectives
 
EnerOS recovery shall:
 
- Preserve a known-good Edge configuration.
- Preserve locally buffered telemetry during WAN loss.
- Restore control only after configuration and communication validation.
- Preserve Backend historical telemetry.
- Protect credentials and configuration secrets.
- Support controlled rollback after failed upgrades.
- Avoid unsafe or repeated resets of power electronics.
 
### 2.1 Operating-System Services and Recovery Areas
 
The table maps each operating-system service to the recovery areas of this plan that protect it. It adds no new requirements.
 
| Operating system service | EnerOS recovery area | Section |
|---|---|---|
| Device drivers and hardware abstraction | Field-device communication recovery, gateway replacement, and field-device firmware upgrade | 3, 7.3, 15 |
| Process scheduler | Scheduler and Controller state verification after restart, upgrade, and configuration failure, with one effective setpoint per controlled channel per control cycle | 7.1, 13, 17 |
| Memory and resource protection | Hardware-limit verification before control resumes, safe rollback triggers, and avoidance of repeated resets | 2, 7.1, 14.3, 17 |
| Persistent storage and recovery | Configuration snapshots, local telemetry buffer recovery, Backend recovery, and disaster recovery | 4, 5, 6, 8, 9, 10, 16 |
| System interfaces | Backend, UI, and credential recovery, and Edge re-registration | 10, 11, 12 |
| Applications | Controller, schedule, and Time-of-Use configuration backup and revalidation | 4.1, 6, 17 |
 
## 3. Recovery Scope
 
The plan covers:
 
- Edge service failure.
- Edge gateway restart or replacement.
- WAN interruption.
- Backend service interruption.
- Database or storage failure.
- Configuration corruption or invalid updates.
- Software or firmware upgrade failure.
- Credential loss or replacement.
- Field-device communication failure.
 
## 4. Backup Categories
 
### 4.1 Edge Configuration Backup
 
For each site, preserve:
 
- Configuration snapshot.
- Configuration version.
- Component and Channel mappings.
- Bridge and protocol settings.
- Controller and Scheduler priority.
- Hardware limit configuration.
- Schedule and Time-of-Use settings.
- Names of the secrets the site needs, without values.
- Export timestamp.
 
### 4.2 Edge Telemetry Buffer
 
Preserve:
 
- Timestamped telemetry records.
- Component and Channel identifiers.
- Quality and communication state.
- Replay sequence state.
- Acknowledgement state.
 
### 4.3 Backend Data Backup
 
Preserve:
 
- Time-series telemetry.
- Site metadata.
- Edge registration and status metadata.
- The EnerOS directory of sites, Edge identity keys, and user roles, stored as protected data.
- Keycloak user accounts and settings, stored as protected data.
- Channel and Component metadata.
- Configuration history.
- Alarm and audit records.
- Credential references where applicable.
 
### 4.4 Software and Firmware Backup
 
Preserve:
 
- Current OpenEMS Edge package or image.
- Current OpenEMS Backend package or configuration.
- Current OpenEMS UI package or configuration.
- Gateway operating-system state.
- Approved field-device firmware versions.
- Upgrade packages and checksums.
- Compatibility and release notes.
 
Stored gateway images shall contain no site secrets.
 
### 4.5 Secret Recovery Copy
 
Preserve the current site secrets in the approved vault outside EnerOS, as defined in Section 16.3 of the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md). The Edge identity key is not copied, because it is replaced instead of recovered.
 
## 5. Backup Frequency
 
| Asset | Backup Trigger |
|---|---|
| Edge configuration | Before and after approved configuration change. |
| Edge telemetry buffer | Continuous persistent local storage. |
| Backend metadata | At least once a day. |
| Backend time-series data | At least once a day. |
| Software packages | Before every approved upgrade. |
| Secret recovery copy | Whenever a secret is created, changed, or revoked. |
| Commissioning evidence | At acceptance and after major site changes. |
 
Each Backend backup shall record the time it started. All parts of the Backend shall be backed up together, so that they can be restored to the same point.
 
Backend backups shall be stored in Kenya, in a different data centre from the Backend, as defined in Section 17.2 of the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md).
 
The Edge keeps confirmed telemetry for 7 days by default. This period shall always be longer than the age of any backup that may be restored. A failed Backend backup shall be corrected before the newest good backup reaches that age.
 
Other backup intervals and retention durations shall be defined during implementation.
 
### 5.1 What a Backend Restore Can Lose
 
| Data changed since the backup | After the restore |
|---|---|
| Telemetry | Sent again by each Edge, if the Edge still holds it, at the buffer interval (5 minutes by default). Finer live values are not recovered. |
| Sites, user accounts, and roles | Lost, up to one day with daily backups. Changes shall be made again. |
| Configuration history and audit records | Lost, up to one day with daily backups. |
| Alarms and events | Lost unless the Edge still holds them. How long the Edge keeps them is still to be decided. |
 
Revoked Edge identity keys shall stay rejected after a restore, as required by FR-73.
 
## 6. Configuration Snapshot Procedure
 
Before export:
 
1. Freeze approved configuration changes.
2. Identify target site and Edge.
3. Record configuration version.
4. Verify active hardware limits.
5. Export the configuration snapshot.
6. Confirm that the snapshot contains no secrets and names the secrets the site needs.
7. Store the snapshot in an approved location.
8. Record the export timestamp and responsible user.
 
Before restore:
 
1. Verify site and Edge identity.
2. Compare snapshot with current asset inventory.
3. Validate protocol and Channel mappings.
4. Validate hardware limits.
5. Restore in an inactive or controlled state.
6. Enter the secrets named in the snapshot, following Section 12. Components that need them stay inactive until then.
7. Test telemetry and control before returning to automatic operation.
 
## 7. Edge Recovery
 
### 7.1 Edge Service Restart
 
The gateway restarts a failed Edge service automatically, within the restart limit, without approval. The [EnerOS Detailed Design Document](detailed-design-document.md), Sections 14.5 to 14.7, defines the limit, the detection of a hung service, the checks that the Edge makes before it resumes automatic control, and the acceptable downtime. The steps below apply to a restart by a person, including a restart after the limit was reached.
 
Before restart:
 
- Record current control state.
- Export configuration if available.
- Record active faults and timestamps.
- Confirm hardware limits and physical safety state.
- Obtain required engineering approval.
 
After restart:
 
1. Verify Edge process startup.
2. Verify configuration activation.
3. Verify device communication.
4. Verify Channel quality.
5. Verify Scheduler and Controller state.
6. Verify local hardware limits.
7. Verify WAN and Backend connection.
8. Resume automatic operation only after validation.
 
### 7.2 Edge Gateway Restart
 
After gateway restart:
 
- Verify operating-system startup.
- Verify Edge service startup.
- Verify local storage and telemetry buffer.
- Verify network and field-interface availability.
- Verify NTP time synchronization.
- Verify that the Edge operating system uses the site timezone.
- Verify all required assets.
- Verify local control behavior.
 
### 7.3 Edge Gateway Replacement
 
For hardware replacement:
 
1. Record the failed gateway and replacement asset.
2. Preserve the old gateway configuration and logs.
3. Prepare the replacement gateway.
4. Install approved software and firmware, and set the operating system to the site timezone.
5. Restore the approved configuration snapshot.
6. Issue a new Edge identity key, revoke the old one, and enter the other secrets, following Section 12.
7. Revalidate network and field interfaces.
8. Repeat telemetry and offline failover tests.
9. Sign off before automatic control resumes.
 
## 8. Local Telemetry Recovery
 
When Edge telemetry storage is available:
 
1. Retain existing buffered records.
2. Continue local collection.
3. Continue local control.
4. Preserve original timestamps.
5. Reconnect to Backend.
6. Replay records in chronological order.
7. Receive acknowledgement that the Backend has stored the records.
8. Keep acknowledged records for the configured period, 7 days by default, then remove them.
9. Reconcile historical data in UI.
 
If buffer data is lost:
 
- Preserve the confirmed outage period.
- Mark historical gaps accurately.
- Continue live telemetry.
- Document the data-loss condition.
 
## 9. WAN Recovery
 
On WAN recovery:
 
- Reconnect Edge identity securely.
- Resume buffered replay.
- Resume live telemetry.
- Update site online state.
- Preserve locally applied configuration.
- Review for duplicated or missing records.
 
WAN recovery shall not automatically reset, resend, or reissue any remote command. This also applies after a Backend restart.
 
- Commands interrupted by the outage shall show their actual result once Edge reports it.
- An operator who still wants a command that did not take effect shall issue a new one.
- Remote setpoints whose end time passed during the outage shall already have ended at the Edge.
- Configuration and schedule updates that waited in the Backend shall be validated by the Edge before activation. Updates based on an outdated configuration version shall be rejected, so a change made on site during the outage is kept.
 
## 10. Backend Recovery
 
### 10.1 Backend Service Restart
 
After restart:
 
1. Verify service startup.
2. Verify time-series storage availability.
3. Verify Edge connection acceptance.
4. Verify UI API availability.
5. Verify recent telemetry ingestion.
6. Verify alarm evaluation.
7. Review replay acknowledgements.
8. Verify that no pending remote command was resent.
 
### 10.2 Backend Database or Storage Recovery
 
For database or storage recovery:
 
1. Stop or isolate unsafe ingestion behavior if required.
2. Restore approved database backup.
3. Verify site and Edge metadata.
4. Verify historical telemetry integrity.
5. Reconnect Edge instances.
6. Request a resend from each Edge, using the time the restored backup started.
7. Replay buffered telemetry, including the records sent again.
8. Monitor duplicate or missing records.
9. Make again any site, user, or role change lost since the backup.
10. Document recovery completion, including any data that could not be recovered.
 
### 10.3 Backend Rebuild
 
For full reconstruction:
 
1. Restore application and configuration packages.
2. Restore database and metadata backups.
3. Restore UI configuration.
4. Restore the EnerOS directory and Keycloak securely, and confirm that revoked Edge identity keys are still rejected.
5. Reconnect or approve Edges.
6. Request a resend from each Edge, using the time the restored backup started.
7. Resume telemetry ingestion.
8. Verify live and historical data.
 
## 11. UI Recovery
 
UI recovery shall:
 
- Restore approved UI package and configuration.
- Verify access to Backend.
- Verify site selection and live data.
- Verify historical data and alarms.
- Verify authentication and authorization.
- Confirm UI does not present stale values as live.
 
## 12. Credential Recovery
 
Credential recovery shall:
 
- Identify the affected system or identity.
- Disable compromised credentials.
- Issue replacement credentials through a controlled process.
- Reconfigure the affected component securely.
- Remove exposed credentials from logs or exports.
- Record credential revocation and replacement.
- Test authentication and authorization.
 
To recover the secrets of a site:
 
1. Request the release, naming the site, the reason, and the secrets needed.
2. Obtain approval from the Platform Administrator, or from the named backup approver when the Platform Administrator is unavailable.
3. If the gateway was replaced, issue a new Edge identity key and revoke the old one.
4. Reissue any secret that may have been exposed. Take the others from the vault.
5. Have the Commissioning Engineer enter the secrets on site.
6. Update the vault with any reissued secret.
7. Record the approval, release, and entry without secret values.
 
Credential changes shall not be distributed through ordinary email or incident logs.
 
## 13. Configuration Update Failure
 
When configuration activation fails:
 
1. Preserve the previous known-good configuration.
2. Prevent automatic activation of the invalid configuration.
3. Record validation or activation error.
4. Restore the previous approved snapshot if needed.
5. Revalidate Channels, Controllers, and hardware boundaries.
6. Resume automatic operation only after controlled verification.
 
## 14. Software Upgrade Process
 
### 14.1 Pre-Upgrade
 
Before upgrading Edge, Backend, or UI:
 
- Review release notes.
- Export configuration snapshots.
- Record current software versions.
- Verify backup availability.
- Identify affected sites and dependencies.
- Schedule an approved maintenance window.
- Prepare a rollback package.
- Define acceptance tests.
 
### 14.2 Upgrade Execution
 
During upgrade:
 
1. Notify affected operators.
2. Record control and communication state.
3. Stop configuration changes.
4. Install the approved package.
5. Verify service startup.
6. Verify configuration and mappings.
7. Run selected test cases.
8. Verify local control and WAN recovery.
9. Record upgrade completion.
 
### 14.3 Rollback
 
Rollback shall occur when:
 
- Configuration validation fails.
- Local control becomes unstable.
- Hardware boundary behavior cannot be verified.
- Telemetry or communication degrades critically.
- Authentication or Edge identity fails.
 
Rollback shall restore:
 
- Previous software package.
- Known-good configuration.
- Previous registered identity and credentials, unless revoked. A revoked credential shall be replaced and never restored.
- Previous data and storage state where applicable.
 
## 15. Field-Device Firmware Upgrade
 
Field-device firmware changes shall:
 
- Be performed only under manufacturer and site approval.
- Preserve device configuration and limits.
- Record the current firmware and target firmware.
- Verify protocol compatibility.
- Verify Channel mappings.
- Verify writable setpoints.
- Repeat sign, scaling, control, communication, and offline tests.
 
Automatic EnerOS control shall remain disabled or limited until the device behavior is verified.
 
## 16. Disaster Recovery
 
A full recovery shall include:
 
- Edge gateway restoration or replacement.
- Edge configuration restoration.
- Backend restoration.
- Backend metadata and telemetry restoration.
- UI restoration.
- Credential restoration.
- Edge re-registration.
- Telemetry replay.
- Control and alarm verification.
 
Priority shall be:
 
1. Safety and local control.
2. Edge configuration and communication.
3. Critical telemetry buffering.
4. Backend recovery.
5. UI recovery.
6. Historical reconciliation.
 
## 17. Recovery Validation
 
After recovery, verify:
 
- Correct site and asset identity.
- Correct telemetry signs and units.
- Correct hardware limits.
- Correct Controller and Scheduler state.
- Correct online/offline state.
- Correct historical data reconciliation.
- Correct alarm state.
- Correct credential and access state.
 
Each controlled Channel shall have exactly one effective setpoint per control cycle after recovery.
 
## 18. Upgrade and Recovery Evidence
 
Record:
 
- Change or incident ID.
- Site and Edge ID.
- Software and firmware versions.
- Backup or snapshot reference.
- Execution time.
- Responsible approver.
- Test results.
- Rollback result.
- Final configuration version.
 
## 19. Recovery Test Schedule
 
Recovery tests shall be performed:
 
- Before initial site acceptance.
- After major software upgrades.
- After Edge hardware replacement.
- After Backend or storage migration.
- After significant security configuration changes.
- At a practical maintenance interval defined for deployed systems.
 
## 20. Traceability
 
| Recovery Area | SRS Requirements |
|---|---|
| Local buffering and replay | FR-38 to FR-44 |
| Configuration export and restore | FR-63 |
| Backend backup and restore | FR-70 |
| Software upgrade and rollback | FR-71 |
| Remote commands after an outage | FR-68, FR-69 |
| Credential handling | FR-67, FR-73 |
| Extended offline operation | NFR-03 |
| Restart and recovery | NFR-07 |
| Historical data retention | NFR-09 |
| One effective setpoint per controlled Channel per control cycle | FR-26 |
| Operating-system services (Section 2.1) | SRS Section 2.1 |
 
### 20.1 Recovery Procedures and Test Plan Cases
 
The table links each recovery procedure to the test cases in the [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md) that exercise the same behavior.
 
| Recovery procedure | Section | Test Plan Cases |
|---|---|---|
| Configuration snapshot export | 6 | TC-COMM-03 |
| Configuration restore | 6, 7.3 | TC-COMM-04, TC-COMM-08 |
| Edge service and gateway restart | 7.1, 7.2 | TC-NFR-07, TC-REC-09 to TC-REC-12 |
| Local telemetry recovery and replay | 8 | TC-OFF-02 to TC-OFF-05, TC-OFF-10 to TC-OFF-14, TC-NFR-03, TC-NFR-09 |
| WAN recovery | 9 | TC-OFF-03, TC-OFF-04, TC-CMD-03, TC-CMD-04, TC-CMD-06, TC-CMD-08, TC-CMD-09 |
| UI recovery and stale-value check | 11 | TC-NFR-10, TC-UI-06 |
| Edge gateway replacement | 7.3 | TC-COMM-08 |
| Backend restart | 10.1 | No dedicated test case yet |
| Backend database recovery and rebuild | 10.2, 10.3 | TC-REC-01, TC-REC-08 |
| Credential recovery and replacement | 12 | TC-COMM-08, TC-REC-05 |
| Configuration update failure | 13 | No dedicated test case yet |
| Software upgrade and rollback | 14 | TC-REC-02, TC-REC-03 |
| Field-device firmware upgrade | 15 | No dedicated test case yet |
| Disaster recovery | 16, 17 | No dedicated test case yet |
 
## 21. Open Recovery Decisions
 
The following shall be established during implementation:
 
- Data centre in Kenya for Backend backups, and backup retention period.
- Backup frequency for each system layer other than the Backend.
- Backend database backup technology.
- Local buffer capacity and retention.
- Edge gateway replacement process.
- Names of the Platform Administrator and backup approver for each deployment.
- Upgrade approval authority.
- Maximum acceptable recovery time, other than for an automatic restart of the Edge service.
 
## 22. Recovery Summary
 
EnerOS recovery shall preserve local control first, restore validated configuration and communication second, and restore Backend and UI services with reconciled historical data after connectivity returns, keeping the energy operating system recoverable at every layer.
 
All upgrades and recoveries shall use approved backups, controlled testing, rollback capability, and documented evidence, and shall return each controlled Channel to one effective setpoint per control cycle before automatic operation resumes.
 