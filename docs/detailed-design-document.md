# EnerOS Detailed Design Document
 
## 1. Introduction
 
### 1.1 Purpose
 
This document translates the EnerOS architecture and software requirements into implementation design specifications for the MVP of the EnerOS modular energy operating system.
 
It defines component responsibilities, channel conventions, control behavior, telemetry processing, local buffering, backend interfaces, UI workflows, and implementation constraints.
 
### 1.2 Related Documents
 
- [EnerOS Software Requirements Specification](software-requirements-specification.md)
- [EnerOS System Architecture Document](system-architecture-document.md)
- [EnerOS Product Concept](product-concept.md)
- [EnerOS Problem Statement](problem-statement.md)
 
### 1.3 Design Scope
 
The design covers:
 
- OpenEMS Edge configuration and runtime behavior.
- OpenEMS Backend aggregation and transport behavior.
- OpenEMS UI monitoring and configuration workflows.
- Core field-device abstraction.
- Controllers, scheduling, and fallback behavior.
- Offline buffering and reconnection behavior.
- Logging and commissioning data.
 
Numerical hardware limits, vendor mappings, poll intervals, and final UI technology choices remain deployment or implementation configuration decisions.
 
## 2. Design Principles
 
- Keep control loops independent of WAN connectivity.
- Separate protocol and register handling from controller logic.
- Use standardized Channels for both telemetry and setpoints.
- Let the Scheduler resolve Controller priority.
- Give each controlled Channel exactly one effective setpoint per control cycle, with no conflicting writes.
- Apply hardware boundaries inside Edge before field writes.
- Represent stale or invalid telemetry explicitly.
- Persist configuration and required historical data locally.
- Keep the UI and Backend outside direct field control authority.
- Prefer reusable Component configurations over site-specific code.
 
### 2.1 Operating-System Services and Design Areas
 
The table maps each operating-system service to the design areas that implement it. It adds no new design requirements.
 
| Operating system service | EnerOS design area | Section |
|---|---|---|
| Device drivers and hardware abstraction | Bridge Components, Device Components, and standardized Channels | 4, 5 |
| Process scheduler | Scheduler priority order and conflict resolution into one effective setpoint | 3.2, 8 |
| Memory and resource protection | Hardware limit enforcement before field writes; Channel quality states for stale or invalid data; safe state for controlled assets | 3.2, 4.3, 8.4, 9.3 |
| Persistent storage and recovery | Configuration snapshot, persistent telemetry buffer, replay, and Edge service recovery | 6.4, 10, 14.5 |
| System interfaces | Backend services, UI workflows, and security and authorization boundaries | 11, 12, 13 |
| Applications | Self-consumption, peak-limit, backup coordination, and Time-of-Use Controllers | 7 |
 
## 3. EnerOS Edge Design
 
### 3.1 Edge Process Structure
 
EnerOS Edge shall be composed of independently configurable OpenEMS Components:
 
```text
Bridge Component
  -> Device Component
  -> Standard Channels
  -> Scheduler
  -> Controller Components
  -> Device Setpoints
  -> Bridge Writes
 
Local Storage
  -> Configuration State
  -> Telemetry Buffer
  -> Diagnostics
 
Transport Client
  -> Backend Connection
  -> Telemetry Replay
  -> Remote Configuration
```
 
### 3.2 Edge Control Cycle
 
Each control cycle shall perform the following ordered operations:
 
1. Read configured Bridge and Device values.
2. Apply scaling, sign, unit, and quality handling.
3. Update standardized Channels.
4. Mark Channels whose value is stale, invalid, or cannot be read.
5. Evaluate active safety and hardware conditions.
6. Execute the Scheduler.
7. Execute Controllers in priority order.
8. Resolve any requested setpoint conflicts into one effective setpoint per controlled Channel.
9. Apply configured hardware limits.
10. Write valid setpoints through Device Components.
11. Publish local state and diagnostics.
12. Queue telemetry for Backend delivery.
 
### 3.3 Cycle State
 
Each cycle shall expose one state sufficient for local diagnosis:
 
- `RUNNING`: Cycle completed normally.
- `DEGRADED`: One or more devices cannot be reached, or one or more configured Channels have no valid value.
- `SAFE_LIMITED`: Control is limited by configured boundaries or fallback behavior, or at least one asset is in the safe state.
- `FAULT`: A persistent hardware or service fault requires escalation.
 
If more than one state applies, the cycle shall report the most severe one, in this order: `FAULT`, `SAFE_LIMITED`, `DEGRADED`, `RUNNING`.
 
A Controller that is switched off does not change the cycle state. Off is a Controller mode, described in Section 7.1.
 
Exact cycle and Controller state names may use available OpenEMS state values, but EnerOS shall expose equivalent meaning to operators.
 
### 3.4 State Models
 
EnerOS uses several state models. Each one describes a different thing, and none shall be used in place of another.
 
| State model | What it describes | Values | Defined in |
|---|---|---|---|
| Cycle state | Health of the Edge control cycle | `RUNNING`, `DEGRADED`, `SAFE_LIMITED`, `FAULT` | Section 3.3 |
| Controller mode | How a Controller is set to operate | Automatic, manual, off | Section 7.1 |
| Controller active state | Whether the setpoint of a Controller is the one in effect | Active, not active | Section 7.1 |
| Asset safe state | Whether an asset is under automatic control or held in its safe condition | `NORMAL`, `ENTERING`, `SAFE`, `UNCONFIRMED` | Section 8.4 |
| Channel quality | Whether one value can be used | `VALID`, `STALE`, `INVALID`, `COMMUNICATION_FAILED`, `UNAVAILABLE` | Section 4.3 |
| Communication state | Whether the source device can be reached | Reported for each device | [Data and Telemetry Specification](data-and-telemetry-specification.md), Section 10.6 |
| Site connection state | Whether the Edge is connected to the Backend | Online, offline | [API and Interface Specification](api-and-interface-specification.md), Section 6.5 |
| Command state | Progress and result of one remote command | `PENDING`, `VALIDATED`, `APPLIED`, `LIMITED`, `REJECTED`, `EXPIRED`, `UNKNOWN`, `ENDED` | [API and Interface Specification](api-and-interface-specification.md), Section 8.5 |
| Configuration update state | Progress and result of one remote configuration update | `PENDING_VALIDATION`, `VALID`, `INVALID`, `DELIVERED`, `ACTIVATING`, `ACTIVE`, `REJECTED`, `SUPERSEDED` | [API and Interface Specification](api-and-interface-specification.md), Section 9.2 |
 
