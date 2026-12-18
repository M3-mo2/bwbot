# Plan

## Milestones

| # | Milestone | Deliverable | Verified by |
|---|---|---|---|
| **M0** | toolchain | `tools/fetch-toolchain-1.8.sh` builds mapped 1.8 jars + maps; a hello-world mod compiles, reobfs, and passes `verify_srg_symbols.py` against `deobf18.srg` | build log + jar symbol check |
| **M1** | core skeleton | `core/` loop + blackboard + planner + task API, `./build-core.sh` self-test green | self-test output |
| **M2** | world model | `McWorldView` (blocks around the bot, entities, inventory), `MapProfile` for the owner's map | HUD shows live counts for 60 s |
| **M3** | movement | A* + movement primitives; walk to a coordinate, jump, bridge one block, never fall | scripted walk on the owner's map |
| **M4** | gather + bank | generator detection, timed pickup, banking | 12 iron in inventory within 60 s |
| **M5** | shop | NPC interaction, GUI slot selection by item name, purchase, close | buys wool, inventory count +16 |
| **M6** | defence | ring builder with reach/visibility validation | bed ring completed, no floating blocks |
| **M7** | combat + soak | engage/flee rules, humaniser, 30-minute soak | soak log, no kick |

## Task board

Tasks are dispatched one module at a time; each task has a `TASK.md` in the repo with its scope, its interface, and
what "done" means. A task is closed only when its verification ran and its evidence is pasted in the PR.

| Task | Scope | Depends on | Status |
|---|---|---|---|
| `T00` | toolchain for 1.8 + Forge 11.14.4.1563 + hello18 proof | — | **done** (CI `mod` job green, run 50337679242) |
| `T01` | core loop, blackboard, planner, task API (pure Java) | — | **done** (`build-core.sh` ALL CHECKS PASSED) |
| `T02` | A* + movement primitives (pure Java, grid-level) | T01 | **done** (8 nav checks, no net.minecraft) |
| `T05` | `MapDiscovery`: bed / generator / shop with confidence | T01 | **done** (11 discovery checks) |
| `T03` | Forge entry, `McWorldView` + `McInventory` adapter, HUD skeleton | T00, T01 | next |
| `T04` | `McActions`: keys/aim/place/break/attack/GUI-click as real input | T00, T03 | next |
| `T06` | gather + bank tasks | T01, T03, T04, T05 | queued |
| `T07` | shop task + purchase planner | T06 | queued |
| `T08` | defence ring task | T07 | queued |
| `T09` | combat + humaniser | T04 | queued |
| `T10` | keybind R (toggle), `/bw` command, config, HUD state | T01 | queued |
| `T11` | soak harness + trace review on a server | all | queued |

Note: `T05` was written as the *generic* discovery task (no map profile), because the owner wants the mod to work on
any server and any map with a single keypress — a hand-written map file is a fallback, not the plan.

## Non-goals for v1

- Hypixel/anti-cheat-evasion beyond what a human does (no packet fabrication, no reach beyond vanilla).
- Multi-account coordination.
- Buying from mid-loot chests, potions, or any economy the map profile does not declare.
- Server-side plugin: this is a client mod. A server that wants bot players should run a real bot, not this.
