package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Planner;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskState;
import com.m3mo2.bwbot.core.Walk;

public final class MoveAndFightTask implements Task {
    private static final double FIGHT_RANGE = 5.0;
    private String failure;

    @Override public String id() { return "rush-bed"; }

    @Override public TaskState tick(Blackboard bb) {
        EntityView enemy = nearestEnemy(bb);
        if (enemy != null) {
            boolean aimed = bb.actions.aimAt(enemy.x(), enemy.y() + 1.6, enemy.z());
            if (aimed) bb.actions.attack();
            return TaskState.RUNNING;
        }

        if (bb.enemyBeds == null || bb.enemyBeds.isEmpty()) {
            failure = "no enemy bed";
            return TaskState.FAILED;
        }
        Vec bed = bb.enemyBeds.get(0);
        Vec stand = Walk.near(bb.world, bed.x, bed.y, bed.z, 2);
        if (stand == null) {
            failure = "no standable cell at enemy bed";
            return TaskState.FAILED;
        }
        bb.actions.stepToward(stand.x, stand.y, stand.z);
        return TaskState.RUNNING;
    }

    private static EntityView nearestEnemy(Blackboard bb) {
        EntityView nearest = Planner.nearestEnemy(bb);
        if (nearest == null) return null;
        return Planner.distance(bb, nearest) <= FIGHT_RANGE ? nearest : null;
    }

    @Override public String failure() { return failure; }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
