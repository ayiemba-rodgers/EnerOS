# EnerOS Module Lists and Start Order

These files set which modules run in each EnerOS program and in which order they start. They replace the lists that OpenEMS supplies, without changing any OpenEMS file. The rule is in the [Detailed Design Document](https://app.notion.com/p/43a81a5589b38172b91de24a4365863d), Section 17.1.

| File | Program | Difference from OpenEMS 2026.12.0 |
|---|---|---|
| `EnerosEdge.bndrun` | Edge | `io.openems.edge.ess.core` starts at level 19. The EnerOS modules below are added, `io.eneros.edge.access` at level 16, `io.eneros.edge.configstore` at level 11, `io.eneros.edge.log` at level 17, and `io.eneros.edge.control`, `io.eneros.edge.limits`, and `io.eneros.edge.modes` at level 19. `felix.cm.pm` is set to `eneros` |
| `EnerosBackend.bndrun` | Backend | The EnerOS modules below are added |
| `EnerosBackendEdge.bndrun` | Edge listener | None |

The lists hold all OpenEMS modules for now. They are trimmed after the pilot hardware is chosen. Each EnerOS module is added when it is built.

## EnerOS Modules

The source is in the [`modules`](../modules) folder. The build copies it into the OpenEMS source folder and removes it at the end.

| Module | Program | Purpose |
|---|---|---|
| `io.eneros.backend.directory` | Backend | Holds the sites, the Edge identity keys, and the role of each user on each site ([Detailed Design Document](https://app.notion.com/p/43a81a5589b38172b91de24a4365863d), Section 13) |
| `io.eneros.backend.edgegate` | Backend | Checks the identity key of each Edge connection, and closes the connections of an Edge when its key is replaced or revoked ([Security and Access Control Plan](https://app.notion.com/p/43b81a5589b3814b9110f8345fc801ee), Section 7.2) |
| `io.eneros.backend.permissioncheck` | Backend | Checks each UI request against the role table before OpenEMS handles it ([Security and Access Control Plan](https://app.notion.com/p/43b81a5589b3814b9110f8345fc801ee), Section 8.4) |
| `io.eneros.backend.login` | Backend | Logs users in on Keycloak's own page, and ends their sessions ([Security and Access Control Plan](https://app.notion.com/p/43b81a5589b3814b9110f8345fc801ee), Section 7.1) |
| `io.eneros.backend.configdelivery` | Backend | Holds configuration updates for the sites, sends them in their order, and keeps the reported configuration of each site ([Detailed Design Document](https://app.notion.com/p/43a81a5589b38172b91de24a4365863d), Section 11.4) |
| `io.eneros.backend.audit` | Backend | Records logins, refused actions, and changes to roles and credentials ([Security and Access Control Plan](https://app.notion.com/p/43b81a5589b3814b9110f8345fc801ee), Section 18.4) |
| `io.eneros.edge.access` | Edge | Protects the local login, sends the configuration only to local connections with a login, and hides secrets in the configuration and Channels ([Security and Access Control Plan](https://app.notion.com/p/43b81a5589b3814b9110f8345fc801ee), Section 7.5) |
| `io.eneros.edge.clock` | Edge | Tells whether the clock of the gateway can be trusted ([Detailed Design Document](https://app.notion.com/p/43a81a5589b38172b91de24a4365863d), Section 9.4) |
| `io.eneros.edge.configstore` | Edge | Gives every configuration change a version, applies remote updates as a whole, refuses remote changes that name no version, exports and restores snapshots, makes and loads templates, and refuses invalid remote changes ([Detailed Design Document](https://app.notion.com/p/43a81a5589b38172b91de24a4365863d), Section 11.4) |
| `io.eneros.edge.control` | Edge | Gives each controlled asset the first request in the order of the Controllers, records the overridden requests, records the grid connection of the site, and holds the base of the EnerOS Controllers ([Detailed Design Document](https://app.notion.com/p/43a81a5589b38172b91de24a4365863d), Sections 7.6 and 8.6) |
| `io.eneros.edge.limits` | Edge | Keeps setpoints within the hardware limits, and keeps an asset stopped after a trip ([Detailed Design Document](https://app.notion.com/p/43a81a5589b38172b91de24a4365863d), Section 8.5) |
| `io.eneros.edge.modes` | Edge | Holds the Controllers of the operating modes. They are self-consumption, the grid limit, backup coordination, and the Time-of-Use schedule ([Detailed Design Document](https://app.notion.com/p/43a81a5589b38172b91de24a4365863d), Sections 7.2 to 7.5) |
| `io.eneros.edge.log` | Edge | Logs changes of devices, Controllers, and setpoints, and keeps the log in files of its own ([Detailed Design Document](https://app.notion.com/p/43a81a5589b38172b91de24a4365863d), Section 16.1) |
| `io.eneros.edge.quality` | Edge | Gives each value that is read from a device, and each site total, a quality state ([Detailed Design Document](https://app.notion.com/p/43a81a5589b38172b91de24a4365863d), Section 9.3) |

### Settings of the Directory Module

| Settings file | Setting |
|---|---|
| `EnerOS.Directory` | Must exist, and can be empty. `path` sets the folder of the directory. The default is `eneros/directory` in the OpenEMS data folder. `listenerUri` is the address of the Edge listener. |
| `Edge.Manager` and `Ui.Websocket` | `metadata.target` must be `(eneros.directory=true)`. |

No other user directory (`Metadata.*`) may have a settings file. The module stops any other directory that starts.

The folder holds `directory.json` and `changes.jsonl`, the record of every change. Back up both together. If `directory.json` cannot be read, no user and no Edge can connect.

### First Platform Administrator

A new directory gives nobody access. On the Backend host, as the user that runs Backend:

```bash
openems/first-administrator.sh <directory folder> <User-ID> <Site-ID> <Edge-ID> <site name>
```

Then restart Backend. The User-ID is the ID of the user in Keycloak. The command also registers the first site. It works only while there is no Platform Administrator, and the Backend log shows the result. This user can then add sites, roles, and Edge keys with the requests in the [API and Interface Specification](https://app.notion.com/p/43b81a5589b381eca034cc49bb841cf3), Section 7.6.

### Settings of the Edge Gate

| Settings file | Setting |
|---|---|
| `EnerOS.EdgeGate` | Must exist, and can be empty. `port` is the port for Edge connections. The default is 8087, and it is open on the Backend host only. |

The TLS proxy passes Edge connections to this port, not to the Edge listener. The gate takes the address of the listener from `listenerUri` of the directory module, which must start with `ws://`. Without its settings file, or if the port is in use, no Edge can connect.

### Settings of the Permission Check

The module has no settings file. It is used only where this setting is present:

| Settings file | Setting |
|---|---|
| `Ui.Websocket` | `jsonRpcRequestHandler.target` must be `(eneros.permissioncheck=true)`. `userAuthenticationService.target` and `userAuthPasswordService.target` must be `(eneros.login=true)`. |
| `Backend2Backend.Rest` and `Backend2Backend.Websocket` | Must not exist. If one is ever used, it needs the same settings. |

The module stops any of these parts that runs without these settings, and writes a line with `ALARM` to the Backend log. After the settings are corrected, restart Backend. If the module is missing or stopped, no user can connect.

The rules are in `Policy.java`. A request without a rule is refused, so each EnerOS feature that adds a UI request adds its rule there.

### Settings of the Audit Store

| Settings file | Setting |
|---|---|
| `EnerOS.Audit` | Must exist. Without it, no user can connect. `keycloakUrl` is the `https://` address of Keycloak, without the realm. `clientSecret` is the secret of the Keycloak client `eneros-audit`. `path` sets the folder. The default is `eneros/audit` in the OpenEMS data folder. `retentionMonths` is 24 by default. |

The folder holds one file for each month, and `position.json`, which shows how far Keycloak and the directory were copied. Back up all of them together. To check that no record was changed or deleted:

```bash
openems/verify-audit.sh <Backend jar> <audit folder> [reference value]
```

It also works on a backup. Store the reference value that it prints outside the Backend host, and give it in the next check. Without one, a change at the very end cannot be found. The Backend log also shows the reference value once a day.

A line with `ALARM` in the Backend log shows that logins cannot be read from Keycloak, that records cannot be written, or that another program changed a file. Keycloak keeps its events for 90 days, so they are copied later if it cannot be reached for a while.

### Settings of the Configuration Delivery

The module works without a settings file.

| Settings file | Setting |
|---|---|
| `EnerOS.ConfigDelivery` | Optional. `path` sets the folder. The default is `eneros/configuration` in the OpenEMS data folder. `waitingDays` is how long an update can wait for an offline site, 7 by default. `waitingDaysOfSite` sets it for single sites, for example `["edge0=14"]`. |

The folder holds one folder for each site, with its updates, its last reported configuration, and the history of its versions. Back up all of it. It never holds a secret. After a restore, Edge reports which updates it has already applied.

If a line in the Backend log says that Edge does not report its configuration, no update is sent to that site. Check that its Edge program holds the configuration store below.

### Edge Access Module

The module has no settings. The Edge log shows `The local login and the secrets of the configuration are protected` at the start. It must have start level 16 in the list. If it starts later, OpenEMS modules can already use the unprotected services.

- **Locked login:** the Edge log shows a line with `wrong passwords` and the length of the lock. The local UI shows only that the login failed. A restart of Edge ends the lock.
- **Replaced password:** restart Edge after a local password is replaced. Open sessions otherwise continue for up to 12 hours.
- **Empty page:** when a session ends while the local UI is open, the page can stay empty. Reload it to log in again.
- **Rules for secrets:** they are in `Secrets.java` of the configuration store, which this module uses, and in `ConfigSecrets.java` of the directory module. Change both together.

### Edge Configuration Store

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

**Snapshots and templates:** the requests are in the [API and Interface Specification](https://app.notion.com/p/43b81a5589b381eca034cc49bb841cf3), Sections 7.5, 9.3, and 9.4. There is no page for them in the UI yet. A restore never changes the settings of `Controller.Api.Backend` and of the `RootRequestHandler` above. The passwords of the local users are named in a snapshot as `adminPassword`, `adminSalt`, and so on. These are hashes, so set new passwords on a replaced gateway before the restore instead of entering them. The restore keeps them.

### Channel Quality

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

### Clock

The gateway needs the time service `chrony` 4, and two files from the [`gateway`](gateway) folder:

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

### Log

The files are in the folder `eneros/log` in the OpenEMS data folder. `edge.log` is in use, and `edge-1.log.gz` is the newest of the older files. Only the user that runs Edge can open the folder.

| Settings file | Setting |
|---|---|
| `EnerOS.Log` | Optional, but each site needs its `siteId`, which is written in each entry. Use the Site-ID of the directory on Backend. `files` is the number of files, 10 by default, from 2 to 100. `megabytesPerFile` is the size of a file in MB, 10 by default, from 1 to 100. |

An entry looks like this. The time is UTC:

```
2026-12-29T14:54:28.408Z WARN  site-a [EdgeLog] [meter0] The device cannot be reached
```

After 5 equal entries in a minute, only their number is written, at the end of the minute. A power setpoint gets at most one entry a minute, with its lowest and highest value.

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

### Hardware Limits

Each limit is a Component of its own. A change of its settings applies at once, without a gap.

| Settings file | Setting |
|---|---|
| `EnerOS.Limit.Battery` | One for each battery: `ess.id`, `maxChargePower` and `maxDischargePower` in W as positive numbers, `minSoc` and `maxSoc` in %. A cluster needs one for each battery in it. |
| `EnerOS.Limit.Setpoint` | `channel`, `lowerLimit`, and `upperLimit`, in the unit of the Channel. Each solar inverter needs one for its `ActivePowerLimit`. Add a second one for the last Channel before the device, for example `pvInverter0/S123WMaxLimPct` in % for SunSpec, or `pvInverter0/HuaweiActivePowerLimit` in W. |
| `EnerOS.Limit.Switch` | `channel`, for example `io0/Relay1`, and `secondsBetweenChanges` |
| `EnerOS.Limit.Trip` | `tripChannels`: Channels that are true during a trip. `blockedChannels`: Channels that are not written after it, such as start and reset. `ess.ids`: batteries that are then held at 0 W. |

Example for a battery with a Sinexcel inverter: `tripChannels` is `["batteryInverter0/FaultStatus"]`, and `blockedChannels` is `["batteryInverter0/ClearFailure","batteryInverter0/StartInverter","batteryInverter0/ResetInstruction"]`.

These values are shown:

| Component | Warning or fault | What to do |
|---|---|---|
| A limit | The asset has tripped | Find the cause, reset the device, and release it with `enerosReleaseTrip` ([API and Interface Specification](https://app.notion.com/p/43b81a5589b381eca034cc49bb841cf3), Section 8.7). |
| A limit | The asset or Channel of this limit does not exist or does not run | Check the ID or address. Until then, this limit is not kept. |
| `_enerosLimits` | A battery or solar inverter that can be controlled has no hardware limits | The log names it. Add its limits. It is controlled without limits until then. |
| `_enerosLimits` | The trips cannot be read or stored | Check the disk. If the file was damaged, every asset with a trip limit is stopped. Check each one and release it. |
| `_enerosLimits` | The limits of a battery could not be given to the power solver | The log names the battery. Take it out of control until the cause is found. |

A battery is held at 0 W while the quality of its state of charge is not `VALID`. A battery that is not read over Modbus has no known quality, so it stays at 0 W once it has limits. This includes the OpenEMS simulators.

The trips are stored in `eneros/limits/trips.json` in the data folder. Do not delete this file: it would release every tripped asset at the next start.

Other Edge modules get the power range of a battery and the limit state of an asset from the service `HardwareLimits`.

### Order and Requests of the Controllers

The module has no settings. Each site needs one Scheduler of the type `Scheduler.FixedOrder`. Its setting `controllers.ids` names every enabled Controller, the highest first. This includes the Controllers of OpenEMS that control nothing, such as `ctrlBackend0`: a Controller that is not named does not run. A remote change that leaves one out is refused, so send a new Controller and its place in the order in one update.

Each EnerOS Controller has a setting `mode`: `AUTOMATIC`, `MANUAL`, or `OFF`. Use it instead of `enabled`, because a Controller that is not enabled shows no state.

The Component `_enerosControl` shows `EffectiveSetpoints`, `Conflicts`, and `OverriddenRequests`, and these warnings:

| Warning | What to do |
|---|---|
| The Controllers do not run in one order that is set | The log names the reason. Correct the Scheduler. The warning appears after 30 control cycles. |
| An asset of an EnerOS Controller is also written by another Controller or interface | The log names the Channel. Remove the other Controller. The warning stays for one minute after the last write. |

`Conflicts` names a Controller, its request, and in brackets the Controller that overrode it, for example `ctrlB0 ess0=3000 (ctrlA0)`. Overridden requests are normal when a Controller with higher priority is active.

A new EnerOS Controller extends `EnerosController` of this module. It returns its requests and never writes a setpoint itself. A limit is a `PowerRange`, not a `Power`, or it blocks the Controllers below it.

### Grid Connection of the Site

| Settings file | Setting |
|---|---|
| `EnerOS.Site` | Created at the first start, with nothing set. `gridConnection` is `YES` or `NO`. `gridMeter.id` is the meter of the utility grid, never a generator meter. `minGridVoltage` is the voltage in V between phase and neutral below which the grid counts as absent. The default is 180, and 0 switches the check off. `generatorMeter.id` is the meter of a generator behind a transfer switch. While it shows more than 100 W, the grid counts as absent. Leave it empty for a generator that runs in parallel with the grid. |

The Component `_enerosSite` shows `UtilityGridUsable` and `Reason`, and a warning if the settings are not valid. The warning appears after 30 control cycles. At a site with a transfer switch, the meter must measure on the utility side, or the voltage check does not work.

Controllers get the meter from the service `UtilityGrid`. They must not use `_sum/GridActivePower`, which includes generators.

### Self-Consumption

| Settings file | Setting |
|---|---|
| `EnerOS.Controller.SelfConsumption` | `ess.id` is the battery or battery cluster. `mode` is `OFF` by default. `reserveSoc` in % must be set. `reserveDistance` is how far above the reserve the battery is discharged again, 3 by default. `targetGridPower` in W is 0 by default. `manualPower` in W is used in the mode `MANUAL`. |

Use one of these Controllers for each site. Two of them would both correct the same grid power. Use a battery cluster for several batteries.

The Controller stands last in the order. It calculates only after new values of the meter and the battery. If the battery swings after a load change, check how often both values arrive: at least every 2 seconds.

### Grid Limit

| Settings file | Setting |
|---|---|
| `EnerOS.Controller.GridLimit` | `ess.id` is the battery or battery cluster. `mode` is `OFF` by default. `importLimit` and `exportLimit` are in W, both as positive numbers. -1 leaves a limit out, and at least one must be set. `warningDelay` is the time in seconds until the warning, 60 by default. `manualMinPower` and `manualMaxPower` in W are the range in the mode `MANUAL`, both 0 by default, which holds the battery at 0 W. |

Use one of these Controllers for each site, and name it above all other operating mode Controllers in the Scheduler.

| Channel | Meaning | What to do |
|---|---|---|
| `LimitExceeded` | The grid has been more than 100 W beside a limit for the time of `warningDelay` | Check the state of charge and the hardware limits of the battery. If they are right, the battery is too small for this limit. |

Without valid values of the utility grid meter or the battery, the battery is not charged. `Reason` then ends with "No charging". A meter that needs 2 seconds or more to answer is too slow: in the test, the limit was exceeded for many seconds.

### Backup Coordination

| Settings file | Setting |
|---|---|
| `EnerOS.Controller.Backup` | `ess.id` is the battery or battery cluster. `mode` is `OFF` by default. The other settings are below. |

| Setting | Meaning |
|---|---|
| `outageDelay`, `returnDelay` | Seconds until an outage counts, 5 by default, and until it has ended, 60 by default |
| `reserveSoc`, `reserveDistance` | On the grid, the battery is not discharged at this state of charge in % and below, 0 by default. It is discharged again 3 points above it |
| `generatorMeter.id`, `minGeneratorVoltage` | The generator meter, of the type `GRID_GENSET`. The generator counts as running from this voltage in V, 180 by default. Leave the meter empty without a generator |
| `minGeneratorPower`, `maxGeneratorPower` | Lowest and highest power of the generator in W. Must be set with a generator |
| `chargePower` | The battery charges with at least this power in W while the generator runs, 0 by default |
| `startChannel` | The start relay, for example `io0/Relay1`. Leave it empty if the transfer switch starts the generator |
| `startCondition` | `STATE_OF_CHARGE` by default, with `startSoc` and `stopSoc` in %. `OUTAGE` starts the generator at every outage |
| `startTimeout`, `startAttempts`, `startPause` | Seconds until a start has failed, 60 by default, the number of attempts, 3 by default, and the seconds between them, 30 by default |
| `pvInverter.id` | The solar inverter, or a cluster of them, that is limited when the battery cannot take the excess |
| `manualMinPower`, `manualMaxPower`, `manualStart` | The range of the battery in W and the start relay in the mode `MANUAL`, by default 0 W and off |

- Use one of these Controllers for each site. Name it below the grid limit and above the Time-of-Use schedule in the Scheduler.
- At a site with a transfer switch, also set `generatorMeter.id` of `EnerOS.Site`. Without it, the grid limit can overload the generator when the grid comes back.
- The mode `OFF` does not stop a generator that runs. To stop it, use the mode `MANUAL` with `manualStart` off.
- Set the fault signal of the generator as a trip, with the start relay as a blocked Channel ([Hardware Limits](#hardware-limits)). Only a trip is stored over a restart of Edge.

| Channel | Meaning | What to do |
|---|---|---|
| `BackupState` | Whether there is an outage, and what the generator does | `Reason` shows more. |
| `GeneratorFailed` | The generator did not start or stopped by itself. It is not started again in this outage | Find the cause at the generator. Then set the mode to `OFF` and back to `AUTOMATIC`. |
| `SettingsNotValid` | The settings are not valid, so the Controller does not run | `Reason` names the setting. Correct it. |

The rules for the settings are in `BackupRules.java` of the configuration store, which this module uses.

### Time-of-Use Schedule

| Settings file | Setting |
|---|---|
| `EnerOS.Controller.TimeOfUse` | `ess.id` is the battery or battery cluster. `mode` is `OFF` by default. `periods` is the list of periods, and at least one must be set. `targetDistance` is how far below its target the battery is charged again, 3 points by default. `maxClockError` is the largest estimated clock error in seconds, 60 by default and at most 3600. `manualPower` in W is used in the mode `MANUAL`: negative charges. |

| Period | Meaning |
|---|---|
| `MON-FRI 22:00-06:00 CHARGE 3000 W 80 %` | Charges with at least 3000 W until the battery is at 80%, and then keeps the energy. The days are those on which the period starts, so this one ends on Saturday at 06:00. |
| `MON-SUN 18:00-22:00 HOLD` | Keeps the energy in the battery. Excess solar still charges it. |

- Write days as `MON`, `TUE`, `WED`, `THU`, `FRI`, `SAT`, and `SUN`, one day or a range. The end of a day is `24:00`. Periods must not overlap.
- Times are in the timezone of the site (`timezone` of `_meta`).
- Use one of these Controllers for each battery. Name it below the grid limit and above self-consumption in the Scheduler. Without a grid limit, charging can exceed what the grid connection allows.

| Channel | Meaning | What to do |
|---|---|---|
| `ActivePeriod` | The period that is active now, or empty | `Reason` shows why no period is active. |
| `ScheduleNotValid` | The schedule is not valid, so it does not run | `Reason` names the period by its place in the list. Correct it. |

If `Reason` shows that the clock is not synchronized, see [Clock](#clock). The rules for periods are in `Schedule.java` of the configuration store, which this module uses.

### Log Format

The audit module changes the pattern in the log settings (`org.ops4j.pax.logging`), so that text from a user cannot start a new line and no login token is shown. If the log settings name a file of their own (`org.ops4j.pax.logging.log4j2.config.file`), the module cannot change them and writes a warning.

## Why the Start Order Differs

The Edge access module must start before the OpenEMS modules, as described above.

`Ess.Power` shares out power between batteries. With the supplied order, it can block with a battery cluster on a cold start. The Edge then looks healthy, but the batteries stay at 0 W. Starting `Ess.Power` first avoids this. The test results are in [issue #74](https://github.com/ayiemba-rodgers/EnerOS/issues/74).

## Build

Use an unchanged copy of the pinned OpenEMS source and Java 25:

```bash
openems/build.sh <OpenEMS source folder>
```

The build also runs the unit tests of the EnerOS modules. The programs are written to `build/eneros` in the OpenEMS source folder.

### Build the UI

```bash
openems/build-ui.sh <OpenEMS source folder>
```

This builds the unchanged OpenEMS UI for Backend, adds the EnerOS scripts from the [`ui`](../ui) folder, and writes the result to `build/eneros/ui`. It needs Node.js 22. A web server delivers this folder, and answers every unknown path with `index.html`.

## Login

Users log in on Keycloak's own page ([Security and Access Control Plan](https://app.notion.com/p/43b81a5589b3814b9110f8345fc801ee), Section 7.1). Tested with Keycloak 26.8.4.

1. Copy [`keycloak/eneros-realm.json`](../keycloak/eneros-realm.json) into the `data/import` folder of Keycloak.
2. Set `ENEROS_UI_URL` to the address of the UI, for example `https://eneros.example.com`, and start Keycloak once with `--import-realm`. The file holds no secret.
3. In the Keycloak admin console, copy the secret of the client `eneros` to the Backend settings below, and that of `eneros-audit` to the settings of the audit store. Create the users. Users have no way to reset a password themselves until an e-mail server is set up.

| Settings file on Backend | Setting |
|---|---|
| `EnerOS.Login` | Must exist. Without it, no user can log in. `keycloakUrl` is the `https://` address of Keycloak, without the realm. `uiUrl` is the `https://` address of the UI. `clientSecret` is the secret of the Keycloak client `eneros`. `realm` and `clientId` are `eneros` by default. |
| `Ui.Websocket` | See the settings of the permission check above. |

`Authentication.OAuth` and `Authentication.OAuth.ClientConfig` of OpenEMS are not used. Remove their settings files.

A session ends at logout, and at the latest after 12 hours. Backend asks Keycloak every 5 minutes whether a login is still valid, and closes the connection if it is not. These times are in the Keycloak realm. To end the sessions of a user, disable the user or end the sessions in the Keycloak admin console.

The ID of a user, which the directory and `first-administrator.sh` need, is on the page of the user in the Keycloak admin console.

## Test

```bash
openems/cold-start-test.sh <OpenEMS source folder>/build/eneros/eneros-edge.jar 10
```

The test uses simulated batteries. It passes only if the batteries deliver the commanded power after every cold start.

## Test a Module Without a Full Build

A module can be tested on the released OpenEMS programs, without building OpenEMS. Use this for method tests only. Programs for release always use the full build above.

1. Download the Edge and Backend programs of the pinned release from the OpenEMS releases page. The Edge listener is not included, so compile it from the pinned source if the test needs it.
2. Compile the module with `javac` and Java 25, against the jars inside the program.
3. Package the module with the OSGi packaging tool (bnd). On Ubuntu, `apt install bnd` provides it. If it is not available, write the component descriptors by hand.
4. Load the module by starting the program with `-Dfelix.fileinstall.dir=<module folder>`. The Edge access module and the Edge configuration store need their start levels, so add them to `launch.bundles` and `launch.runbundles.attrs` in `launcher.properties`, in a copy of the program jar. Each entry needs the exact version of the module, or its start level is ignored. The configuration store also needs the line `felix.cm.pm=eneros` in that file.
5. If the test needs Backend, wait until the Edge log shows `ctrlBackend0[Connected`.

### If a Module or Its Settings Do Not Load

| Problem | Cause and solution |
|---|---|
| The start blocks | A module that provides the configuration store cannot be loaded from a folder. Add it to the start list in `launcher.properties`, in a copy of the program jar ([issue #88](https://github.com/ayiemba-rodgers/EnerOS/issues/88)). |
| An Edge module does not start | The ID of its settings descriptor (metatype) must be the full name of its settings class. |
| OpenEMS restarts a part every 15 seconds | Register every configured part as an `OpenemsComponent` ([issue #92](https://github.com/ayiemba-rodgers/EnerOS/issues/92)). |
| The Edge log shows `Component [...] was missing!` for an EnerOS module | The module started after OpenEMS made its component list. Give it start level 19 in the start list ([issue #182](https://github.com/ayiemba-rodgers/EnerOS/issues/182)). OpenEMS can show the same entry for its own `_cycle`, `_sum`, and `_energy` during the start. |
| A settings file is ignored | In a settings folder written by hand, write the `~` in a file name as `%007e`. |
| Edge does not answer a request | The request ID must be a UUID. |
| A history or settings request fails | Wrap the request in `edgeRpc` with Edge-ID `0` ([issue #102](https://github.com/ayiemba-rodgers/EnerOS/issues/102)). |

## Start Order of the Programs

1. Keycloak
2. TLS proxy
3. Backend
4. Edge listener
5. Edge

An Edge can start at any time. It controls its site without the Backend and connects when the Edge listener is available.

## When the OpenEMS Pin Moves

Compare each list with the new OpenEMS list, carry over the changes, update the commit in `build.sh`, and run the cold start test again. Compare `SiteTotals.java` of the Channel quality module with `SumImpl.java` of OpenEMS.

## Licence

The files in this folder, the Keycloak realm file, and the EnerOS modules for Edge and Backend are licensed under [EPL-2.0](../LICENSE-EPL-2.0). The scripts in the `ui` folder are licensed under [AGPL-3.0](../LICENSE-AGPL-3.0), like the OpenEMS UI that they are delivered with. Their code stays out of the Edge and Backend modules. The lists are based on OpenEMS files, which remain under the copyright of their owners.
