package com.m3mo2.bwbot.core;

import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.model.BedStatus;

import java.util.Locale;

/**
 * Utility arbiter from docs/AI.md section 2: every goal gets a score in 0..1000, the highest wins (ties go to
 * the earlier enum value). Vital rules (FLEE, bed threat) sit at the top; a bed that is already GONE switches
 * the policy from defending to buying a sword and rushing the enemy bed; an explicit mission biases its goal but
 * never beats a vital rule.
 */
public final class Planner {
    public static final double FLEE_HP = 6.0;
    public static final double NO_BUY_RADIUS = 10.0;
    public static final double DEFEND_RADIUS = 24.0;
    public static final double BED_THREAT_RADIUS = 12.0;
    public static final double FIGHT_RADIUS = 6.0;
    public static final double HP_ADVANTAGE = 4.0;
    public static final int MISSION_BONUS = 700;
    private static final int VITAL_CAP = 899;
    private static final int FLEE_CAP = 999;
    private static final String[] NPC_WORDS = {"shop", "merchant", "npc", "keeper", "villager"};

    public Goal decide(Blackboard bb) {
        if (!bb.enabled) return Goal.STOP;
        Goal best = Goal.IDLE_AT_BASE;
        int bestScore = 0;
        Goal mission = missionGoal(bb);
        boolean fleeing = bb.self.health() <= FLEE_HP;
        boolean bedThreat = bedThreat(bb);
        for (Goal g : Goal.values()) {
            int s = rawScore(bb, g, mission, fleeing, bedThreat);
            if (s > bestScore) {
                bestScore = s;
                best = g;
            }
        }
        return best;
    }

    public int score(Blackboard bb, Goal g) {
        return rawScore(bb, g, missionGoal(bb), bb.self.health() <= FLEE_HP, bedThreat(bb));
    }

    private int rawScore(Blackboard bb, Goal g, Goal mission, boolean fleeing, boolean bedThreat) {
        if (g == Goal.STOP) return bb.enabled ? 0 : 1100;
        if (suppressed(bb, g)) return 0;
        if (g == Goal.FLEE) return fleeing ? 1000 : 0;

        int raw = baseScore(bb, g);
        if (mission == g && g != Goal.FLEE) {
            int boosted = raw + MISSION_BONUS;
            if (fleeing && boosted > FLEE_CAP) boosted = FLEE_CAP;
            if (bedThreat && boosted > VITAL_CAP) boosted = VITAL_CAP;
            if (boosted > raw) raw = boosted;
        }
        return raw;
    }

    private int baseScore(Blackboard bb, Goal g) {
        boolean gone = bb.bedStatus == BedStatus.GONE;
        EntityView nearest = nearestEnemy(bb);
        double enemyDistance = nearest == null ? Double.MAX_VALUE : distance(bb, nearest);
        Vec bedPos = bb.bed != null ? bb.bed : (bb.map == null ? null : bb.map.bed);
        double enemyToBed = (nearest == null || bedPos == null) ? Double.MAX_VALUE : distanceTo(bb, nearest, bedPos);
        boolean bedThreat = nearest != null && enemyToBed <= BED_THREAT_RADIUS;
        boolean canFight = nearest != null
                && bb.self.health() - nearest.health() >= HP_ADVANTAGE
                && hasSword(bb);
        boolean winnable = nearest != null && enemyDistance <= FIGHT_RADIUS && canFight;

        switch (g) {
            case DEFEND_BED:
                if (gone) return 0;
                return bedThreat && !canFight ? 900 : 0;
            case BUILD_DEFENCE:
                if (gone) return 0;
                return bb.bedLayersBuilt < bb.plannedBedLayers && bb.inventory.has("wool", 16) ? 400 : 0;
            case FIGHT:
                if (bedThreat && canFight) return 900;
                return winnable ? 600 : 0;
            case BUY:
                if (gone) return canAffordSword(bb) && !hasSword(bb) ? 520 : 0;
                boolean shopKnown = bb.shop != null || (bb.map != null && bb.map.shopKeeper != null);
                boolean enemyTooCloseToShop = enemyDistance <= NO_BUY_RADIUS;
                return shopKnown && !enemyTooCloseToShop && canAffordAnything(bb) ? 500 : 0;
            case COLLECT_EMERALD:
                if (gone) return 0;
                boolean hasGemSites = bb.model != null && !bb.model.gemSites.isEmpty();
                return hasGemSites && bb.iron() >= 12 ? 350 : 0;
            case GATHER: {
                if (gone) return !hasSword(bb) && bb.iron() < 10 ? 300 : 0;
                boolean genKnownG = bb.generator != null
                        || (bb.map != null && bb.map.teamGenerator != null);
                boolean shopKnownG = bb.shop != null || (bb.map != null && bb.map.shopKeeper != null);
                if (!genKnownG) return 0;               // nothing to walk to: SEARCH explores instead
                if (bb.iron() >= 12 && !shopKnownG) return 0; // pocket full, nowhere to spend it: find the shop
                return 300;
            }
            case SEARCH: {
                if (gone) return 0;
                boolean genKnownS = bb.generator != null
                        || (bb.map != null && bb.map.teamGenerator != null);
                boolean shopKnownS = bb.shop != null || (bb.map != null && bb.map.shopKeeper != null);
                if (!genKnownS) return 250;
                if (bb.iron() >= 12 && !shopKnownS) return 250;
                return 0;
            }
            case RUSH_BED:
                if (gone) return bb.enemyBeds != null && !bb.enemyBeds.isEmpty() ? 650 : 0;
                return 0;
            default:
                return 0;
        }
    }

