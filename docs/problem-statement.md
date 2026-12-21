# EnerOS Problem Statement

## 1. Context

Commercial, industrial, and mini-grid sites now combine solar PV, battery energy storage systems (BESS), backup generators, meters, and flexible loads. Each asset arrives from a different vendor with its own interface, controls, and terminology. Rising tariffs, peak-demand charges, unreliable grid supply, load shedding, and high diesel costs make coordinating these assets a requirement rather than an option.

## 2. Current Problem

Each asset is managed through its own vendor tools. Nothing sits between the equipment and the decisions made about it. Without a common layer:

- Every control rule depends on vendor-specific registers, units, and sign conventions, so equipment cannot be addressed in one common form.
- Several controllers can command the same inverter or battery with no arbitration.
- Hardware limits are enforced by each vendor in isolation, not at the site level before a command is written.
- Critical control and data collection are not guaranteed to continue when internet connectivity is lost.
- Control logic and configuration cannot be reused across sites and equipment brands, so every site is engineered from scratch.
- Faults that cross vendor boundaries are slow to diagnose, and commissioning depends on disconnected vendor tools.

Control must cross system boundaries. For example, excess solar may require battery charging or load activation, a grid outage may require generator and storage coordination, and peak-tariff periods may require limited battery discharge.

## 3. Why an Operating System

A computer coordinates diverse hardware and applications through an operating layer, so each application does not have to manage hardware directly. A site needs the same layer between its energy equipment and the control strategies that run on it.

| Operating system service | Energy equivalent in EnerOS |
| --- | --- |
| Device drivers and hardware abstraction | Standard channels for readings and setpoints; device and protocol profiles keep vendor detail out of control logic |
| Process scheduler | A scheduler that ranks controllers by priority, resolves conflicts, and produces one effective setpoint per controlled channel |
| Memory and resource protection | Hardware limits enforced before any field write; stale or invalid data is never treated as a live value |
| Persistent storage and recovery | Local storage of configuration, schedules, and telemetry; continued operation and later replay during network loss |
| System interfaces | Standard interfaces for the UI, the Backend, and future components; remote commands are validated at the site |
| Applications | Controllers such as self-consumption, peak limiting, backup coordination, and time-of-use scheduling, added as modular components on the same layer |

EnerOS is this layer. It builds on the OpenEMS Edge, Backend, and UI rather than replacing the engine. Existing approaches, namely vendor portals, per-site custom PLC or SCADA integration, and monitoring-only dashboards, each address part of the problem: they control one vendor's equipment, they do not transfer between sites, or they cannot control. EnerOS provides one reusable layer for all of it.

## 4. Impact of the Problem

| Impact | Consequence |
| --- | --- |
| **Unsafe or conflicting control** | Separate controllers may compete for the same inverter or battery setpoints. |
| **Reduced reliability** | Assets may respond incorrectly or not respond during outages and abnormal grid conditions. |
| **Vendor lock-in and repeated engineering** | Site-specific configurations are difficult to reuse, replace, or scale. |
| **Slow commissioning and troubleshooting** | Hardware differences and proprietary interfaces increase integration time and fault-resolution effort. |
| **Higher energy costs and underused assets** | Solar, storage, and generation operate independently, so savings on import, peak demand, and fuel are missed. |

## 5. Affected Stakeholders

- **Facility and energy managers** need reliable operations and clear performance information.
- **Installers and commissioning engineers** need repeatable configuration, hardware abstraction, and efficient diagnostics.
- **Site and fleet operators** need live status, history, alarms, remote support, and continuous local operation.
- **Owners and leadership teams** need scalable, auditable, and non-proprietary energy infrastructure.

## 6. Desired Outcome

Facilities require a common energy operating layer that:

- Abstracts devices and protocols behind standard channels and device profiles.
- Executes critical control locally on site, without depending on cloud connectivity.
- Schedules controllers by priority and resolves conflicting requests into one effective setpoint.
- Enforces manufacturer hardware limits before any command is written, and respects the grid-connection and electrical safety requirements that apply to each deployment.
- Persists configuration, schedules, and telemetry locally, and synchronizes after network outages.
- Exposes standard interfaces for live and historical monitoring, and for authorized remote changes.
- Supports reusable configuration, so a supported site can be set up from a template.
- Allows new devices and controllers to be added as modules without rewriting the core.

## 7. MVP Outcome

The EnerOS minimum viable product should provide dependable hybrid-site control and operational visibility for a defined set of core assets at pilot sites.

**Pilot site profile (to be confirmed):**

| Item | Value |
| --- | --- |
| Site type | [commercial, industrial, or mini-grid] |
| Core assets | Solar PV, battery storage, grid and load metering, backup generator |
| Number of pilot sites and Edge units | [to be confirmed] |
| Baseline data to be recorded | Grid import, peak demand, diesel use, and commissioning effort |

The MVP is expected to support:

- Local telemetry collection from supported field devices and protocols.
- Standardized internal channels for telemetry and control setpoints.
- Basic operating modes: self-consumption, peak-demand limiting, simple backup coordination, and time-of-use schedules.
- Local Edge control with one-second control cycles where required.
- Secure telemetry forwarding and persistent buffering during connectivity loss.
- Central monitoring of live and historical data across multiple sites.
- Operator views for power flows, device status, alarms, and diagnostics.
- Repeatable site configuration and commissioning workflows.

## 8. MVP Success Measures

**Capability checks**

- A deployed site collects telemetry and executes local control continuously during WAN disconnection.
- Telemetry gaps are buffered locally and reconciled after connectivity returns.
- Core devices are integrated through configuration and device profiles, with no changes to controller logic.
- Self-consumption, peak limiting, and backup coordination operate within configured hardware boundaries.
- Multiple sites report to a common backend and are monitored through a common UI.

**Outcome measures (targets to be confirmed in requirements)**

- Each controlled channel receives exactly one effective setpoint per control cycle, with no conflicting writes, in the conflict test cases.
- Commissioning effort for a supported site is reduced by [X]% against the first-pilot baseline.
- Adding a supported device requires configuration only, and takes less than [N] engineer-hours.
- Grid import, peak demand, and diesel use are measured against the recorded pilot baseline, with targets of [to be confirmed].
- Control continues without interruption during a WAN outage of at least [T] hours, and the share of telemetry recovered after reconnection is [to be confirmed].

Specific numerical targets, such as telemetry latency, buffer duration, availability, and reconciliation tolerances, must be defined during requirements analysis.

## 9. Scope Boundaries

The MVP is limited to the operating layer and the capabilities needed for dependable pilot-site operation. It does not initially include:

- Forecasting or machine-learning optimization.
- Tariff arbitrage, market participation, billing, accounting, ERP, or utility-market integrations.
- Specialized load automation, such as electrolysers, complex EV depot orchestration, or broad smart-appliance control.
- Drivers for obscure or uncommon legacy equipment outside the core hardware set.
- Enterprise multi-tenancy, complex role hierarchies, or white-labeling.

These later features are applications that can run on the operating layer once core reliability, interoperability, and local control are proven.

## 10. Problem Statement Summary

Modern facilities cannot coordinate heterogeneous energy assets because no common layer sits between the equipment and the control strategies that run on it. EnerOS is that layer: a local-first, modular energy operating system that abstracts devices, schedules and arbitrates controllers, enforces hardware limits, keeps operating and storing data through outages, and provides fleet-level monitoring, so that control strategies are reusable across sites and vendors.