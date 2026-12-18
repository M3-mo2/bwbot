# T02 — Navigation: A* + movement primitives (pure Java, no Minecraft)

## Scope
Package `com.m3mo2.bwbot.nav`, compiled by `./build-core.sh` (Java 8, no Minecraft imports). The bot must be able to
walk from spawn to a generator, to the shop keeper, around the bed, and across a one-block gap **without** a
Minecraft class in sight.

## Contract
```java
public final class Pathfinder {
    public Pathfinder(WorldView world);
    /** Positions in order, starting with the first step (not the origin). Empty when unreachable. */
    public java.util.List<Step> plan(int sx, int sy, int sz, int tx, int ty, int tz, int maxNodes);
}
public final class Step {
    public enum Kind { WALK, JUMP_UP, DROP, BRIDGE }
    public final Kind kind; public final int x, y, z;
}
```
Rules:
- grid movement: 4 directions; a step is legal when the destination floor is solid, the destination and the block
  above it are air, and (for `JUMP_UP`) the destination is exactly +1 y with a free block above.
- `DROP` allowed up to 3 blocks down (bedwars islands); never more.
- `BRIDGE` is emitted for a gap of exactly 1 block when the bot has a block (`boolean hasBlocks` in the constructor)
  and the destination floor is solid at the same y; **never bridge into the void**.
- A*: 8-connected? No — 4-connected, Manhattan heuristic, `maxNodes` hard cap (default 8000), returns empty instead
  of throwing when the cap is hit.
- Deterministic: same inputs → same path (tests depend on it).

## Tests (required, in `src/core/java/.../nav/NavSelfTest.java`, run by a `main`)
1. flat 16×16 room: straight 10-block path, all `WALK`, length 10
2. wall with a one-block doorway: path goes through the door, not around forever
3. one-block step up: contains exactly one `JUMP_UP`
4. 1-wide gap with blocks in hand: contains exactly one `BRIDGE`; with `hasBlocks=false` the plan is empty
5. gap of 2: empty plan (never jump a 2-block gap)
6. unreachable target behind a full wall: empty plan, no exception, and it stops at `maxNodes`
7. a 3-block drop is taken, a 4-block drop is not

## Done means
`./build-core.sh` prints `ALL CHECKS PASSED` including these, the code has no `net.minecraft` import at all
(`grep -rn "net.minecraft" src/core/java` is empty), and the branch `task/t02-navigation` is pushed with a draft PR.
