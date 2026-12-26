# EnerOS Data and Telemetry Specification
 
## 1. Introduction
 
### 1.1 Purpose
 
This document defines EnerOS telemetry concepts, Channel conventions, data quality states, storage requirements, buffering behavior, synchronization rules, and historical reporting requirements for the EnerOS modular energy operating system.
 
### 1.2 Related Documents
 
- [EnerOS Software Requirements Specification](software-requirements-specification.md)
- [EnerOS System Architecture Document](system-architecture-document.md)
- [EnerOS Detailed Design Document](detailed-design-document.md)
- [EnerOS Hardware and Protocol Integration Plan](hardware-and-protocol-integration-plan.md)
- [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md)
 
## 2. Data Scope
 
EnerOS shall manage:
 
- Live field telemetry.
- Historical time-series telemetry.
- Component and Channel metadata.
- Site and asset metadata.
- Controller and scheduler state.
- Communication and data-quality state.
- Configuration snapshots.
- Alert and alarm state.
- Commissioning and diagnostic records.
 
### 2.1 Operating-System Services and Data Areas
 
The table maps each operating-system service to the data areas of this specification that support it. It adds no new requirements.
 
| Operating system service | EnerOS data area | Section |
|---|---|---|
| Device drivers and hardware abstraction | Standardized Channel categories, identifiers, units, and sign conventions | 4, 5, 7, 8 |
| Process scheduler | Controller Channels for requested setpoint, effective setpoint, and conflict state | 4.5 |
| Memory and resource protection | Data quality states and live and historical data state | 10, 11, 12 |
| Persistent storage and recovery | Edge local buffer, replay, Backend storage, and configuration versioning | 13, 14, 15, 18 |
| System interfaces | UI data requirements, data security, and data logging | 19, 20, 21 |
| Applications | Controller and scheduler state, schedule and tariff metadata | 2, 17 |
 
## 3. Telemetry Hierarchy
 
```text
EnerOS Platform
  -> Site
    -> Edge
      -> Component
        -> Channel
          -> Timestamped Value
```
 
Every telemetry record shall be uniquely associated with:
 
- Site.
- Edge instance.
- Component.
- Channel.
- Timestamp.
 
## 4. Channel Categories
 
### 4.1 Power Channels
 
- Grid active power.
- Grid apparent power.
- Solar active power.
- Battery active power.
- Load active power.
- Generator active power.
- Meter import power.
- Meter export power.
 
### 4.2 Energy Channels
 
- Grid energy.
- Solar energy.
- Battery energy.
- Load energy.
- Generator energy.
- Meter import energy.
- Meter export energy.
 
### 4.3 Electrical Channels
 
- Voltage.
- Current.
- Frequency.
- Power factor.
- Phase-specific values where supported.
 
### 4.4 Battery Channels
 
- State of charge.
- State of health, where supported.
- Battery voltage.
- Battery current.
- Battery temperature.
- Battery status.
- Battery fault state.
 
### 4.5 Controller Channels
 
- Controller state.
- Controller mode.
- Active setpoint.
- Requested setpoint.
- Effective setpoint.
- Limit state.
- Conflict state.
- Controller diagnostic reason.
 
Each controlled Channel shall have exactly one effective setpoint per control cycle. Requests from other Controllers shall be recorded as requested setpoints and conflict state, not as conflicting writes.
 
### 4.6 Communication Channels
 
- Communication failed.
- Last successful update.
- Data quality.
- Bridge state.
- Timeout state.
- Retry state.
 
## 5. Channel Identifier Format
 
EnerOS shall use stable identifiers for sites, Edges, Components, and Channels.
 
Conceptually:
 
```text
SiteID / EdgeID / ComponentID / ChannelName
```
 
Channel names shall follow the pinned OpenEMS release, as defined in Section 8.2.
 
Identifiers shall:
 
- Be stable across device restarts.
- Avoid using hardware-generated values as the only identity.
- Support configuration export and restoration.
- Be unique within a site or correctly scoped by site.
 
## 6. Timestamp Rules
 
All telemetry records shall include:
 
- The time of measurement or sample collection.
- The time the Edge received or normalized the value.
- The time the Backend stored or accepted the value.
 
EnerOS shall synchronize Edge system time through NTP.
 
The data model shall distinguish source time from storage time to prevent replayed historical telemetry from appearing as newly measured live data.
 
