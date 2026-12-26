# EnerOS Module Lists and Start Order

These files set which modules run in each EnerOS program and in which order they start. They replace the lists that OpenEMS supplies, without changing any OpenEMS file. The rule is in the [Detailed Design Document](../docs/detailed-design-document.md), Section 17.1.

| File | Program | Difference from OpenEMS 2026.12.0 |
|---|---|---|
| `EnerosEdge.bndrun` | Edge | `io.openems.edge.ess.core` starts at level 19 |
| `EnerosBackend.bndrun` | Backend | None |
| `EnerosBackendEdge.bndrun` | Edge listener | None |

The lists hold all OpenEMS modules for now. They are trimmed after the pilot hardware is chosen. Each EnerOS module is added when it is built.

## Why the Start Order Differs

`Ess.Power` shares out power between batteries. With the supplied order, it can block with a battery cluster on a cold start. The Edge then looks healthy, but the batteries stay at 0 W. Starting `Ess.Power` first avoids this. The test results are in [issue #74](https://github.com/ayiemba-rodgers/EnerOS/issues/74).

## Build

Use an unchanged copy of the pinned OpenEMS source and Java 25:

```bash
openems/build.sh <OpenEMS source folder>
```

The programs are written to `build/eneros` in the OpenEMS source folder.

## Test

```bash
openems/cold-start-test.sh <OpenEMS source folder>/build/eneros/eneros-edge.jar 10
```

The test uses simulated batteries. It passes only if the batteries deliver the commanded power after every cold start.

## Test a Module Without a Full Build

A module can be tested on the released OpenEMS programs, without building OpenEMS. Use this for method tests only. Programs for release always use the full build above.

1. Download the Edge and Backend programs of the pinned release from the OpenEMS releases page. The Edge listener is not included, so compile it from the pinned source if the test needs it.
2. Compile the module with `javac` and Java 25, against the jars inside the program.
3. If the OSGi packaging tool (bnd) is not available, write the component descriptors by hand.
4. Load the module by starting the program with `-Dfelix.fileinstall.dir=<module folder>`.
5. If the test needs Backend, wait until the Edge log shows `ctrlBackend0[Connected`.

### If a Module or Its Settings Do Not Load

| Problem | Cause and solution |
|---|---|
| The start blocks | A module that provides the configuration store cannot be loaded from a folder. Add it to the start list in `launcher.properties`, in a copy of the program jar ([issue #88](https://github.com/ayiemba-rodgers/EnerOS/issues/88)). |
| An Edge module does not start | The ID of its settings descriptor (metatype) must be the full name of its settings class. |
| OpenEMS restarts a part every 15 seconds | Register every configured part as an `OpenemsComponent` ([issue #92](https://github.com/ayiemba-rodgers/EnerOS/issues/92)). |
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

Compare each list with the new OpenEMS list, carry over the changes, update the commit in `build.sh`, and run the cold start test again.

## Licence

The files in this folder are licensed under [EPL-2.0](../LICENSE-EPL-2.0). The lists are based on OpenEMS files, which remain under the copyright of their owners.