`VALID` and `INVALID` appear in two models. Interfaces and logs shall always name the state model together with the value.
 
## 4. Channel Design
 
### 4.1 Channel Categories
 
| Category | Representative Channels |
|---|---|
| Grid | `GridActivePower`, `GridBuyActiveEnergy`, `GridSellActiveEnergy`, `GridMode` |
| Solar | `ProductionActivePower`, `ProductionActiveEnergy` |
| Battery | `EssDischargePower`, `EssActivePower`, `EssSoc`, `EssDcChargeEnergy`, `EssDcDischargeEnergy` |
| Load | `ConsumptionActivePower`, `ConsumptionActiveEnergy` |
| Generator | `GridGensetActivePower`, `GeneratorStatus`\*, `GeneratorRuntime`\* |
| Meter | `ActivePower`, `Voltage`, `Current`, `Frequency`, `ActiveProductionEnergy`, `ActiveConsumptionEnergy` |
| Controller | `ControllerMode`\*, `ActiveSetpoint`\*, `LimitState`\* |
| Component and communication | `State`, `ModbusCommunicationFailed`, `LastUpdate`\*, `DataQuality`\* |
 
Channels marked \* are defined by EnerOS. All others are Channels of the pinned OpenEMS release.
 
EnerOS shall use the OpenEMS Channel names and units in Edge and Backend, and shall convert values to kW and kWh only in the UI and reports. The [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md), Section 8, defines the units and maps each measurement to its OpenEMS Channel.
 
### 4.2 Channel Record
 
A Channel update shall contain:
 
- Channel identifier.
- Component identifier.
- Timestamp.
- Value.
- Unit, where applicable.
- Data-quality state.
- Source status.
 
### 4.3 Channel Quality States
 
Channels shall support the following quality states:
 
- `VALID`: Value was read and validated.
- `STALE`: Value is older than the configured update threshold.
- `INVALID`: Value was received but could not be decoded, scaled, or validated.
- `COMMUNICATION_FAILED`: Source device could not be reached.
- `UNAVAILABLE`: Channel is not configured or supported by the asset.
 
### 4.4 Sign Convention
 
EnerOS shall apply one sign convention consistently:
 
- Grid import: positive.
- Grid export: negative.
- Battery discharge: positive.
- Battery charge: negative.
- Load consumption: positive.
 
Physical meter orientation and CT mapping shall be validated during commissioning.
 
## 5. Device Component Design
 
### 5.1 Device Component Interface
 
Every supported physical asset shall implement a Device Component with:
 
- Stable component ID.
- Readable telemetry Channels.
- Writable setpoint Channels where supported.
- Communication status.
- Manufacturer model and firmware metadata, where available.
- Asset-specific scaling and mapping configuration.
- Hardware limit references.
 
### 5.2 Bridge Component Interface
 
Each Bridge Component shall provide:
 
- Protocol configuration.
- Connection state.
- Read timeout and cycle behavior.
- Bus or network address.
- Error state.
- Register or API mapping support.
 
### 5.3 Supported Bridge Profiles
 
The MVP design shall support bridge profiles for:
 
- Modbus TCP.
- Modbus RTU.
- SunSpec.
- CAN.
- Applicable vendor APIs.
 
Unsupported protocols shall be rejected or deferred; a custom implementation shall not be introduced until a compatibility profile is defined.
 
## 6. Configuration Model
 
### 6.1 Configuration Scope
 
Configuration shall be organized into:
 
- System configuration.
- Site configuration.
- Device configuration.
- Bridge configuration.
- Controller configuration.
- Scheduler configuration.
- Time-of-Use and schedule configuration.
- Hardware limit configuration.
 
### 6.2 Configuration Record
 
A complete site configuration shall include:
 
- Site identifier.
- Edge identifier.
- Site timezone.
- Asset inventory.
- Whether the site has a grid connection and, if it does, which meter is the utility grid meter.
- Device models and firmware references.
- Protocol parameters.
- Channel mappings.
- Controller enablement.
- Scheduler priority.
- Operating limits.
- Safe condition of each controlled asset.
- Backup rules.
- Time-of-Use periods.
- Export and handover metadata.
 
### 6.3 Configuration Validation
 
Before activation, configuration shall validate:
 
- Required Channels exist.
- Bridge and component identifiers are unique.
- Controller dependencies are available.
- Writability is supported for required setpoints.
- Hardware limits are present for controlled assets.
- A safe condition is recorded for each controlled asset and is within its hardware limits.
- The utility grid meter is set at a site with a grid connection, and it is not a generator meter.
- The site timezone is a valid named timezone and matches the timezone of the Edge operating system.
- No duplicate component writes are configured.
 
Invalid configuration shall remain inactive and shall be logged.
 
### 6.4 Configuration Snapshot
 
The final Edge configuration shall be exportable as a configuration snapshot for:
 
- Backup.
- Recovery.
- Handover.
- Replication to a similar site.
 
A snapshot shall never contain secrets, even encrypted. A secret is any password, token, API key, private key, or other value that grants access.
 
Snapshot export shall:
 
- List each secret the site needs by component and field name, without its value.
- Identify secrets from a list of secret fields kept by EnerOS, and not only from the password marking of the OpenEMS component, because some OpenEMS components do not mark every secret.
- Be blocked, with the field named, if a secret value would appear in the snapshot.
 
