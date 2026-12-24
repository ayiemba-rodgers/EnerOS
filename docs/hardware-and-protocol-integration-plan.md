# EnerOS Hardware and Protocol Integration Plan
 
## 1. Introduction
 
### 1.1 Purpose
 
This document defines how the EnerOS MVP, the first release of the EnerOS modular energy operating system, integrates physical energy assets and communication protocols through OpenEMS Edge. This integration forms the device-driver and hardware-abstraction layer of the operating system.
 
It covers supported asset classes, protocol profiles, device mapping, validation, commissioning, compatibility evidence, and the process for adding new hardware.
 
### 1.2 Related Documents
 
- [EnerOS Software Requirements Specification](software-requirements-specification.md)
- [EnerOS System Architecture Document](system-architecture-document.md)
- [EnerOS Detailed Design Document](detailed-design-document.md)
- [EnerOS Test and Acceptance Plan](test-and-acceptance-plan.md)
 
## 2. Integration Objectives
 
The integration strategy shall:
 
- Isolate vendor and protocol details inside Bridge and Device Components.
- Expose standardized Channels to Controllers and the UI.
- Provide a common hardware-abstraction layer so that Controllers run on standardized Channels regardless of vendor.
- Support repeatable configuration across similar sites.
- Verify telemetry signs, units, and setpoint behavior.
- Preserve local control during WAN interruption.
- Define compatibility before adding hardware to a deployment.
- Prevent incomplete or unverified mappings from entering active control.
 
### 2.1 Operating-System Services and Integration Areas
 
The table maps each operating-system service to the integration areas of this plan that support it. It adds no new requirements.
 
| Operating system service | EnerOS integration area | Section |
|---|---|---|
| Device drivers and hardware abstraction | Bridge and Device Components, protocol profiles, device profiles, and Channel mapping | 3, 4, 5, 6 |
| Process scheduler | Setpoint mapping so that the Scheduler can write one effective setpoint per controlled channel per control cycle | 7, 10.5 |
| Memory and resource protection | Hardware boundary rules, telemetry quality rules, and communication failure handling | 11, 12, 13 |
| Persistent storage and recovery | Offline verification and configuration export during commissioning | 10.6, 10.7 |
| System interfaces | Vendor API profiles and credential handling | 4.5, 10.7 |
| Applications | Asset classes controlled by self-consumption, peak-limit, backup, and Time-of-Use Controllers | 3 |
 
## 3. MVP Asset Classes
 
### 3.1 Solar PV
 
Solar PV integration shall provide:
 
- Active power.
- Energy, where supported.
- Voltage and current, where supported.
- Communication status.
- Supported inverter limits and setpoints.
 
The integration shall validate whether the inverter reports PV power directly or derives it from DC measurements.
 
### 3.2 Battery Energy Storage
 
Battery integration shall provide:
 
- Battery active power.
- State of charge.
- State of health, where supported.
- Voltage and current.
- Battery status and fault state.
- Charge and discharge limits.
- Writable setpoints where supported.
 
Battery reserve and operating limits shall be recorded in the site configuration.
 
### 3.3 Battery Management System
 
BMS integration shall provide:
 
- Battery voltage and current.
- State of charge.
- Temperature, where supported.
- Fault or protection state.
- Manufacturer operating limits.
 
The BMS may provide protection state but shall not replace the hardware's own protection logic.
 
### 3.4 Grid Meter
 
Grid meter integration shall provide:
 
- Grid import/export active power.
- Per-phase or aggregate voltage and current.
- Frequency.
- Energy readings.
- Meter communication state.
 
Meter CT direction and phase mapping shall be validated during commissioning.
 
### 3.5 Load Meter
 
Load meter integration shall provide:
 
- Load active power.
- Voltage and current.
- Energy readings.
- Communication state.
 
Load sign and polarity shall be validated against actual site flow.
 
### 3.6 Backup Generator
 
Generator integration shall provide:
 
- Running or stopped state.
- Grid or breaker state, where supported.
- Active power and frequency.
- Fault state.
- Start and stop command, where supported.
- Active power and energy from a meter of its own.
 
