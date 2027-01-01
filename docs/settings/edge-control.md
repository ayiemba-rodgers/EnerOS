# Edge Settings: Control

> [!WARNING]
> EnerOS is in development and is **not ready for use at a site**.

This page lists the settings of the hardware limits, the Controllers, and the grid connection. Other Edge settings are in [Edge Settings: System](edge-system.md).

## Order of the Controllers

The Scheduler names the Controllers in this order, the highest first. The hardware limits apply to all of them and do not need a place.

1. Grid limit
2. Backup coordination
3. Time-of-Use schedule
4. Self-consumption

## Hardware Limits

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
| A limit | The asset has tripped | Find the cause, reset the device, and release it with the request `enerosReleaseTrip`. |
| A limit | The asset or Channel of this limit does not exist or does not run | Check the ID or address. Until then, this limit is not kept. |
| `_enerosLimits` | A battery or solar inverter that can be controlled has no hardware limits | The log names it. Add its limits. It is controlled without limits until then. |
| `_enerosLimits` | The trips cannot be read or stored | Check the disk. If the file was damaged, every asset with a trip limit is stopped. Check each one and release it. |
| `_enerosLimits` | The limits of a battery could not be given to the power solver | The log names the battery. Take it out of control until the cause is found. |

A battery is held at 0 W while the quality of its state of charge is not `VALID`. A battery that is not read over Modbus has no known quality, so it stays at 0 W once it has limits. This includes the OpenEMS simulators.

The trips are stored in `eneros/limits/trips.json` in the data folder. Do not delete this file: it would release every tripped asset at the next start.

Other Edge modules get the power range of a battery and the limit state of an asset from the service `HardwareLimits`.

## Order and Requests of the Controllers

The module has no settings. Each site needs one Scheduler of the type `Scheduler.FixedOrder`. Its setting `controllers.ids` names every enabled Controller, the highest first. This includes the Controllers of OpenEMS that control nothing, such as `ctrlBackend0`: a Controller that is not named does not run. A remote change that leaves one out is refused, so send a new Controller and its place in the order in one update.

Each EnerOS Controller has a setting `mode`: `AUTOMATIC`, `MANUAL`, or `OFF`. Use it instead of `enabled`, because a Controller that is not enabled shows no state.

The Component `_enerosControl` shows `EffectiveSetpoints`, `Conflicts`, and `OverriddenRequests`, and these warnings:

| Warning | What to do |
|---|---|
| The Controllers do not run in one order that is set | The log names the reason. Correct the Scheduler. The warning appears after 30 control cycles. |
| An asset of an EnerOS Controller is also written by another Controller or interface | The log names the Channel. Remove the other Controller. The warning stays for one minute after the last write. |

`Conflicts` names a Controller, its request, and in brackets the Controller that overrode it, for example `ctrlB0 ess0=3000 (ctrlA0)`. Overridden requests are normal when a Controller with higher priority is active.

A new EnerOS Controller extends `EnerosController` of this module. It returns its requests and never writes a setpoint itself. A limit is a `PowerRange`, not a `Power`, or it blocks the Controllers below it.

## Grid Connection of the Site

| Settings file | Setting |
|---|---|
| `EnerOS.Site` | Created at the first start, with nothing set. `gridConnection` is `YES` or `NO`. `gridMeter.id` is the meter of the utility grid, never a generator meter. `minGridVoltage` is the voltage in V between phase and neutral below which the grid counts as absent. The default is 180, and 0 switches the check off. `generatorMeter.id` is the meter of a generator behind a transfer switch. While it shows more than 100 W, the grid counts as absent. Leave it empty for a generator that runs in parallel with the grid. |

The Component `_enerosSite` shows `UtilityGridUsable` and `Reason`, and a warning if the settings are not valid. The warning appears after 30 control cycles. At a site with a transfer switch, the meter must measure on the utility side, or the voltage check does not work.

Controllers get the meter from the service `UtilityGrid`. They must not use `_sum/GridActivePower`, which includes generators.

## Grid Limit

| Settings file | Setting |
|---|---|
| `EnerOS.Controller.GridLimit` | `ess.id` is the battery or battery cluster. `mode` is `OFF` by default. `importLimit` and `exportLimit` are in W, both as positive numbers. -1 leaves a limit out, and at least one must be set. `warningDelay` is the time in seconds until the warning, 60 by default. `manualMinPower` and `manualMaxPower` in W are the range in the mode `MANUAL`, both 0 by default, which holds the battery at 0 W. |

Use one of these Controllers for each site, and name it above all other operating mode Controllers in the Scheduler.

| Channel | Meaning | What to do |
|---|---|---|
| `LimitExceeded` | The grid has been more than 100 W beside a limit for the time of `warningDelay` | Check the state of charge and the hardware limits of the battery. If they are right, the battery is too small for this limit. |

Without valid values of the utility grid meter or the battery, the battery is not charged. `Reason` then ends with "No charging". A meter that needs 2 seconds or more to answer is too slow: in the test, the limit was exceeded for many seconds.

## Backup Coordination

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

## Time-of-Use Schedule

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

If `Reason` shows that the clock is not synchronized, see [Clock](edge-system.md#clock). The rules for periods are in `Schedule.java` of the configuration store, which this module uses.

## Self-Consumption

| Settings file | Setting |
|---|---|
| `EnerOS.Controller.SelfConsumption` | `ess.id` is the battery or battery cluster. `mode` is `OFF` by default. `reserveSoc` in % must be set. `reserveDistance` is how far above the reserve the battery is discharged again, 3 by default. `targetGridPower` in W is 0 by default. `manualPower` in W is used in the mode `MANUAL`. |

Use one of these Controllers for each site. Two of them would both correct the same grid power. Use a battery cluster for several batteries.

The Controller stands last in the order. It calculates only after new values of the meter and the battery. If the battery swings after a load change, check how often both values arrive: at least every 2 seconds.

---

This guide is licensed under [CC BY 4.0](../../LICENSE-CC-BY-4.0).