A copy of the raw Edge configuration files or a full gateway image may contain secrets. It is not a configuration snapshot and shall not be used as one.
 
Snapshot restore shall:
 
- Keep each component that needs a secret inactive until the secret is entered.
- Treat a masked or empty value as a missing secret, and never store it as the real one.
- Never bring back a revoked credential.
 
Secret storage, recovery, and approval follow Section 16 of the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md).
 
## 7. Controller Design
 
### 7.1 Controller Base Behavior
 
Every Controller is an application on the operating layer and shall expose:
 
- Controller ID.
- Active, automatic, manual, or off state.
- Priority level.
- Required input Channels.
- Requested output setpoints.
- Limit state.
- Reason or diagnostic status.
 
Automatic, manual, and off are modes, and a Controller has exactly one mode at a time. Active means that the setpoint requested by the Controller is the effective setpoint for its Channel in the current control cycle. A Controller can be in automatic mode without being active, for example when a Controller with higher priority sets the Channel. A Controller that is off is never active.
 
Every Controller shall calculate only requested setpoints. It shall not directly bypass the Scheduler or hardware boundary mechanism.
 
### 7.2 Self-Consumption Controller
 
The self-consumption Controller shall:
 
1. Read solar generation, load, grid power, battery state, and configured limits.
2. Determine the desired battery charge or discharge behavior.
3. Consider current battery state and configured reserve limits.
4. Request a battery setpoint or operating mode.
5. Return a state and reason for the chosen behavior.
 
Example behaviors shall include:
 
- Charge from excess solar.
- Discharge to supply local load.
- Remain idle when limits or state prevent action.
 
Exact charge and discharge targets remain site-configured.
 
The Controller shall read grid power from the utility grid meter, as defined in Section 7.3.
 
### 7.3 Peak-Limit or Grid-Limit Controller
 
The peak-limit Controller shall:
 
1. Read grid power from the utility grid meter, and the configured grid limits.
2. Determine whether the site exceeds an import or export boundary.
3. Request battery or load setpoint adjustments.
4. Respect battery, inverter, and generator limits.
5. Return active or inactive limit state.
 
The controller shall not override higher-priority safety or hardware protection Controllers.
 
In the pinned OpenEMS release, the site total `_sum/GridActivePower` includes generator power. The following rules keep the two apart:
 
- The utility grid meter shall be set for each site with a grid connection, and the Controller shall read the `ActivePower` of that meter. It shall not use the site total.
- Generator power shall not count towards a grid limit.
- The grid limit shall not apply while the site is off-grid, including when a generator supplies it. Generator limits still apply.
 
### 7.4 Backup Coordination Controller
 
The backup Controller shall:
 
1. Detect configured grid or operating mode state.
2. Determine whether backup operation is active.
3. Coordinate configured battery, solar, and generator behavior.
4. Apply configured generator start or stop conditions.
5. Apply battery reserve and grid-limit constraints.
6. Return the active backup state and reason.
 
The Controller shall stop or modify dispatch when required asset telemetry or hardware boundaries indicate unsafe operation.
 
### 7.5 Time-of-Use Controller
 
The Time-of-Use Controller shall:
 
1. Read the current configured schedule period.
2. Determine the required operating mode or target.
3. Request the applicable battery, charge, discharge, or grid-limit behavior.
4. Apply schedule configuration locally.
5. Return the active schedule period and state.
 
Schedule changes shall be configurable per site.
 
Schedule periods shall follow the site timezone, as defined in the [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md), Section 6.1.
 
## 8. Scheduler Design
 
### 8.1 Scheduler Behavior
 
The Scheduler shall:
 
- Maintain a deterministic priority order.
- Execute active Controllers in configured order.
- Accept setpoint requests and conflict information.
- Resolve exactly one effective setpoint for each writable Channel per control cycle, with no conflicting writes.
- Expose the selected Controller and effective value.
- Reject or limit unsafe writes.
 
### 8.2 Conflict Resolution
 
For each controlled setpoint:
 
1. Collect requests from active Controllers.
2. Ignore requests from disabled or faulted Controllers.
3. Select the highest-priority valid request.
4. Apply configured hardware limits.
5. Write the single effective value.
6. Record lower-priority requests that were overridden.
 
If no valid request can be resolved, the Scheduler shall fail safely and shall not write a conflicting or undefined value.
 
### 8.3 Priority Categories
 
A conceptual priority order is:
 
1. Asset protection and communication fallback.
2. Hardware limits.
3. Safe state.
4. Grid-limit control.
5. Backup coordination.
6. Operator setpoints.
7. Time-of-Use schedule.
8. Self-consumption optimization.
 
A site-specific priority configuration shall remain explicit rather than hidden in implementation code. It shall not place any operating Controller above the safe state.
 
### 8.4 Safe State
 
The safe state stops automatic control of an asset and leaves the asset in the safe condition recorded for it (FR-74). It applies to one asset or to all controlled assets of a site. Each asset has its own safe state, so a request for a site is a request for each of its controlled assets.
 
The safe state is a control function. It does not isolate equipment electrically, and shall not be used in place of isolation when people work on equipment.
 
**Safe condition**
 
The safe condition of each controlled asset shall be recorded in the site configuration as one of these types:
 
- **Stopped:** the asset is commanded to stop or to zero power.
- **Fixed value:** the asset is held at a recorded setpoint.
- **Device control:** EnerOS stops writing, and the asset follows its own settings.
 
The type and value for each asset shall be set with the pilot hardware. A configuration change shall not alter the safe condition of an asset while that asset is in the safe state.
 
**States**
 
- `NORMAL`: The asset is not in the safe state.
- `ENTERING`: Automatic control has stopped, and the safe condition is not confirmed yet.
- `SAFE`: Automatic control has stopped, and the safe condition is confirmed by reading the asset.
- `UNCONFIRMED`: Automatic control has stopped, but the safe condition cannot be confirmed.
 
