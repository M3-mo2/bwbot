package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Planner;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskState;
import com.m3mo2.bwbot.core.Walk;
import com.m3mo2.bwbot.human.Humanizer;

import java.util.Random;

/** Rushes the enemy bed while swinging at enemies with the same sword/reach/humaniser gate as FightTask. */
public final class MoveAndFightTask implements Task {
    private static final double FIGHT_RANGE = 5.0;

    private final Humanizer humanizer;
    private EntityView target;
    private long acquiredTick;
    private long nextAttackTick;
    private int reactionDelay;
    private String failure;

    public MoveAndFightTask() {
        this(new Humanizer(new Random()));
    }

    public MoveAndFightTask(Humanizer humanizer) {
        this.humanizer = humanizer;
    }

    @Override public String id() { return "rush-bed"; }

    @Override public TaskState tick(Blackboard bb) {
        long now = bb.clock.tick();
        EntityView nearest = nearestEnemy(bb);
        if (nearest != target) {
            target = nearest;
            if (target != null) {
                acquiredTick = now;
                reactionDelay = humanizer.reactionTicks();
                nextAttackTick = Long.MIN_VALUE;
            }
        }

        boolean armed = false;
        for (int w = 0; w < FightTask.WEAPONS.length; w++) {
            if (bb.actions.hold(FightTask.WEAPONS[w])) {
                armed = true;
                break;
            }
        }
        if (!armed) {
            failure = "no sword";
            return TaskState.FAILED;
        }

        if (target != null) {
            double distance = Planner.distance(bb, target);
            boolean aimed = bb.actions.aimAt(target.x(), target.y() + 1.6, target.z());
            if (distance <= FightTask.ATTACK_REACH && aimed
                    && now - acquiredTick >= reactionDelay && now >= nextAttackTick) {
                nextAttackTick = now + humanizer.hitGapTicks();
                bb.actions.attack();
            }
        }

        if (bb.enemyBeds == null || bb.enemyBeds.isEmpty()) {
            if (target != null) return TaskState.RUNNING;
            failure = "no enemy bed";
            return TaskState.FAILED;
        }
        Vec bed = bb.enemyBeds.get(0);
        Vec stand = Walk.near(bb.world, bed.x, bed.y, bed.z, 2);
        if (stand == null) {
            failure = "no standable cell at enemy bed";
            return TaskState.FAILED;
        }
        if (Walk.standable(bb.world, stand.x, stand.y, stand.z)) {
            bb.actions.stepToward(stand.x, stand.y, stand.z);
        }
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
