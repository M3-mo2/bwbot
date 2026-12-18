package com.m3mo2.bwbot.core.model;

import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.core.Walk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What the bot understands about the map, built only from WorldView/entities so it can be tested offline:
 * islands (connected ground), which one is ours, where "mid" is, where emeralds drop, and whether our bed is
 * still there. See docs/AI.md.
 */
public final class WorldModel {
    public static final int MIN_ISLAND_CELLS = 12;

    public final List<Island> islands;
    public final Island base;
    public final Island mid;
    public final List<Island> others;
    public final List<GemSite> gemSites;
    public final List<Vec> enemyBeds;

    private final WorldView world;

    private WorldModel(WorldView world, List<Island> islands, Island base, Island mid, List<Island> others,
                       List<GemSite> gemSites, List<Vec> enemyBeds) {
        this.world = world;
        this.islands = islands;
        this.base = base;
        this.mid = mid;
        this.others = others;
        this.gemSites = gemSites;
        this.enemyBeds = enemyBeds;
    }

    public static WorldModel scan(WorldView world, Vec spawn, List<EntityView> entities, int radius) {
        if (world == null || spawn == null) {
            return new WorldModel(world, Collections.<Island>emptyList(), null, null,
                    Collections.<Island>emptyList(), Collections.<GemSite>emptyList(),
                    Collections.<Vec>emptyList());
        }
        if (entities == null) entities = Collections.emptyList();
        int r = Math.max(1, radius);

        List<Island> islands = findIslands(world, spawn, r);
        Island base = null;
        double bestBase = Double.MAX_VALUE;
        for (Island isl : islands) {
            double d = dist2(isl.centroid, spawn);
            if (isl.contains(spawn)) { base = isl; break; }
            if (d < bestBase) { bestBase = d; base = isl; }
        }
        Island mid = null;
        List<Island> others = new ArrayList<Island>();
        if (base != null) {
            List<Island> rest = new ArrayList<Island>();
            for (Island isl : islands) if (isl != base) rest.add(isl);
            if (!rest.isEmpty()) {
                final Island b = base;
                final double[] centre = bboxCentre(islands);
                Collections.sort(rest, new Comparator<Island>() {
                    @Override public int compare(Island a, Island c) {
                        double da = dist2(a.centroid, b.centroid), dc = dist2(c.centroid, b.centroid);
                        if (Math.abs(da - dc) > 1e-6) return Double.compare(dc, da);   // farthest first
                        if (a.size != c.size) return Integer.compare(c.size, a.size);  // bigger first
                        return Double.compare(dist2(a.centroid, new Vec((int) centre[0], (int) centre[1],
                                (int) centre[2])), dist2(c.centroid, new Vec((int) centre[0], (int) centre[1],
                                (int) centre[2])));
                    }
                });
                mid = rest.remove(0);
                others.addAll(rest);
            }
        }
        List<GemSite> gems = findGemSites(world, spawn, entities, r, islands);
        List<Vec> beds = findEnemyBeds(world, spawn, r, base);
        return new WorldModel(world, Collections.unmodifiableList(islands), base, mid,
                Collections.unmodifiableList(others), Collections.unmodifiableList(gems),
                Collections.unmodifiableList(beds));
    }

    /** Centroid of mid, or null. */
    public Vec midPoint() {
        return mid == null ? null : mid.centroid;
    }

    /** OK if the bed block is still there, GONE if the position is air or a different block, UNKNOWN if no bed. */
    public BedStatus bedStatus(Vec bed) {
        return bedStatus(world, bed);
    }

    public static BedStatus bedStatus(WorldView world, Vec bed) {
        if (bed == null) return BedStatus.UNKNOWN;
        if (world == null) return BedStatus.UNKNOWN;
        String id = world.blockId(bed.x, bed.y, bed.z);
        if (id == null || id.length() == 0 || id.equalsIgnoreCase("air")) return BedStatus.GONE;
        String lower = id.toLowerCase(Locale.ROOT);
        if (lower.contains("bed") && !lower.contains("bedrock")) return BedStatus.OK;
        return BedStatus.GONE;
    }

    // ---------------------------------------------------------------- islands