    private static boolean bedThreat(Blackboard bb) {
        EntityView nearest = nearestEnemy(bb);
        if (nearest == null) return false;
        Vec bedPos = bb.bed != null ? bb.bed : (bb.map == null ? null : bb.map.bed);
        if (bedPos == null) return false;
        return distanceTo(bb, nearest, bedPos) <= BED_THREAT_RADIUS;
    }

    private static Goal missionGoal(Blackboard bb) {
        if (bb.mission == null || bb.mission == Mission.AUTO) return null;
        switch (bb.mission) {
            case GATHER: return Goal.GATHER;
            case DEFEND: return Goal.DEFEND_BED;
            case RUSH: return Goal.RUSH_BED;
            case GET_EMERALD: return Goal.COLLECT_EMERALD;
            case BRIDGE_TO_MID: return Goal.BRIDGE_TO_MID;
            default: return null;
        }
    }

    private static boolean suppressed(Blackboard bb, Goal g) {
        return bb.suppressedGoal == g && bb.clock.tick() < bb.suppressedUntil;
    }

    public boolean canAffordAnything(Blackboard bb) {
        if (bb.map == null) return false;
        for (String item : bb.map.purchaseOrder) {
            Integer price = bb.map.prices.get(item);
            if (price != null && bb.iron() >= price
                    && bb.inventory.count(item) < targetCount(bb.map, item)) return true;
        }
        return false;
    }

    private static int targetCount(com.m3mo2.bwbot.api.MapProfile map, String item) {
        if (map != null && map.bundleQty != null && map.bundleQty.containsKey(item)) {
            Integer bundle = map.bundleQty.get(item);
            if (bundle != null && bundle.intValue() > 0) return bundle.intValue();
        }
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

    public boolean canAffordSword(Blackboard bb) {
        if (bb.map == null) return false;
        for (java.util.Map.Entry<String, Integer> e : bb.map.prices.entrySet()) {
            if (e.getKey() != null && e.getKey().toLowerCase(Locale.ROOT).contains("sword")
                    && e.getValue() != null && bb.iron() >= e.getValue()) {
                return true;
            }
        }
        return false;
    }

    public boolean hasSword(Blackboard bb) {
        String[] names = {"wooden_sword", "wood_sword", "stone_sword", "iron_sword", "gold_sword",
                "golden_sword", "diamond_sword"};
        for (String name : names) {
            if (bb.inventory.has(name, 1)) return true;
        }
        return false;
    }

    /** True when this entity is a valid target: alive, not an NPC, and not on our team. */
    public static boolean targetable(Blackboard bb, EntityView e) {
        if (e == null || !e.isAlive()) return false;
        String name = e.name();
        if (name != null) {
            String lower = name.toLowerCase(Locale.ROOT);
            for (int i = 0; i < NPC_WORDS.length; i++) {
                if (lower.contains(NPC_WORDS[i])) return false;
            }
        }
        String myTeam = bb.self == null ? null : bb.self.team();
        String otherTeam = e.team();
        if (myTeam != null && otherTeam != null) {
            return !myTeam.equals(otherTeam);
        }
        String myColour = bb.self == null ? null : bb.self.nameColour();
        String otherColour = e.nameColour();
        if (myColour != null && otherColour != null && myColour.equalsIgnoreCase(otherColour)) {
            return false;
        }
        return true;
    }

    public static EntityView nearestEnemy(Blackboard bb) {
        EntityView best = null;
        double bestD = Double.MAX_VALUE;
        for (EntityView e : bb.enemies) {
            if (!targetable(bb, e)) continue;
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
