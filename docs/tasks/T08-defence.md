# T08 — DefendTask: build the wool ring around the bed and stop

## Scope
`src/core/java/com/m3mo2/bwbot/core/tasks/DefendTask.java` (pure Java) + `TaskFactory` case `DEFEND_BED` → `new
DefendTask()` + one self-test. **Do not edit `McAdapter` or `McActions`** — another task is editing them.

## Ring geometry (from `MapProfile.bed`, the bed block position)
- the 8 horizontal neighbours of the bed block at the bed's y level, ordered so the side named in
  `MapProfile.rushSide` ("north"/"south"/"east"/"west") comes **first**, corners last
- skip a ring cell when: it is not air (`bb.world.isAir == false`), the bot may not modify it
  (`!bb.world.canModify`), or the bot's own feet are in that cell
- before each placement: `bb.actions.hold("wool")` must succeed (else `FAILED("no wool")`), then
  `bb.actions.placeBlock(x,y,z)`; on `false` retry the same cell up to 3 times, then `FAILED("cannot place at x,y,z")`
- done when no cells remain → `DONE`
- hard timeout 200 ticks → `FAILED("defence timeout")`

## Self-test (`DefendTaskSelfTest`, wired into `SelfTest.main`)
1. empty world around the bed → exactly 8 `placeBlock` calls, first one on the rush side, `DONE`
2. one cell already filled → 7 placements, not 8
3. `hold("wool")` false → `FAILED("no wool")` on the first tick
4. the bot standing on a ring cell → that cell is skipped
5. a cell that refuses 3 times → `FAILED` naming the coordinates

## Done means
`./build-core.sh` green with these; `./build.sh` still succeeds; branch `task/t08-defence`; draft PR with output.