    private static List<Island> findIslands(WorldView world, Vec spawn, int radius) {
        int sx = spawn.x, sy = spawn.y, sz = spawn.z;
        int minY = sy - 6, maxY = sy + 8;
        Set<Long> seen = new HashSet<Long>();
        List<Island> out = new ArrayList<Island>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius) continue;
                for (int y = minY; y <= maxY; y++) {
                    int x = sx + dx, z = sz + dz;
                    if (seen.contains(key(x, y, z))) continue;
                    if (!Walk.standable(world, x, y, z)) continue;
                    List<Vec> cells = flood(world, x, y, z, seen, sx, sz, radius, minY, maxY);
                    if (cells.size() >= MIN_ISLAND_CELLS) out.add(Island.of(cells));
                }
            }
        }
        return out;
    }

    private static List<Vec> flood(WorldView world, int x0, int y0, int z0, Set<Long> seen,
                                   int sx, int sz, int radius, int minY, int maxY) {
        List<Vec> cells = new ArrayList<Vec>();
        ArrayDeque<int[]> q = new ArrayDeque<int[]>();
        q.add(new int[]{x0, y0, z0});
        seen.add(key(x0, y0, z0));
        int[] dxs = {1, -1, 0, 0};
        int[] dzs = {0, 0, 1, -1};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            cells.add(new Vec(c[0], c[1], c[2]));
            for (int i = 0; i < 4; i++) {
                int nx = c[0] + dxs[i], nz = c[2] + dzs[i];
                if ((nx - sx) * (nx - sx) + (nz - sz) * (nz - sz) > radius * radius) continue;
                for (int dy = 0; dy <= 1; dy++) {
                    int ny = dy == 0 ? c[1] : c[1] + 1;
                    int fall = dy == 0 ? 0 : 0;
                    if (ny < minY || ny > maxY) continue;
                    int fx = nx, fy = ny, fz = nz;
                    if (!Walk.standable(world, fx, fy, fz)) {
                        if (!Walk.standable(world, fx, fy - 1, fz)) continue;   // drop down at most one block
                        fy = fy - 1;
                    }
                    long k = key(fx, fy, fz);
                    if (seen.contains(k)) continue;
                    seen.add(k);
                    q.add(new int[]{fx, fy, fz});
                }
            }
        }
        return cells;
    }

    // ---------------------------------------------------------------- gems

    private static List<GemSite> findGemSites(WorldView world, Vec spawn, List<EntityView> entities, int radius,
                                              List<Island> islands) {
        List<Vec> raw = new ArrayList<Vec>();
        for (EntityView e : entities) {
            if (e == null || !e.isAlive() || e.name() == null) continue;
            if (!e.name().toLowerCase(Locale.ROOT).contains("emerald")) continue;
            Vec p = new Vec((int) Math.floor(e.x()), (int) Math.floor(e.y()), (int) Math.floor(e.z()));
            if (dist2(p, spawn) <= (double) radius * radius) raw.add(p);
        }
        boolean fromBlocks = false;
        if (raw.isEmpty()) {
            fromBlocks = true;
            int sx = spawn.x, sy = spawn.y, sz = spawn.z;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dz * dz > radius * radius) continue;
                    for (int dy = -4; dy <= 6; dy++) {
                        String id = world.blockId(sx + dx, sy + dy, sz + dz);
                        if (id == null) continue;
                        String l = id.toLowerCase(Locale.ROOT);
                        if (l.contains("emerald") || l.contains("beacon")) {
                            raw.add(new Vec(sx + dx, sy + dy, sz + dz));
                        }
                    }
                }
            }
        }
        // greedy cluster within 3 blocks
        List<GemSite> out = new ArrayList<GemSite>();
        List<List<Vec>> clusters = new ArrayList<List<Vec>>();
        for (Vec v : raw) {
            List<Vec> found = null;
            for (List<Vec> c : clusters) {
                if (dist2(c.get(0), v) <= 9.0) { found = c; break; }
            }
            if (found == null) { found = new ArrayList<Vec>(); clusters.add(found); }
            found.add(v);
        }
        for (List<Vec> c : clusters) {
            double x = 0, y = 0, z = 0;
            for (Vec v : c) { x += v.x; y += v.y; z += v.z; }
            Vec pos = new Vec((int) Math.round(x / c.size()), (int) Math.round(y / c.size()),
                    (int) Math.round(z / c.size()));
            double conf = Math.min(1.0, (fromBlocks ? 0.5 : 0.6) + 0.1 * c.size());
            GemSite site = new GemSite(pos, conf);
            for (Island isl : islands) {
                if (Math.abs(isl.centroid.y - pos.y) <= 3 && dist2(isl.centroid, pos) < 200) {
                    site.island = isl;
                    break;
                }
            }
            out.add(site);
        }
        return out;
    }

    // ---------------------------------------------------------------- enemy beds

    private static List<Vec> findEnemyBeds(WorldView world, Vec spawn, int radius, Island base) {
        List<Vec> out = new ArrayList<Vec>();
        int sx = spawn.x, sy = spawn.y, sz = spawn.z;
        int minY = sy - 6, maxY = sy + 8;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius) continue;
                for (int y = minY; y <= maxY; y++) {
                    int x = sx + dx, z = sz + dz;
                    String id = world.blockId(x, y, z);
                    if (id == null) continue;
                    String lower = id.toLowerCase(Locale.ROOT);
                    if (!lower.contains("bed") || lower.contains("bedrock")) continue;
                    Vec bed = new Vec(x, y, z);
                    if (base == null) {
                        if (dist2(bed, spawn) > 9.0) out.add(bed);
                    } else if (!nearIsland(base, bed)) {
                        out.add(bed);
                    }
                }
            }
        }
        return out;
    }

    private static boolean nearIsland(Island island, Vec bed) {
        for (Vec c : island.cells) {
            if (Math.abs(c.y - bed.y) <= 1 && Math.abs(c.x - bed.x) <= 2 && Math.abs(c.z - bed.z) <= 2) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- helpers

    private static double[] bboxCentre(List<Island> islands) {
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE;
        double minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        double y = 0;
        for (Island isl : islands) {
            minX = Math.min(minX, isl.centroid.x); maxX = Math.max(maxX, isl.centroid.x);
            minZ = Math.min(minZ, isl.centroid.z); maxZ = Math.max(maxZ, isl.centroid.z);
            y += isl.centroid.y;
        }
        return new double[]{(minX + maxX) / 2.0, y / Math.max(1, islands.size()), (minZ + maxZ) / 2.0};
    }

    private static double dist2(Vec a, Vec b) {
        double dx = a.x - b.x, dy = a.y - b.y, dz = a.z - b.z;
        return dx * dx + dy * dy + dz * dz;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0xFFFFF) << 40) | ((long) (z & 0xFFFFF) << 20) | (y & 0xFFFFF);
    }
}