### 6.1 Time Format and Site Timezone
 
EnerOS shall store and exchange every timestamp in UTC. Where a timestamp is text, it shall use ISO 8601 with a `Z`, such as `2026-12-23T17:16:00Z`.
 
Each site shall have one site timezone, set during commissioning. It shall be a named timezone from the IANA time zone database, such as `Africa/Nairobi`, not a fixed offset such as `+03:00`.
 
| Item | Timezone |
|---|---|
| Stored telemetry, alarms, events, and audit records | UTC |
| Timestamps in interfaces, commands, and configuration records | UTC |
| Time-of-Use periods and other operating schedules | Site timezone |
| Start and end of a day, week, month, or year, for schedules and energy totals | Site timezone |
| Times shown in the UI | Site timezone by default |
| Dates and times in a telemetry history export | Site timezone by default |
 
Schedules and totals shall follow any daylight saving changes of the site timezone, so a day can last 23 or 25 hours. Command expiry, setpoint end times, and buffer intervals are measured in elapsed time and shall not be affected by them.
 
The UI shall show which timezone it is using. A user may choose another timezone for historical charts and exports. That choice shall change only what the user sees or exports, never stored records or schedules.
 
A change of the site timezone shall be a configuration change. It shall apply to schedules from the moment it is activated and shall not change stored timestamps.
 
In the pinned OpenEMS release, Edge schedules follow the timezone of the Edge operating system, not the timezone stored in the OpenEMS site settings. The Edge operating system shall therefore use the site timezone, and both values shall match. The Backend server shall use UTC.
 
## 7. Sign Conventions
 
EnerOS shall use the OpenEMS sign convention:
 
- Grid import is positive.
- Grid export is negative.
- Battery discharge is positive.
- Battery charge is negative.
- Load consumption is positive.
- PV generation is reported as positive production.
 
Sign conventions shall be verified against physical meters before automatic control is enabled.
 
## 8. Unit Convention
 
EnerOS shall use the Channel names and units of the pinned OpenEMS release in Edge, Backend, stored telemetry, and interfaces. Values shall be converted to larger units, such as kW and kWh, only for display in the UI and in reports.
 
The pinned release is defined in the [EnerOS System Architecture Document](system-architecture-document.md), Section 20.1. The names and units in this section were checked against the source code of release 2026.12.0. They shall be checked again whenever the pinned release changes.
 
### 8.1 Units
 
| Category | Unit in Edge, Backend, and interfaces | Unit in the UI and reports |
|---|---|---|
| Active power | W | kW |
| Reactive power | var | kvar |
| Apparent power | VA | kVA |
| Energy | Wh, as a running total | kWh |
| Battery capacity | Wh | kWh |
| Voltage | mV on meters and DC solar chargers, V on batteries | V |
| Current | mA on meters and DC solar chargers, A on batteries | A |
| Frequency | mHz | Hz |
| State of charge and state of health | % | % |
| Temperature | Degrees Celsius | Degrees Celsius |
| Time | UTC timestamp, as defined in Section 6.1 | Site timezone by default, as defined in Section 6.1 |
 
The following rules apply:
 
- Device Components shall convert source values to the Channel unit during telemetry normalization.
- Controllers, limits, and setpoints shall use the Channel unit, so a 5 kW limit is held as 5000 W.
- Conversion for display shall not change the stored value or its sign.
- A battery and a meter use different units for voltage and current. Software shall read the unit of each Channel and shall not assume it from the category.
- The telemetry history export is an exception. The pinned release writes power in W and energy totals in kWh, as described in Section 16.1.
 
### 8.2 Channel Name Mapping
 
A full Channel address in OpenEMS is the component ID and the Channel name, such as `_sum/GridActivePower`. The `_sum` component holds the site totals. Other component IDs, such as `meter0`, are set for each site.
 
**Site totals (`_sum`)**
 
