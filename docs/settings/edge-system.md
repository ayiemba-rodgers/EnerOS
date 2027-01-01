# Edge Settings: System

> [!WARNING]
> EnerOS is in development and is **not ready for use at a site**.

This page lists the settings of local access, configuration, data quality, clock, and log. The settings of the Controllers and limits are in [Edge Settings: Control](edge-control.md).

## Edge Access Module

The module has no settings. The Edge log shows `The local login and the secrets of the configuration are protected` at the start. It must have start level 16 in the list. If it starts later, OpenEMS modules can already use the unprotected services.

- **Locked login:** the Edge log shows a line with `wrong passwords` and the length of the lock. The local UI shows only that the login failed. A restart of Edge ends the lock.
- **Replaced password:** restart Edge after a local password is replaced. Open sessions otherwise continue for up to 12 hours.
- **Empty page:** when a session ends while the local UI is open, the page can stay empty. Reload it to log in again.
- **Rules for secrets:** they are in `Secrets.java` of the configuration store, which this module uses, and in `ConfigSecrets.java` of the directory module. Change both together.

## Edge Configuration Store

The Edge program always holds this module together with the setting `felix.cm.pm=eneros`. With the setting and without the module, Edge loads no configuration and does not control its site.

Each site with a connection to Backend needs this settings file on Edge:

| Settings file | Setting |
|---|---|
| `io.openems.edge.controller.api.backend.handler.RootRequestHandler` | `Handler.target` must be `(eneros.versionguard=true)`. Without it, Edge accepts remote changes that name no version. |

The Edge log shows `Every configuration change gets a version` at the start. The Component `_enerosConfig` shows the active version and these alarms, which are also in the log with `ALARM`:

| Alarm | What to do |
|---|---|
| Configuration changes get no version | Set `felix.cm.pm` to `eneros` and restart Edge. |
| Remote changes without a version are not refused | Create the settings file above. |
| Configuration versions cannot be recorded | Check the free space and the access rights of the version folder. Changes on site still work, and get their version when the fault is gone. Remote updates are refused until then. |
| Controllers are off or secrets are missing after a restored configuration | A warning, not a fault. Enter the missing secrets and release the Controllers. |
| The configuration holds settings that are not valid | The log names each setting. Correct it. The first check is one minute after the start. Also shown for a controlled device that is read-only, an asset that is controlled twice, and a Controller that the Scheduler does not name. |

The versions are in the folder `eneros/configuration` in the OpenEMS data folder. The configuration files stay in the OpenEMS settings folder. Back up both together. The version files hold the names of changed settings, never values. While an update is being applied, the `journal` folder holds copies of the changed files, which can include secrets. Only the user that runs Edge can open the folder.

Edge keeps the last 1000 versions and update results.

**Snapshots and templates:** there is no page for them in the UI yet. The requests are `enerosExportSnapshot`, `enerosRestoreSnapshot`, `enerosMakeTemplate`, and `enerosLoadTemplate`. After a restore or a template, `enerosEnterSecrets` enters the missing secrets, and `enerosReleaseControllers` switches the Controllers on again. A restore never changes the settings of `Controller.Api.Backend` and of the `RootRequestHandler` above. The passwords of the local users are named in a snapshot as `adminPassword`, `adminSalt`, and so on. These are hashes, so set new passwords on a replaced gateway before the restore instead of entering them. The restore keeps them.

## Channel Quality

The module works without a settings file.

| Settings file | Setting |
|---|---|
| `EnerOS.ChannelQuality` | Optional. `secondsOfClass` sets the thresholds of an asset class, first for control-critical Channels and for the device, then for other Channels, for example `["storage=5/60"]`. The classes are `meter` (also PV inverters), `storage`, `battery`, `inverter`, `charger`, and `other`. `secondsOfChannel` sets a single Channel, for example `["meter0/ActivePower=10"]`. The defaults are 5 and 60 seconds. |

OpenEMS reads only one block of slow values per cycle on each connection. With many slow values on one connection, a value can arrive less often than every 5 seconds. If it then changes between `VALID` and `STALE`, raise its threshold. The Channels that count as control-critical are in `AssetClass.java`.

The Component `_enerosQuality` shows the number of unreachable devices and of Channels that are not valid, and these warnings:

