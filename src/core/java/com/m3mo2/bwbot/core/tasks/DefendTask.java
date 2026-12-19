package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskState;
import com.m3mo2.bwbot.core.Walk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Builds the wool ring around the bed: 8 cells for a one-block bed, 10 cells around the union of the two cells of a
 * 1.8 bed. Cells that are already filled, unmodifiable, occupied by the bot's own feet, or have no standable spot
 * nearby are skipped; the nearest cell is placed first so the bot does not cross the bed and fall.
 */
public final class DefendTask implements Task {
    private static final int MAX_PLACE_ATTEMPTS = 3;
    private static final int TIMEOUT_TICKS = 600;

    private List<int[]> cells;
    private int[] target;
    private int attempts;
    private int ticks;
    private String failure;
    private boolean awaitingVerify;
    private boolean targetAimed;

    @Override public String id() { return "defend"; }

    @Override public TaskState tick(Blackboard bb) {
        ticks++;
        if (ticks >= TIMEOUT_TICKS) {
            failure = "defence timeout";
            return TaskState.FAILED;
        }

        if (cells == null) {
            MapProfile map = bb.map;
            Vec bed = bb.bed != null ? bb.bed : (map == null ? null : map.bed);
            if (bed == null) {
                failure = "no bed";
                return TaskState.FAILED;
            }
            Vec second = secondBedCell(bed, bb.world);
            cells = second == null
                    ? ring(bed, map == null ? null : map.rushSide)
                    : ring(bed, second, map == null ? null : map.rushSide);
            target = null;
            attempts = 0;
        }

        int botX = (int) Math.floor(bb.self.x());
        int botY = (int) Math.floor(bb.self.y());
        int botZ = (int) Math.floor(bb.self.z());

        while (true) {
            if (target == null) {
                if (cells.isEmpty()) return TaskState.DONE;
                target = nearest(cells, bb.self.x(), bb.self.y(), bb.self.z());
                attempts = 0;
                awaitingVerify = false;
                targetAimed = false;
            }
            int[] c = target;
            if (awaitingVerify) {
                awaitingVerify = false;
                if (!bb.world.isAir(c[0], c[1], c[2])) {
                    cells.remove(c);
                    target = null;
                    attempts = 0;
                    targetAimed = false;
                    if (cells.isEmpty()) return TaskState.DONE;
                    return TaskState.RUNNING;
                }
                attempts++;
                if (attempts >= MAX_PLACE_ATTEMPTS) {
                    failure = "cannot place at " + c[0] + "," + c[1] + "," + c[2];
                    return TaskState.FAILED;
                }
                return TaskState.RUNNING;
            }
            String id = bb.world.blockId(c[0], c[1], c[2]);
            boolean filled = !bb.world.isAir(c[0], c[1], c[2])
                    || (id != null && !"air".equalsIgnoreCase(id));
            boolean stoodOn = botX == c[0] && botY == c[1] && botZ == c[2];
            if (filled || !bb.world.canModify(c[0], c[1], c[2])) {
                cells.remove(c);
                target = null;
                targetAimed = false;
                continue;
            }
            // A block cannot be placed inside the player: if this cell overlaps our own body, step to a cell
            // that is NOT part of the ring instead of failing the placement (and never try the click).
            if (stoodOn || occupiesBody(bb, c)) {
                if (cells.size() == 1 && (stoodOn || occupiesBody(bb, c))) {
                    // standing on the very last cell: step off the bed area, then place it
                }
                Vec away = standFor(bb, c, cells);
                if (away != null) bb.actions.stepToward(away.x, away.y, away.z);
                return TaskState.RUNNING;
            }

            Vec stand = standFor(bb, c, cells);
            if (stand == null) {
                cells.remove(c);
                target = null;
                targetAimed = false;
                continue;
            }

            double reach = Math.sqrt(
                    (c[0] + 0.5 - bb.self.x()) * (c[0] + 0.5 - bb.self.x())
                    + (c[1] + 0.5 - bb.self.y() - 1.0) * (c[1] + 0.5 - bb.self.y() - 1.0)
                    + (c[2] + 0.5 - bb.self.z()) * (c[2] + 0.5 - bb.self.z()));
            if (reach > 4.0) {
                bb.actions.stepToward(stand.x, stand.y, stand.z);
                return TaskState.RUNNING;
            }
            if (!bb.actions.hold("wool")) {
                failure = "no wool";
                return TaskState.FAILED;
            }
            // Turning the camera is not a refused placement: keep aiming at the same target face until the
            // crosshair is on it, otherwise 3 ticks of turning looked like 3 failures.
            if (!targetAimed) {
                double[] face = preferredFace(bb.world, c[0], c[1], c[2]);
                if (face != null && !bb.actions.aimedAt(face[0], face[1], face[2])) {
                    bb.actions.aimAt(face[0], face[1], face[2]);
                    return TaskState.RUNNING;
                }
                targetAimed = true;
            }
            if (bb.actions.placeBlock(c[0], c[1], c[2])) {
                // Count the placement only after the world shows the cell filled on the next tick.
                awaitingVerify = true;
                return TaskState.RUNNING;
            }
            attempts++;
            if (attempts >= MAX_PLACE_ATTEMPTS) {
                failure = "cannot place at " + c[0] + "," + c[1] + "," + c[2];
                return TaskState.FAILED;
            }
            return TaskState.RUNNING;
        }
    }


