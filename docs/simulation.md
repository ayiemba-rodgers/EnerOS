# Simulation

The simulation runs the real EnerOS Edge program with a simulated site. You can see how EnerOS reacts when the sun comes out, the load rises, or the grid fails, without any equipment.

Build Edge first. [Getting Started](getting-started.md) shows how. You also need Python 3.9 or later.

## The Simulated Site

| Part | Size |
|---|---|
| Battery | 20 kWh, at most 6000 W |
| Solar inverter | At most 10,000 W |
| Grid connection | Import up to 5000 W, and export up to 1000 W |
| Generator | 1500 to 6000 W. EnerOS starts it in an outage when the battery is at 30% or less |

Edge reads and controls these parts over Modbus, like real devices. The battery charge only changes when you set it, so you can look at each situation for as long as you like.

## Run the Demo

```bash
python3 eneros/tests/simulation/simulate.py openems/build/eneros/eneros-edge.jar --demo
```

It takes 2 to 3 minutes. It runs six situations and checks the result of each:

| Situation | What EnerOS does |
|---|---|
| Load of 2000 W, no sun | Supplies the site from the battery, so nothing is bought from the grid |
| Sun for 5000 W | Charges the battery with the 3000 W that the site does not use |
| Load of 9000 W | Keeps the battery at its limit of 6000 W. The grid supplies the rest |
| Battery at 18%, load of 7000 W | Saves the battery, because it is below its reserve of 20%. It only supplies the 2000 W that keep the grid at its limit of 5000 W |
| Grid off, battery at 25% | Starts the generator, and holds the battery at 0 W |
| Grid back | Stops the generator, and supplies the site from the battery again |

One situation looks like this:

```text
2. Excess solar power charges the battery
   Now: load 2000 W, sun for 5000 W
       Load    Solar  Battery     Grid  Generator    Charge  Battery set by
     1999 W   4999 W  -2990 W    -10 W        0 W      60 %  self-consumption
   OK
```

The last line must be `6 of 6 situations as expected.`

## Try It Yourself

Start the simulation without `--demo`:

```bash
python3 eneros/tests/simulation/simulate.py openems/build/eneros/eneros-edge.jar
```

A new line with the values appears every 5 seconds. Type a command at any time:

| Command | Meaning |
|---|---|
| `load 4000` | The site uses 4000 W |
| `sun 6000` | The sun is enough for 6000 W of solar power |
| `battery 25` | The battery is at 25% |
| `grid off`, `grid on` | The grid fails, or is back |
| `quit` | Stops the simulation |

Some ideas:

- Set `load 500` and `sun 9000`. The battery can take 6000 W at most, so the export rises above its limit. EnerOS does not reduce solar power for the export limit yet.
- Set `battery 50` and then `grid off`. The battery supplies the site alone, and the generator stays off.
- Then set `battery 28`. The generator starts.

## Read the Values

- **Battery:** a positive value supplies the site, and a negative value charges the battery.
- **Grid:** a positive value is import, and a negative value is export.
- **Battery set by:** the Controller that decides the battery power now. A dash means that none of them does, for example while the battery supplies the site alone. [Control settings](settings/edge-control.md) describes the Controllers and their order.

After a change, EnerOS needs a few seconds to reach the new values. After an outage, the site waits 20 seconds before it uses the grid again.

## Settings and Logs

Add `--keep` to keep the folder with the settings and logs. Its name is shown at the end.

| Path in the folder | Contents |
|---|---|
| `config` | The settings file of each part. Use them as examples for your own tests |
| `data/eneros/log/edge.log` | What EnerOS did, and why |
| `console.txt` | All messages of Edge |

Never use these settings at a site.

## Limits

- Simulated devices answer at once and never fail by themselves. A real site is slower and less regular.
- The Time-of-Use schedule is off, because its periods depend on the time of day.
- Only Edge runs. Backend, the login, and the UI are not part of it.

## If Something Fails

| Problem | Solution |
|---|---|
| `Java 25 was not found` | Set `JAVA_HOME` as in [Getting Started](getting-started.md#what-you-need). |
| `A port ... cannot be used` | Another program uses a port between 15020 and 15090, perhaps another simulation. Choose a different first port: `PORT=16020 python3 ...` |
| `Edge did not start` | Look at the end of the file that the message names. |
| A situation is `NOT AS EXPECTED` | Run the demo again with nothing else running. If it stays, [open an issue](https://github.com/ayiemba-rodgers/eneros/issues). |
