# T06 — Wire discovery into the adapter + GatherTask (walk to generator, pick loot, come back)

## Scope
Two things, in this order:

### 1. Adapter uses discovery (file: `src/main/java/com/m3mo2/bwbot/mc/McAdapter.java`)
- On the first tick after the bot is enabled (and again at most every 100 ticks while it stays enabled), run
  `discovery.MapDiscovery.discover(worldView, selfView, enemies, 40)` and log **one** line:
  `[bwbot] discovery bed=<x,y,z|?> gen=<x,y,z|?> shop=<x,y,z|?> conf=<bed>/<gen>/<shop>`.
- Build the `Blackboard`'s `MapProfile` from what was found (spawn = player position at enable time). If the bed or
  the generator is missing, keep the bot disabled, show `discovery: bed=? gen=?` on the HUD, and log why. **Never
  walk to a null target.**
- Put the discovered `DiscoveredMap` on the blackboard (add fields to `Blackboard`: `MapDiscovery` results as plain
  `Vec`/bounds — `Blackboard` may not import the `discovery` package if that introduces a cycle; expose
  `Vec bed, Vec generator, Vec shop` in `api`/`core`).

### 2. `core/tasks/GatherTask` (pure Java, in `src/core/java/com/m3mo2/bwbot/core/tasks/GatherTask.java`)
Contract: `new GatherTask(int targetIron)`; `tick(bb)`:
- if `bb.iron() >= targetIron` → `DONE`
- else if not at the generator (distance > 2.5 blocks) → `bb.actions.stepToward(gen.x, gen.y, gen.z)`
- else face the generator centre and wait; the loot is picked up by standing on it (the server does the pickup), so
  the task's only job is to be there and stay put.
- if 400 ticks pass with zero iron gained → `FAILED("no iron at generator after 400 ticks")`

`TaskFactory`: `GATHER` → `new GatherTask(12)`. Delete `IdleTask` for `GATHER`.

## Done means
- `./build-core.sh`: add `GatherTaskSelfTest` (fake clock/world/actions/inventory): (a) walks to the generator when
  far (stepToward called with the generator's coordinates), (b) returns `DONE` once 12 iron are in the inventory,
  (c) returns `FAILED` after 400 ticks without iron. All three PASS on a green build.
- `./build.sh` succeeds and `verify_srg_symbols.py` passes (adapter touched → MC symbols must be right).
- Draft PR `task/t06-gather` with both outputs pasted.
