# T17 — Missions, `/bw mission`, and a bridge-to-mid task

Pure core + thin command wiring, per `docs/AI.md` section 3.

## Core
- `enum Mission { AUTO, GATHER, DEFEND, RUSH, GET_EMERALD, BRIDGE_TO_MID }` and `public Mission mission = AUTO;` on
  Blackboard (plus `Vec missionTarget`).
- `MissionTask` implementing `Task`: for BRIDGE_TO_MID walk/place toward `bb.model.midPoint()` using
  `actions.stepToward` and `actions.placeBlock` for the block under the next step when `world.isAir(next.x,
  next.y-1, next.z)`; consumes `wool` via `actions.hold("wool")`; fails with "no wool" or "no mid" reasons; DONE
  when within 3 blocks of mid or `bb.model` says the bot stands on mid.
- `GET_EMERALD`: `Task` that walks to the nearest `GemSite` (`Walk.near`), waits up to 200 ticks for
  `inventory.count("emerald")` to grow, fails "no emerald".
- TaskFactory maps the new goals (MISSION -> MissionTask, COLLECT_EMERALD -> GetEmeraldTask, RUSH_BED -> a simple
  MoveAndFightTask: walk toward `enemyBeds[0]` standable cell, fight any enemy within 5).
- Keep old tests green; add tests: MissionTask bridge places a block when the next cell has air below; fails with
  no wool; GET_EMERALD picks up when inventory grows; TaskFactory returns non-null for every goal (loop over enum).

## Command + wiring
- `BwCommand` (mc): `/bw mission auto|gather|defend|rush|get-emerald|bridge-to-mid` prints `[bwbot] mission=X` to
  chat and sets `bb.mission`; unknown name prints usage. `/bw status` line appends `mission=<name>`.
- `McAdapter` fills `bb.model = WorldModel.scan(worldView, spawn, bb.enemies, DISCOVERY_RADIUS)` on each discovery
  run and mirrors `bb.bedStatus = model.bedStatus(bb.bed)` + `bb.enemyBeds`.

`./build-core.sh` green, core has 0 `net.minecraft`; `./build.sh` + verify_srg_symbols PASS; branch
`task/t17-missions`; draft PR; commit `MoHaMeD <macrogemini27@gmail.com>`; end with `=== TASK T17 END ===`.
