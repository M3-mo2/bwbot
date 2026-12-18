package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskState;

/** Kill switch: release input, then stay stopped. */
public final class StopTask implements Task {
    @Override public String id() { return "stop"; }

    @Override public TaskState tick(Blackboard bb) {
        bb.actions.releaseAll();
        return TaskState.RUNNING;
    }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
