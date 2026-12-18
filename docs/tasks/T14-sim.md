# T14 — A simulated match (no Minecraft) to prove the loop works for 3 minutes

Pure-Java simulation under `src/core/java/com/m3mo2/bwbot/sim/` + a `SimSelfTest` wired into `./build-core.sh`.

## Requirements
1. `FakeWorld` implementing `WorldView`: island 20x20 at y=64 (air above, solid at y=63 below), a bed at (6,64,6),
   a generator marker block at (2,64,2) (not standable — forces `Walk.near`), a shop keeper at (-4,64,10) as a
   `Vec` with air cells around it, a wall at x=0 so paths have to bend.
2. `FakeActions`: `stepToward` teleports the fake self one block toward the target every tick when the next step is
   standable; `buy(item)` succeeds when iron >= price and adds 16 wool / 1 sword; `placeBlock` changes the world
   to solid wool and records it; `attack` reduces the enemy hp by 4 every `hitGap` ticks.
3. `SimEnemy`: an `EntityView` that walks from (18,64,18) toward the bed, 0.2 blocks per tick.
4. Run the real `BotLoop` + `Planner` + `TaskFactory` for 6000 ticks with 0 iron at start and assert, in order:
   (a) by tick 1500 iron reached 12 (gathered at the generator),
   (b) at some point goal=BUY and after it `inventory.count("wool") >= 16` and iron dropped by 4,
   (c) the 8 ring cells are solid at the end,
   (d) when the enemy comes within 12 blocks of the bed the goal becomes FIGHT (pre-empts everything) and enemy hp
       drops,
   (e) no tick throws and no task stays RUNNING for more than 600 ticks.
5. Print a trace line every 200 ticks (goal, task, iron, wool, pos, bed ring count) and the final verdict;
   exit code 1 on failure. Add it to `build-core.sh` alongside the other self tests.
6. `src/core` stays net.minecraft-free; `./build.sh` still passes with verify_srg_symbols PASS.
   Branch `task/t14-sim`, draft PR with the trace in the body, commit `MoHaMeD <macrogemini27@gmail.com>`.
   End with `=== TASK T14 END ===`.