| EnerOS measurement | OpenEMS Channel | Unit |
|---|---|---|
| Grid power | `GridActivePower` | W |
| Grid import energy | `GridBuyActiveEnergy` | Wh |
| Grid export energy | `GridSellActiveEnergy` | Wh |
| Grid mode | `GridMode` | None (`ON_GRID`, `OFF_GRID`, `OFF_GRID_GENSET`, `UNDEFINED`) |
| Solar power | `ProductionActivePower` | W |
| Solar energy | `ProductionActiveEnergy` | Wh |
| Load power | `ConsumptionActivePower` | W |
| Load energy | `ConsumptionActiveEnergy` | Wh |
| Battery power | `EssDischargePower` | W |
| Battery system power on the AC side | `EssActivePower` | W |
| Battery charge energy | `EssDcChargeEnergy` | Wh |
| Battery discharge energy | `EssDcDischargeEnergy` | Wh |
| Battery state of charge | `EssSoc` | % |
| Generator power | `GridGensetActivePower` | W |
 
**Single devices**
 
| EnerOS measurement | OpenEMS component type | OpenEMS Channel | Unit |
|---|---|---|---|
| Meter power, import and export | Electricity meter | `ActivePower` | W |
| Meter reactive power | Electricity meter | `ReactivePower` | var |
| Energy measured while meter power is positive | Electricity meter | `ActiveProductionEnergy` | Wh |
| Energy measured while meter power is negative | Electricity meter | `ActiveConsumptionEnergy` | Wh |
| Meter voltage, current, and frequency | Electricity meter | `Voltage`, `Current`, `Frequency` | mV, mA, mHz |
| Values of one phase | Electricity meter | The Channel name with `L1`, `L2`, or `L3`, such as `ActivePowerL1` | As above |
| AC solar inverter values | Solar inverter, which is also an electricity meter | As for the electricity meter | As above |
| DC solar power and energy | DC solar charger | `ActualPower`, `ActualEnergy` | W, Wh |
| DC solar voltage and current | DC solar charger | `Voltage`, `Current` | mV, mA |
| Battery voltage and current | Battery | `Voltage`, `Current` | V, A |
| Battery state of charge and state of health | Battery | `Soc`, `Soh` | % |
| Battery cell temperature | Battery | `MinCellTemperature`, `MaxCellTemperature` | Degrees Celsius |
| Battery power setpoint | Controllable battery system | `SetActivePowerEquals` | W |
| Solar power limit | Controllable solar inverter | `ActivePowerLimit` | W |
| Fault state | Any component | `State` | None |
| Communication failure | Modbus device | `ModbusCommunicationFailed` | None |
 
The following points affect how the values are read:
 
- `GridActivePower` and the grid energy totals include every generator meter set up with the type `GRID_GENSET`. `GridGensetActivePower` shows the generator part of that power. There is no separate site total for generator energy. Section 8.3 defines how EnerOS separates them.
- `ProductionActivePower` includes every meter set up as a production meter, not only solar. A generator shall not be set up as a production meter, because its power would then be shown as solar.
- For a battery system with solar connected on its DC side, `EssActivePower` includes that solar power. `EssDischargePower` shows only the power of the battery.
- `ConsumptionActivePower` is calculated from grid, solar, and battery system power. It is not measured by a load meter.
- One meter Channel covers both import and export. The sign gives the direction, as defined in Section 7. On a grid meter, `ActiveProductionEnergy` is therefore the imported energy.
- The electricity meter type has no Channel for apparent power or power factor. They shall be calculated for display, or read from a device that provides them.
 
EnerOS shall define its own Channels where OpenEMS has no matching one, such as those for Controller mode, limit state, data quality, and generator status and runtime. Their names shall follow the OpenEMS style: words joined without spaces, each starting with a capital letter. Their units shall follow Section 8.1.
 
### 8.3 Grid and Generator Values
 
Each generator shall have its own meter, set up with the type `GRID_GENSET`. At sites with a generator, the UI and reports shall use these values:
 
| Value shown | How it is obtained |
|---|---|
| Grid power | `_sum/GridActivePower` minus `_sum/GridGensetActivePower` |
| Generator power | `_sum/GridGensetActivePower` |
| Grid import energy | `_sum/GridBuyActiveEnergy` minus the `ActiveProductionEnergy` of every generator meter |
| Generator energy | The sum of the `ActiveProductionEnergy` of every generator meter |
 
- Energy values shall be calculated for the same period from all meters involved.
- If a generator value is missing or invalid, the grid value that depends on it shall be shown as unavailable. The combined total shall not be shown in its place.
- The pilot baseline and results for grid import shall use the grid import energy in this table.
- Controllers shall read the utility grid meter instead of these values, as defined in Section 7.3 of the [EnerOS Detailed Design Document](detailed-design-document.md).
- The history export is the only exception. Section 16.1 defines its limits.
 
