# Build and Run EnerOS

This folder holds the files that build the EnerOS programs from OpenEMS 2026.12.0 and the [EnerOS modules](../docs/modules.md). No OpenEMS file is changed.

> [!WARNING]
> EnerOS is in development and is **not ready for use at a site**.

## Build

Use an unchanged copy of the pinned OpenEMS source and Java 25:

```bash
openems/build.sh <OpenEMS source folder>
```

The build copies the EnerOS modules into the OpenEMS source folder, runs their unit tests, and removes them at the end. The programs are written to `build/eneros` in the OpenEMS source folder.

### Build the UI

```bash
openems/build-ui.sh <OpenEMS source folder>
```

This builds the unchanged OpenEMS UI for Backend, adds the EnerOS scripts from the [`ui`](../ui) folder, and writes the result to `build/eneros/ui`. It needs Node.js 22. A web server delivers this folder, and answers every unknown path with `index.html`.

## Test

```bash
openems/cold-start-test.sh <OpenEMS source folder>/build/eneros/eneros-edge.jar 10
```

The test uses simulated batteries. It passes only if the batteries deliver the commanded power after every cold start.

## Start Order of the Programs

1. Keycloak
2. TLS proxy
3. Backend
4. Edge listener
5. Edge

An Edge can start at any time. It controls its site without the Backend and connects when the Edge listener is available.

## Settings

| Guide | Contents |
|---|---|
| [Login](../docs/login.md) | Keycloak, and the first Platform Administrator |
| [Backend settings](../docs/settings/backend.md) | Directory, Edge gate, permission check, audit store, and configuration delivery |
| [Edge settings: control](../docs/settings/edge-control.md) | Hardware limits, Controllers, and grid connection |
| [Edge settings: system](../docs/settings/edge-system.md) | Local access, configuration, data quality, clock, and log |
| [Develop a module](../docs/developer/modules.md) | Test a module, start order, and a new OpenEMS release |

## Files in This Folder

| File | Purpose |
|---|---|
| `build.sh` | Builds Edge, Backend, and the Edge listener |
| `build-ui.sh` | Builds the UI |
| `cold-start-test.sh` | Tests Edge after several cold starts |
| `first-administrator.sh` | Gives the first user access |
| `verify-audit.sh` | Checks that no audit record was changed or deleted |
| `EnerosEdge.bndrun`, `EnerosBackend.bndrun`, `EnerosBackendEdge.bndrun` | Module lists of Edge, Backend, and the Edge listener |
| [`gateway`](gateway) | Settings of the time service on the gateway |

## Licence

The files in this folder, the Keycloak realm file, and the EnerOS modules for Edge and Backend are licensed under [EPL-2.0](../LICENSE-EPL-2.0). The scripts in the `ui` folder are licensed under [AGPL-3.0](../LICENSE-AGPL-3.0), like the OpenEMS UI that they are delivered with. Their code stays out of the Edge and Backend modules. The lists are based on OpenEMS files, which remain under the copyright of their owners.