    /** Preferred support face centre: DOWN, then sides, then UP (same order as McActions.placeBlock). */
    private static double[] preferredFace(WorldView world, int x, int y, int z) {
        int[][] offsets = {{0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};
        for (int i = 0; i < offsets.length; i++) {
            int sx = x + offsets[i][0];
            int sy = y + offsets[i][1];
            int sz = z + offsets[i][2];
            String id = world.blockId(sx, sy, sz);
            boolean nonAir = !world.isAir(sx, sy, sz)
                    && id != null && id.length() > 0 && !"air".equalsIgnoreCase(id);
            if (!world.isSolid(sx, sy, sz) && !nonAir) continue;
            double fx = sx + 0.5D + (x > sx ? 0.5D : (x < sx ? -0.5D : 0.0D));
            double fy = sy + 0.5D + (y > sy ? 0.5D : (y < sy ? -0.5D : 0.0D));
            double fz = sz + 0.5D + (z > sz ? 0.5D : (z < sz ? -0.5D : 0.0D));
            return new double[] { fx, fy, fz };
        }
        return null;
    }

    /** True when a block placed at c would intersect the player's own bounding box (feet to head). */
    static boolean occupiesBody(Blackboard bb, int[] c) {
        double px = bb.self.x(), py = bb.self.y(), pz = bb.self.z();
        double minX = c[0], maxX = c[0] + 1.0, minZ = c[2], maxZ = c[2] + 1.0;
        double minY = c[1], maxY = c[1] + 1.0;
        double half = 0.35;
        boolean overlapX = px + half > minX && px - half < maxX;
        boolean overlapZ = pz + half > minZ && pz - half < maxZ;
        boolean overlapY = py + 1.8 > minY && py < maxY;
        return overlapX && overlapZ && overlapY;
    }

    /**
     * A clean spot to stand in order to place cell c: standable, NOT part of the ring (so the bot never walls
     * itself in), not overlapping c, nearest to the bot and within reach (<= 4 blocks) of c.
     */
    private static Vec standFor(Blackboard bb, int[] c, java.util.List<int[]> ringCells) {
        java.util.Set<String> blocked = new java.util.HashSet<String>();
        for (int i = 0; i < ringCells.size(); i++) {
            int[] r = ringCells.get(i);
            blocked.add(r[0] + "," + r[1] + "," + r[2]);
        }
        blocked.add(c[0] + "," + c[1] + "," + c[2]);
        Vec best = null;
        double bestD = Double.MAX_VALUE;
        for (int r = 1; r <= 3; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    for (int dy = 0; dy >= -1; dy--) {
                        int x = c[0] + dx, y = c[1] + dy, z = c[2] + dz;
                        if (blocked.contains(x + "," + y + "," + z)) continue;
                        if (!Walk.standable(bb.world, x, y, z)) continue;
                        double dc = Math.sqrt((x - c[0]) * (double) (x - c[0]) + (z - c[2]) * (double) (z - c[2]));
                        if (dc > 4.0) continue;
                        double db = Math.pow(x + 0.5 - bb.self.x(), 2) + Math.pow(y - bb.self.y(), 2)
                                + Math.pow(z + 0.5 - bb.self.z(), 2);
                        if (db < bestD) {
                            bestD = db;
                            best = new Vec(x, y, z);
                        }
                    }
                }
            }
        }
        return best;
    }

    /** Finds the second half of a 1.8 bed by checking the four horizontal neighbours for a "bed" block id. */
    public static Vec secondBedCell(Vec bed, WorldView world) {
        if (bed == null || world == null) return null;
        int[][] offsets = {{0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}};
        for (int i = 0; i < offsets.length; i++) {
            int x = bed.x + offsets[i][0];
            int y = bed.y + offsets[i][1];
            int z = bed.z + offsets[i][2];
            String id = world.blockId(x, y, z);
            if (id != null && id.toLowerCase(Locale.ROOT).contains("bed")) {
                return new Vec(x, y, z);
            }
        }
        return null;
    }

    private static int[] nearest(List<int[]> cells, double x, double y, double z) {
        int[] best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < cells.size(); i++) {
            int[] c = cells.get(i);
            double dx = c[0] + 0.5 - x;
            double dy = c[1] + 0.5 - y;
            double dz = c[2] + 0.5 - z;
            double d = dx * dx + dy * dy + dz * dz;
            if (d < bestDistance) {
                bestDistance = d;
                best = c;
            }
        }
        return best;
    }

    public static List<int[]> ring(Vec bed, String rushSide) {
        return ring(bed, null, rushSide);
    }

    public static List<int[]> ring(Vec bed, Vec second, String rushSide) {
        if (second == null || (bed.x == second.x && bed.y == second.y && bed.z == second.z)) {
            return singleRing(bed, rushSide);
        }

        String bedA = key(bed);
        String bedB = key(second);
        Set<String> seen = new HashSet<String>();
        seen.add(bedA);
        seen.add(bedB);
        List<int[]> result = new ArrayList<int[]>();
        addNeighbours(result, seen, bed);
        addNeighbours(result, seen, second);

        final int dirX;
        final int dirZ;
        String side = rushSide == null ? "" : rushSide.toLowerCase(Locale.ROOT);
        if ("south".equals(side)) { dirX = 0; dirZ = 1; }
        else if ("east".equals(side)) { dirX = 1; dirZ = 0; }
        else if ("west".equals(side)) { dirX = -1; dirZ = 0; }
        else { dirX = 0; dirZ = -1; }

        final Vec primary = bed;
        Collections.sort(result, new Comparator<int[]>() {
            @Override public int compare(int[] a, int[] b) {
                int depthA = (a[0] - primary.x) * dirX + (a[2] - primary.z) * dirZ;
                int depthB = (b[0] - primary.x) * dirX + (b[2] - primary.z) * dirZ;
                if (depthA != depthB) return depthB - depthA;
                int distA = Math.abs(a[0] - primary.x) + Math.abs(a[2] - primary.z);
                int distB = Math.abs(b[0] - primary.x) + Math.abs(b[2] - primary.z);
                if (distA != distB) return distA - distB;
                if (a[0] != b[0]) return a[0] - b[0];
                return a[2] - b[2];
            }
        });
        return result;
    }

    private static void addNeighbours(List<int[]> result, Set<String> seen, Vec bed) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                int x = bed.x + dx;
                int y = bed.y;
                int z = bed.z + dz;
                String k = x + "," + y + "," + z;
                if (seen.add(k)) result.add(new int[] { x, y, z });
            }
        }
    }

    private static String key(Vec v) {
        return v.x + "," + v.y + "," + v.z;
    }

    private static List<int[]> singleRing(Vec bed, String rushSide) {
        List<int[]> sides = new ArrayList<int[]>();
        List<int[]> corners = new ArrayList<int[]>();
        sides.add(new int[] { bed.x, bed.y, bed.z - 1 });
        sides.add(new int[] { bed.x, bed.y, bed.z + 1 });
        sides.add(new int[] { bed.x + 1, bed.y, bed.z });
        sides.add(new int[] { bed.x - 1, bed.y, bed.z });
        corners.add(new int[] { bed.x - 1, bed.y, bed.z - 1 });
        corners.add(new int[] { bed.x + 1, bed.y, bed.z - 1 });
        corners.add(new int[] { bed.x + 1, bed.y, bed.z + 1 });
        corners.add(new int[] { bed.x - 1, bed.y, bed.z + 1 });

        String side = rushSide == null ? "" : rushSide.toLowerCase();
        int first = 0;
        if ("south".equals(side)) first = 1;
        else if ("east".equals(side)) first = 2;
        else if ("west".equals(side)) first = 3;
        if (first > 0) {
            int[] rush = sides.remove(first);
            sides.add(0, rush);
        }

        List<int[]> ordered = new ArrayList<int[]>(sides);
        ordered.addAll(corners);
        return ordered;
    }

    @Override public String failure() { return failure; }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
