package com.m3mo2.bwbot.core;

import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.Vec;

/**
 * Picks the single active goal. The ladder is docs/SPEC.md section 1, in order; each rule is one predicate so the
 * whole thing is testable without a world.
 *
 * The two rules that matter for a real match: an enemy near OUR bed pre-empts everything above it (fight him if we
 * can win, otherwise patch the bed), and with nothing else to do the bot gathers instead of standing at base.
 */
public final class Planner {
    public static final double FLEE_HP = 6.0;
    public static final double NO_BUY_RADIUS = 10.0;
    public static final double DEFEND_RADIUS = 24.0;
    public static final double BED_THREAT_RADIUS = 12.0;
    public static final double FIGHT_RADIUS = 6.0;
    public static final double HP_ADVANTAGE = 4.0;

    public Goal decide(Blackboard bb) {
        if (!bb.enabled) return Goal.STOP;

        if (bb.self.health() <= FLEE_HP) return Goal.FLEE;

        EntityView nearest = nearestEnemy(bb);
        double enemyDistance = nearest == null ? Double.MAX_VALUE : distance(bb, nearest);
        Vec bedPos = bb.bed != null ? bb.bed : (bb.map == null ? null : bb.map.bed);
        double enemyToBed = (nearest == null || bedPos == null) ? Double.MAX_VALUE : distanceTo(bb, nearest, bedPos);

        boolean canFight = nearest != null
                && bb.self.health() - nearest.health() >= HP_ADVANTAGE
                && bb.inventory.has("stone_sword", 1);

        // An enemy coming for the bed pre-empts whatever the bot was doing.
        if (nearest != null && enemyToBed <= BED_THREAT_RADIUS && bb.self.health() > 8.0) {
            return canFight ? Goal.FIGHT : Goal.DEFEND_BED;
        }

        if (nearest != null && enemyDistance <= FIGHT_RADIUS && canFight) return Goal.FIGHT;

        boolean shopKnown = bb.shop != null || (bb.map != null && bb.map.shopKeeper != null);
        boolean enemyTooCloseToShop = enemyDistance <= NO_BUY_RADIUS;
        if (shopKnown && !enemyTooCloseToShop && canAffordAnything(bb) && !suppressed(bb, Goal.BUY)) {
            return Goal.BUY;
        }

        if (!suppressed(bb, Goal.BUILD_DEFENCE)
                && bb.bedLayersBuilt < bb.plannedBedLayers && bb.inventory.has("wool", 16)) {
            return Goal.BUILD_DEFENCE;
        }

        boolean generatorKnown = bb.generator != null || (bb.map != null && bb.map.teamGenerator != null);
        if (generatorKnown && !suppressed(bb, Goal.GATHER)) return Goal.GATHER;

        return Goal.IDLE_AT_BASE;
    }

    private static boolean suppressed(Blackboard bb, Goal g) {
        return bb.suppressedGoal == g && bb.clock.tick() < bb.suppressedUntil;
    }

    public boolean canAffordAnything(Blackboard bb) {
        for (String item : bb.map.purchaseOrder) {
            Integer price = bb.map.prices.get(item);
            if (price != null && bb.iron() >= price && bb.inventory.count(item) < targetCount(item)) return true;
        }
        return false;
    }

    private static int targetCount(String item) {
        return isBlockItem(item) ? 16 : 1;
    }

    private static boolean isBlockItem(String item) {
        if (item == null) return false;
        if (item.endsWith("_sword") || item.endsWith("_pickaxe") || item.endsWith("_axe")
                || item.endsWith("_shovel") || item.endsWith("_hoe") || item.endsWith("_helmet")
                || item.endsWith("_chestplate") || item.endsWith("_leggings") || item.endsWith("_boots")) {
            return false;
        }
        return !(item.equals("bow") || item.equals("arrow") || item.equals("shears")
                || item.equals("golden_apple") || item.equals("ender_pearl")
                || item.equals("fireball") || item.equals("tnt"));
    }

    public static EntityView nearestEnemy(Blackboard bb) {
        EntityView best = null;
        double bestD = Double.MAX_VALUE;
        for (EntityView e : bb.enemies) {
            if (!e.isAlive()) continue;
            double d = distance(bb, e);
            if (d < bestD) { bestD = d; best = e; }
        }
        return best;
    }

    public static double distance(Blackboard bb, EntityView e) {
        double dx = e.x() - bb.self.x(), dy = e.y() - bb.self.y(), dz = e.z() - bb.self.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static double distanceTo(Blackboard bb, EntityView e, Vec p) {
        double dx = e.x() - p.x, dy = e.y() - p.y, dz = e.z() - p.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
