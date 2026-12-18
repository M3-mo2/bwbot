# T05 — Map discovery: find the bed, the generator, the shop, with no map config

## Scope
Package `com.m3mo2.bwbot.discovery`, pure Java over `api.WorldView` + `api.EntityView`. This is what makes "any
server, any map" possible: instead of hand-written coordinates per map, the bot *looks* and builds its own profile.

## Contract
```java
public final class MapDiscovery {
    /** Scans a bounded box around spawn and returns what it found, each with a confidence 0..1. */
    public DiscoveredMap discover(WorldView world, SelfView self, java.util.List<EntityView> entities, int radius);
}
public final class DiscoveredMap {
    public Integer spawnY;
    public Vec bed;            // null when not found
    public double bedConfidence;
    public Vec generator;      // null when not found
    public double generatorConfidence;
    public Vec shopKeeper;     // null when not found
    public double shopConfidence;
    public java.util.List<Vec> woolBlocks;  // blocks whose id contains "wool", for team colour inference
}
```
## Heuristics (document each one in the code, one sentence why)
- **Bed**: block id containing `bed` within `radius` of the bot; nearest first; confidence falls with distance and
  rises when the bed is on the same y-level as spawn. `blockId` is the profile's own string id, so `bed`,
  `minecraft:bed`, `blockBed` all match by substring — case-insensitive.
- **Generator**: the most common "marker" block around a small cluster (spawner/redstone/glass/hay are typical in
  1.8 bedwars maps) — score clusters by (count, distance from spawn, height ≈ spawn height), take the best; if
  nothing scores, fall back to the nearest entity named like a floating item above spawn.
- **Shop keeper**: entity whose name contains `shop`, `merchant`, `villager`, or `npc` (case-insensitive), nearest to
  spawn; else any villager entity > 3 blocks from the bed (the one on your island is usually the shop).
- **Never guess silently**: every "not found" returns null with confidence 0, and the HUD shows
  `discovery: bed=? gen=? shop=?` so the owner sees which one is missing.

## Tests (required, `DiscoverySelfTest.main`)
1. synthetic flat island: a bed at (4,64,4), a villager at (-6,64,0) → bed and shop found, correct coordinates
2. two beds (own + enemy 30 blocks away): the nearer one wins
3. no bed in radius: `bed == null`, `bedConfidence == 0`, no exception
4. a cluster of 40 `wool` blocks → `woolBlocks.size() == 40`, and it does not confuse wool with the bed

## Done means
`./build-core.sh` green including these tests, zero `net.minecraft` imports, branch `task/t05-discovery` pushed with a
draft PR, and the PR body lists each heuristic and the test output.
