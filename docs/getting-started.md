# Getting Started

This guide leads from an empty computer to a built and tested EnerOS. You do not need any energy equipment.

## What You Need

| Program | Version | Needed for |
|---|---|---|
| Git | Any recent version | Getting the source code |
| Java (JDK) | 25 | Building and running EnerOS |
| Python | 3.9 or later | The simulation |
| Node.js | 22 | Only for building the UI |

Use macOS or Linux, with an internet connection for the build. Windows is not tested.

Check Java first. The answer must start with `openjdk version "25` or `java version "25`:

```bash
java -version
```

If you have several Java versions, choose Java 25 for this terminal. On macOS:

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 25)
```

On Linux, set `JAVA_HOME` to the folder of Java 25, for example:

```bash
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64
```

## 1. Get the Source Code

EnerOS is built together with one fixed release of OpenEMS. Get both, next to each other:

```bash
git clone https://github.com/ayiemba-rodgers/eneros.git
git clone --depth 1 --branch 2026.12.0 https://github.com/OpenEMS/openems.git
```

Do not change the `openems` folder. The build stops if it finds a changed file.

## 2. Build the Programs

```bash
eneros/openems/build.sh openems
```

The first build downloads many files. It also runs the unit tests of the EnerOS modules. At the end, these programs are in `openems/build/eneros`:

| File | Program |
|---|---|
| `eneros-edge.jar` | Edge, which runs at each site |
| `eneros-backend.jar` | Backend, which runs on a central server |
| `eneros-backend-edge.jar` | The Edge listener, which connects the Edges to Backend |

## 3. Test Edge

```bash
eneros/openems/cold-start-test.sh openems/build/eneros/eneros-edge.jar 3
```

The test starts Edge 3 times with simulated batteries. The last line must be `3 of 3 cold starts passed.`

## 4. Watch EnerOS Control a Site

```bash
python3 eneros/tests/simulation/simulate.py openems/build/eneros/eneros-edge.jar --demo
```

EnerOS now controls a simulated site with a battery, solar power, the grid, and a generator. The [simulation guide](simulation.md) explains what you see, and how to change the situation yourself.

## Next Steps

- **Understand the parts:** [modules](modules.md), and the settings of [control](settings/edge-control.md).
- **Set up Backend and the UI:** [build the UI](../openems/README.md#build-the-ui), then follow [login](login.md) and the [start order](../openems/README.md#start-order-of-the-programs). This needs Keycloak and a TLS proxy, so it takes more time.
- **Change EnerOS:** [develop a module](developer/modules.md).

## If Something Fails

| Problem | Solution |
|---|---|
| `The OpenEMS source is not at the pinned commit` | Delete the `openems` folder and get it again with the command in step 1. |
| `The OpenEMS source has changed files` | Undo the changes with `git -C openems checkout .` |
| The build stops because only the test `closingTheGateClosesEverything` fails | Run the build again. This test fails at random ([issue 11](https://github.com/ayiemba-rodgers/eneros/issues/11)). |
| The build or a test complains about the Java version | Set `JAVA_HOME` as shown above. |
