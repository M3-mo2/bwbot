package com.m3mo2.bwbot.core;


/**
 * One decision per tick, at most one task transition per tick. Nothing here may block: a slow adapter call is the
 * adapter's bug, not something the loop can wait for.
 */
public final class BotLoop {
    private final Blackboard bb;
    private final Planner planner;
    private final TaskFactory factory;
    private final Log log;

    private Task current;
    private int failures;
    private long lastDecisionTick;
    private static final int DECISION_PERIOD = 4;
    private static final int MAX_FAILURES = 3;
    private static final int SUPPRESS_TICKS = 200;

    public BotLoop(Blackboard bb, Planner planner, TaskFactory factory, Log log) {
        this.bb = bb;
        this.planner = planner;
        this.factory = factory;
        this.log = log;
        this.lastDecisionTick = -DECISION_PERIOD;
    }

    public void tick() {
        long now = bb.clock.tick();

        if (now - lastDecisionTick >= DECISION_PERIOD || current == null) {
            lastDecisionTick = now;
            Goal next = planner.decide(bb);
            boolean goalChanged = next != bb.activeGoal;
            if (goalChanged || current == null) {
                if (current != null) {
                    current.onExit(bb);
                    log.line("task " + current.id() + " -> " + next + " (goal change)");
                }
                if (goalChanged) failures = 0;
                bb.activeGoal = next;
                bb.activeGoalSince = now;
                current = factory.create(next, bb);
                log.line("goal " + next + " at tick " + now);
            }
        }

        if (current == null) return;

        TaskState state = current.tick(bb);
        if (state == TaskState.DONE) {
            log.line("task " + current.id() + " done");
            current.onExit(bb);
            current = null;
            failures = 0;
            return;
        }
        if (state == TaskState.FAILED) {
            failures++;
            log.line("task " + current.id() + " failed (" + current.failure() + ") x" + failures);
            current.onExit(bb);
            current = null;
            if (failures >= MAX_FAILURES) {
                // Never switch the bot off because one goal keeps failing: skip it for a while and let the
                // planner fall through to the next goal (e.g. buy refused -> go back to gathering).
                failures = 0;
                bb.suppressedGoal = bb.activeGoal;
                bb.suppressedUntil = now + SUPPRESS_TICKS;
                current = null;
                log.line("suppressing " + bb.activeGoal + " for " + SUPPRESS_TICKS + " ticks");
            }
        }
    }

    public Task currentTask() { return current; }

    public Goal goal() { return bb.activeGoal; }
}
