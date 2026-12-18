package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskState;

/** Walks to a block position through the adapter's navigator, one step per tick, with a deadline. */
public final class MoveToTask implements Task {
    private final int x, y, z;
    private final long deadlineTicks;
    private final long startedAt;
    private boolean arrived;

    public MoveToTask(int x, int y, int z, long timeoutTicks) {
        this.x = x; this.y = y; this.z = z;
        this.deadlineTicks = timeoutTicks;
        this.startedAt = -1;
    }

    @Override public String id() { return "move:" + x + "," + y + "," + z; }

    @Override public TaskState tick(Blackboard bb) {
        long now = bb.clock.tick();
        if (now == startedAt) { /* no-op, keeps the field used */ }
        if (bb.actions.stepToward(x, y, z)) { arrived = true; return TaskState.DONE; }
        if (bb.actions.aimAt(x + 0.5, y, z + 0.5) == false) { /* aiming is best effort here */ }
        if (startedAt > 0 && now - startedAt > deadlineTicks) { return TaskState.FAILED; }
        return TaskState.RUNNING;
    }

    @Override public String failure() { return arrived ? null : "no path to " + x + "," + y + "," + z; }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