For the device control type, the safe condition is confirmed when the asset can be read and EnerOS has stopped writing to it.
 
Only these transitions are allowed:
 
```text
NORMAL
  -> ENTERING      An authorized user entered the safe state
 
ENTERING
  -> SAFE          The safe condition was confirmed
  -> UNCONFIRMED   The confirmation time passed
 
SAFE
  -> UNCONFIRMED   The asset left its safe condition or cannot be read
 
UNCONFIRMED
  -> SAFE          The safe condition was confirmed
 
ENTERING, SAFE, or UNCONFIRMED
  -> NORMAL        An authorized user ended the safe state, and the checks passed
```
 
The confirmation time shall be configured for each asset. `UNCONFIRMED` shall raise an alarm. EnerOS shall never show an unconfirmed asset as safe.
 
**Entering**
 
When an authorized user enters the safe state, the Edge shall:
 
1. Store the safe state before confirming the request, so that it survives a restart.
2. Stop automatic control of the asset from the next control cycle.
3. End any active remote setpoint on the asset.
4. Apply the safe condition of the asset.
 
Entering shall not depend on the asset being reachable. If the asset cannot be reached, automatic control shall still stop, and the Edge shall keep trying to apply the safe condition.
 
**While active**
 
- A separate EnerOS Safe State Controller shall request the safe condition through the Scheduler, and the Scheduler shall ignore requests from operating Controllers for that asset. For the device control type, nothing shall be written to the asset.
- Asset protection and hardware limits shall still apply. They shall not return the asset to automatic control.
- Setpoint and operating mode commands for the asset shall be rejected. Schedules and other configuration may change, but shall not act on the asset until the safe state ends.
- Controllers that use several assets shall treat the asset as unavailable and continue with the others.
- The safe state shall have no time limit. It shall not end after a restart, an upgrade, a rollback, a configuration restore, or a WAN reconnection.
- Entering the safe state again shall change nothing and shall be reported as successful.
 
**Ending**
 
An authorized user shall give a reason to end the safe state. Before automatic control resumes, the Edge shall verify hardware limits, device communication, and Channel validity for the asset, as in Section 14.5.
 
- If the checks pass, the asset shall return to its local schedules and Controllers. An ended remote setpoint shall not be restored.
- If they do not pass, the request shall be refused with the failed check, and the asset shall stay in the safe state.
- For a site, each asset shall be checked separately. Assets that pass shall return to automatic control, and the others shall stay in the safe state.
- A request shall name the safe state entry it ends. The Edge shall refuse it if the safe state was ended and entered again since then.
 
**Where it can be used**
 
- **UI:** through the Backend, while the site is online.
- **Local safe state page:** on site, with or without the WAN. It is served by a separate EnerOS module on the Edge. Section 8.6 of the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md) defines who may use it and how they sign in.
 
Both shall use the same Edge function, so the rules in this section apply to both. The [EnerOS API and Interface Specification](api-and-interface-specification.md), Section 8.6, defines the operation. The local page works only while the Edge service is running. When the service is stopped, EnerOS does not control any asset.
 
**Records**
 
Each entry, end, refused request, and change to `UNCONFIRMED` shall be recorded as a control event (Section 10.5) with the user, asset, time, place of the request (UI or local page), reason, and result. Events recorded without the WAN shall be sent to the Backend after reconnection.
 
## 9. Telemetry Processing Design
 
### 9.1 Telemetry Read Path
 
```text
Native Register or API
  -> Bridge Decode
  -> Device Scaling
  -> Sign and Unit Conversion
  -> Channel Quality Validation
  -> Channel Update
  -> Local Consumers
  -> Transport Queue
```
 
### 9.2 Telemetry Validation
 
Before publishing a telemetry value, EnerOS shall validate:
 
- Communication success.
- Numeric or supported value type.
- Configured scale and unit.
- Device-supported range where available.
- Timestamp validity.
- Channel quality state.
 
### 9.3 Stale Telemetry
 
When a telemetry update is stale:
 
- Channel quality shall become `COMMUNICATION_FAILED` if the source device cannot be reached, and `STALE` otherwise.
- The UI shall receive the relevant communication state.
- Controllers shall use fallback behavior or fail safely when required telemetry is unavailable.
- The system shall not assume stale values represent current conditions.
 
## 10. Offline Buffer Design
 
### 10.1 Local Buffer Requirements
 
The Edge shall maintain a persistent local telemetry buffer containing:
 
- Timestamped telemetry records.
- Component and Channel identifiers.
- Data-quality state.
- Buffer interval.
- Sequence identifier.
- Replay state.
 
The buffer shall be a separate EnerOS module on the Edge, with a matching EnerOS module on the Backend. Neither shall change OpenEMS code. The OpenEMS resend function shall not be used to recover history, and shall not create a second copy of a stored record.
 
The buffer shall cover every Channel whose history the Backend stores. By default it shall record one value per Channel every 5 minutes. A shorter interval shall be configurable per Channel. The [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md) defines how each value is formed.
 
The Edge shall buffer records while the WAN is available as well as during an outage, so telemetry collected before an outage is detected is not lost.
 
### 10.2 Buffer Behavior
 
When WAN is unavailable:
 
1. Continue local control cycles.
2. Continue local telemetry collection.
3. Add telemetry records to persistent storage.
4. Mark site connectivity unavailable in the UI where known.
5. Continue normal Edge operation without waiting for Backend responses.
 
### 10.3 Replay Behavior
 
When WAN returns:
 
1. Reconnect to Backend.
2. Resume live telemetry, alarms and events, and command handling immediately, without waiting for replay.
3. Send buffered records alongside live traffic, in chronological order.
4. Receive acknowledgement that the Backend has stored the records.
5. Mark acknowledged records and keep them for the period in Section 10.6.
 
A successful send shall not count as an acknowledgement. The Edge shall keep unacknowledged records and send them again.
 
