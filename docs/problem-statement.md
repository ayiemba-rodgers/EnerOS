# EnerOS Problem Statement

## 1. Context

Commercial and industrial facilities increasingly combine multiple distributed energy resources, including solar photovoltaic (PV) generation, battery energy storage systems (BESS), backup generators, smart meters, electric vehicle chargers, and flexible loads such as heat pumps or industrial equipment.

This adoption is accompanied by rising electricity tariffs, peak-demand charges, unreliable grid supply, and more complex tariff structures. African facilities also face load shedding, drought-related supply constraints, and high diesel backup costs.

## 2. Current Problem

These energy assets are commonly supplied and managed by separate vendors, each using proprietary interfaces, monitoring tools, control functions, and terminology. As a result, facilities operate a fragmented set of systems that cannot be coordinated as one energy system.

Operators cannot easily:

- View generation, storage, grid, load, and backup activity in one place.
- Coordinate assets against tariffs, demand limits, local consumption, or outage conditions.
- Apply the same control logic consistently across different sites and equipment brands.
- Continue critical local operation when internet connectivity is unavailable.
- Diagnose equipment, communication, or configuration problems quickly.
- Commission and maintain systems without relying on disconnected vendor-specific tools.

Control must also cross system boundaries. For example, excess solar power may require battery charging or load activation, grid outages may require generator and storage coordination, and peak tariff periods may require limited battery discharge or reduced charging.

## 3. Impact of the Problem

Fragmented energy management creates operational, financial, and technical consequences:

- **Higher energy costs:** Facilities miss opportunities to reduce import, peak-demand charges, and fuel use.
- **Underused assets:** Solar generation and batteries operate independently rather than as a coordinated system.
- **Reduced reliability:** Assets may respond incorrectly or not respond during outages and abnormal grid conditions.
- **Increased operational workload:** Operators and engineers must use multiple portals and perform manual coordination.
- **Slower commissioning and troubleshooting:** Hardware differences and proprietary interfaces increase integration time and fault-resolution effort.
- **Vendor lock-in:** Facility-specific configurations become difficult to reuse, replace, or scale.
- **Unsafe or conflicting control:** Separate controllers may compete for the same inverter or battery setpoints.

## 4. Affected Stakeholders

- **Facility and energy managers** need reliable operations, lower energy costs, and clear performance information.
- **System installers and commissioning engineers** need repeatable configuration, hardware abstraction, and efficient diagnostics.
- **Site and fleet operators** need live status, historical information, alarms, remote support, and continuous local operation.
- **Facility owners and leadership teams** need scalable, auditable, and non-proprietary energy infrastructure.

## 5. Desired Outcome

Facilities require a common energy-management platform that can:

- Integrate distributed energy resources through standardized device abstractions and communication protocols.
- Monitor and control generation, storage, grid, load, backup, and tariff conditions.
- Execute critical control locally on site, without depending on cloud connectivity.
- Buffer and synchronize telemetry during network outages.
- Present live and historical information through a unified interface.
- Support consistent configuration and reusable control logic across sites.
- Coordinate asset behavior safely, with clear priority and hardware limits.
- Reduce commissioning time and operational complexity across different vendors.

## 6. MVP Outcome

The EnerOS minimum viable product should provide dependable hybrid-site control and operational visibility for a defined set of core assets.

The MVP is expected to support:

- Solar PV, battery storage, grid/load metering, and backup generation.
- Local telemetry collection from supported field devices and protocols.
- Standardized internal channels for telemetry and control setpoints.
- Basic operating modes, including self-consumption, peak-demand limiting, and simple hybrid backup coordination.
- Time-of-use schedules and simple operational rules.
- Local Edge control with one-second control cycles where required.
- Secure telemetry forwarding and persistent buffering during connectivity loss.
- Central monitoring of live and historical data across multiple sites.
- Operator views for power flows, device status, alarms, and historical diagnostics.
- Repeatable site configuration and commissioning workflows.

## 7. MVP Success Measures

The following outcomes should be used to judge whether the MVP addresses the problem:

- A deployed site can collect telemetry and execute local control continuously during WAN disconnection.
- Telemetry gaps are buffered locally and reconciled after connectivity returns.
- An operator can view site energy flows and operational status without navigating separate vendor portals.
- Core devices can be integrated using standardized configuration and control abstractions.
- Self-consumption, peak limiting, and backup coordination operate within configured hardware boundaries.
- Multiple sites can report to a common backend and be monitored through a common UI.
- Commissioning and fault diagnosis follow repeatable documented procedures.
- Adding or changing a supported device does not require rewriting the core control strategy.

Specific numerical targets, such as telemetry latency, buffer duration, availability, and reconciliation tolerances, must be defined during requirements analysis.

## 8. Explicit Constraints

The MVP should be constrained to capabilities necessary for dependable pilot-site operation.

It does not initially require:

- Deep automation of specialized loads such as electrolysers.
- Complex EV depot charging orchestration or broad smart-appliance automation.
- Machine-learning forecasting or weather-driven optimization.
- Predictive load or generation forecasting.
- Automated tariff arbitrage or wholesale/ancillary-market participation.
- Billing, accounting, ERP, or utility-market integrations.
- Bespoke hardware drivers for obscure or uncommon legacy equipment outside the core hardware set.
- Enterprise multi-tenancy, complex role hierarchies, or extensive white-labeling.

These constraints prevent the MVP from becoming a general-purpose energy ecosystem before core reliability, interoperability, and local control are proven.

## 9. Problem Statement Summary

Modern facilities cannot effectively coordinate heterogeneous energy assets with existing fragmented, vendor-specific tools. This leads to higher operating costs, avoidable downtime, poor visibility, difficult commissioning, limited scalability, and unsafe or inefficient control behavior.

EnerOS should address this problem with a local-first, modular energy-management platform that standardizes device integration, executes critical control at the site, provides fleet-level monitoring, and enables reusable operating strategies across multiple deployments.
