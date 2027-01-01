# EnerOS

**The open-source energy operating system for sites with solar, batteries, and generators.**

![Status: in development](https://img.shields.io/badge/status-in_development-f6c230)
![Built on OpenEMS 2026.12.0](https://img.shields.io/badge/built_on-OpenEMS_2026.12.0-173f3a)
![Code licences: EPL-2.0 and AGPL-3.0](https://img.shields.io/badge/code-EPL--2.0_%7C_AGPL--3.0-173f3a)

EnerOS, The Energy Operating System, runs on a small computer at the site. It connects the energy equipment of different makers, controls it, and keeps working when the internet is down.

> [!WARNING]
> EnerOS is in development. It has been tested with simulated devices only. **It is not ready for use at a site.**

## What EnerOS Does

- **Controls the site locally.** Solar, battery, grid, and generator work together without a connection to the internet.
- **Protects the equipment.** Every command stays within the limits of the hardware, whoever sends it.
- **Checks its data.** Old or wrong measurements are never treated as live values.
- **Manages many sites.** One central program collects their data and sends approved settings.
- **Controls access.** Each user has a role on each site, and changes are recorded.

## How It Works

<picture>
  <source media="(max-width: 600px) and (prefers-color-scheme: dark)" srcset="assets/eneros-architecture-mobile-dark.svg">
  <source media="(max-width: 600px)" srcset="assets/eneros-architecture-mobile-light.svg">
  <source media="(prefers-color-scheme: dark)" srcset="assets/eneros-architecture-dark.svg">
  <img alt="On site, EnerOS Edge connects and controls solar, battery, generator, meters, and loads, and runs without internet. Over the internet, it connects to EnerOS Backend, which feeds EnerOS UI." src="assets/eneros-architecture-light.svg" width="100%">
</picture>

| Program | Where it runs | What it does |
|---|---|---|
| **Edge** | At each site | Reads the devices and controls them |
| **Backend** | On a central server | Collects data, checks access, and sends settings |
| **UI** | In the browser | Shows each site and lets users operate it |

EnerOS adds its own modules to [OpenEMS](https://github.com/OpenEMS/openems) and does not change the OpenEMS code. It is an independent project, not an official part of OpenEMS.

## Status

| Feature | Status |
|---|---|
| Self-consumption of solar power | Tested in simulation |
| Limits for grid import and export | Tested in simulation |
| Time-of-Use schedule | Tested in simulation |
| Backup with battery and generator | Tested in simulation |
| Hardware limits and trips | Tested in simulation |
| Data quality and clock checks | Tested in simulation |
| Login, roles, and audit record | Tested in simulation |
| Remote settings, snapshots, and templates | Tested in simulation |
| Safe state | Planned |
| Remote setpoints | Planned |
| Telemetry buffer for internet outages | Planned |
| Alarms | Planned |
| EnerOS pages in the UI | Planned |

The first release does not include forecasting, billing, market participation, or control of electrolysers and EV depots. No hardware is supported yet, because no real device has been tested.

Changes are listed in the [changelog](CHANGELOG.md).

## Get Started

You need Java 25, Git, and an internet connection.

1. Get EnerOS and the OpenEMS release it is built on:

   ```bash
   git clone https://github.com/ayiemba-rodgers/eneros.git
   git clone --depth 1 --branch 2026.12.0 https://github.com/OpenEMS/openems.git
   ```

2. Build Edge and Backend. The programs are written to `openems/build/eneros`:

   ```bash
   eneros/openems/build.sh openems
   ```

3. Test Edge with simulated batteries:

   ```bash
   eneros/openems/cold-start-test.sh openems/build/eneros/eneros-edge.jar
   ```

To build the UI and run all programs, see [Build and run EnerOS](openems/README.md).

## Guides

| Guide | Contents |
|---|---|
| [Build and run](openems/README.md) | Build the programs, test them, and start them in the right order |
| [Modules](docs/modules.md) | The EnerOS modules and what each one does |
| [Login](docs/login.md) | Keycloak, and access for the first user |
| [Backend settings](docs/settings/backend.md) | Sites, Edge connections, permissions, audit record, and updates |
| [Edge settings: control](docs/settings/edge-control.md) | Hardware limits, Controllers, and grid connection |
| [Edge settings: system](docs/settings/edge-system.md) | Local access, configuration, data quality, clock, and log |
| [Develop a module](docs/developer/modules.md) | Test a module, start order, and a new OpenEMS release |

Guides for getting started and for simulation are being written.

## Repository Contents

| Folder | Contents |
|---|---|
| [`modules`](modules) | Source code of the EnerOS modules |
| [`openems`](openems/README.md) | Build scripts and module lists |
| [`docs`](docs/modules.md) | Guides for users and developers |
| [`keycloak`](keycloak) | Settings of the login service |
| [`ui`](ui) | EnerOS additions to the OpenEMS UI |
| [`tests`](tests/README.md) | Tests of the complete system and long runs |
| [`assets`](assets) | Architecture diagrams |

## Help and Security

- **Bug or request:** [open an issue](https://github.com/ayiemba-rodgers/eneros/issues). Leave out passwords, keys, and the data of sites.
- **Security problem:** do not open an issue. Follow the [security policy](SECURITY.md).

## Licence

Copyright (C) 2026 Ayiemba Rodgers

| Part of EnerOS | Licence |
|---|---|
| Edge and Backend code, build files, and test scripts | [Eclipse Public License 2.0](LICENSE-EPL-2.0) (EPL-2.0) |
| UI code | [GNU Affero General Public License 3.0](LICENSE-AGPL-3.0) (AGPL-3.0) |
| Guides in the `docs` folder | [CC BY 4.0](LICENSE-CC-BY-4.0) |
| This README and the diagrams | All rights reserved |

Until 1 January 2027, all documentation was published under CC BY 4.0. Copies from that time keep that licence.

The code licences match those of OpenEMS. OpenEMS code remains under the copyright of its owners, and its notices are kept wherever EnerOS uses it.

---

Numbers such as "archive-129" in commit messages and files refer to an earlier, private repository.