Replay shall use only the connection capacity that live traffic leaves free. A replay rate limit shall be configurable per site, and its default shall be set from testing.
 
The Backend module shall apply the duplicate rules in Section 14.3 of the [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md) before it stores a replayed record.
 
Replay shall not change local control configuration or issue repeated field commands.
 
### 10.4 Storage Constraint Behavior
 
Buffer thresholds shall be configurable per site, with these defaults:
 
| Buffer use | Edge response |
|---|---|
| 80% of configured capacity | Record a storage warning. |
| 95% of configured capacity | Raise a high-severity alarm. |
| 100% of configured capacity | Apply the overflow rule. |
 
Only unacknowledged records shall count towards the 80% and 95% thresholds. Acknowledged records kept under Section 10.6 give up their space first, so they are not a risk of data loss.
 
Warnings and alarms shall be available for later operator review.
 
Overflow rule:
 
1. Delete the oldest acknowledged records still held in the buffer.
2. If more space is needed, delete the oldest unacknowledged records.
3. Continue recording new telemetry.
4. Log the time range of any unacknowledged records deleted.
5. Report that time range to the Backend after reconnection, so historical charts show it as a gap.
 
Local control shall not stop, slow, or wait because of buffer state, and shall not depend on Backend storage availability.
 
Buffer capacity and retention duration shall be set during detailed deployment planning.
 
### 10.5 Alarm and Event Preservation
 
The Edge shall keep alarms and events in a persistent store separate from the telemetry buffer. Events include buffer overflow records, control events, and communication events.
 
- The store shall have its own reserved capacity, which telemetry shall not use.
- The overflow rule in Section 10.4 shall never delete alarms or events.
- Alarms and events shall keep their original timestamps and be sent to the Backend after reconnection.
 
The capacity and retention duration of the alarm and event store shall be set during detailed deployment planning.
 
### 10.6 Resend After a Backend Restore
 
The Edge shall keep each acknowledged record for 7 days after its acknowledgement, configurable per site, and then remove it. The overflow rule in Section 10.4 may remove it earlier.
 
When the Backend is restored from a backup:
 
1. The EnerOS Backend module asks each Edge to resend, giving the time the backup started.
2. The Edge marks every kept record acknowledged at or after that time as unacknowledged. This includes records measured earlier but stored later, such as records replayed after an outage.
3. The Edge replays them as described in Section 10.3.
4. The Backend stores each record once and acknowledges it.
5. If the Edge no longer holds part of the period, it reports that time range as lost, and historical charts show it as a gap.
 
The Backend shall hold the request for an offline Edge and deliver it after reconnection. A resend shall never repeat a remote command or change local control.
 
The kept period shall always be longer than the age of any backup that may be restored.
 
## 11. Backend Design
 
### 11.1 Backend Modules
 
The Backend shall contain modular services for:
 
- Edge connection management.
- Telemetry ingestion.
- Telemetry replay and storage acknowledgement.
- Time-series storage.
- Site and asset metadata.
- Channel and component state.
- Fleet and threshold alerts.
- Configuration delivery.
- UI API access.
- Audit and diagnostic records.
 
### 11.2 Edge Connection Lifecycle
 
```text
Edge connects
  -> Connection authenticated
  -> Site and Edge identity accepted
  -> Live telemetry begins
  -> Configuration updates remain available
  -> WAN loss detected
  -> Edge reconnects
  -> Live telemetry resumes immediately
  -> Buffered telemetry replayed alongside live traffic
```
 
### 11.3 Telemetry Ingestion
 
The ingestion service shall:
 
- Accept Edge telemetry records.
- Validate identifiers and timestamps.
- Store supported time-series values.
- Update the current Channel state.
- Trigger configured alerts.
- Acknowledge a buffered record only after the time-series database confirms it is stored.
- Store a buffered record once if the Edge sends it again, and acknowledge it again.
- After a restore, ask each Edge to resend the records acknowledged since the backup started, as described in Section 10.6.
 
### 11.4 Configuration Delivery
 
The configuration service shall:
 
- Store configuration for the target site.
- Deliver authorized updates to the target Edge.
- Receive acknowledgement or application state.
- Preserve an audit history for configuration changes.
- Hold updates for an offline site and deliver them after reconnection.
 
Each site shall have one active configuration version, which covers its configuration and schedules. Every applied change shall create a new version. This includes changes made on site, remote updates, restored snapshots, automatic changes by the software, and changes found when the Edge starts. Values that are measurements, or that OpenEMS derives from other settings, are not settings and shall not create a version.
 
Each remote update shall identify the version it is based on. The Edge shall apply it only if:
 
1. It is authorized.
2. It passes validation.
3. The version it is based on is still the active version.
 
The Edge shall check the version and apply the update as one step, so no other change can be applied in between.
 
The first applied change wins. If the active version has changed:
 
- The Edge shall reject the update, even if the two changes affect different settings, and keep the active configuration.
- The update shall be marked `SUPERSEDED`. EnerOS shall not merge it or send it again automatically.
- The UI shall show the author the update, the active version, and what changed since the version the update was based on.
- A user who still wants the change shall issue a new update based on the active version.
 
An automatic change by the software counts as a change. It also makes a remote update based on the version before it outdated.
 
A change made on site does not name the version it is based on, because the OpenEMS admin console and local requests cannot do so. The Edge shall apply it as a new version, even if a remote update was applied just before it. While the Edge is applying a remote update:
 
- It shall refuse any other change, except a delete, and ask a user on site to try again.
- It shall keep a delete made on site, undo the remote update, and mark the update `SUPERSEDED`.
 
After reconnection, the Edge shall first report its active version and configuration, without secrets. The Backend shall update its copy, and then deliver waiting updates one at a time, in the order they were submitted. The same applies after a Backend restore.
 
The version check shall be a separate EnerOS module on the Edge. The pinned OpenEMS release records who changed a Component and when, but applies updates without comparing versions. The module shall:
 
