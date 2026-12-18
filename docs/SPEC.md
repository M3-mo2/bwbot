# Behaviour spec — what "plays like a person" means

Every number below is a **profile default**, not a law: they live in the map/economy JSON so a different server is a
config change. The *rules* are the contract.

## 1. Priorities (highest wins, evaluated every 4 ticks)

| # | Condition | Goal |
|---|---|---|
| 0 | kill switch pressed | `STOP` — release every key, no clicks, log once |
| 1 | health ≤ 6 hp **or** ≥ 2 enemies within 6 blocks and no bed | `FLEE` → spawn, then `DEFEND` |
| 2 | bed is exposed (a face is air *and* an enemy is within 24 blocks) | `DEFEND_BED` |
| 3 | team generator has ≥ 1 iron uncollected and inventory has space | `GATHER` |
| 4 | inventory can afford a planned purchase | `BUY` |
| 5 | bed layer < planned layers and inventory has blocks | `BUILD_DEFENCE` |
| 6 | enemy visible, reachable, and `hp_self - hp_enemy ≥ 4` | `FIGHT` |
| 7 | otherwise | `IDLE_AT_BASE` (never stand in the open) |

Rules that are not negotiable:

- **Never** chase an enemy more than 16 blocks from the bed while the bed has fewer than 2 layers.
- **Never** buy while an enemy is within 10 blocks.
- **Never** bridge without a block in hand; if the hand is empty, `GATHER` instead of walking into the void.
- **Always** bank before spending: a purchase is one trip (bank → shop → base), not a lap of the map.

## 2. Economy

Generator timers are read from the world, never assumed (a drop counter on the generator entity/block):

| Resource | Default rate | Use |
|---|---|---|
| iron | 1 / 30 ticks per generator | wool, stone, tools |
| gold | 1 / 90 ticks | sword, armour, tnt |
| diamond/emerald | map-dependent | ignored in v1 unless the profile enables them |

Purchase order for v1 (catalog, first affordable first):

1. **wool ×16** (4 iron) — defence and bridging
2. **stone sword** (10 iron) — only if none in inventory
3. **wood/chain armour** if the profile says the server sells it
4. **gold apple** (3 gold) — kept, never eaten above 14 hp
5. **tnt** only if the map profile enables it and the bot is not defending

Banking rule: the bot keeps **12 iron** on hand (enough to re-wool a bed that just lost a layer) and spends the rest.

## 3. Bed defence pattern

`BUILD_DEFENCE` places, in this order, and only on the bed's exposed faces:

1. ring of wool around the bed at foot level (8 blocks), skipping the face the bot stands on
2. second ring one block out, corners last
3. a 2-block-high wall on the side facing mid (the likely rush direction from the map profile)
4. **stop** the moment the bed is covered on all reachable faces — extra blocks are a waste and a signal

Each placement is validated before it happens: block is air, the bot can see it (`canEntityModifyAt`), and the bot is
not standing in the space it is about to fill.

## 4. Combat

- Engage only if: enemy within `reach + 0.5`, self hp > enemy hp + 4, and the bot has a sword.
- Rotate at most **18°/tick** toward the target, with a 2° dead zone; no snapping, no 180° flicks.
- Attack rate: 1 hit / 12 ticks (a human at ~5 cps), with ±2 tick jitter.
- Strafe: alternate A/D every 8–14 ticks while within 3 blocks; sprint-jump only when closing distance > 4 blocks.
- Disengage after 40 ticks without a hit landed, or on hp ≤ 8 — flee, do not trade.

## 5. Humaniser (this is what keeps the account alive)

| Signal | Human range | Bot must |
|---|---|---|
| aim step | 8–22°/tick | smooth toward target, never instant |
| reaction to a new enemy | 120–260 ms | wait a random delay before the first hit |
| path deviation | 0.15–0.4 blocks | jitter the walk target, not the path |
| idle pause | 0.3–1.5 s | occasional pause before a purchase or a placement |
| keyboard | variable hold | never hold a key for an exact multiple of the tick count |

A run is **rejected** if any of these are violated: aim > 25°/tick, hit interval < 10 ticks, a straight-line walk
longer than 40 blocks with zero deviation, or 3 purchases in one tick.

## 6. Failure handling

- Every task returns `FAILED(reason)`; the planner escalates: retry once → pick an alternative task → `IDLE_AT_BASE`
  with an error line on the HUD. A failed task never leaves a key held.
- Unknown state (no map profile, no bed found, no path) → `STOP` after 40 ticks and one chat line: the bot says what
  it could not find rather than walking into a wall forever.
- The bot never fights the anti-cheat: it respects reach, it does not fly, it does not hit through walls, and it
  stops if the server teleports it (position delta > 4 blocks in one tick = a rubber-band, re-plan from scratch).

## 7. Acceptance (v1 is done when)

1. From spawn, on the owner's map, with no input: iron is collected until the bot can buy wool, it buys wool, and the
   bed ends up with a full first ring — within 90 seconds.
2. Fed a scripted enemy (a second client) it fights when ahead, flees when behind, and never holds a key after dying.
3. A 30-minute soak: no disconnect, no "flying", no anti-cheat kick, HUD trace shows every transition.
