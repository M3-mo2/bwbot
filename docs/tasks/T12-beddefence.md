# T12 — Defend the bed for real (2-block bed, place from a safe spot)

`goal=DEFEND/BUILD_DEFENCE` must result in wool blocks around the actual bed.

## Requirements
1. **Bed footprint**: in 1.8 a bed is 2 blocks. `DefendTask` (core) must cover BOTH cells: take `bb.bed` and check
   its 4 horizontal neighbours with `bb.world.blockId(x,y,z)` — any neighbour whose id contains "bed" is the
   second half. Build the ring as the 10 outer cells around the union of the two cells (deduplicated, ordered
   starting on `rushSide`). Keep the old 8-cell behaviour when only one bed cell is known (tests).
2. **Reach**: before placing at cell c, the bot must be within 4.0 blocks (already added) AND must not be standing
   in c nor in the cell it would place into (`self feet == c` → skip). If `Walk.near(world, c, 2)` is null → skip.
3. **Order**: nearest cell first (so it doesn't cross the bed and fall), then away.
4. **Never place in a cell that already has a block** (id not "air") — treat as filled, skip.
5. **Do not walk off**: `stepToward` in the core tasks only receives `Walk.near` results; ensure a cell is only
   used when `!world.isAir(x, y-1, z)` (support below) — `Walk.standable` already guarantees that.
6. Tests: 2-cell bed gives 10 cells; blocks filled → skipped; stand cell skipped; reach check adds stepToward for a
   far cell; `no wool` failure; 3 refusals failure. Keep `./build-core.sh` green, `src/core` free of net.minecraft.
7. `./build.sh` OK + `verify_srg_symbols.py` PASS. Branch `task/t12-bed`, draft PR with evidence,
   commit `MoHaMeD <macrogemini27@gmail.com>`. End with `=== TASK T12 END ===`.