- Provide the configuration store of the framework under OpenEMS (Apache Felix), so that every change passes through it before it takes effect. The configuration files stay where OpenEMS keeps them.
- Take remote updates as its own request, with an update ID, the version the update is based on, and one or more changes.
- Apply an update as a whole, as one new version. If any change in it fails, the module shall undo the others and keep the previous version.
- Keep a journal while it applies an update, so that an update cut off by an Edge stop is undone at the next start.
- Refuse a remote configuration change that names no version, before the change starts. The connection to Backend shall be bound to this check by its settings.
- Compare the configuration with the last version when the Edge starts, to find changes made while the software was stopped.
 
The Edge cannot load its configuration, and so cannot control the site, if it is set to use this store and the module is missing. If the setting is missing, changes get no version. The EnerOS Edge program shall therefore always contain both the module and the setting, and shall start the module before OpenEMS reads its configuration. At start, the module shall check the setting and the binding of the Backend connection, and shall raise an alarm if one is missing.
 
### 11.5 Alert Evaluation
 
The alert service shall evaluate:
 
- Communication failure.
- Threshold breach.
- Site offline state.
- Controller fault or conflict state.
- Local buffer warning where available.
 
Notifications and recipient routing shall be configurable during implementation.
 
### 11.6 Remote Command Handling
 
A remote command is a setpoint, an operating mode change, or a safe state request. Unlike configuration and schedule updates, it is only valid for a short time.
 
Every command shall carry an expiry time. The default is 60 seconds after the request, configurable per site. Every setpoint shall also carry an end time.
 
Before sending a command, the Backend shall:
 
1. Refuse the command if the site is known to be offline, and tell the operator.
2. Refuse a setpoint that has no end time.
3. Send the command once. It shall not queue the command or resend it automatically, including after a Backend restart.
 
Before passing a command to the Scheduler, the Edge shall:
 
1. Check that the Edge clock is synchronized. If it is not, the expiry cannot be checked, and the Edge shall reject the command unless it is a request to enter the safe state.
2. If the clock is synchronized, reject the command if its expiry time has passed.
3. Reject a setpoint whose end time is missing or has passed.
4. Apply the validation in Section 13.
 
A request to enter the safe state is accepted without the expiry check because it only stops automatic control, and a late stop is safer than no stop. A request to end the safe state has no such exception. The control event shall state that the expiry was not checked.
 
While a remote setpoint is active, the Edge shall:
 
- Count its remaining time locally, so that WAN loss or a clock change does not extend it.
- End it at its end time and return the Channel to local schedules and Controllers.
- End it when a newer remote setpoint for the same Channel is applied, without returning the Channel to local control in between.
- Not restore it after an Edge restart, even if its end time has not passed. The Edge shall keep a record of the active command that survives the restart, and shall report the setpoint as ended because of the restart.
 
Hardware limits and higher-priority safety Controllers shall apply throughout.
 
Remote setpoints shall be handled by a separate EnerOS Controller on the Edge, without changing OpenEMS code:
 
- The Controller defines its own request, which OpenEMS passes from the UI connection through Backend to the Edge (`componentJsonApi`). The request carries the command fields in Section 8.1 of the API and Interface Specification.
- The Edge checks the role of the user again, as defined in Section 10 of the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md).
- The Controller holds the setpoint in memory and applies it in its place in the Scheduler order. It shall not write to a field-device Channel outside the Scheduler, and a setpoint shall not change the site configuration.
- If the Controller is not in the Scheduler, or a Controller with higher priority prevents the setpoint, the command is rejected as a conflict.
 
If the connection is lost before the Edge reports the result, the Backend shall mark the command `UNKNOWN`. The Edge shall record each command result as a control event (Section 10.5) and report it after reconnection, without running the command again. If the Edge has no record of the command, the Backend shall mark it `EXPIRED`. The [EnerOS API and Interface Specification](api-and-interface-specification.md), Section 8.5, defines the command states and their allowed transitions.
 
## 12. UI Design
 
### 12.1 MVP Views
 
The UI shall provide:
 
- Fleet or site overview.
- Live power-flow view.
- Equipment status view.
- Channel detail view.
- Historical chart view.
- Alarm view.
- Operating mode and schedule view.
- Safe state of each controlled asset, with who entered it, when, and where.
- Configuration or commissioning view for authorized users.
 
### 12.2 Live Power-Flow View
 
The power-flow view shall display:
 
- Grid import or export, without generator power.
- PV production.
- Battery charge or discharge.
- Load consumption.
- Generator power, at sites with a generator.
- Generator state, where available.
- Data-quality and communication state.
 
The [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md), Section 8.3, defines how grid and generator values are separated.
 
### 12.3 Historical View
 
The historical view shall allow selection of:
 
- Site.
- Component.
- Channel.
- Time period.
- Timezone, with the site timezone as the default.
 
Grid import and generator energy shall be shown as separate values.
 
Historical records shall indicate communication gaps or unavailable telemetry rather than presenting missing values as measured values.
 
The historical view shall let the user export the selected site and time period as an Excel file. The MVP shall use the OpenEMS history export without changes to OpenEMS code. Its content is fixed and does not follow the selected Component or Channel. The [EnerOS Data and Telemetry Specification](data-and-telemetry-specification.md), Section 16.1, defines the content and accepted limits.
 
### 12.4 Control View
 
Before submitting a configuration or setpoint change, the UI shall:
 
- Identify the target site and Edge.
- Identify the target Component and Channel.
- Show the effective operating state.
- Confirm authorization.
- Submit the request to Backend.
- Require an end time for a setpoint.
- Wait for Edge acknowledgement or application state until the command expires.
- Show an unknown result as unknown, never as applied or failed.
 
The UI shall not directly write field registers.
 
For a safe state request, the UI shall also:
 
- List the assets that the request affects.
- Require a reason to end the safe state.
- Show who entered the safe state and whether it was entered on site, and ask the user to confirm before ending it.
- Direct the user to the local safe state page when the site is offline.
 
