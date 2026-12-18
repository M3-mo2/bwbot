package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskState;
import com.m3mo2.bwbot.core.Walk;
import com.m3mo2.bwbot.core.model.GemSite;

public final class GetEmeraldTask implements Task {
    private static final int WAIT_TICKS = 200;
    private static final double ARRIVAL_DISTANCE = 2.5;

    private boolean started;
    private long startTick;
    private int elapsedTicks;
    private int baseline;
    private String failure;

    @Override public String id() { return "get-emerald"; }

    @Override public TaskState tick(Blackboard bb) {
        long now = bb.clock.tick();
        int emeralds = bb.inventory.count("emerald");
        if (!started) {
            started = true;
            startTick = now;
            baseline = emeralds;
        }
        if (emeralds > baseline) return TaskState.DONE;

        elapsedTicks++;
        if (elapsedTicks >= WAIT_TICKS || now - startTick >= WAIT_TICKS) {
            failure = "no emerald";
            return TaskState.FAILED;
        }

        Vec site = nearestSite(bb);
        if (site == null) return TaskState.RUNNING;

        Vec stand = Walk.near(bb.world, site.x, site.y, site.z, 3);
        if (stand == null) return TaskState.RUNNING;
        if (stand.distanceTo(bb.self.x(), bb.self.y(), bb.self.z()) > ARRIVAL_DISTANCE) {
            bb.actions.stepToward(stand.x, stand.y, stand.z);
        } else {
            bb.actions.aimAt(site.x + 0.5, site.y + 0.5, site.z + 0.5);
        }
        return TaskState.RUNNING;
    }

    private static Vec nearestSite(Blackboard bb) {
        if (bb.model == null || bb.model.gemSites == null || bb.model.gemSites.isEmpty()) return null;
        Vec best = null;
        double bestDistance = Double.MAX_VALUE;
        for (GemSite site : bb.model.gemSites) {
            if (site == null || site.pos == null) continue;
            double d = site.pos.distanceTo(bb.self.x(), bb.self.y(), bb.self.z());
            if (d < bestDistance) {
                bestDistance = d;
                best = site.pos;
            }
        }
        return best;
    }

    @Override public String failure() { return failure; }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
