package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskState;

/** Placeholder for goals that are not implemented yet: holds position, logs once, never fails. */
public final class IdleTask implements Task {
    private final String goalName;
    private boolean logged;

    public IdleTask(String goalName) { this.goalName = goalName; }

    @Override public String id() { return "idle:" + goalName; }

    @Override public TaskState tick(Blackboard bb) {
        if (!logged) { logged = true; }
        return TaskState.RUNNING;
    }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
