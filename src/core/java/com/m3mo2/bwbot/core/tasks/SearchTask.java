package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskState;
import com.m3mo2.bwbot.core.Walk;

/**
 * When discovery has not found the generator (or the shop, with 12 iron in the pocket and nowhere to spend it),
 * the bot walks a ring around spawn so the 40-block scan sees new columns instead of standing at base forever.
 */
public final class SearchTask implements Task {
    private static final int TIMEOUT_TICKS = 1000;

    private int step;
    private int ticks;
    private String failure;

    @Override public String id() { return "search"; }

    @Override public TaskState tick(Blackboard bb) {
        ticks++;
        if (ticks >= TIMEOUT_TICKS) {
            failure = "search timeout";
            return TaskState.FAILED;
        }
        boolean genKnown = bb.generator != null || (bb.map != null && bb.map.teamGenerator != null);
        boolean shopKnown = bb.shop != null || (bb.map != null && bb.map.shopKeeper != null);
        if (shopKnown || (genKnown && bb.iron() < 12)) return TaskState.DONE;

        Vec spawn = bb.map == null ? null : bb.map.spawn;
        if (spawn == null) {
            spawn = new Vec((int) Math.floor(bb.self.x()), (int) Math.floor(bb.self.y()),
                    (int) Math.floor(bb.self.z()));
        }
        int[][] points = scoutPoints(bb, spawn);
        int k = step % points.length;
        int tx = points[k][0], tz = points[k][1];
        Vec stand = Walk.near(bb.world, tx, spawn.y, tz, 4);
        if (stand == null) {
            step++;
            return TaskState.RUNNING;
        }
        double dx = bb.self.x() - (stand.x + 0.5), dz = bb.self.z() - (stand.z + 0.5);
        if (dx * dx + dz * dz < 2.0 * 2.0) {
            step++;
            return TaskState.RUNNING;
        }
        bb.actions.stepToward(stand.x, stand.y, stand.z);
        return TaskState.RUNNING;
    }

    /** Corners and edge midpoints of our island (from the world model), or a 9-block ring around spawn. */
    private static int[][] scoutPoints(Blackboard bb, Vec spawn) {
        com.m3mo2.bwbot.core.model.Island base = bb.model == null ? null : bb.model.base;
        if (base != null && base.cells != null && base.cells.size() >= 12) {
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
            int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            for (int i = 0; i < base.cells.size(); i++) {
                Vec c = base.cells.get(i);
                if (c.x < minX) minX = c.x;
                if (c.x > maxX) maxX = c.x;
                if (c.z < minZ) minZ = c.z;
                if (c.z > maxZ) maxZ = c.z;
            }
            int cx = (minX + maxX) / 2, cz = (minZ + maxZ) / 2;
            int ix = Math.max(1, (maxX - minX) / 4), iz = Math.max(1, (maxZ - minZ) / 4);
            return new int[][] { {minX + ix, minZ + iz}, {maxX - ix, minZ + iz},
                    {maxX - ix, maxZ - iz}, {minX + ix, maxZ - iz},
                    {cx, minZ + iz}, {maxX - ix, cz}, {cx, maxZ - iz}, {minX + ix, cz} };
        }
        int[][] ring = new int[8][2];
        for (int k = 0; k < 8; k++) {
            double ang = k * Math.PI / 4.0;
            ring[k][0] = spawn.x + (int) Math.round(Math.cos(ang) * 9);
            ring[k][1] = spawn.z + (int) Math.round(Math.sin(ang) * 9);
        }
        return ring;
    }

    @Override public String failure() { return failure; }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
