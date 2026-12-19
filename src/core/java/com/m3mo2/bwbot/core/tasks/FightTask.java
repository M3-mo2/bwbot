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

/** Closes on the nearest enemy, aims, strafes and attacks with human timing until it dies or we disengage. */
public final class FightTask implements Task {
    private static final double MAX_RANGE = 6.0;
    /** 1.8 survival reach is 3.0 blocks; swinging from further away is a miss that still looks like a hit. */
    private static final double ATTACK_REACH = 3.2;
    private static final String[] WEAPONS = {"stone_sword", "iron_sword", "wooden_sword", "wood_sword",
            "golden_sword", "gold_sword", "diamond_sword"};
    private static final int LOST_TIMEOUT = 40;
    private static final int NO_HIT_TIMEOUT = 40;
    private static final float DISENGAGE_HP = 8.0f;

    private final Humanizer humanizer;

    private EntityView target;
    private long acquiredTick;
    private long lastHitLandedTick;
    private long nextAttackTick;
    private int reactionDelay;
    private int lostTicks;
    private int strafeSide = 1;
    private long strafeFlipTick;
    private String failure;

    public FightTask() {
        this(new Humanizer(new Random()));
    }

    public FightTask(Humanizer humanizer) {
        this.humanizer = humanizer;
    }

    @Override public String id() { return "fight"; }

    @Override public TaskState tick(Blackboard bb) {
        long now = bb.clock.tick();

        if (target != null && !target.isAlive()) {
            return TaskState.DONE;
        }

        EntityView nearest = Planner.nearestEnemy(bb);
        if (nearest != target) {
            if (nearest != null) {
                target = nearest;
                acquiredTick = now;
                lastHitLandedTick = now;
                reactionDelay = humanizer.reactionTicks();
                nextAttackTick = Long.MIN_VALUE;
                lostTicks = 0;
                strafeSide = 1;
                strafeFlipTick = now + humanizer.strafeFlipTicks();
            } else {
                target = null;
            }
        }

        if (target == null) {
            lostTicks++;
            return lostTicks >= LOST_TIMEOUT ? TaskState.DONE : TaskState.RUNNING;
        }

        double distance = Planner.distance(bb, target);
        if (distance > MAX_RANGE) {
            lostTicks++;
            if (lostTicks >= LOST_TIMEOUT) return TaskState.DONE;
        } else {
            lostTicks = 0;
        }

        if (bb.self.health() <= DISENGAGE_HP) {
            failure = "disengage";
            return TaskState.FAILED;
        }
        if (now - lastHitLandedTick >= NO_HIT_TIMEOUT) {
            failure = "disengage";
            return TaskState.FAILED;
        }

        if (now >= strafeFlipTick) {
            strafeSide = -strafeSide;
            strafeFlipTick = now + humanizer.strafeFlipTicks();
        }
        if (distance > 3.0) {
            Vec stand = Walk.near(bb.world, (int) Math.floor(target.x()), (int) Math.floor(target.y()),
                    (int) Math.floor(target.z()), 2);
            if (stand != null && Walk.standable(bb.world, stand.x, stand.y, stand.z)) {
                bb.actions.stepToward(stand.x, stand.y, stand.z);
            }
        } else {
            strafe(bb);
        }

        // Swing with a sword, not with a fist or a block of wool left in hand from the defence task.
        boolean armed = false;
        for (int w = 0; w < WEAPONS.length; w++) {
            if (bb.actions.hold(WEAPONS[w])) {
                armed = true;
                break;
            }
        }
        if (!armed) {
            failure = "no sword";
            return TaskState.FAILED;
        }
        boolean aimed = bb.actions.aimAt(target.x(), target.y() + 1.6, target.z());
        if (distance <= ATTACK_REACH && aimed && now - acquiredTick >= reactionDelay && now >= nextAttackTick) {
            nextAttackTick = now + humanizer.hitGapTicks();
            if (bb.actions.attack()) {
                lastHitLandedTick = now;
            }
        }

        return TaskState.RUNNING;
    }

    private void strafe(Blackboard bb) {
        double dx = target.x() - bb.self.x();
        double dz = target.z() - bb.self.z();
        double len = Math.sqrt(dx * dx + dz * dz);
        double nx;
        double nz;
        if (len < 1e-6) {
            nx = 1.0;
            nz = 0.0;
        } else {
            nx = -dz / len;
            nz = dx / len;
        }
        int y = (int) Math.floor(target.y());
        int side = strafeSide;
        int x = (int) Math.round(target.x() + nx * 2.0 * side);
        int z = (int) Math.round(target.z() + nz * 2.0 * side);
        if (!Walk.standable(bb.world, x, y, z)) {
            side = -side;
            x = (int) Math.round(target.x() + nx * 2.0 * side);
            z = (int) Math.round(target.z() + nz * 2.0 * side);
            if (!Walk.standable(bb.world, x, y, z)) return;
            strafeSide = side;
        }
        bb.actions.stepToward(x, y, z);
    }

    @Override public String failure() { return failure; }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
