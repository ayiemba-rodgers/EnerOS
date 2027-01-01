# Tests of the Complete System

These scripts test EnerOS with simulated devices. Unit tests are in the `test` folder of each module. **Never use these scripts or their settings at a site.**

The simulation runs on any computer with Java 25 and Python. The scripts of the chain test and the long run are kept as they were run. They expect fixed folders, such as `/home/claude/chain` and `/home/claude/work`, so change the paths before you run them elsewhere.

| Folder | Tests | Last passed |
|---|---|---|
| [`simulation`](simulation) | One Edge that controls a simulated site. The [simulation guide](../docs/simulation.md) shows how to use it | 2027-01-01 |
| [`chain`](chain) | Keycloak, TLS proxy, Backend, Edge listener, and Edges together: login, roles, updates, limits, trips, restore, keys, and recovery after a stop | 2026-12-31 |
| [`long-run`](long-run) | All operating mode Controllers together over many hours | 2027-01-01 |

Run the chain test again after each change that affects more than one program.

## Chain Test

You need the three built programs, the built UI, Keycloak 26.8 with [`eneros-realm.json`](../keycloak/eneros-realm.json), `nginx`, Java 25, Python 3, and a test certificate authority.

Run the files in this order:

1. `sim.py`: the simulated Modbus devices.
2. Keycloak, and `nginx` with `nginx.conf`.
3. `users.py`: the test users.
4. `setup.sh`: the settings of Backend, the listener, and two Edges. It uses `cfg.sh`.
5. `run.sh`: starts the programs.
6. `s1.py`, then `s3.py` to `s8.py`.
7. `s10.py`: a third site with all operating mode Controllers. It needs `rig.py` from `long-run` as `plantrig.py`, without its clock library.

`kc.py`, `ui.py`, and `t.py` are used by the other scripts. Passwords and keys are made at each run.

Known differences:

- An `s9.py` was named in the original test notes, but its text was not kept.
- `setup.sh` is older than the modules for control. It now needs one `Scheduler.FixedOrder` that names every enabled Controller, and the settings of `EnerOS.Site`.
- Three messages are not faults: `s3.py` asks for the list of faults too early, `s5.py` enters a secret that no restore waits for, and `s6.py` stops at a file name. `s7.py` tests the last two points.

## Long Run

1. `mkjar.sh` builds the EnerOS modules and `Probe.java` into a copy of the released Edge.
2. `longrun.py` runs a compressed day with the simulated site in `rig.py`. `shift.c` moves the clock of the test Edge only.
3. `analyse.py` compares the result with the limits below and with a separate calculation.

`checks.py` sends faulty configurations, which Edge must refuse.

The run passes if no controlled Channel gets a second setpoint in the same control cycle, and if the power settles quickly: 30 seconds after a step, it may differ by 100 W at most.

## Licence

These scripts are licensed under [EPL-2.0](../LICENSE-EPL-2.0).
