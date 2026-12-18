package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskState;
import com.m3mo2.bwbot.core.Walk;

/**
 * Walks to the team generator and waits on it until the target amount of iron is collected. The server picks up
 * loot for a player standing on the generator, so this task only has to get there, face it and stay put.
 */
public final class GatherTask implements Task {
    private static final double ARRIVAL_DISTANCE = 2.5;
    private static final int NO_GAIN_LIMIT_TICKS = 400;

    private final int targetIron;
    private boolean started;
    private long lastGainTick;
    private int lastIron;
    private int ticksWithoutGain;
    private String failure;

    public GatherTask(int targetIron) {
        this.targetIron = targetIron;
    }

    @Override public String id() { return "gather:" + targetIron; }

    @Override public TaskState tick(Blackboard bb) {
        int iron = bb.iron();
        if (iron >= targetIron) return TaskState.DONE;

        Vec gen = bb.generator != null ? bb.generator : (bb.map == null ? null : bb.map.teamGenerator);
        if (gen == null) {
            failure = "no generator";
            return TaskState.FAILED;
        }

        long now = bb.clock.tick();
        if (!started) {
            started = true;
            lastGainTick = now;
            lastIron = iron;
            ticksWithoutGain = 1;
        } else if (iron > lastIron) {
            lastIron = iron;
            lastGainTick = now;
            ticksWithoutGain = 0;
        } else {
            ticksWithoutGain++;
        }
        if (ticksWithoutGain >= NO_GAIN_LIMIT_TICKS || now - lastGainTick >= NO_GAIN_LIMIT_TICKS) {
            failure = "no iron at generator after 400 ticks";
            return TaskState.FAILED;
        }

        double distance = gen.distanceTo(bb.self.x(), bb.self.y(), bb.self.z());
        if (distance > ARRIVAL_DISTANCE) {
            // The generator is a marker block, not a place to stand: walk to the cell in front of it.
            Vec stand = Walk.near(bb.world, gen.x, gen.y, gen.z, 2);
            if (stand == null) {
                failure = "no standable cell at generator " + gen;
                return TaskState.FAILED;
            }
            bb.actions.stepToward(stand.x, stand.y, stand.z);
        } else {
            bb.actions.aimAt(gen.x + 0.5, gen.y + 0.5, gen.z + 0.5);
        }
        return TaskState.RUNNING;
    }

    @Override public String failure() { return failure; }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
