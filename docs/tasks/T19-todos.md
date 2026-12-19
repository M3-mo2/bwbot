# T19 — Close the four TODOs from docs/AUDIT.md

Follow `docs/AUDIT.md` (bug list) and fix every **TODO** row with a regression test. Keep `./build-core.sh`,
`./verify.sh` and `./build.sh` green (CI: core, behaviour, mod).

## 1. MED — `MoveAndFightTask` (RUSH_BED) must swing like FightTask
Today it calls `attack()` every tick for any enemy within 5 blocks, no sword in hand, no reach gate, no humaniser.
- Hold a sword first (`hold(weapon)` over the same weapon list as FightTask); with no sword -> FAIL "no sword"
  (never swing with wool/fist).
- Attack only when the enemy is within 3.2 blocks, the crosshair is aimed (`aimAt` true), and respect the
  `Humanizer` reaction (2..5 ticks after acquiring the target) and hit gap (10..14 ticks, minimum 10).
- Keep walking toward `enemyBeds[0]` (standable cell via `Walk.near`) and never step on a cell with air below.
- Regression tests in `ScenarioSelfTest` (or a new `RushSelfTest` wired into `build-core.sh`):
  holds a sword; no attack at 5 blocks; attacks in reach with >= 10 tick gaps; no sword -> FAILED "no sword".

## 2. MED — bed GONE, sword in hand, no enemy bed in scan -> IDLE
In `Planner` `SEARCH` should also score 250 when `bedStatus == GONE` and `enemyBeds` is empty (explore to find the
enemy bed), using `SearchTask` (which already scouts the island corners/edges — extend it so with bed GONE it
scouts toward other islands' direction: pick the ring/corner point farthest from spawn). Keep every existing
bed-gone test green; add one: bed GONE + sword + no enemyBeds -> SEARCH (not IDLE_AT_BASE).

## 3. LOW — purchase confirmation window (McActions)
`buyPending` currently waits 5 ticks after `windowClick` then closes the GUI and compares counts; on a laggy
server the count may not arrive yet, logging "refused" and re-clicking.
- Poll the inventory count every tick up to 15 ticks: as soon as `count > before` -> success, close the GUI.
- After 15 ticks with no change -> close, log `refused`.
- Never send a second `windowClick` for the same pending purchase.
- Keep `BuyTaskSelfTest` green. Add a test in `ScenarioSelfTest`/`BuyTaskSelfTest`: pending purchase becomes
  success when the count rises on tick 9 (fake clock), and does not click twice.

## 4. LOW — NPC name matching false positives (McEntities)
`name.contains("shop"|"keeper"|"npc"|"merchant"|"villager")` ignores a real player named e.g. "npcslayer".
- Match on word boundaries: lowercase name split on non-alphanumeric and compare whole words, OR prefix/suffix
  patterns like `[Shop] Name`, `Name's Shop`. A player "npcslayer" or "shopkeeper1" must NOT be treated as an NPC.
- Also keep real villagers (`EntityVillager` with no custom name -> "Villager") recognised as shop keepers.
- Tests: core helper `NpcNames.isNpc("Item Shop")` true, `isNpc("Villager")` true, `isNpc("npcslayer")` false,
  `isNpc("shopkeeper1")` false, `isNpc("[Shop] Keeper")` true; `ItemDiscoverySelfTest` keeps passing.

## Finish
- Update `docs/AUDIT.md`: move the four rows to FIXED with file:line and the regression test names; no TODO left
  for these four.
- Push branch `task/t19-todos`, open draft PR, poll the GitHub Actions runs from the API (token in
  `/home/zerops/.gh_token`, never print it), make sure core + behaviour + mod are green, put run ids/urls in the
  PR body. Commit as `MoHaMeD <macrogemini27@gmail.com>`. Final line `=== TASK T19 END ===`.