## 13. Security and Authorization Design
 
The implementation shall follow the [EnerOS Security and Access Control Plan](security-and-access-control-plan.md), because the default OpenEMS setup does not meet its requirements.
 
Minimum design boundaries are:
 
- UI users are authenticated through Keycloak before access.
- A separate EnerOS directory module on Backend holds the sites, the Edge identity keys, and the role of each user on each site.
- The secure setup rule in Section 15.1 of the Security and Access Control Plan applies to every site and Backend.
- A separate EnerOS module on Backend checks UI requests against the role table in Section 8.1 of the Security and Access Control Plan. It provides the OpenEMS request handler service (`JsonRpcRequestHandler`), decides on each request, and passes only allowed requests to the OpenEMS handler. No OpenEMS code changes.
- The UI connection of Backend (`Ui.Websocket`) is bound to that module with the setting `jsonRpcRequestHandler.target`. Without the module, the UI connection does not open.
- The directory module controls the UI requests that OpenEMS answers without the request handler, as listed in Section 8.4 of the Security and Access Control Plan.
- Only authorized roles may change operating modes or setpoints.
- Edge-to-Backend connections use secure transport.
- Backend protects its own credentials, the Edge identity records, and configuration snapshots. It holds no copy of the other secrets of a site.
- Edge holds only the secrets of its own site, with restricted access.
- Backend is the remote control intermediary.
- Edge validates requested commands against local configuration and hardware limits.
- Configuration and control actions are logged where supported.
 
## 14. Error Handling and Recovery
 
### 14.1 Communication Timeout
 
When a field-device timeout occurs:
 
- Mark relevant Channels stale or failed.
- Record the communication event.
- Evaluate Controller fallback behavior.
- Avoid unsafe writes based on stale values.
- Reconnect or retry according to configured protocol behavior.
 
### 14.2 Telemetry Sign or Scaling Error
 
When telemetry disagrees with physical measurements:
 
- Mark commissioning verification as incomplete.
- Check CT orientation and register mapping.
- Correct scaling or word order.
- Revalidate telemetry before enabling dispatch.
 
### 14.3 Conflicting Controllers
 
When Controllers request conflicting values:
 
- Apply the Scheduler priority.
- Record the conflict.
- Show the effective setpoint and overriding Controller.
- Write only the single effective setpoint; avoid writing a combined or undefined value.
 
### 14.4 Backend Unavailable
 
When Backend is unavailable:
 
- Continue Edge control.
- Continue buffering telemetry.
- Preserve local schedules and configuration.
- Reconnect when WAN returns.
 
### 14.5 Edge Service Failure
 
When the Edge service stops unexpectedly, the gateway shall restart it automatically, without engineer approval, so that the site does not stay without local control.
 
- The restart shall be done and counted outside the Edge service, by the gateway operating system or an EnerOS service on the gateway.
- The limit shall be three automatic restarts in any 15-minute period by default, configurable per site.
- If the service stops again after the limit is reached, it shall stay stopped until the responsible engineer approves a restart. This shall also hold after the gateway itself restarts.
- Each automatic restart, and reaching the limit, shall be recorded on the gateway with its time and the available crash information.
 
After each automatic restart, the Edge shall:
 
- Restore configuration and local state, including an active safe state, before the first write to any asset. If the stored safe state cannot be read, treat every controlled asset as in the safe state and raise an alarm.
- Verify hardware limits, device communication, and Channel validity.
- Resume automatic control of an asset only after these checks pass for that asset. If they do not pass, keep the asset out of automatic control and raise an alarm.
- Send the recorded restarts to the Backend as events.
 
An automatic restart shall apply to Edge software only. It shall not reset power electronics or clear a hardware fault. Any restart or reset of power electronics shall need approval from the responsible engineer.
 
While the service is stopped, the Edge cannot send an alarm itself. The Backend shall raise the site offline alarm when the connection is lost.
 
### 14.6 Edge Service or Gateway That Stops Responding
 
An Edge service can hang: it still runs, but its control cycle has stopped. The gateway shall treat a hang as a service failure.
 
- The Edge shall send a signal to the gateway operating system in every control cycle. The pinned OpenEMS release already does this, so no OpenEMS code changes.
- If no signal arrives for 60 seconds by default, configurable per site, the gateway shall stop the Edge service and restart it. The configured time shall be longer than the control cycle of the site.
- A start that does not finish within a configured time shall also be treated as a failure, because the signal begins only after the service has started.
- Each of these restarts shall follow Section 14.5. It counts towards the restart limit, and the same records and checks apply.
 
The signal shows only that the control cycle is running. A cycle that runs with errors still sends it, so failed devices, Channels, and Controllers shall be detected by their own states and alarms.
 
Where the gateway has a hardware watchdog, it shall be enabled, so that a gateway that freezes is restarted by its own hardware. The Edge service then starts with the checks in Section 14.5, unless the restart limit was already reached. The gateway shall record the restart where it can.
 
### 14.7 Acceptable Downtime
 
- **Automatic restart:** local control shall be back within 5 minutes of the failure, including the time to detect it. This does not apply to an asset that is kept out of automatic control because its checks did not pass.
- **Failure that needs an engineer:** the target shall be set for each site before handover.
 
The MVP has one Edge per site and no standby Edge. The [EnerOS System Architecture Document](system-architecture-document.md), Section 12.7, records this limit.
 
## 15. Commissioning and Handover Design
 
A deployment shall store the following commissioning evidence:
 
- Asset inventory.
- Device models and firmware.
- Communication settings.
- Mapped Channels.
- Meter polarity validation.
- Controller and Scheduler state.
- Offline failover result.
- Backend and UI verification.
- Exported configuration snapshot.
- Operator handover record.
 
## 16. Logging and Diagnostics
 
### 16.1 Edge Logs
 
Edge logs shall capture:
 
