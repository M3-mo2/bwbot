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
    private static final double BREAK_REACH = 3.5;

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
        Vec bed = pickBed(bb);
        if (bed == null) return TaskState.DONE;
        boolean realBed = isBedBlock(bb.world.blockId(bed.x, bed.y, bed.z));
        double bx = bed.x + 0.5 - bb.self.x();
        double by = bed.y + 0.5 - bb.self.y();
        double bz = bed.z + 0.5 - bb.self.z();
        double bedDistance = Math.sqrt(bx * bx + by * by + bz * bz);
        if (realBed && bedDistance <= BREAK_REACH) {
            bb.actions.aimAt(bed.x + 0.5, bed.y + 0.5, bed.z + 0.5);
            if (bb.actions.breakBlock(bed.x, bed.y, bed.z)) return TaskState.DONE;
        }
        Vec stand = Walk.near(bb.world, bed.x, bed.y, bed.z, 2);
        if (stand == null) {
            failure = "no standable cell at enemy bed";
            return TaskState.FAILED;
        }
        if (realBed) {
            if (!moveToward(bb, stand)) return TaskState.FAILED;
        } else if (Walk.standable(bb.world, stand.x, stand.y, stand.z)) {
            bb.actions.stepToward(stand.x, stand.y, stand.z);
        }
        return TaskState.RUNNING;
    }

    private static Vec pickBed(Blackboard bb) {
        for (int i = 0; i < bb.enemyBeds.size(); i++) {
            Vec b = bb.enemyBeds.get(i);
            if (isBedBlock(bb.world.blockId(b.x, b.y, b.z))) return b;
        }
        return bb.enemyBeds.get(0);
    }

    private static boolean isBedBlock(String id) {
        if (id == null) return false;
        String l = id.toLowerCase();
        return l.contains("bed") && !l.contains("bedrock");
    }

    /** Walk toward the enemy bed, placing a wool block under the next cell when a void gap must be bridged. */
    private boolean moveToward(Blackboard bb, Vec stand) {
        int bx = (int) Math.floor(bb.self.x());
        int by = (int) Math.floor(bb.self.y());
        int bz = (int) Math.floor(bb.self.z());
        if (bx == stand.x && by == stand.y && bz == stand.z) return true;
        int[] next = nextCell(bx, by, bz, stand.x, stand.z);
        if (next == null) {
            bb.actions.stepToward(stand.x, stand.y, stand.z);
            return true;
        }
        if (Walk.standable(bb.world, next[0], by, next[1])) {
            bb.actions.stepToward(stand.x, stand.y, stand.z);
            return true;
        }
        boolean gap = bb.world.isAir(next[0], by, next[1])
                && bb.world.isAir(next[0], by + 1, next[1])
                && bb.world.isAir(next[0], by - 1, next[1]);
        if (gap) {
            if (!bb.actions.hold("wool")) {
                failure = "no wool";
                return false;
            }
            if (bb.actions.placeBlock(next[0], by - 1, next[1])) {
                bb.actions.stepToward(stand.x, stand.y, stand.z);
                return true;
            }
        }
        bb.actions.stepToward(stand.x, stand.y, stand.z);
        return true;
    }

    private static int[] nextCell(int x, int y, int z, int tx, int tz) {
        int[] dxs = {1, -1, 0, 0};
        int[] dzs = {0, 0, 1, -1};
        int bestX = 0;
        int bestZ = 0;
        double bestDistance = Double.MAX_VALUE;
        boolean found = false;
        for (int i = 0; i < dxs.length; i++) {
            int nx = x + dxs[i];
            int nz = z + dzs[i];
            double dx = nx - tx;
            double dz = nz - tz;
            double d = dx * dx + dz * dz;
            if (d < bestDistance) {
                bestDistance = d;
                bestX = nx;
                bestZ = nz;
                found = true;
            }
        }
        return found ? new int[] { bestX, bestZ } : null;
    }

    private static EntityView nearestEnemy(Blackboard bb) {
        EntityView nearest = Planner.nearestEnemy(bb);
        if (nearest == null) return null;
        return Planner.distance(bb, nearest) <= FIGHT_RANGE ? nearest : null;
    }

    @Override public String failure() { return failure; }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