## 9. Telemetry Record
 
A live or historical telemetry record shall contain:
 
- Site ID.
- Edge ID.
- Component ID.
- Channel name.
- Measurement timestamp.
- Edge collection timestamp.
- Backend storage timestamp.
- Value.
- Unit.
- Data-quality state.
- Communication state.
- Sequence or replay identifier, where required.
 
The Backend storage timestamp is added when the Backend stores or accepts the record. It is not set by the Edge.
 
Conceptual representation:
 
```text
{
  siteId,
  edgeId,
  componentId,
  channel,
  measuredAt,
  collectedAt,
  storedAt,
  value,
  unit,
  quality,
  communicationState,
  sequenceId
}
```
 
## 10. Data Quality States
 
### 10.1 Valid
 
A `VALID` value shall mean:
 
- Communication succeeded.
- Scaling and sign conversion completed.
- The value is numerically usable.
- It passed configured range validation where available.
 
### 10.2 Stale
 
A `STALE` value shall mean that no valid update was received within the configured update threshold.
 
Stale values shall not be presented as live current measurements.
 
### 10.3 Invalid
 
An `INVALID` value shall mean:
 
- The source value could not be decoded.
- Scaling or unit conversion failed.
- The value is outside the supported data range.
- The source contains an invalid or sentinel value.
 
### 10.4 Communication Failed
 
A `COMMUNICATION_FAILED` value shall mean that the source Bridge or Device could not be reached. A value that is received but cannot be decoded is `INVALID`.
 
### 10.5 Unavailable
 
An `UNAVAILABLE` value shall mean that the asset or firmware does not expose the Channel or the Channel is not configured for the site.
 
### 10.6 Quality and Communication State
 
A telemetry record carries both a quality state and a communication state:
 
- `quality` describes the value: whether it can be used, and if not, why.
- `communicationState` describes the source device: whether it can be reached.
 
A device can be reachable while one of its values is `STALE` or `INVALID`. If the device cannot be reached, the quality of its Channels shall be `COMMUNICATION_FAILED`, even if the last value is also older than the update threshold.
 
## 11. Live Data State
 
EnerOS UI shall distinguish:
 
- Live value.
- Recently updated value.
- Stale value.
- Invalid value.
- Communication failure.
- Offline Edge.
- Unavailable Channel.
 
The UI shall not infer that a stale value is a current site measurement.
 
## 12. Historical Data State
 
Historical charts shall distinguish:
 
- Measured value.
- Missing value.
- Communication gap.
- Replayed value.
- Invalid or excluded value.
 
Historical gaps shall remain visible rather than being silently connected across unknown periods.
 
## 13. Edge Local Buffer
 
### 13.1 Buffer Record
 
Each buffered record shall contain:
 
- Stable site and Edge identifiers.
- Component and Channel identifiers.
- Measurement timestamp.
- Collection timestamp.
- Buffer interval.
- Value.
- Unit.
- Quality state.
- Sequence identifier.
 
The buffer shall cover every Channel whose history the Backend stores. By default it shall hold one record per Channel every 5 minutes. A shorter interval shall be configurable per Channel.
 
Each record shall summarize one interval:
 
| Channel type | Value recorded |
|---|---|
| Measured value, such as power or voltage | Average of the valid readings. |
| Energy counter | Last valid reading. |
| State | State held for the longest time. |
 
- The measurement timestamp shall be the start of the interval.
- Invalid and stale readings shall not count toward the value.
- An interval with no valid reading shall be recorded with its quality state and no value.
 
### 13.2 Buffer Behavior
 
When WAN is unavailable:
 
- Continue local polling and control.
- Record telemetry locally at the buffer interval in Section 13.1.
- Preserve quality and timestamp information.
- Continue using persistent storage for data recovery.
- Mark the site offline centrally when the Backend observes disconnection.
 
The Edge shall also buffer records while the WAN is available, until they are acknowledged. This protects telemetry collected before an outage is detected.
 
### 13.3 Buffer Limits
 
Buffer capacity and retention duration shall be implementation decisions based on:
 
- Edge storage capacity.
- Telemetry channel count.
- Buffer interval of each Channel.
- Expected network outage duration.
- Storage warning policy.
 
