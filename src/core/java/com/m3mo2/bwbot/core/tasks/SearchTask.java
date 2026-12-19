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
    private static final int TIMEOUT_TICKS = 900;
    private static final int RADIUS = 9;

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
        int k = step % 8;
        double ang = k * Math.PI / 4.0;
        int tx = spawn.x + (int) Math.round(Math.cos(ang) * RADIUS);
        int tz = spawn.z + (int) Math.round(Math.sin(ang) * RADIUS);
        Vec stand = Walk.near(bb.world, tx, spawn.y, tz, 3);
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

    @Override public String failure() { return failure; }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