Each generator shall have its own meter, or a generator controller that measures power and energy. It shall be set up in OpenEMS with the meter type `GRID_GENSET`. The utility grid meter shall not measure generator power.
 
Generator control shall remain subject to local operating rules and hardware protections.
 
### 3.7 Inverter
 
Inverter integration shall provide:
 
- Active power.
- Grid mode.
- Voltage and current.
- Frequency.
- Fault state.
- Writable charge, discharge, grid-limit, or power setpoints where supported.
 
A model-specific profile shall document exactly which setpoints are safe and supported.
 
## 4. Protocol Profiles
 
### 4.1 Modbus TCP
 
A Modbus TCP profile shall record:
 
- Device IP address.
- TCP port.
- Unit or server ID.
- Register type.
- Register address.
- Data type.
- Byte and word order.
- Scaling and offset.
- Sign convention.
- Read and write timeout.
- Poll interval.
 
### 4.2 Modbus RTU
 
A Modbus RTU profile shall record:
 
- Serial device or port.
- Baud rate.
- Data bits.
- Parity.
- Stop bits.
- Unit or slave ID.
- Register type and address.
- Data type and word order.
- Scaling and offset.
- Timeout and bus cycle behavior.
 
RS-485 wiring, polarity, and termination shall be validated during commissioning.
 
### 4.3 SunSpec
 
A SunSpec profile shall record:
 
- Transport mechanism.
- SunSpec model IDs.
- Supported points.
- Register offsets.
- Scaling factors.
- Unit mappings.
- Device identifier.
- Communication state.
 
Discovery shall verify that each required SunSpec model and point exists before activation.
 
### 4.4 CAN
 
A CAN profile shall record:
 
- CAN interface and bitrate.
- Frame identifiers.
- Frame direction.
- Payload layout.
- Data scaling.
- Conversion rules.
- Read and write timing.
- Device and node ID, where applicable.
 
CAN bus termination and shared-bus behavior shall be reviewed during commissioning.
 
### 4.5 Vendor API
 
A vendor API profile shall record:
 
- Endpoint or gateway address.
- Authentication mechanism.
- API object and data mapping.
- Unit and sign conversion.
- Rate limits.
- Read and write support.
- Cloud or LAN dependency.
- Fallback behavior if the API becomes unavailable.
 
A cloud-dependent API shall not be used as the sole source for critical local control unless a verified local fallback exists.
 
## 5. Device Profile Structure
 
Every supported device shall have an integration profile containing:
 
- Profile name and version.
- Manufacturer and model.
- Firmware or software version range.
- Protocol profile.
- Supported communication features.
- Required Channels.
- Optional Channels.
- Writable setpoints.
- Scaling and sign conversion.
- Hardware limits.
- Fault and communication states.
- Configuration example.
- Commissioning procedure.
- Known limitations.
- Test evidence.
 
## 6. Channel Mapping Process
 
For each native field value:
 
1. Identify the source register, point, frame, or API object.
2. Record the source data type and unit.
3. Identify byte and word order where applicable.
4. Apply manufacturer scaling or conversion.
5. Apply EnerOS sign convention.
6. Map the result to a standardized Channel.
7. Define valid and invalid ranges.
8. Define stale and communication failure behavior.
9. Verify the result against a physical or reference measurement.
10. Record test evidence and profile version.
 
## 7. Setpoint Mapping Process
 
For each writable device setpoint:
 
1. Identify the target register, frame, or API command.
2. Verify that the manufacturer supports the command.
3. Convert the normalized EnerOS setpoint to the device format.
4. Apply scaling and word order.
5. Apply the site and manufacturer limits.
6. Validate the command on a controlled or simulated asset.
7. Observe whether the device confirms or rejects the command.
8. Record the resulting Channel and fault state.
9. Document fallback behavior.
 
A setpoint shall not be marked supported until it is verified by test evidence.
 
Each writable setpoint shall be written only through its Device Component, using the single effective setpoint that the Scheduler resolves for the controlled channel in each control cycle.
 
## 8. Device Integration States
 
A hardware integration shall use the following status model:
 
- **Experimental:** Implementation exists but has not completed pilot evidence.
- **Supported:** Required telemetry and control behavior pass integration tests.
- **Restricted:** Supported only with documented limitations or specific firmware.
- **Unsupported:** Not verified or not suitable for active MVP control.
 
