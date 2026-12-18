# T13 — Combat that does not walk off the island, and chases

`goal=FIGHT` currently strafes sideways using `stepToward` with no ground check, so the bot can walk into the void.

## Requirements
1. `FightTask.strafe` must only request a cell that is standable (`Walk.standable`) and has support; if the
   lateral cell is air below → try the other side; if neither is safe → do not move (still aim/attack).
2. Chase: when distance > 3.0 blocks, walk toward `Walk.near(enemy feet, 2)`; when distance <= 3.0, strafe only.
   Never step into a cell that is air at feet or air below.
3. Keep all humaniser numbers (reaction 100-250ms → 2-5 ticks; hit gap 10-14; strafe flip 8-14; jitter ±0.6°;
   aim <= 18°/tick). Keep `disengage` checks (hp <= 8, 40 ticks without a hit).
4. Jump only when the cell ahead is a JUMP_UP step (handled in McActions); don't spam jump in combat.
5. Tests (`src/core/.../selftest/FightSelfTest.java` + FightTaskSelfTest if any): add "does not step on a cell
   with air below"; "chases when enemy is 5 blocks away"; "stops moving when both sides are unsafe"; keep the
   existing 5 checks green.
6. `./build-core.sh` green, `src/core` free of net.minecraft, `./build.sh` + verify_srg_symbols PASS.
   Branch `task/t13-combat`, draft PR with evidence, commit `MoHaMeD <macrogemini27@gmail.com>`.
   End with `=== T13 TASK END ===`.
