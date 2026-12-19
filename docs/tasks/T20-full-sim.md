# T20 — Full-match simulation, run by GitHub Actions (artifact report)

Goal: prove the whole bot plays a match end-to-end, deterministically, in CI. Pure Java only (no Minecraft client,
no server): build on `src/core/java/com/m3mo2/bwbot/sim/*` (FakeWorld, FakeActions, SimSelf, SimEnemy, SimSelfTest).

## 1. `src/core/java/com/m3mo2/bwbot/sim/FullMatchSim.java` (runner, main())
A realistic 1.8 bedwars island map, built in fake-world objects:
- **Islands**: our base 24x24 at y=64, a **mid** island 12x12 at (48,64,48) with an emerald generator (emerald item
  entities every 200 ticks), an **enemy base** 24x24 at (-64,64,40) with its own bed and bed-16-blocks ring state.
- **Our base**: bed at (8,64,8) (two blocks), generator marker at (2,64,2) spawning iron items every 40 ticks (they
  fall within 3 blocks; the fake inventory picks them up when the bot stands at the generator cell), shop keeper
  villager at (-6,64,10), wool 4 iron -> 16.
- **Enemy raider**: a SimEnemy that walks from (-30,64,20) to our bed (0.15 blocks/tick), breaks one ring block
  every 60 ticks when adjacent, and destroys the bed after standing next to it for 200 ticks (unless killed).
- **Our bot**: the real `BotLoop` + `Planner` + `TaskFactory` with `Blackboard` (world, self, inventory, actions,
  model scanned by `WorldModel.scan`, bedStatus refreshed every tick by the sim like the adapter does,
  `bb.enemies` = raider + a **teammate** on the same scoreboard team, `bb.shop`, `bb.generator`).
- **Rules to mirror the real adapter**: `FakeActions.stepToward` moves one cell per tick when the next cell is
  standable; `placeBlock` fills the cell and fails inside the player box; `attack()` reduces the nearest enemy in
  reach (3.2) by 4 dmg every >= 10 ticks; `buy()` needs iron and a shop within 5 blocks and adds 16 wool;
  generator pickup only when the bot is at the generator cell.

Run **20 seeds** (`new Random(seed)`, seeds 1..20), **12000 ticks each**, and print a one-line-per-seed summary:
```
seed=7 ticks=12000 ironMax=.. woolMax=.. buys=.. ring=8/8 bed=SAVED killedRaiderAt=.. goalChanges=.. rushBedBroken=yes/no
```
Followed by a totals line. Runtime must stay under ~60 s for all seeds in CI.

## 2. Assertions (exit 1 with a clear message on any failure)
Per seed:
- A1 the bot reaches 12 iron and buys wool at least once (iron spent == 4 * wool bundles);
- A2 it fills at least 8 ring cells before the raider's bed-break timer ends in the "enemy arrives late" variant
  (raider spawned at tick 1500) — and the bed survives;
- A3 in the "enemy arrives early" variant (raider from tick 0) the goal becomes FIGHT or DEFEND_BED within 3 ticks
  of the raider entering 12 blocks of the bed, and the raider takes damage;
- A4 **bed destroyed** variant (sim destroys our bed at tick 3000 while the bot is alive): after that tick the goal
  is NEVER DEFEND_BED / BUILD_DEFENCE, within 400 ticks the goal is BUY or RUSH_BED, and with the enemy bed known
  the bot eventually reaches the enemy island and breaks the enemy bed (`rushBedBroken=yes` in at least 15/20
  seeds);
- A5 the teammate (same team) is never attacked and never a FIGHT/DEFEND target in any seed;
- A6 no tick throws, no task stays RUNNING more than 600 ticks, `bb.enabled` never turns false by itself, every
  task exit releases input (`releaseAll` called);
- A7 at the end of each seed: geometry is sane (bot position finite, within map bounds), iron/wool counts never
  negative.

## 3. CI job `simulation` + artifact
- `tools/run-full-sim.sh`: compiles core with the project's javac settings (reuse `build-core.sh` classpath),
  runs `FullMatchSim` with 20 seeds, tees output to `build/sim-report.txt`, fails on non-zero exit.
- `.github/workflows/build.yml`: new job `simulation` (ubuntu, temurin 8): checkout, run `build-core.sh`,
  run `tools/run-full-sim.sh`, and `actions/upload-artifact@v4` name `simulation-report`, path
  `build/sim-report.txt` (if-no-files-found: error). Runs on push, PR and workflow_dispatch.
- The report file must open with a 5-line markdown summary (seeds, total ticks, A1..A7 pass/fail counts,
  avg ticks-to-first-wool, avg ring-filled-at-end) then the per-seed lines.

## 4. Finish
- Add `docs/SIMULATION.md` (what the sim models, what it does not: no real physics/packets/anticheat).
- Push branch `task/t20-full-sim`, draft PR, poll GitHub Actions from the API (token in `/home/zerops/.gh_token`,
  never print it), and get **core + behaviour + simulation + mod** green; put the run ids, the totals line and a
  link to the artifact name in the PR body.
- Commit as `MoHaMeD <macrogemini27@gmail.com>`. Final line `=== TASK T20 END ===`.
