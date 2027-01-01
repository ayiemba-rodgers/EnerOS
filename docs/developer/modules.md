# Develop a Module

> [!WARNING]
> EnerOS is in development and is **not ready for use at a site**.

## Test a Module Without a Full Build

A module can be tested on the released OpenEMS programs, without building OpenEMS. Use this for method tests only. Programs for release always use the [full build](../../openems/README.md#build).

1. Download the Edge and Backend programs of the pinned release from the OpenEMS releases page. The Edge listener is not included, so compile it from the pinned source if the test needs it.
2. Compile the module with `javac` and Java 25, against the jars inside the program.
3. Package the module with the OSGi packaging tool (bnd). On Ubuntu, `apt install bnd` provides it. If it is not available, write the component descriptors by hand.
4. Load the module by starting the program with `-Dfelix.fileinstall.dir=<module folder>`. The Edge access module and the Edge configuration store need their start levels, so add them to `launch.bundles` and `launch.runbundles.attrs` in `launcher.properties`, in a copy of the program jar. Each entry needs the exact version of the module, or its start level is ignored. The configuration store also needs the line `felix.cm.pm=eneros` in that file.
5. If the test needs Backend, wait until the Edge log shows `ctrlBackend0[Connected`.

### If a Module or Its Settings Do Not Load

| Problem | Cause and solution |
|---|---|
| The start blocks | A module that provides the configuration store cannot be loaded from a folder. Add it to the start list in `launcher.properties`, in a copy of the program jar (archive issue 88). |
| An Edge module does not start | The ID of its settings descriptor (metatype) must be the full name of its settings class. |
| OpenEMS restarts a part every 15 seconds | Register every configured part as an `OpenemsComponent` (archive issue 92). |
| The Edge log shows `Component [...] was missing!` for an EnerOS module | The module started after OpenEMS made its component list. Give it start level 19 in the start list (archive issue 182). OpenEMS can show the same entry for its own `_cycle`, `_sum`, and `_energy` during the start. |
| A settings file is ignored | In a settings folder written by hand, write the `~` in a file name as `%007e`. |
| Edge does not answer a request | The request ID must be a UUID. |
| A history or settings request fails | Wrap the request in `edgeRpc` with Edge-ID `0` (archive issue 102). |

## Module Lists and Start Order

The `.bndrun` files in the [`openems`](../../openems) folder set which modules run in each program, and in which order they start. They replace the lists that OpenEMS supplies, without changing any OpenEMS file.

| File | Program | Difference from OpenEMS 2026.12.0 |
|---|---|---|
| `EnerosEdge.bndrun` | Edge | `io.openems.edge.ess.core` starts at level 19. The EnerOS modules are added: `io.eneros.edge.access` at level 16, `io.eneros.edge.configstore` at level 11, `io.eneros.edge.log` at level 17, and `io.eneros.edge.control`, `io.eneros.edge.limits`, and `io.eneros.edge.modes` at level 19. `felix.cm.pm` is set to `eneros` |
| `EnerosBackend.bndrun` | Backend | The EnerOS modules are added |
| `EnerosBackendEdge.bndrun` | Edge listener | None |

The lists hold all OpenEMS modules for now. They are trimmed after the pilot hardware is chosen. Each EnerOS module is added when it is built.

### Why the Start Order Differs

The Edge access module must start before the OpenEMS modules, or they can already use the unprotected services.

`Ess.Power` shares out power between batteries. With the supplied order, it can block with a battery cluster on a cold start. The Edge then looks healthy, but the batteries stay at 0 W. Starting `Ess.Power` first avoids this. The test results are in archive issue 74.

## Move to a New OpenEMS Release

Compare each list with the new OpenEMS list, carry over the changes, update the commit in `build.sh`, and run the cold start test again. Compare `SiteTotals.java` of the Channel quality module with `SumImpl.java` of OpenEMS.

---

This guide is licensed under [CC BY 4.0](../../LICENSE-CC-BY-4.0).
