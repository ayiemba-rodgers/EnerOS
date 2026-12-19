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
6. [EnerOS Test and Acceptance Plan](https://app.notion.com/p/06-Test-and-Acceptance-Plan-43a81a5589b38188912ec58f4cad0922?source=copy_link)
7. [EnerOS Hardware and Protocol Integration Plan](https://app.notion.com/p/07-Hardware-and-Protocol-Integration-Plan-43a81a5589b3816db17cea2f6b5fb0b9?source=copy_link)
8. [EnerOS Data and Telemetry Specification](https://app.notion.com/p/08-Data-and-Telemetry-Specification-43a81a5589b3817b8a9cfecfc665f780?source=copy_link)
9. [EnerOS Security and Access Control Plan](https://app.notion.com/p/09-Security-and-Access-Control-Plan-43b81a5589b3814b9110f8345fc801ee?source=copy_link)
10. [EnerOS API and Interface Specification](https://app.notion.com/p/10-API-and-Interface-Specification-43b81a5589b381eca034cc49bb841cf3?source=copy_link)
11. [EnerOS Deployment and Commissioning Plan](https://app.notion.com/p/11-Deployment-and-Commissioning-Plan-43b81a5589b381b9846ed16ce28de9bd?source=copy_link)
12. [EnerOS Operations and Maintenance Manual](https://app.notion.com/p/12-Operations-and-Maintenance-Manual-43b81a5589b38187919cfd450549e3b6?source=copy_link)
13. [EnerOS Backup, Recovery, and Upgrade Plan](https://app.notion.com/p/13-Backup-Recovery-and-Upgrade-Plan-43b81a5589b3816a9faef496227db15c?source=copy_link)
14. [EnerOS Release and MVP Readiness Plan](https://app.notion.com/p/14-Release-and-MVP-Readiness-Plan-43b81a5589b381eeb062fdb5610dfe4d?source=copy_link)
15. [EnerOS Requirements Traceability Matrix](https://app.notion.com/p/15-Requirements-Traceability-Matrix-43b81a5589b381a29a5bd5db7731eabe?source=copy_link)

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