The implementation shall expose buffer state to local diagnostics and, where connectivity permits, the Backend.
 
### 13.4 Buffer Overflow
 
The Edge shall record a storage warning at 80% of configured buffer capacity and raise a high-severity alarm at 95%. Both values are defaults and shall be configurable per site. Only unacknowledged records shall count towards them.
 
When the buffer is full:
 
- Delete the oldest records first: acknowledged records still held in the buffer, then unacknowledged records.
- Continue recording new telemetry.
- Continue local polling and control without interruption.
- Log the start and end measurement timestamps of any unacknowledged records deleted.
- Report the lost time range to the Backend after reconnection.
 
Historical charts shall show the lost time range as a gap.
 
### 13.5 Alarm and Event Store
 
Alarms and events shall be stored on the Edge separately from buffered telemetry, with their own reserved capacity.
 
- Buffer overflow shall never delete alarms or events.
- Alarms and events shall keep their original timestamps.
- The Edge shall send stored alarms and events to the Backend after reconnection.
 
## 14. Replay and Synchronization
 
### 14.1 Replay Order
 
Replayed records shall be sent in chronological order and shall preserve their original measurement timestamps.
 
Live telemetry, alarms and events, and command traffic shall resume as soon as Edge reconnects and shall not wait for replay. Replay shall run alongside them, using only the connection capacity they leave free. The replay rate limit shall be configurable per site.
 
### 14.2 Replay Acknowledgement
 
Backend shall acknowledge a buffered record only after its time-series database confirms the record is stored. Edge shall remove acknowledged records from the replay queue, keep them in the buffer as defined in Section 14.5, and retain unacknowledged records.
 
A successful send shall not count as an acknowledgement. If an acknowledgement is lost, Edge shall send the record again. Backend shall recognize it by its identifiers, measurement timestamp and sequence identifier, store it only once, and acknowledge it again.
 
### 14.3 Reconciliation
 
After reconnection:
 
- Buffered records shall be reconciled into the historical data set.
- Live records shall resume immediately, as defined in Section 14.1.
- Historical charts shall show recovered data at its original timestamp.
- A replayed record shall not replace an already stored record or live value.
 
Backend shall apply these rules to each replayed record:
 
| Case | Backend action |
|---|---|
| The same record is sent again, with the same identifiers, measurement timestamp and sequence identifier. | Store it only once and acknowledge it again. |
| A record exists for the same Channel and interval, but with a different sequence identifier. | Keep the first stored record, acknowledge the new one, and log the difference if the values differ. |
| Live values are already stored for the same Channel and interval. | Keep the live values and acknowledge the replayed record without storing it. |
| Nothing is stored for that Channel and interval. | Store the replayed record and acknowledge it. |
 
Backend shall acknowledge a record it does not store only after its time-series database confirms that the existing record or live values are stored.
 
Historical charts and exports shall therefore not count an interval twice. When an outage starts or ends partway through an interval, that interval keeps its live values and may be only partly covered.
 
### 14.4 Replay Failure
 
If replay fails:
 
- Preserve the local queue.
- Retry according to transport behavior.
- Continue local control.
- Record replay failure state.
- Avoid deleting unacknowledged records, except under the buffer overflow rule in Section 13.4.
 
### 14.5 Resend After a Backend Restore
 
Edge shall keep each acknowledged record for 7 days after its acknowledgement. The period is a default and shall be configurable per site. The buffer overflow rule in Section 13.4 may delete the record earlier.
 
After Backend is restored from a backup, it shall ask each Edge to resend the records acknowledged since the backup started. Edge shall replay them under the rules in Sections 14.1 and 14.2. Any part of that period that Edge no longer holds shall be reported as a lost time range and shown as a gap.
 
Resent records have the resolution of the buffer interval in Section 13.1. Live values stored at a finer resolution since the backup are not recovered.
 
At the default 5-minute buffer interval, 7 days is 2,016 records for each Channel. Buffer capacity shall allow for these records in addition to the expected outage.
 
## 15. Backend Storage
 
### 15.1 Metadata Storage
 
Backend shall store:
 
- Site metadata.
- Edge metadata.
- Component metadata.
- Channel metadata.
- Asset and hardware profile reference.
- Configuration metadata.
- User and authorization metadata where implemented.
 
### 15.2 Time-Series Storage
 
