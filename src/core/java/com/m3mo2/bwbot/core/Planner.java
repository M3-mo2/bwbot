package com.m3mo2.bwbot.core;

import com.m3mo2.bwbot.api.EntityView;

/**
 * Picks the single active goal. The ladder is docs/SPEC.md section 1, in order; each rule is one predicate so the
 * whole thing is testable without a world.
 */
public final class Planner {
    public static final double FLEE_HP = 6.0;
    public static final double NO_BUY_RADIUS = 10.0;
    public static final double DEFEND_RADIUS = 24.0;
    public static final double FIGHT_RADIUS = 6.0;
    public static final double HP_ADVANTAGE = 4.0;

    public Goal decide(Blackboard bb) {
        if (!bb.enabled) return Goal.STOP;

        if (bb.self.health() <= FLEE_HP) return Goal.FLEE;

        EntityView nearest = nearestEnemy(bb);
        double enemyDistance = nearest == null ? Double.MAX_VALUE : distance(bb, nearest);

        if (bb.bedExposed && enemyDistance <= DEFEND_RADIUS) return Goal.DEFEND_BED;

        boolean enemyTooCloseToShop = enemyDistance <= NO_BUY_RADIUS;
        if (!enemyTooCloseToShop && canAffordAnything(bb)) return Goal.BUY;

        if (bb.bedLayersBuilt < bb.plannedBedLayers && bb.inventory.has("wool", 16)) return Goal.BUILD_DEFENCE;

        if (nearest != null && enemyDistance <= FIGHT_RADIUS
                && bb.self.health() - nearest.health() >= HP_ADVANTAGE
                && bb.inventory.has("stone_sword", 1)) {
            return Goal.FIGHT;
        }

        if (bb.generatorHasLoot || bb.iron() > 0) return Goal.GATHER;

        return Goal.IDLE_AT_BASE;
    }

    public boolean canAffordAnything(Blackboard bb) {
        for (String item : bb.map.purchaseOrder) {
            Integer price = bb.map.prices.get(item);
            if (price != null && bb.iron() >= price) return true;
        }
        return false;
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
}
