# The Energy Operating System

EnerOS is a modular, local-first energy-management platform built on OpenEMS. It integrates field devices, executes real-time site control, buffers telemetry during network outages, and provides centralized monitoring across multiple facilities.

This repository contains the EnerOS knowledge base and the software/system documentation required for the MVP planning and implementation phases.

## Documentation

The documents in `docs/` are organized in their recommended reading and delivery order.

1. [EnerOS Problem Statement](https://app.notion.com/p/01-Problem-Statement-43a81a5589b381198ad7fc6d6175c15d?source=copy_link)
2. [EnerOS Product Concept](https://app.notion.com/p/02-Product-Concept-43a81a5589b381e799b6c531f72accc3?source=copy_link)
3. [EnerOS Software Requirements Specification](https://app.notion.com/p/03-Software-Requirements-Specification-43a81a5589b381519f71d0b0d3e0a4aa?source=copy_link)
4. [EnerOS System Architecture Document](https://app.notion.com/p/04-System-Architecture-Document-43a81a5589b381b98ae5d5931110128e?source=copy_link)
5. [EnerOS Detailed Design Document](https://app.notion.com/p/05-Detailed-Design-Document-43a81a5589b38172b91de24a4365863d?source=copy_link)
6. [EnerOS Test and Acceptance Plan](docs/test-and-acceptance-plan.md)
7. [EnerOS Hardware and Protocol Integration Plan](docs/hardware-and-protocol-integration-plan.md)
8. [EnerOS Data and Telemetry Specification](docs/data-and-telemetry-specification.md)
9. [EnerOS Security and Access Control Plan](docs/security-and-access-control-plan.md)
10. [EnerOS API and Interface Specification](docs/api-and-interface-specification.md)
11. [EnerOS Deployment and Commissioning Plan](docs/deployment-and-commissioning-plan.md)
12. [EnerOS Operations and Maintenance Manual](docs/operations-and-maintenance-manual.md)
13. [EnerOS Backup, Recovery, and Upgrade Plan](docs/backup-recovery-and-upgrade-plan.md)
14. [EnerOS Release and MVP Readiness Plan](docs/release-and-mvp-readiness-plan.md)
15. [EnerOS Requirements Traceability Matrix](docs/requirements-traceability-matrix.md)

## Source Knowledge Base

The original project source material is preserved in [EnerOS Knowledge Base](EnerOS%20Knowledge%20Base%2043881a5589b380cfa99cf8bd283f0476.md).

The documents above derive the problem, product scope, requirements, architecture, implementation design, testing, deployment, operations, recovery, release readiness, and traceability from that knowledge base.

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

## Documentation Status

The documentation set is complete for the MVP planning stage. Exact hardware models, protocol mappings, numerical thresholds, performance targets, and implementation technology choices remain to be resolved during project implementation and pilot deployment.

## Scope Boundary

The MVP does not initially include specialized electrolyser or EV-depot automation, forecasting and machine-learning optimization, billing or ERP integration, market participation, bespoke legacy hardware drivers, or complex enterprise multi-tenancy.