Backend shall store live and historical telemetry using a time-series or compatible data model.
 
The implementation shall support:
 
- Site and Edge filtering.
- Component and Channel filtering.
- Time-range queries.
- Live current-state queries.
- Historical chart queries.
- Gap and quality awareness.
- Replayed historical data.
 
### 15.3 Retention
 
Backend retention duration, aggregation, and deletion behavior shall be defined during implementation.
 
The MVP shall retain sufficient history for commissioning, operational diagnosis, and historical monitoring.
 
## 16. Data Quality and Aggregation
 
Where Backend creates derived values:
 
- The source Channels shall remain traceable.
- Aggregations shall identify the time range.
- Missing source values shall be handled explicitly.
 
### 16.1 Telemetry History Export
 
The MVP shall use the history export of the pinned OpenEMS release. Each export is an Excel file (`.xlsx`) for one site and one period. It contains:
 
- Grid, production, consumption, battery charge, and battery discharge power, and battery state of charge, in 15-minute intervals.
- Energy totals for the period.
- The power of each production and consumption meter.
- Time-of-Use prices, where configured.
 
Missing values shall be marked as missing or left out, never shown as zero.
 
The following limits are accepted for the MVP:
 
- Users cannot select Channels or the interval.
- Generator meters have no column of their own. The grid power and grid import energy in the file include the generator, so they do not match the EnerOS screens and reports for periods when a generator ran.
- Power is written in W, not kW. Energy totals are written in kWh.
- Data quality states, such as stale or invalid, are not shown.
- The file does not name the timezone of its dates and times. The UI shall show it when the user requests the export.
- The export works in a web browser, but not in the OpenEMS mobile app.
- A site with an OpenEMS Time-of-Use tariff component also needs the OpenEMS Time-of-Use tariff Controller. Without it, the export is expected to fail.
- Invalid or stale values shall not be presented as valid measurements.
- Aggregated values shall use documented units and sign conventions.
 
## 17. Data Configuration
 
Configuration data shall include:
 
- Site identifier.
- Edge identifier.
- Site timezone.
- Component and Channel configuration.
- Device and protocol profile.
- Scaling and sign mapping.
- Telemetry poll interval.
- Stale threshold.
- Unit and Channel metadata.
- Controller dependencies.
- Hardware limit references.
- Schedule and tariff metadata.
 
## 18. Configuration Versioning
 
EnerOS shall support configuration version or snapshot identification.
 
Every applied change shall create a new version, whether it was made on site, remotely, or by the software itself. Values that are measurements, such as stored peak values, or that OpenEMS derives from other settings are not settings and shall not create a version.
 
Configuration versions shall record:
 
- Version identifier.
- Version it is based on.
- Origin: on-site change, remote update, restored snapshot, automatic change by the software, or change found at start.
- Creation or modification timestamp.
- Source or responsible user, or "not recorded" when it is not known. OpenEMS records no user for a change made in the admin console, and none is known for a change found at start.
- Target site and Edge.
- Change summary.
- Activation state.
- Export or backup reference.
 
## 19. UI Data Requirements
 
The UI shall support:
 
- Live value retrieval.
- Historical Channel queries.
- Telemetry history export.
- Device and communication state.
- Power-flow presentation.
- Alarm state.
- Gap and stale-state presentation.
- Time period and timezone selection, with the site timezone as the default.
- Site and Edge selection.
 
## 20. Data Security
 
EnerOS shall:
 
- Protect stored credentials and configuration snapshots.
- Secure Edge-to-Backend telemetry transfer.
- Restrict configuration operations and exports to authorized users.
- Prevent UI users from directly writing field registers.
- Preserve timestamps and identifiers for diagnostic traceability.
- Record significant configuration and control events where supported.
 
Detailed encryption and authorization implementation shall follow the selected OpenEMS deployment.
 
## 21. Data Logging
 
### 21.1 Edge Logs
 
Edge logs shall include:
 
- Telemetry read state.
- Communication failures.
- Channel quality changes.
- Controller decisions.
- Setpoint writes.
- Buffer and replay events.
- WAN connection state.
- Configuration activation state.
 
### 21.2 Backend Logs
 
Backend logs shall include:
 
- Edge connection state.
- Telemetry ingestion state.
- Replay acknowledgements.
- Storage failures.
- Configuration delivery state.
- Alert evaluation state.
 