- Device communication failures.
- Channel quality changes.
- Controller state transitions.
- Scheduler decisions.
- Setpoint writes.
- Safe state entries, ends, refused requests, and unconfirmed safe conditions.
- Remote command results, including expired commands and ended setpoints.
- Hardware boundary events.
- WAN connection state.
- Replay and buffer events.
- Automatic restarts of the Edge service with their cause (stopped, hung, or failed to start), and reaching the restart limit.
- Gateway restarts by the hardware watchdog, where the gateway can report them.
 
### 16.2 Backend Logs
 
Backend logs shall capture:
 
- Edge connection state.
- Telemetry ingestion failures.
- Configuration deliveries.
- Alarm evaluations.
- Authentication and authorization events.
 
## 17. Deployment Constraints
 
The Edge gateway shall:
 
- Run the pinned OpenEMS Edge release.
- Support the Java version of the pinned OpenEMS release.
- Have sufficient power and local storage.
- Preferably have a hardware watchdog.
- Have supported field-network or serial interfaces.
- Have outbound WAN access.
- Use accurate system time.
 
The Backend shall:
 
- Run the pinned OpenEMS Backend release.
- Have persistent time-series storage.
- Accept multiple decentralized Edge connections.
- Serve the EnerOS UI.
 
The UI shall:
 
- Use the OpenEMS UI as a foundation.
- Provide mobile-friendly or responsive views.
- Present EnerOS-specific labels and workflows.
 
### 17.1 Pinned OpenEMS Release
 
The pinned release and the rule for changing it are defined in the [EnerOS System Architecture Document](system-architecture-document.md), Section 20.1. For release 2026.12.0:
 
- Edge and Backend require Java 25. The gateway hardware and operating system shall support it.
- Channel names and units shall follow this release. They shall be checked again whenever the pinned release changes.
- EnerOS shall keep its own list of the modules to run and their start order, instead of changing the OpenEMS list. The lists are in the [`openems`](../openems/README.md) folder. They hold all OpenEMS modules until the pilot hardware is chosen, and are then trimmed.
- The EnerOS start order shall start the OpenEMS power distribution service (`Ess.Power`) before battery clusters and device modules. In the start order supplied with 2026.12.0, the service and a battery cluster can block each other on a cold start.
- The secret field list in Section 6.4 shall include the secret fields that this release does not mark as passwords: the MQTT private key, the WAGO and Kostal Piko passwords, and the InfluxDB API key on the Edge, and the Prometheus token and InfluxDB API keys on the Backend.
 
## 18. Testability Design
 
The implementation shall expose testable states for:
 
- Communication success and failure.
- Telemetry scaling and sign conversion.
- Controller enablement and state.
- Scheduler priority.
- Setpoint conflict resolution, including one effective setpoint per controlled Channel per control cycle.
- Hardware limit enforcement.
- Safe state of each asset, and the checks before it ends.
- WAN interruption and reconnection.
- Remote command expiry and setpoint end time.
- Local buffer replay and storage acknowledgement.
- Automatic restart of the Edge service, and the restart limit.
- Detection of a hung Edge service, and the time until local control is back.
- Backend and UI visibility.
- Configuration export and restore.
 
## 19. Traceability
 
| Detailed Design Area | SRS Requirements |
|---|---|
| Edge runtime and control cycle | FR-17 to FR-29 |
| Channel and device abstraction | FR-01 to FR-16 |
| Operating Controllers | FR-30 to FR-37 |
| Offline buffering | FR-38 to FR-44 |
| Backend ingestion and configuration | FR-45 to FR-51 |
| UI workflows | FR-52 to FR-60, FR-75 |
| Commissioning | FR-61 to FR-67 |
| Remote command handling | FR-68, FR-69 |
| Recovery, audit, and safe state | FR-70 to FR-74 |
| Resilience and safety | NFR-01 to NFR-18 |
| Operating-system services (Section 2.1) | SRS Section 2.1 |
 
## 20. Open Implementation Decisions
 
The following decisions remain implementation choices:
 
- Exact core hardware compatibility list.
- Vendor-specific register mappings.
- Poll interval and timeout tuning.
- Controller numerical thresholds and hysteresis.
- Battery reserve and generator operating parameters.
- Default and maximum duration of remote setpoints.
- Whether remote operating mode changes also need an end time.
- Clock tolerance for checking command expiry.
- Confirmation from testing of the default restart limit, the 60-second hang detection time, and the 5-minute downtime target.
- Time limit for the start of the Edge service.
- Exact scheduler priority for each pilot profile.
- Safe condition and confirmation time of each controlled asset.
- Method for holding the safe state above every operating Controller and for serving the local safe state page, to be tested on the pinned release.
- Local buffer storage size and retention.
- Default replay rate limit.
- Channels that need a buffer interval shorter than 5 minutes.
- Alarm and event store size, retention, and behavior at capacity.
- Time-series database technology.
- Backend framework and deployment model.
- Number of configuration versions kept on the Edge.
- Method for rejecting a revoked Edge key immediately, either with an EnerOS Edge listener module or with a recorded change to OpenEMS.
- Method for protecting secrets stored on the Edge.
- Method for showing site time in the UI and using it for historical queries and exports, because the UI of the pinned OpenEMS release always uses the timezone of the browser.
- Alarm notification mechanism.
- Numerical MVP performance targets.
 
These values shall be defined from deployment observations and the selected OpenEMS implementation.
 
## 21. Detailed Design Summary
 
EnerOS shall implement its MVP as a modular energy operating system of OpenEMS Components organized around standardized Channels and deterministic Scheduler behavior, with one effective setpoint per controlled Channel per control cycle.
 
Edge Components shall collect and normalize telemetry, execute control locally, enforce hardware boundaries, persist buffered telemetry, and replay it after reconnection. Backend services shall aggregate data and relay authorized configuration. The UI shall present live and historical state and initiate approved control workflows.
 
The design preserves local-first safety and vendor-neutral integration while leaving exact numerical thresholds and vendor mappings to deployment configuration.
 