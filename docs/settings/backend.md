# Backend Settings

> [!WARNING]
> EnerOS is in development and is **not ready for use at a site**.

This page lists the settings files of the EnerOS modules on Backend. The settings of the login are in [Login](../login.md).

## Directory

| Settings file | Setting |
|---|---|
| `EnerOS.Directory` | Must exist, and can be empty. `path` sets the folder of the directory. The default is `eneros/directory` in the OpenEMS data folder. `listenerUri` is the address of the Edge listener. |
| `Edge.Manager` and `Ui.Websocket` | `metadata.target` must be `(eneros.directory=true)`. |

No other user directory (`Metadata.*`) may have a settings file. The module stops any other directory that starts.

The folder holds `directory.json` and `changes.jsonl`, the record of every change. Back up both together. If `directory.json` cannot be read, no user and no Edge can connect.

To give the first user access, see [First Platform Administrator](../login.md#first-platform-administrator).

### Requests of the Directory

There is no page for these requests in the UI yet. Their parameters are in `DirectoryRequests.java` of the permission check.

| Request | What it does |
|---|---|
| `enerosAddSite` | Adds a site |
| `enerosGetAccess` | Shows who has access |
| `enerosAddRole`, `enerosRemoveRole` | Gives a user a role on a site, or removes it |
| `enerosIssueEdgeKey`, `enerosRevokeEdgeKey` | Issues a new identity key for an Edge, or revokes it |

## Edge Gate

| Settings file | Setting |
|---|---|
| `EnerOS.EdgeGate` | Must exist, and can be empty. `port` is the port for Edge connections. The default is 8087, and it is open on the Backend host only. |

The TLS proxy passes Edge connections to this port, not to the Edge listener. The gate takes the address of the listener from `listenerUri` of the directory module, which must start with `ws://`. Without its settings file, or if the port is in use, no Edge can connect.

## Permission Check

The module has no settings file. It is used only where this setting is present:

| Settings file | Setting |
|---|---|
| `Ui.Websocket` | `jsonRpcRequestHandler.target` must be `(eneros.permissioncheck=true)`. `userAuthenticationService.target` and `userAuthPasswordService.target` must be `(eneros.login=true)`. |
| `Backend2Backend.Rest` and `Backend2Backend.Websocket` | Must not exist. If one is ever used, it needs the same settings. |

The module stops any of these parts that runs without these settings, and writes a line with `ALARM` to the Backend log. After the settings are corrected, restart Backend. If the module is missing or stopped, no user can connect.

The rules are in `Policy.java`. A request without a rule is refused, so each EnerOS feature that adds a UI request adds its rule there.

## Audit Store

| Settings file | Setting |
|---|---|
| `EnerOS.Audit` | Must exist. Without it, no user can connect. `keycloakUrl` is the `https://` address of Keycloak, without the realm. `clientSecret` is the secret of the Keycloak client `eneros-audit`. `path` sets the folder. The default is `eneros/audit` in the OpenEMS data folder. `retentionMonths` is 24 by default. |

The folder holds one file for each month, and `position.json`, which shows how far Keycloak and the directory were copied. Back up all of them together. To check that no record was changed or deleted:

```bash
openems/verify-audit.sh <Backend jar> <audit folder> [reference value]
```

It also works on a backup. Store the reference value that it prints outside the Backend host, and give it in the next check. Without one, a change at the very end cannot be found. The Backend log also shows the reference value once a day.

A line with `ALARM` in the Backend log shows that logins cannot be read from Keycloak, that records cannot be written, or that another program changed a file. Keycloak keeps its events for 90 days, so they are copied later if it cannot be reached for a while.

### Log Format

The audit module changes the pattern in the log settings (`org.ops4j.pax.logging`), so that text from a user cannot start a new line and no login token is shown. If the log settings name a file of their own (`org.ops4j.pax.logging.log4j2.config.file`), the module cannot change them and writes a warning.

## Configuration Delivery

The module works without a settings file.

| Settings file | Setting |
|---|---|
| `EnerOS.ConfigDelivery` | Optional. `path` sets the folder. The default is `eneros/configuration` in the OpenEMS data folder. `waitingDays` is how long an update can wait for an offline site, 7 by default. `waitingDaysOfSite` sets it for single sites, for example `["edge0=14"]`. |

The folder holds one folder for each site, with its updates, its last reported configuration, and the history of its versions. Back up all of it. It never holds a secret. After a restore, Edge reports which updates it has already applied.

If a line in the Backend log says that Edge does not report its configuration, no update is sent to that site. Check that its Edge program holds the [configuration store](edge-system.md#edge-configuration-store).

---

This guide is licensed under [CC BY 4.0](../../LICENSE-CC-BY-4.0).
