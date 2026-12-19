# T21 — Movement that looks human + building that actually works (bridging, verified placement)

Live report: "it cannot build properly and its movement is weird". Root causes to fix: the motion controller
presses forward while the yaw is still turning (walks in arcs / circles around nodes), has no stuck recovery, and
`placeBlock` clicks the cell centre without choosing a supporting face or checking that the block appeared;
bridging presses forward onto a BRIDGE step before any block exists and never sneaks.

## A. Movement controller (extract the decision into pure core, apply it in McActions)
1. New pure class `com.m3mo2.bwbot.nav.MoveSignal`:
   `public static MoveSignal decide(double x, double y, double z, float yaw, float pitch, Step node, Step next,
   boolean onGround, boolean stuck, boolean hasBlocks)` returning booleans `forward, back, left, right, jump,
   sprint, sneak` and `float targetYaw, targetPitch`, `boolean arrived`.
   Rules:
   - `arrived` when horizontal distance to node <= 0.85 AND |y - node.y| <= 1 (was 0.6: too tight -> circling).
   - `targetYaw` = yaw toward (next != null && dist(node) <= 1.3 ? next : node) centre (lookahead corners).
   - **Heading gate**: `forward` only when |yawError| <= 20 deg; 20..60 deg -> rotate only; > 60 deg -> rotate and
     **strafe** toward the node (left/right by sign of error) so it never walks in an arc.
   - `sprint` when onGround, |yawError| <= 15 deg and distance to node > 4.
   - `jump` only for `Step.Kind.JUMP_UP` (or when `stuck`), never while |yawError| > 30 deg.
   - `Step.Kind.BRIDGE`: `sneak` true; forward only when `hasBlocks` (wool in hand) — the caller must place the
     support block at (node.x, node.y-1, node.z) first and only then step; see B.
   - pitch: look slightly down (10..25 deg) when going down / bridging, level otherwise.
2. `McActions.stepToward` must use `MoveSignal.decide` and only set keys accordingly; it must never call
   `releaseMovement()` every tick while path is valid.
3. **Stuck recovery** (McActions): if the bot moved < 0.08 blocks over the last 15 ticks while forward was held:
   6 ticks of jump+strafe (side alternate), then replan; after 3 escapes for the same target -> `path=null`,
   `why="stuck"`, return false (the task/planner handles it). Log `[bwbot] stuck at x,y,z -> escape n`.
4. `why()` values stay diagnostic: "walking", "turning", "stuck", "no path", "no standable cell", "bridge no wool".
5. Core tests (`NavSelfTest` + `MoveSignalSelfTest` in build-core.sh): no forward when yaw error > 20; strafes
   when > 60; lookahead picks `next` within 1.3; arrived at 0.8; BRIDGE requires sneak and hasBlocks; sprint gate.

## B. Placement that verifies + clicks a supporting face (McActions.placeBlock)
1. A block can only be placed against a solid neighbour: enumerate the 6 neighbours of (x,y,z); keep the solid,
   non-air ones (prefer DOWN then sides then UP). For each candidate support face, aim at the **centre of that
   face** (support centre + 0.5 * normal toward the target) instead of the cell centre, wait for `aimedAt`, press
   use once, then **verify**: next tick `world.blockId(x,y,z)` must not be air -> return true. If still air after
   4 ticks, try the next support face (up to 4 faces), then return false.
2. If the cell has no solid neighbour -> return false immediately ("no support"), no clicks.
3. Keep the existing guards: refuse if the target block intersects the player box; refuse if `!canModify`.
4. `DefendTask`/`MissionTask` core: a placement counts only when `placeBlock` returned true AND the cell is no
   longer air in `bb.world` next tick; otherwise keep the cell and retry (still bounded by the existing attempt /
   timeout limits).
5. **Bridging**: for `Step.Kind.BRIDGE` in `stepToward`: hold wool (`hold("wool")`), sneak on, place the support
   block at (step.x, step.y-1, step.z) against the current floor block, wait for verification, only then take the
   step; after stepping un-sneak. No wool or place refused 3x -> release keys, path=null, why="bridge no wool",
   return false (never step into the void).
6. Tests: extend `FullMatchSim` with a "bridge the gap" scenario: 4-block gap between our island and a platform
   east of our base; start the bot with `Mission.BRIDGE_TO_MID`-like target there; assert: every step onto a
   bridged cell happened only after its support block was solid; if `hold("wool")` fails half-way, the bot stops
   at the edge (position y not below 64, no exception). Add matching `ScenarioSelfTest` checks (S8).

## Rules / finish
- `src/core` stays net.minecraft-free; every existing suite green (`./build-core.sh`, `./verify.sh`,
  `tools/run-full-sim.sh`, `./build.sh` + verify_srg_symbols PASS).
- Update `docs/AUDIT.md` with a "movement & building" section (fixed items + new tests); docs/SIMULATION.md gets
  the bridge scenario.
- Branch `task/t21-move-build`, draft PR, poll GitHub Actions via API (token in `/home/zerops/.gh_token`, never
  print it) until core + behaviour + simulation + mod are green; put run ids + test names in the PR body.
- Commit as `MoHaMeD <macrogemini27@gmail.com>`. Final line: `=== TASK T21 END ===`.