## 9. Compatibility Matrix
 
The compatibility matrix shall document:
 
| Asset | Manufacturer | Model | Firmware | Protocol | Telemetry | Control | Status |
|---|---|---|---|---|---|---|---|
| Example | TBD | TBD | TBD | TBD | TBD | TBD | TBD |
 
Exact entries shall be added as hardware is selected and verified.
 
## 10. Commissioning Procedure
 
### 10.1 Pre-Deployment Preparation
 
Before physical commissioning:
 
1. Record asset model and firmware.
2. Confirm protocol compatibility.
3. Obtain a device point or register map.
4. Identify required hardware limits.
5. Prepare the Edge configuration profile.
6. Document field-network and serial settings.
7. Prepare a safe test plan.
 
### 10.2 Physical and Network Verification
 
At the site:
 
1. Verify the physical wiring and power supply.
2. Verify Ethernet, RS-485, CAN, or other interfaces.
3. Verify addresses, Unit IDs, baud rates, and termination.
4. Confirm device reachability from the Edge host.
5. Verify NTP clock synchronization.
 
### 10.3 Component Configuration
 
Configure:
 
- Bridge Components.
- Device Components.
- Channel mappings.
- Unit and sign conversions.
- Controller dependencies.
- Scheduler priority.
- Hardware boundaries.
 
### 10.4 Telemetry Verification
 
Verify:
 
- Grid import/export signs.
- Battery charge/discharge signs.
- PV power direction.
- Load direction.
- kW, kWh, voltage, current, frequency, and state-of-charge values.
- CT orientation and phase mapping.
- Register scaling and word order.
 
### 10.5 Control Verification
 
Before enabling automatic control:
 
1. Verify the asset accepts local setpoints.
2. Verify the setpoint is visible in the expected Channel.
3. Test within safe manufacturer limits.
4. Verify Scheduler priority.
5. Verify conflicting Controller behavior, including exactly one effective setpoint per controlled channel per control cycle.
6. Verify communication-loss fallback.
7. Verify the controlled asset's own protection behavior.
 
### 10.6 Offline Verification
 
Temporarily disconnect WAN and verify:
 
- Local Edge control remains active.
- Telemetry continues to update.
- Records are buffered locally.
- The site appears offline in Backend.
- Historical gaps backfill after reconnection.
 
### 10.7 Handover
 
Complete:
 
- Backend and UI verification.
- Alarm test.
- Configuration export.
- Credential protection.
- Operator walkthrough.
- Commissioning evidence and sign-off.
 
## 11. Communication Failure Handling
 
### 11.1 Detection
 
EnerOS shall detect:
 
- TCP or serial timeout.
- Invalid read result.
- Bus collision or protocol error.
- Missing CAN frame or API response.
- Stale Channel age.
 
### 11.2 State Handling
 
Upon failure:
 
- Mark affected Channels `COMMUNICATION_FAILED` if the device cannot be reached, `INVALID` if a value is received but cannot be decoded, and `STALE` if the last value is older than the configured update threshold.
- Mark the communication status.
- Record the event in logs.
- Prevent unsafe dispatch based on the failed Channel.
- Trigger the configured alert path where available.
 
### 11.3 Recovery
 
Upon recovery:
 
- Reconnect or retry according to bridge behavior.
- Validate the recovered values.
- Resume control if required channels are valid.
- Clear communication failure state.
- Record recovery in logs.
 
## 12. Telemetry Quality Rules
 
The integration shall distinguish:
 
- Valid telemetry.
- Stale telemetry.
- Invalid telemetry.
- Communication failure.
- Unsupported Channel.
 
A Controller shall not treat stale or invalid telemetry as a normal real-time value unless explicit fallback behavior is defined and validated.
 
## 13. Hardware Boundary Rules
 
Every controlled asset shall have documented boundaries for:
 
- Minimum and maximum battery state of charge.
- Charge and discharge power limits.
- Grid import and export limits.
- Inverter power limits.
- Generator operating limits.
- Relay and breaker operating restrictions.
- Manufacturer fault conditions.
 
The site operator shall provide or approve these boundaries before automatic control is enabled.
 
