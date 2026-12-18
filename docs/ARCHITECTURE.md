# Architecture

## The one rule

**The brain never touches Minecraft.** Every decision is made in `core/` against plain interfaces (`api/`); a thin
adapter (`mc/`) is the only code that knows about `Minecraft`, `World`, `EntityPlayer` or packets. That buys three
things: the whole bot can be unit-tested headless in milliseconds, a game-version bump only touches the adapter, and
a bug is either "wrong decision" (core test) or "wrong wiring" (adapter) — never both at once.

```
            ┌──────────────────────── core/ (pure Java 8, no MC imports) ───────────────────────┐
            │  BotLoop  →  Blackboard  →  Planner (HTN)  →  TaskQueue  →  Tasks                  │
            │      ↑            ↑              ↑                                   ↓             │
            │   Clock        WorldView/InventoryView (api)                    Actions (api)     │
            └───────┬──────────────────────────────────────────────────────────────┬─────────────┘
                    │ implemented by                                               │ implemented by
            ┌───────┴───────────────────────── mc/ (Forge 1.8 only) ──────────────┴─────────────┐
            │  McWorldView  McInventory  McActions (input injection / GUI clicks)  McNavigator     │
            │  HUD renderer, keybinds, config, chat commands                                      │
            └─────────────────────────────────────────────────────────────────────────────────────┘
```

## Modules

| Module | Responsibility | Depends on |
|---|---|---|
| `core/loop` | one decision per tick, fixed priorities, budgets, kill switch | `api` |
| `core/blackboard` | the single mutable snapshot the planner reads (self, world, inventory, economy, threats, goals) | `api` |
| `core/planner` | HTN: decompose the active goal into tasks (`GatherIron` → `WalkTo(gen)` → `WaitForDrop` → `Pickup`) | blackboard |
| `core/tasks` | the leaf behaviours; each returns `RUNNING / DONE / FAILED(reason)` and must be resumable | `api` |
| `nav/` | A* over a block grid + movement primitives (walk, jump, bridge, ladder, parkour) | `api.WorldView` |
| `econ/` | generator timers, inventory value, what to buy next, when to bank | blackboard |
| `human/` | aim smoothing, reaction delay, path jitter, pauses — the difference between "bot" and "ban" | `api` |
| `map/` | `MapProfile`: island anchors, generator spots, shop NPC, bed position, spawn — data, not code | — |
| `mc/` | everything that names a Minecraft class | Forge/MC |
| `ui/` | HUD (state machine, current task, timer), keybinds, config, `/bw` command | `core` |

## Tick budget

The game calls the client tick 20×/s. The bot gets **at most 8 ms** of it:

| Work | Budget | When |
|---|---|---|
| world snapshot refresh (block slices near the bot, entities, inventory) | 3 ms | every tick, incremental (dirty chunks only) |
| planner step (re-plan only if the goal changed or the task failed) | 2 ms | every 4th tick |
| A* slice (search is resumable, 8 000 nodes per slice) | 2 ms | only while a path is being computed |
| humaniser / aim / movement output | 1 ms | every tick |

Nothing blocks: a path search that cannot finish in its slice is resumed next tick, and the bot keeps walking the
current leg. All timers are in **ticks**, not wall clock, because the client tick is what the game and the server
both agree on.

## Extension points

- **New behaviour** = one `Task` class + one line in the planner's method table.
- **New map** = one JSON in `maps/`; no code.
- **New game version** = another `mc/` adapter; `core/` is untouched.
- **New economy** (different server, different prices) = `catalog.json` (item → price, priority) per map profile.

## Verification

| Level | What it proves | How |
|---|---|---|
| core unit tests | decisions, economy math, planner ordering, A* on a fixed grid | `./build-core.sh` (no game) |
| adapter smoke | the wiring finds a world, an inventory, a generator | headless client boot |
| scenario replay | "starts at spawn → has 12 iron → buys wool → bed has 2 layers" | recorded trace fed to the fake world |
| live soak | 30 minutes on the owner's server, HUD trace reviewed | manual, with logs |

The rule from PreSight holds: **a feature that cannot be observed is not finished.** Every task transition logs one
line, and the HUD shows the active goal, the current task and the tick it started.
