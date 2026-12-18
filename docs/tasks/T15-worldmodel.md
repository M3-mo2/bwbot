# T15 — WorldModel: islands, mid, emerald sites, bed status (pure core)

Implement `com.m3mo2.bwbot.core.model.WorldModel` in `src/core` (no net.minecraft imports) according to
`docs/AI.md` section 1.

## API (keep it small and testable)
```java
public final class Island { Vec centroid; int size; int minY, maxY; List<Vec> cells; ... }
public final class GemSite { Vec pos; double confidence; Island island; }
public final class WorldModel {
    List<Island> islands; Island base; Island mid; List<Island> others;
    List<GemSite> gemSites;
    public static WorldModel scan(WorldView world, Vec spawn, List<EntityView> entities, int radius);
    public Vec midPoint();          // null when mid is unknown
}
```
- Flood fill of standable cells (`Walk.standable`) inside the horizontal radius, 4-neighbour, plus vertical
  tolerance of ±1 block for slabs/stairs. Components smaller than 12 cells are ignored (pillars, grass).
- `base` = island containing spawn (or centroid nearest spawn). `mid` = island with the largest centroid distance
  from base when at least 2 islands exist; ties -> larger size, then closer to the bounding-box centre of all
  islands. `others` = the rest sorted by distance from base.
- `gemSites`: cluster entities whose name (lowercased) contains "emerald" within 3 blocks (entity must be alive and
  within radius); fallback: marker blocks whose id contains "emerald" or "beacon". Confidence 0..1 by cluster size.
- `bedStatus(Vec bed): enum OK/GONE/UNKNOWN` — `OK` if `world.blockId == bed`-like still present (id contains
  "bed"), `GONE` if that position is air or a different block, `UNKNOWN` if bed == null.

## Tests (`src/core/.../selftest/WorldModelSelfTest.java`, wired into build-core.sh)
1. A synthetic world with base island (20x20), mid island 40 blocks east (10x10), and two emerald entities above
   mid -> `mid` centroid within 2 of mid centre, `gemSites.size() == 2`, `others` empty.
2. No second island -> `mid == null`, `gemSites` empty, no exception.
3. Emerald marker block fallback -> one site.
4. `bedStatus`: block present -> OK; replaced with air -> GONE; null -> UNKNOWN.
5. A 5-cell pillar is not an island.

`./build-core.sh` green; `./build.sh` passes with verify_srg_symbols PASS; branch `task/t15-model`; draft PR;
commit as `MoHaMeD <macrogemini27@gmail.com>`; end with `=== TASK T15 END ===`.
