# BW-Bot AI: world model, arbiter, missions

The bot must look like a player deciding, not like a script running a fixed list. Three layers, all pure Java in
`src/core` so every rule is testable without Minecraft:

```
        perceptions            decisions                  actions
  WorldView / entities  ->  WorldModel + Blackboard  ->  Arbiter (utilities)  ->  Missions / Tasks  ->  Actions
                                (map analysis)             (priority)             (skills)
```

## 1. WorldModel (what the bot understands)
- `islands`: flood fill of standable cells (air with solid below) inside a radius around the bot, grouped into
  connected components with centroid, size, vertical span and the set of block names in it.
  - `base` = the component containing spawn.
  - `mid` = the component whose centroid is farthest from base (ties: bigger component, closer to the bounding-box
    centre of all islands). If no second component exists within the scan radius, `mid = null`.
  - `enemies`: components other than base/mid, sorted by distance from base.
- `gemSites`: emerald generator sites = (a) entities whose name contains "emerald", clustered within 3 blocks;
  (b) fallback marker blocks whose id contains "emerald" (or "beacon") clustered the same way. Each site carries
  a confidence and its island.
- `bedStatus`: `OK` (our bed block exists and is not destroyed), `GONE` (the bed block we recorded is now air or a
  different block), `UNKNOWN`. Recomputed on every discovery / every 20 ticks.
- `userBed`: enemy bed candidates (bed blocks not in base) — used to rush.

## 2. Arbiter (how it chooses, not a fixed if-ladder)
Every candidate goal has a `score(bb)` in 0..100. The arbiter returns the highest score above a floor; ties go to
the earlier enum order. Surfaces:
- **Vital** (always first): STOP if disabled; FLEE if hp <= 6 (score 1000); FIGHT enemy within 12 of OUR bed if we
  can win, else DEFEND_BED (score 900) — this is the "drop everything and kill him" rule.
- **Bed policy**: if `bedStatus == GONE`, `DEFEND_BED` and `BUILD_DEFENCE` score 0 (no bed to defend) and the
  priority shifts to `BUY` (sword) then `RUSH_BED` (attack the enemy bed) / `FIGHT`.
- **Mission** (user or default): if an explicit mission is active its goal gets +500 so it runs unless a Vital or
  bed-threat rule beats it (safety always wins, except a mission flagged `suicidal` which is not used).
- **Default ladder** (scores): FLEE 1000 > bed threat 900 > FIGHT winnable 600 > BUY affordable&known 500 >
  BUILD_DEFENCE wool>=16 400 > COLLECT_EMERALD if gemSites known and iron>=12 350 > GATHER 300 (generator known)
  > IDLE 0.
- Suppression: a goal that failed 3x is suppressed for 200 ticks and scores 0 (existing BotLoop logic).

## 3. Missions (user-directed skills)
`/bw mission <name> [args]` sets `bb.mission`:
- `auto` (default): the arbiter above.
- `bridge-to-mid`: build a wool bridge from the bot's island to `model.mid` (path with `Step.Kind.BRIDGE`,
  sneaking while placing, one block under the next step, abort if wool runs out).
- `get-emerald`: walk to the nearest `gemSites` entry, wait for the drop, pick it up.
- `defend` / `rush` / `gather`: bias the arbiter (same scoring, +500).
- `off`: clear.
Missions live in the core (`Mission` enum + `MissionTask`), the command layer only parses text.

## 4. Tasks this unlocks (order)
1. T15 `WorldModel` (islands, mid, gemSites, bedStatus) + tests on synthetic worlds.
2. T16 Arbiter (utility scoring + bed-gone policy) replacing the if-ladder in `Planner`, all old checks kept.
3. T17 Missions + `/bw mission` + `BridgeTask` + nav BRIDGE step support.
4. T18 Emerald collection task + mid island combat.
5. T19 Simulation extended: 4 islands, mid with emeralds, bed broken mid-match -> bot stops defending and rushes.