## 22. Commissioning Data
 
For each site, EnerOS shall record:
 
- Asset inventory.
- Model and firmware references.
- Protocol settings.
- Channel mapping.
- Sign and scale validation.
- Meter polarity validation.
- Controller configuration.
- Hardware limits.
- Offline test evidence.
- Configuration snapshot.
 
## 23. Telemetry Test Cases
 
The table links each telemetry test to the corresponding test cases in the EnerOS Test and Acceptance Plan.
 
| Test | Expected Result | Test Plan Cases |
|---|---|---|
| Sign conversion | Grid and battery signs match the physical direction. | TC-CH-01, TC-CH-02, TC-COMM-05 |
| Unit conversion | Channel values use the OpenEMS unit, and UI values use the display unit in Section 8.1. | TC-CH-03 |
| Invalid source value | Channel becomes invalid. | TC-CH-04 |
| Communication loss | Channel becomes communication failed. | TC-FDI-09, TC-CH-04 |
| Offline buffering | Records remain stored with original timestamps. | TC-OFF-02 |
| Buffer thresholds | The warning and the high-severity alarm are raised at the configured thresholds. | TC-OFF-08 |
| Buffer overflow | Oldest records are deleted first, and the lost time range is logged, reported, and shown as a gap. Alarms and events are preserved. | TC-OFF-09 |
| Replay | Backend stores historical values without changing source timestamps. | TC-OFF-04, TC-NFR-09 |
| Storage acknowledgement | Edge keeps each record until Backend confirms storage, and a record sent again is stored once. | TC-OFF-10, TC-OFF-11 |
| Live data during replay | Live telemetry resumes on reconnection and is not delayed by the backlog. | TC-OFF-12 |
| Resend after a Backend restore | Telemetry stored since the backup is recovered from Edge without gaps or duplicates. | TC-REC-08 |
| Historical gap | UI indicates missing or unavailable data. | TC-OFF-05 |
| Site timezone | Schedules, charts, and exports use site time, while stored timestamps stay in UTC. | TC-MODE-06, TC-UI-02, TC-UI-10, TC-NFR-08 |
| Telemetry history export | File matches the stored history and does not show missing values as zero. | TC-UI-10 |
| Live stale value | UI does not present stale values as current. | TC-NFR-10, TC-UI-06 |
| Duplicate replay | Existing records are reconciled without unexpected duplication. | TC-OFF-10, TC-OFF-13, TC-OFF-14 |
| Configuration restore | Channel and source mappings recover correctly. | TC-COMM-04 |
 
## 24. Traceability
 
| Data Area | SRS Requirements |
|---|---|
| Channel abstraction | FR-11 to FR-16 |
| Local telemetry collection | FR-17 to FR-22 |
| Offline buffering | FR-38 to FR-44 |
| Backend storage | FR-45 to FR-51 |
| UI live and historical data | FR-52 to FR-60, FR-75 |
| Configuration | FR-61 to FR-67 |
| Backend data backup and audit records | FR-70, FR-72 |
| Data resilience and observability | NFR-07 to NFR-13 |
| Operating-system services (Section 2.1) | SRS Section 2.1 |
 
## 25. Open Data Decisions
 
The following data decisions shall be completed during implementation:
 
- Polling frequency for each Channel.
- Stale-value threshold for each asset class.
- Telemetry precision and rounding.
- Local buffer capacity and retention.
- Alarm and event store capacity, retention, and behavior at capacity.
- Backend time-series storage technology.
- Backend historical retention period.
- Backend aggregation and downsampling rules.
- Quality state of a buffer interval that has both valid and invalid readings.
- Default replay rate limit.
- Method for showing site time in the UI and using it for historical queries and exports, because the UI of the pinned OpenEMS release always uses the timezone of the browser.
- Per-site sampling and storage configuration.
 
## 26. Data Specification Summary
 
EnerOS shall store and communicate telemetry using stable site, Edge, component, Channel, timestamp, unit, and quality identifiers, forming the data layer of the modular energy operating system.
 
The system shall preserve sign and unit conventions, mark stale or invalid data explicitly, record one effective setpoint per controlled Channel per control cycle, buffer records locally during WAN loss, replay them with original timestamps, and retain traceable historical data in Backend for UI presentation and operational analysis.
 