## 14. Adding a New Device
 
The process for adding a new device shall be:
 
1. Confirm that the protocol and register or API data are accessible.
2. Create a device integration profile.
3. Implement or configure the Bridge and Device Component.
4. Map required telemetry Channels.
5. Map supported setpoints.
6. Test sign and scaling conversion.
7. Test communication-loss fallback.
8. Test setpoint control within manufacturer limits.
9. Run relevant unit and integration tests.
10. Add the profile to the compatibility matrix.
11. Complete commissioning evidence.
12. Mark the asset supported or restricted.
 
## 15. Adding a New Protocol
 
A new protocol shall require:
 
- A protocol design profile.
- Bridge lifecycle behavior.
- Read and write validation.
- Timeout and retry behavior.
- Channel quality handling.
- Security and credential handling.
- Integration test coverage.
- Commissioning instructions.
 
Custom protocol work shall remain outside the MVP unless required for a core pilot asset.
 
## 16. Known Legacy and Legacy-Protocol Risks
 
Legacy equipment may introduce:
 
- Incomplete register documentation.
- Unstable firmware behavior.
- Proprietary register formats.
- Shared serial-bus collisions.
- Ambiguous sign or scaling conventions.
- Unsupported remote setpoints.
- Limited error reporting.
 
Such equipment shall be marked unsupported or restricted until verified.
 
## 17. Integration Test Evidence
 
Each hardware profile shall include:
 
- Test environment description.
- Device model and firmware.
- Protocol configuration.
- Register or API mapping.
- Polarity and scaling evidence.
- Setpoint write evidence.
- Communication-loss result.
- Controller test result.
- Offline test result.
- Safety review and sign-off.
 
## 18. Traceability
 
| Integration Area | SRS Requirements |
|---|---|
| Asset integration | FR-01 to FR-10 |
| Channel normalization | FR-11 to FR-16 |
| Polling and telemetry quality | FR-17 to FR-22 |
| Control and setpoints | FR-23 to FR-29 |
| Operating modes | FR-30 to FR-37 |
| Offline operation | FR-38 to FR-44 |
| Commissioning | FR-61 to FR-67 |
| Safe state | FR-74 |
| Safety and resilience | NFR-01 to NFR-18 |
| Operating-system services (Section 2.1) | SRS Section 2.1 |
 
### 18.1 Related Test Cases
 
The integration areas are verified by the following test cases in the EnerOS Test and Acceptance Plan.
 
| Integration Area | Test Cases |
|---|---|
| Asset integration | TC-FDI-01 to TC-FDI-11 |
| Channel normalization | TC-CH-01 to TC-CH-06 |
| Polling and telemetry quality | TC-CH-04, TC-CH-07 to TC-CH-09 |
| Control and setpoints | TC-CTRL-01 to TC-CTRL-06 |
| Operating modes | TC-MODE-01 to TC-MODE-07 |
| Offline operation | TC-OFF-01 to TC-OFF-14 |
| Commissioning | TC-COMM-01 to TC-COMM-08 |
| Safe state | TC-REC-06, TC-REC-07 |
| Safety and resilience | TC-NFR-01 to TC-NFR-18 |
 
## 19. Open Hardware Decisions
 
The following decisions shall be completed as pilot hardware is selected:
 
- Exact core inverter models.
- Exact battery and BMS models.
- Exact meter models.
- Exact generator controller models.
- Firmware version ranges.
- Required protocol for each asset.
- Required writable setpoints.
- Device-specific limits and fallback rules.
- Core compatibility matrix entries.
- Edge gateway model. A hardware watchdog is a selection criterion.
 
These decisions shall be recorded in hardware profiles and compatibility documentation.
 
## 20. Integration Summary
 
EnerOS MVP hardware integration shall use Bridge and Device Components to map field registers or APIs into standardized Channels, forming the device-driver and hardware-abstraction layer of the modular energy operating system. Controllers shall operate on Channels rather than vendor-specific implementation details.
 
Every device profile shall document protocol settings, scaling, sign conventions, writable setpoints, hardware limits, fault behavior, and commissioning evidence. Unsupported or unverified devices shall remain outside active control until compatibility is demonstrated.
 