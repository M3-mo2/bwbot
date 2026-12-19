# Full-match simulation (T20)

`src/core/java/com/m3mo2/bwbot/sim/FullMatchSim.java` runs the **real** decision stack
(`BotLoop` + `Planner` + `TaskFactory` + the real tasks) headlessly against a fake BedWars world.
No Minecraft client, no server, no Forge classes: it only uses the `api` interfaces and the pure core.

## What it models

- **Map** (1.8 geometry, y=64 feet / y=63 floor):
  - our base 24x24 with a two-block bed at `(8,64,8)/(9,64,8)`, a team generator marker at `(2,64,2)`,
    and a shop keeper at `(-6,64,10)`;
  - a mid island 12x12 around `(48,64,48)` with emerald item entities every 200 ticks;
  - an enemy base 24x24 around `(-64,64,40)` with its own two-block bed and 16-block wool ring state.
- **Economy**: iron drops every 40 ticks while the bot is at the generator (picked up only there);
  wool is `4 iron -> 16`; a stone sword is `10 iron`.
- **Adapter rules mirrored in `MatchActions`**: `stepToward` moves one cell per tick when the next
  cell is standable; `placeBlock` fills a cell and refuses to place inside the player box;
  `attack()` hits the nearest targetable enemy within 3.2 blocks for 4 damage with a >=10 tick gap;
  `buy()` requires iron and a shop within 5 blocks.
- **Enemy raider**: starts at `(-30,64,20)`, walks to our bed at 0.15 blocks/tick, breaks a ring block
  every 60 ticks when adjacent, and destroys the bed after 200 adjacent ticks unless killed.
- **Teammate**: a second entity on our scoreboard team, present in `bb.enemies` to prove it is never
  targeted or attacked.
- **Three variants per seed** (seeds 1..20, `new Random(seed)`, 12000 ticks each):
  - `late`: raider spawned at tick 1500 (A1, A2, summary line);
  - `early`: raider spawned at tick 0, bot starts with a sword so combat can be exercised immediately (A3);
  - `destroyed`: our bed is removed at tick 3000, no raider; the bot must stop defending, rush and
    bridge to the enemy base and break its bed (A4).
- **Checks A1..A7** run every seed: economy/wool purchase (A1), late ring + bed survives (A2),
  early threat reaction + raider damage (A3), bed-gone policy + enemy bed broken (A4), teammate never
  targeted (A5), no throwing ticks / no task ping >600 ticks / `enabled` stays true / every task exit
  releases input (A6), finite in-bounds position and non-negative iron/wool (A7).

## Bridge the gap scenario (T21)

`FullMatchSim` also runs a deterministic bridge scenario against a separate fake world: our base ends at x=9, a
platform starts at x=14 (4-block gap x=10..13), the bot starts at the edge with 16 wool and a
`Mission.BRIDGE_TO_MID` target on the platform. Two checks run every time (and are printed in the report):

- **Support before step**: every step onto a gap cell must happen only after its support block
  `(x, 63, z)` is solid in the world; the run must reach the platform without any unsafe step.
- **Wool fails half-way**: `hold("wool")` starts returning false after two holds; the bot must stop safely with
  `y >= 64`, a solid block under its feet, no unsafe step, and no exception.

`ScenarioSelfTest` mirrors the same two cases as **S8** (`S8 bridge places support before every step across a
4-block gap`, `S8 bridge wool failure half-way stops safely at the edge`).

## What it does not model

- No real Minecraft physics, collision, knockback, fall damage, gravity, or client tick loop.
- No network packets, server latency, lag, anti-cheat, reach checks, or scoreboard implementation.
- No real GUI/container clicks; the fake shop validates range + price + inventory only.
- No 3D terrain, stairs, slabs, water, or player-vs-player movement; islands are flat rectangles and
  the enemy raider walks in a straight line through the void.
- No live-server map discovery; the world model is scanned once from the synthetic world.

## Run locally

```bash
./build-core.sh              # must stay green (self-tests + scenario + sim self-test)
./tools/run-full-sim.sh      # 20 seeds, tees the report to build/sim-report.txt
```

CI runs this in the `simulation` job and uploads `build/sim-report.txt` as the `simulation-report`
artifact. The report starts with a 5-line markdown summary (seeds, total ticks, A1..A7 pass counts,
avg ticks-to-first-wool, avg ring-filled-at-end), then one line per seed and the totals line.