| Warning | What to do |
|---|---|
| No usable values arrive from at least one device | The log names the devices. Check their power and connection. |
| The quality of at least one asset is not known | The asset is not read over Modbus. The log names it. The site totals that use it are never valid. |
| A threshold in the settings is not valid | The log names the entry. Correct it. |

Other Edge modules get the quality from the service `ChannelQuality`. An empty answer means that the quality is not known, and must not be treated as `VALID`.

A device that does not answer also delays the other devices on the same connection. In the test, a healthy meter got no values for 8 to 17 seconds at a time. Give devices that control depends on their own connection where possible.

## Clock

The gateway needs the time service `chrony` 4, and two files from the [`gateway`](../../openems/gateway) folder:

| File | Copy to | What it does |
|---|---|---|
| `chrony.conf` | `/etc/chrony/chrony.conf` | Sets the rules for the time service. Replace the three server names. |
| `edge-clock.conf` | `/etc/systemd/system/<Edge service>.service.d/` | Lets the Edge service wait up to 60 seconds for the first synchronization. Then run `systemctl daemon-reload`. |

The start limit of the Edge service (`TimeoutSec` or `TimeoutStartSec`) must be longer than the 60 seconds and the start of Edge together. The service of OpenEMS allows 180 seconds. Only one time service may run on the gateway, so switch off `systemd-timesyncd`.

The module works without a settings file.

| Settings file | Setting |
|---|---|
| `EnerOS.Clock` | Optional. `maxErrorMillis` is the largest estimated error of a synchronized clock, 1000 by default and at most 10000. `port` is the NTP port of the time service on the gateway, 123 by default. |

The Component `_enerosClock` shows `Synchronized`, `EstimatedError` in ms, `LastSynchronization`, and these warnings:

| Warning | What to do |
|---|---|
| The clock is not synchronized | Check the connection to the time servers with `chronyc sources`. At least two must answer and agree. After the first start of a gateway, wait 5 minutes. |
| The time service of the gateway does not answer | Check that `chrony` runs, and that its settings hold `allow 127.0.0.1`. |
| A setting of the clock check is not valid | The log names it. Its default is used. |

The log also shows when the clock was set forward or back by a second or more.

Other Edge modules get the state from the service `EdgeClock`. If the service is missing or the state is `UNKNOWN`, the clock must be treated as not synchronized.

## Log

The files are in the folder `eneros/log` in the OpenEMS data folder. `edge.log` is in use, and `edge-1.log.gz` is the newest of the older files. Only the user that runs Edge can open the folder.

| Settings file | Setting |
|---|---|
| `EnerOS.Log` | Optional, but each site needs its `siteId`, which is written in each entry. Use the Site-ID of the directory on Backend. `files` is the number of files, 10 by default, from 2 to 100. `megabytesPerFile` is the size of a file in MB, 10 by default, from 1 to 100. |

An entry looks like this. The time is UTC:

```
2026-12-29T14:54:28.408Z WARN  site-a [EdgeLog] [meter0] The device cannot be reached
```

After 5 equal entries in a minute, only their number is written, at the end of the minute. Power setpoints are written once a minute at most. The entry shows the lowest and the highest value.

The Component `_enerosLog` shows `FailingControllers` and these warnings:

| Warning | What to do |
|---|---|
| At least one Controller fails | The log names it, with the reason. Correct its settings, or the device that it needs. The OpenEMS Channel `RunFailed` does not show this fault. |
| The log files are not written | The console log names the reason: the disk is full, the folder cannot be used, or `edge.log` was deleted. After it was deleted, restart Edge. |
| The Site-ID is not set | Set `siteId`. Until then, the entries hold `no-site`. |
| A setting of the log is not valid | Its default is used. Correct it. |

The module adds its settings to the log settings of OpenEMS (`org.ops4j.pax.logging`), and adds them again if they are replaced. Edge must therefore run without `openems.log.config.path`. With it, no log files are written, and the entries about REST requests are not hidden. The console log stays as it is, but without the entries about REST requests, because they can hold a secret.

A module must have a start level above 17 for all its entries to be in the files. At the very first start of a gateway, the files begin a little later, because OpenEMS has no log settings yet.

For each new OpenEMS release, check with a failing Controller that the warning still appears. It is recognised by the text that OpenEMS writes to the log.

---

This guide is licensed under [CC BY 4.0](../../LICENSE-CC-BY-4.0).
