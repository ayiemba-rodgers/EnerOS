# Modules

> [!WARNING]
> EnerOS is in development and is **not ready for use at a site**.

EnerOS adds 14 modules of its own to OpenEMS. Their source code is in the [`modules`](../modules) folder.

## Backend

| Module | What it does | Settings |
|---|---|---|
| `io.eneros.backend.directory` | Holds the sites, the keys of the Edges, and the role of each user | [Settings](settings/backend.md#directory) |
| `io.eneros.backend.edgegate` | Checks the key of each Edge that connects, and disconnects an Edge whose key is replaced or revoked | [Settings](settings/backend.md#edge-gate) |
| `io.eneros.backend.permissioncheck` | Checks each request of a user against the role table | [Settings](settings/backend.md#permission-check) |
| `io.eneros.backend.login` | Logs users in on Keycloak's own page, and ends their sessions | [Settings](login.md) |
| `io.eneros.backend.configdelivery` | Sends configuration updates to the sites in order, also to sites that were offline | [Settings](settings/backend.md#configuration-delivery) |
| `io.eneros.backend.audit` | Records logins, refused actions, and changes to roles and keys | [Settings](settings/backend.md#audit-store) |

## Edge

| Module | What it does | Settings |
|---|---|---|
| `io.eneros.edge.access` | Protects the local login, and hides secrets | [Settings](settings/edge-system.md#edge-access-module) |
| `io.eneros.edge.clock` | Tells whether the clock of the gateway can be trusted | [Settings](settings/edge-system.md#clock) |
| `io.eneros.edge.configstore` | Gives every configuration change a version, makes snapshots and templates, and refuses invalid remote changes | [Settings](settings/edge-system.md#edge-configuration-store) |
| `io.eneros.edge.control` | Decides which Controller sets each asset, and holds the grid connection of the site | [Settings](settings/edge-control.md#order-and-requests-of-the-controllers) |
| `io.eneros.edge.limits` | Keeps setpoints within the hardware limits, and keeps an asset stopped after a trip | [Settings](settings/edge-control.md#hardware-limits) |
| `io.eneros.edge.modes` | Self-consumption, grid limit, backup coordination, and Time-of-Use schedule | [Settings](settings/edge-control.md) |
| `io.eneros.edge.log` | Logs changes of devices, Controllers, and setpoints in files of its own | [Settings](settings/edge-system.md#log) |
| `io.eneros.edge.quality` | Marks each measured value as valid, old, or wrong | [Settings](settings/edge-system.md#channel-quality) |

To write or test a module, see [Develop a Module](developer/modules.md).

---

This guide is licensed under [CC BY 4.0](../LICENSE-CC-BY-4.0).
