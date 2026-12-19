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
