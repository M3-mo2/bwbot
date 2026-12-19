package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.Actions;
import com.m3mo2.bwbot.api.Clock;
import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.SelfView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.BotLoop;
import com.m3mo2.bwbot.core.Goal;
import com.m3mo2.bwbot.core.Log;
import com.m3mo2.bwbot.core.Mission;
import com.m3mo2.bwbot.core.Planner;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskFactory;
import com.m3mo2.bwbot.core.Walk;
import com.m3mo2.bwbot.core.model.BedStatus;
import com.m3mo2.bwbot.core.model.WorldModel;
import com.m3mo2.bwbot.core.tasks.DefendTask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * End-to-end deterministic match simulation. Runs the real BotLoop/Planner/TaskFactory against a fake 1.8
 * bedwars map with our island, a mid island with an emerald generator and an enemy island with its own bed.
 */
public final class FullMatchSim {
    static final int DEFAULT_SEEDS = 20;
    static final int TICKS = 12000;

    static final int FEET_Y = 64;
    static final int FLOOR_Y = 63;
    static final Vec SPAWN = new Vec(4, FEET_Y, 4);
    static final Vec OUR_BED = new Vec(8, FEET_Y, 8);
    static final Vec OUR_BED2 = new Vec(9, FEET_Y, 8);
    static final Vec GENERATOR = new Vec(2, FEET_Y, 2);
    static final Vec SHOP = new Vec(-6, FEET_Y, 10);
    static final Vec MID = new Vec(48, FEET_Y, 48);
    static final Vec ENEMY_BED = new Vec(-64, FEET_Y, 40);
    static final Vec ENEMY_BED2 = new Vec(-64, FEET_Y, 41);
    static final Vec RAIDER_START = new Vec(-30, FEET_Y, 20);
    static final Vec TEAMMATE_POS = new Vec(5, FEET_Y, 6);

    static final int SCAN_RADIUS = 80;
    static final double GENERATOR_RANGE = 2.5;
    static final int IRON_PERIOD = 40;
    static final int EMERALD_PERIOD = 200;
    static final int WOOL_PRICE = 4;
    static final int SWORD_PRICE = 10;
    static final float RAIDER_HP = 12f;
    static final float TEAMMATE_HP = 20f;
    static final double RAIDER_SPEED = 0.15;
    static final int RAIDER_ADJACENT_DIST = 2;
    static final int RAIDER_BREAK_PERIOD = 60;
    static final int RAIDER_BED_DESTROY_TICKS = 200;

    static final int BASE_MIN_X = -12, BASE_MAX_X = 11, BASE_MIN_Z = -12, BASE_MAX_Z = 11;
    static final int MID_MIN_X = 42, MID_MAX_X = 53, MID_MIN_Z = 42, MID_MAX_Z = 53;
    static final int ENEMY_MIN_X = -76, ENEMY_MAX_X = -53, ENEMY_MIN_Z = 28, ENEMY_MAX_Z = 51;
    static final int MAP_MIN_X = -100, MAP_MAX_X = 100, MAP_MIN_Z = -100, MAP_MAX_Z = 100;
    static final int MAP_MIN_Y = 0, MAP_MAX_Y = 128;

    private FullMatchSim() {
    }

    enum Variant {
        LATE("late"), EARLY("early"), DESTROYED("destroyed");

        final String label;

        Variant(String label) {
            this.label = label;
        }
    }

    static final class BuyEvent {
        final String item;
        final int price;
        final long tick;

        BuyEvent(String item, int price, long tick) {
            this.item = item;
            this.price = price;
            this.tick = tick;
        }
    }

    static final class MatchWorld implements WorldView {
        private final Map<Long, String> special = new HashMap<Long, String>();

        MatchWorld() {
            setBlock(OUR_BED.x, OUR_BED.y, OUR_BED.z, "bed");
            setBlock(OUR_BED2.x, OUR_BED2.y, OUR_BED2.z, "bed");
            setBlock(GENERATOR.x, GENERATOR.y, GENERATOR.z, "spawner");
            setBlock(ENEMY_BED.x, ENEMY_BED.y, ENEMY_BED.z, "bed");
            setBlock(ENEMY_BED2.x, ENEMY_BED2.y, ENEMY_BED2.z, "bed");
            List<int[]> enemyRing = enemyRingCells();
            for (int i = 0; i < enemyRing.size(); i++) {
                int[] c = enemyRing.get(i);
                setBlock(c[0], FEET_Y, c[1], "wool");
            }
        }

        void setBlock(int x, int y, int z, String id) {
            special.put(key(x, y, z), id);
        }

        void setWool(int x, int y, int z) {
            setBlock(x, y, z, "wool");
        }

        @Override public String blockId(int x, int y, int z) {
            String id = special.get(key(x, y, z));
            if (id != null) return id;
            if (y == FLOOR_Y) {
                if (x >= BASE_MIN_X && x <= BASE_MAX_X && z >= BASE_MIN_Z && z <= BASE_MAX_Z) return "stone";
                if (x >= MID_MIN_X && x <= MID_MAX_X && z >= MID_MIN_Z && z <= MID_MAX_Z) return "stone";
                if (x >= ENEMY_MIN_X && x <= ENEMY_MAX_X && z >= ENEMY_MIN_Z && z <= ENEMY_MAX_Z) return "stone";
            }
            return "air";
        }

        @Override public boolean isAir(int x, int y, int z) {
            return "air".equals(blockId(x, y, z));
        }

        @Override public boolean canModify(int x, int y, int z) {
            return true;
        }

        @Override public boolean isSolid(int x, int y, int z) {
            return !isAir(x, y, z);
        }

        private static long key(int x, int y, int z) {
            return (((long) (x & 0x1FFFFF)) << 42)
                    | (((long) (y & 0x1FFFFF)) << 21)
                    | ((long) (z & 0x1FFFFF));
        }
    }

    static final class MatchActions implements Actions {
        private final MatchWorld world;
        private final SimSelf self;
        private final SimInventory inventory;
        private final MapProfile map;
        private final FakeClock clock;
        private final String selfTeam;
        private List<EntityView> combatants = new ArrayList<EntityView>();
        private final List<String> placed = new ArrayList<String>();
        private final List<String> broken = new ArrayList<String>();
        private final List<BuyEvent> buyEvents = new ArrayList<BuyEvent>();
        private final List<String> bought = new ArrayList<String>();
        private long lastAttackTick = Long.MIN_VALUE / 2;
        private int hitGap = 10;
        private int releaseCount;
        private int openShopCalls;
        private int attackCalls;
        private int teammateDamage;

        MatchActions(MatchWorld world, SimSelf self, SimInventory inventory, MapProfile map, FakeClock clock) {
            this.world = world;
            this.self = self;
            this.inventory = inventory;
            this.map = map;
            this.clock = clock;
            this.selfTeam = self.team();
        }

        void bind(List<EntityView> combatants) {
            this.combatants = combatants;
        }

        void setHitGap(int hitGap) {
            this.hitGap = hitGap;
        }

        @Override public boolean aimAt(double x, double y, double z) { return true; }

        @Override public boolean hold(String item) { return inventory.count(item) > 0; }

        @Override public boolean stepToward(int x, int y, int z) {
            int cx = self.blockX();
            int cy = self.blockY();
            int cz = self.blockZ();
            if (cx == x && cy == y && cz == z) return true;
            int[] dxs = {1, -1, 0, 0};
            int[] dzs = {0, 0, 1, -1};
            int bestX = 0;
            int bestZ = 0;
            double bestDistance = Double.MAX_VALUE;
            boolean found = false;
            for (int i = 0; i < dxs.length; i++) {
                int nx = cx + dxs[i];
                int nz = cz + dzs[i];
                if (!Walk.standable(world, nx, cy, nz)) continue;
                double dx = nx - x;
                double dy = cy - y;
                double dz = nz - z;
                double d = dx * dx + dy * dy + dz * dz;
                if (d < bestDistance) {
                    bestDistance = d;
                    bestX = nx;
                    bestZ = nz;
                    found = true;
                }
            }
            if (!found) return false;
            self.moveToBlock(bestX, cy, bestZ);
            return bestX == x && cy == y && bestZ == z;
        }

        @Override public boolean jump() { return true; }

        @Override public boolean placeBlock(int x, int y, int z) {
            if (!world.canModify(x, y, z) || !world.isAir(x, y, z)) return false;
            if (insidePlayerBox(x, y, z)) return false;
            world.setWool(x, y, z);
            placed.add(x + "," + y + "," + z);
            return true;
        }

        @Override public boolean breakBlock(int x, int y, int z) {
            if (!world.canModify(x, y, z) || world.isAir(x, y, z)) return false;
            double dx = x + 0.5 - self.x();
            double dy = y + 0.5 - self.y();
            double dz = z + 0.5 - self.z();
            if (dx * dx + dy * dy + dz * dz > 4.5 * 4.5) return false;
            world.setBlock(x, y, z, "air");
            broken.add(x + "," + y + "," + z);
            return true;
        }

        @Override public boolean attack() {
            EntityView target = nearestTargetableInReach();
            if (target == null) return false;
            long now = clock.tick();
            if (now - lastAttackTick < hitGap) return false;
            lastAttackTick = now;
            attackCalls++;
            if (isTeammate(target)) {
                teammateDamage++;
            } else if (target instanceof SimEnemy) {
                ((SimEnemy) target).damage(4f);
            } else if (target instanceof HasDamage) {
                ((HasDamage) target).damage(4f);
            }
            return true;
        }

        private EntityView nearestTargetableInReach() {
            EntityView best = null;
            double bestDistance = Double.MAX_VALUE;
            for (int i = 0; i < combatants.size(); i++) {
                EntityView e = combatants.get(i);
                if (e == null || !e.isAlive()) continue;
                if (isTeammate(e)) continue;
                if (isItemEntity(e)) continue;
                double dx = e.x() - self.x();
                double dy = e.y() - self.y();
                double dz = e.z() - self.z();
                double d = dx * dx + dy * dy + dz * dz;
                if (d <= 3.2 * 3.2 && d < bestDistance) {
                    bestDistance = d;
                    best = e;
                }
            }
            return best;
        }

        private boolean isTeammate(EntityView e) {
            String team = e.team();
            return selfTeam != null && team != null && selfTeam.equals(team);
        }

        private static boolean isItemEntity(EntityView e) {
            String name = e.name();
            if (name == null) return false;
            String l = name.toLowerCase(Locale.ROOT);
            return l.contains("item.") || l.contains("emerald");
        }

        private boolean insidePlayerBox(int x, int y, int z) {
            double half = 0.35;
            return self.x() + half > x && self.x() - half < x + 1.0
                    && self.z() + half > z && self.z() - half < z + 1.0
                    && self.y() + 1.8 > y && self.y() < y + 1.0;
        }

        @Override public boolean buy(String item) {
            if (item == null || map == null) return false;
            Integer priceBox = map.prices.get(item);
            if (priceBox == null) return false;
            int price = priceBox.intValue();
            if (inventory.count("iron_ingot") < price) return false;
            if (SHOP.distanceTo(self.x(), self.y(), self.z()) > 5.0) return false;
            inventory.add("iron_ingot", -price);
            Integer bundle = map.bundleQty == null ? null : map.bundleQty.get(item);
            int qty = bundle != null ? bundle.intValue() : ("wool".equals(item) ? 16 : 1);
            inventory.add(item, qty);
            bought.add(item);
            buyEvents.add(new BuyEvent(item, price, clock.tick()));
            return true;
        }

        @Override public boolean openShop() {
            if (SHOP.distanceTo(self.x(), self.y(), self.z()) > 5.0) return false;
            openShopCalls++;
            return true;
        }

        @Override public void releaseAll() { releaseCount++; }

        List<String> placedBlocks() { return placed; }
        List<String> brokenBlocks() { return broken; }
        List<BuyEvent> buyEvents() { return buyEvents; }
        List<String> boughtItems() { return bought; }
        int releaseCount() { return releaseCount; }
        int attackCalls() { return attackCalls; }
        int teammateDamage() { return teammateDamage; }
        int openShopCalls() { return openShopCalls; }
    }

    interface HasDamage {
        void damage(float amount);
    }

    static final class VariantResult {
        final int seed;
        final Variant variant;
        final List<String> failures = new ArrayList<String>();
        int ticks;
        int ironMax;
        int woolMax;
        int woolBuys;
        int totalBuys;
        int ironSpentOnWool;
        long firstWoolTick = -1;
        int ringFilledEnd;
        int ringTotal;
        int ringFilledAtRaiderSpawn = -1;
        boolean bedSaved;
        long killedRaiderAt = -1;
        boolean raiderDamaged;
        int goalChanges;
        boolean rushBedBroken;
        boolean reachedEnemyIsland;
        int maxTaskTicks;
        boolean enabledAlways = true;
        boolean countsNonNegative = true;
        boolean geometrySane = true;
        boolean tickThrew;
        Throwable thrown;
        boolean teammateAttacked;
        boolean teammateTargeted;
        float teammateHealthEnd = TEAMMATE_HP;
        long raiderEntered12Tick = -1;
        long fightGoalTick = -1;
        boolean sawBuyOrRushAfterDestroy;
        long firstBuyOrRushAfterDestroy = -1;
        boolean bedDestroyedBySim;
        boolean bedDestroyedByRaider;
        boolean goalDefendAfterDestroy;
        int releaseFailures;

        VariantResult(int seed, Variant variant) {
            this.seed = seed;
            this.variant = variant;
        }

        void fail(String assertion, String message) {
            failures.add(assertion + ": " + message);
        }

        boolean failed(String assertion) {
            for (int i = 0; i < failures.size(); i++) {
                if (failures.get(i).startsWith(assertion + ":")) return true;
            }
            return false;
        }
    }

    static List<int[]> enemyRingCells() {
        List<int[]> all = new ArrayList<int[]>();
        for (int x = -66; x <= -62; x++) {
            for (int z = 38; z <= 43; z++) {
                int dx = Math.abs(x - ENEMY_BED.x);
                int dz = Math.min(Math.abs(z - ENEMY_BED.z), Math.abs(z - ENEMY_BED2.z));
                int ring = Math.max(dx, dz);
                if (ring != 2) continue;
                if (z == 38 && (x == -64 || x == -63)) continue;
                all.add(new int[] { x, z });
            }
        }
        List<int[]> out = new ArrayList<int[]>();
        for (int i = 0; i < all.size() && out.size() < 16; i++) out.add(all.get(i));
        return out;
    }

    static MapProfile profile() {
        Map<String, Integer> prices = new HashMap<String, Integer>();
        prices.put("wool", Integer.valueOf(WOOL_PRICE));
        prices.put("stone_sword", Integer.valueOf(SWORD_PRICE));
        Map<String, Integer> bundles = new HashMap<String, Integer>();
        bundles.put("wool", Integer.valueOf(16));
        bundles.put("stone_sword", Integer.valueOf(1));
        return new MapProfile("full-sim", SPAWN, OUR_BED, GENERATOR, SHOP, "north", prices,
                Arrays.asList("wool", "stone_sword"), bundles);
    }

    private static boolean isBedBlock(String id) {
        if (id == null) return false;
        String l = id.toLowerCase(Locale.ROOT);
        return l.contains("bed") && !l.contains("bedrock");
    }

    private static int countRingFilled(MatchWorld world, List<int[]> ring) {
        int filled = 0;
        for (int i = 0; i < ring.size(); i++) {
            int[] c = ring.get(i);
            if (!world.isAir(c[0], c[1], c[2])) filled++;
        }
        return filled;
    }

    private static double distance(double x, double y, double z, Vec p) {
        double dx = x - p.x;
        double dy = y - p.y;
        double dz = z - p.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static boolean finite(double v) {
        return !Double.isNaN(v) && !Double.isInfinite(v);
    }

    static VariantResult runVariant(int seed, Variant variant) {
        VariantResult res = new VariantResult(seed, variant);
        final boolean late = variant == Variant.LATE;
        final boolean early = variant == Variant.EARLY;
        final boolean destroyed = variant == Variant.DESTROYED;
        final int raiderSpawnTick = early ? 0 : (late ? 1500 : -1);
        final int destroyBedTick = destroyed ? 3000 : -1;

        MatchWorld world = new MatchWorld();
        SimSelf self = new SimSelf(SPAWN.x + 0.5, SPAWN.y, SPAWN.z + 0.5);
        self.setTeam("blue");
        SimInventory inv = new SimInventory();
        if (early) inv.add("stone_sword", 1);
        FakeClock clock = new FakeClock();
        MapProfile map = profile();
        MatchActions actions = new MatchActions(world, self, inv, map, clock);
        Blackboard bb = new Blackboard(clock, world, self, inv, actions, map);
        actions.bind(bb.enemies);
        bb.bed = OUR_BED;
        bb.generator = GENERATOR;
        bb.shop = SHOP;
        bb.plannedBedLayers = 2;

        Random rng = new Random(seed);
        actions.setHitGap(10 + rng.nextInt(5));
        BotLoop loop = new BotLoop(bb, new Planner(), new TaskFactory(rng), Log.SILENT);

        SimEnemy raider = new SimEnemy("Raider", RAIDER_START.x, RAIDER_START.y, RAIDER_START.z, RAIDER_HP);
        raider.setTeam("red");
        SimEnemy teammate = new SimEnemy("Teammate", TEAMMATE_POS.x + 0.5, TEAMMATE_POS.y,
                TEAMMATE_POS.z + 0.5, TEAMMATE_HP);
        teammate.setTeam("blue");
        List<SimEnemy> emeraldItems = new ArrayList<SimEnemy>();

        List<int[]> ring = DefendTask.ring(OUR_BED, OUR_BED2, "north");
        res.ringTotal = ring.size();

        int pendingIron = 0;
        boolean modelScanned = false;
        boolean raiderPresent = false;
        int adjacentTicks = 0;
        boolean destroyedRecorded = false;
        int fedAt = 0;

        Goal lastGoal = loop.goal();
        Task prevTask = null;
        Task trackedTask = null;
        int trackedTicks = 0;
        boolean a3GoalCheckPending = true;
        boolean a4WindowChecked = false;

        for (int t = 0; t < TICKS; t++) {
            clock.set(t);
            res.ticks++;

            if (t % EMERALD_PERIOD == 0) {
                emeraldItems.add(new SimEnemy("item.emerald", MID.x + 0.5 + (fedAt % 3) * 0.2,
                        MID.y, MID.z + 0.5 + (fedAt % 2) * 0.2, 5f));
                fedAt++;
            }

            if (!modelScanned) {
                modelScanned = true;
                List<EntityView> scanEntities = new ArrayList<EntityView>();
                scanEntities.add(teammate);
                scanEntities.add(raider);
                scanEntities.addAll(emeraldItems);
                bb.model = WorldModel.scan(world, SPAWN, scanEntities, SCAN_RADIUS);
            }

            if (t > 0 && t % IRON_PERIOD == 0) pendingIron++;
            if (pendingIron > 0 && distance(self.x(), self.y(), self.z(), GENERATOR) <= GENERATOR_RANGE) {
                inv.add("iron_ingot", pendingIron);
                pendingIron = 0;
            }

            if (destroyed && t == destroyBedTick) {
                world.setBlock(OUR_BED.x, OUR_BED.y, OUR_BED.z, "air");
                world.setBlock(OUR_BED2.x, OUR_BED2.y, OUR_BED2.z, "air");
                res.bedDestroyedBySim = true;
            }

            if (raiderSpawnTick >= 0 && t >= raiderSpawnTick) raiderPresent = true;

            bb.enemies.clear();
            bb.enemies.add(teammate);
            if (raiderPresent) {
                bb.enemies.add(raider);
                if (raider.isAlive()) {
                    double bedDist = distance(raider.x(), raider.y(), raider.z(), OUR_BED);
                    if (bedDist > 1.5) raider.walkToward(OUR_BED, RAIDER_SPEED);
                    bedDist = distance(raider.x(), raider.y(), raider.z(), OUR_BED);
                    if (bedDist <= RAIDER_ADJACENT_DIST) {
                        adjacentTicks++;
                        if (adjacentTicks % RAIDER_BREAK_PERIOD == 0) {
                            breakRingBlock(world, ring);
                        }
                        if (adjacentTicks >= RAIDER_BED_DESTROY_TICKS && !res.bedDestroyedBySim) {
                            world.setBlock(OUR_BED.x, OUR_BED.y, OUR_BED.z, "air");
                            world.setBlock(OUR_BED2.x, OUR_BED2.y, OUR_BED2.z, "air");
                            res.bedDestroyedByRaider = true;
                        }
                    } else {
                        adjacentTicks = 0;
                    }
                    if (raider.health() < RAIDER_HP) res.raiderDamaged = true;
                } else if (res.killedRaiderAt < 0) {
                    res.killedRaiderAt = t;
                }
            }

            bb.bedStatus = WorldModel.bedStatus(world, OUR_BED);
            int ringFilled = countRingFilled(world, ring);
            bb.bedLayersBuilt = ringFilled >= ring.size()
                    ? bb.plannedBedLayers : (ringFilled >= 4 ? 1 : 0);
            bb.bedExposed = bb.bedLayersBuilt < bb.plannedBedLayers;

            bb.enemyBeds.clear();
            if (bb.model != null) {
                for (int i = 0; i < bb.model.enemyBeds.size(); i++) {
                    Vec b = bb.model.enemyBeds.get(i);
                    if (isBedBlock(world.blockId(b.x, b.y, b.z))) bb.enemyBeds.add(b);
                }
            }

            if (Planner.targetable(bb, teammate)) res.teammateTargeted = true;
            if (Planner.nearestEnemy(bb) == teammate) res.teammateTargeted = true;

            if (early && raiderPresent && raider.isAlive()
                    && distance(raider.x(), raider.y(), raider.z(), OUR_BED) <= 12.0
                    && res.raiderEntered12Tick < 0) {
                res.raiderEntered12Tick = t;
            }

            int releasesBefore = actions.releaseCount();
            int positionKeyBefore = self.blockX() * 100000 + self.blockY() * 1000 + self.blockZ();
            try {
                loop.tick();
            } catch (Throwable th) {
                res.tickThrew = true;
                res.thrown = th;
                res.fail("A6", "tick " + t + " threw " + th);
                break;
            }
            Goal goal = loop.goal();
            if (goal != lastGoal) {
                res.goalChanges++;
                lastGoal = goal;
            }
            Task task = loop.currentTask();
            if (prevTask != null && prevTask != task && actions.releaseCount() <= releasesBefore) {
                res.releaseFailures++;
                res.fail("A6", "task exit at tick " + t + " did not call releaseAll");
            }
            prevTask = task;
            if (task != null) {
                if (task == trackedTask) trackedTicks++;
                else {
                    trackedTask = task;
                    trackedTicks = 1;
                }
                if (trackedTicks > res.maxTaskTicks) res.maxTaskTicks = trackedTicks;
                if (trackedTicks == 601) {
                    res.fail("A6", "task " + task.id() + " ran more than 600 ticks (at tick " + t + ")");
                }
            } else {
                trackedTask = null;
                trackedTicks = 0;
            }
            if (!bb.enabled) {
                res.enabledAlways = false;
                res.fail("A6", "bb.enabled became false at tick " + t);
            }

            int iron = inv.count("iron_ingot");
            int wool = inv.count("wool");
            if (iron < 0 || wool < 0) {
                res.countsNonNegative = false;
                res.fail("A7", "negative inventory at tick " + t + " iron=" + iron + " wool=" + wool);
            }
            if (iron > res.ironMax) res.ironMax = iron;
            if (wool > res.woolMax) res.woolMax = wool;
            if (res.firstWoolTick < 0 && wool > 0) res.firstWoolTick = t;
            if (!finite(self.x()) || !finite(self.y()) || !finite(self.z())) {
                res.geometrySane = false;
                res.fail("A7", "non-finite self position at tick " + t);
            }
            if (res.teammateHealthEnd != teammate.health()) {
                res.teammateHealthEnd = teammate.health();
            }

            if (late && t == 1500) {
                res.ringFilledAtRaiderSpawn = countRingFilled(world, ring);
            }

            if (early && res.raiderEntered12Tick >= 0 && a3GoalCheckPending) {
                if (goal == Goal.FIGHT || goal == Goal.DEFEND_BED) {
                    res.fightGoalTick = t;
                    a3GoalCheckPending = false;
                    if (t - res.raiderEntered12Tick > 3) {
                        res.fail("A3", "goal " + goal + " only at tick " + t + " after raider entered 12 at "
                                + res.raiderEntered12Tick);
                    }
                } else if (t - res.raiderEntered12Tick > 3) {
                    res.fail("A3", "goal stayed " + goal + " >3 ticks after raider entered 12 at "
                            + res.raiderEntered12Tick);
                    a3GoalCheckPending = false;
                }
            }

            if (destroyed && t >= destroyBedTick) {
                if (goal == Goal.DEFEND_BED || goal == Goal.BUILD_DEFENCE) {
                    res.goalDefendAfterDestroy = true;
                    res.fail("A4", "goal " + goal + " after bed destroyed at tick " + t);
                }
                if ((goal == Goal.BUY || goal == Goal.RUSH_BED) && !res.sawBuyOrRushAfterDestroy) {
                    res.sawBuyOrRushAfterDestroy = true;
                    res.firstBuyOrRushAfterDestroy = t;
                    if (t - destroyBedTick > 400) {
                        res.fail("A4", "goal " + goal + " only at tick " + t + " (>400 after destroy)");
                    }
                }
                if (!a4WindowChecked && t - destroyBedTick > 400) {
                    a4WindowChecked = true;
                    if (!res.sawBuyOrRushAfterDestroy) {
                        res.fail("A4", "no BUY/RUSH_BED within 400 ticks of bed destroy");
                    }
                }
                int sx = self.blockX();
                int sz = self.blockZ();
                if (sx >= ENEMY_MIN_X && sx <= ENEMY_MAX_X && sz >= ENEMY_MIN_Z && sz <= ENEMY_MAX_Z) {
                    res.reachedEnemyIsland = true;
                }
                if (!isBedBlock(world.blockId(ENEMY_BED.x, ENEMY_BED.y, ENEMY_BED.z))
                        && !isBedBlock(world.blockId(ENEMY_BED2.x, ENEMY_BED2.y, ENEMY_BED2.z))
                        && !res.rushBedBroken) {
                    res.rushBedBroken = true;
                }
            }
        }

        if (res.thrown != null || res.tickThrew) {
            // A6 already failed; keep the result complete.
        }

        List<BuyEvent> events = actions.buyEvents();
        for (int i = 0; i < events.size(); i++) {
            BuyEvent e = events.get(i);
            if ("wool".equals(e.item)) {
                res.woolBuys++;
                res.ironSpentOnWool += e.price;
            }
        }
        res.totalBuys = events.size();

        res.ringFilledEnd = countRingFilled(world, ring);
        boolean bedPresent = isBedBlock(world.blockId(OUR_BED.x, OUR_BED.y, OUR_BED.z))
                && isBedBlock(world.blockId(OUR_BED2.x, OUR_BED2.y, OUR_BED2.z));
        res.bedSaved = bedPresent && bb.bedStatus == BedStatus.OK && !res.bedDestroyedByRaider;
        res.teammateAttacked = actions.teammateDamage() > 0 || teammate.health() < TEAMMATE_HP;
        if (res.teammateAttacked) res.fail("A5", "teammate took damage");
        if (res.teammateTargeted) res.fail("A5", "teammate was targetable / nearest enemy");

        if (!finite(self.x()) || !finite(self.y()) || !finite(self.z())) {
            res.geometrySane = false;
            res.fail("A7", "non-finite final position");
        } else if (self.x() < MAP_MIN_X || self.x() > MAP_MAX_X + 1
                || self.z() < MAP_MIN_Z || self.z() > MAP_MAX_Z + 1
                || self.y() < MAP_MIN_Y || self.y() > MAP_MAX_Y) {
            res.geometrySane = false;
            res.fail("A7", "final position outside map bounds: " + self.x() + "," + self.y() + "," + self.z());
        }
        if (!res.enabledAlways) {
            // already failed in-loop
        }
        if (!res.countsNonNegative) {
            // already failed in-loop
        }
        if (res.releaseFailures > 0 && !res.failed("A6")) {
            res.fail("A6", res.releaseFailures + " task exit(s) did not release input");
        }
        if (res.maxTaskTicks > 600 && !res.failed("A6")) {
            res.fail("A6", "max task running ticks " + res.maxTaskTicks);
        }
        if (res.tickThrew && !res.failed("A6")) {
            res.fail("A6", "tick threw " + res.thrown);
        }

        if (late) {
            if (res.ironMax < 12) res.fail("A1", "ironMax=" + res.ironMax + " < 12");
            if (res.woolBuys < 1) res.fail("A1", "wool bought " + res.woolBuys + " times");
            if (res.ironSpentOnWool != WOOL_PRICE * res.woolBuys) {
                res.fail("A1", "iron spent on wool " + res.ironSpentOnWool
                        + " != " + WOOL_PRICE + "*" + res.woolBuys);
            }
            if (res.ringFilledAtRaiderSpawn < 8) {
                res.fail("A2", "ring filled at raider spawn=" + res.ringFilledAtRaiderSpawn
                        + "/" + res.ringTotal + " < 8");
            }
            if (!res.bedSaved) res.fail("A2", "our bed did not survive");
        }
        if (early) {
            if (!res.raiderDamaged) res.fail("A3", "raider never took damage");
            if (res.raiderEntered12Tick < 0) res.fail("A3", "raider never entered 12 blocks of the bed");
            if (res.fightGoalTick < 0) res.fail("A3", "goal never became FIGHT/DEFEND_BED near the bed");
        }
        if (destroyed) {
            if (!res.sawBuyOrRushAfterDestroy) res.fail("A4", "never reached BUY/RUSH_BED after destroy");
            if (!res.reachedEnemyIsland) res.fail("A4", "never reached the enemy island");
            if (!res.rushBedBroken) res.fail("A4", "enemy bed was not broken");
        }
        return res;
    }

    private static void breakRingBlock(MatchWorld world, List<int[]> ring) {
        for (int i = 0; i < ring.size(); i++) {
            int[] c = ring.get(i);
            if (!world.isAir(c[0], c[1], c[2])) {
                world.setBlock(c[0], c[1], c[2], "air");
                return;
            }
        }
    }

    static final int BRIDGE_GAP_MIN_X = 10;
    static final int BRIDGE_GAP_MAX_X = 13;
    static final Vec BRIDGE_TARGET = new Vec(18, FEET_Y, 4);

    static final class BridgeWorld implements WorldView {
        private final Map<Long, String> special = new HashMap<Long, String>();

        void setBlock(int x, int y, int z, String id) {
            special.put(key(x, y, z), id);
        }

        void setWool(int x, int y, int z) {
            setBlock(x, y, z, "wool");
        }

        private static boolean isFloor(int x, int y, int z) {
            if (y != FLOOR_Y || z < 0 || z > 8) return false;
            return (x >= 0 && x <= 9) || (x >= 14 && x <= 24);
        }

        @Override public String blockId(int x, int y, int z) {
            String id = special.get(key(x, y, z));
            if (id != null) return id;
            return isFloor(x, y, z) ? "stone" : "air";
        }

        @Override public boolean isAir(int x, int y, int z) {
            return "air".equals(blockId(x, y, z));
        }

        @Override public boolean canModify(int x, int y, int z) {
            return true;
        }

        @Override public boolean isSolid(int x, int y, int z) {
            return !isAir(x, y, z);
        }

        private static long key(int x, int y, int z) {
            return (((long) (x & 0x1FFFFF)) << 42)
                    | (((long) (y & 0x1FFFFF)) << 21)
                    | ((long) (z & 0x1FFFFF));
        }
    }

    static final class BridgeActions implements Actions {
        private final BridgeWorld world;
        private final SimSelf self;
        private final SimInventory inventory;
        private final List<String> placed = new ArrayList<String>();
        private int holdLimit = -1;
        private int holdCalls;
        boolean unsafeStep;
        boolean steppedOntoBridgedCell;
        int releaseCount;

        BridgeActions(BridgeWorld world, SimSelf self, SimInventory inventory) {
            this.world = world;
            this.self = self;
            this.inventory = inventory;
        }

        @Override public boolean aimAt(double x, double y, double z) { return true; }
        @Override public boolean aimedAt(double x, double y, double z) { return true; }

        @Override public boolean hold(String item) {
            holdCalls++;
            if (holdLimit >= 0 && holdCalls > holdLimit) return false;
            return inventory.count(item) > 0;
        }

        @Override public boolean stepToward(int x, int y, int z) {
            if (isGap(x, z) && world.isAir(x, y - 1, z)) {
                unsafeStep = true;
                return false;
            }
            if (!Walk.standable(world, x, y, z)) return false;
            self.moveToBlock(x, y, z);
            if (isGap(x, z)) steppedOntoBridgedCell = true;
            return true;
        }

        private static boolean isGap(int x, int z) {
            return x >= BRIDGE_GAP_MIN_X && x <= BRIDGE_GAP_MAX_X && z >= 0 && z <= 8;
        }

        @Override public boolean jump() { return true; }

        @Override public boolean placeBlock(int x, int y, int z) {
            if (!world.canModify(x, y, z) || !world.isAir(x, y, z)) return false;
            double half = 0.35;
            if (self.x() + half > x && self.x() - half < x + 1.0
                    && self.z() + half > z && self.z() - half < z + 1.0
                    && self.y() + 1.8 > y && self.y() < y + 1.0) {
                return false;
            }
            world.setWool(x, y, z);
            placed.add(x + "," + y + "," + z);
            return true;
        }

        @Override public boolean breakBlock(int x, int y, int z) { return false; }
        @Override public boolean attack() { return false; }
        @Override public boolean buy(String item) { return false; }
        @Override public void releaseAll() { releaseCount++; }
    }

    static int runBridgeScenarios() {
        int failures = 0;
        // Success: a four-block gap east of our base is bridged one cell at a time.
        BridgeWorld world = new BridgeWorld();
        SimSelf self = new SimSelf(9.5, FEET_Y, 4.5);
        self.setTeam("blue");
        SimInventory inv = new SimInventory();
        inv.add("wool", 16);
        FakeClock clock = new FakeClock();
        MapProfile map = profile();
        BridgeActions actions = new BridgeActions(world, self, inv);
        Blackboard bb = new Blackboard(clock, world, self, inv, actions, map);
        bb.generator = new Vec(2, FEET_Y, 2);
        bb.plannedBedLayers = 0;
        bb.mission = Mission.BRIDGE_TO_MID;
        bb.missionTarget = BRIDGE_TARGET;
        BotLoop loop = new BotLoop(bb, new Planner(), new TaskFactory(new Random(7L)), Log.SILENT);
        boolean threw = false;
        Throwable thrown = null;
        for (int t = 0; t < 200; t++) {
            clock.set(t);
            try {
                loop.tick();
            } catch (Throwable e) {
                threw = true;
                thrown = e;
                break;
            }
        }
        boolean supportsSolid = true;
        for (int x = BRIDGE_GAP_MIN_X; x <= BRIDGE_GAP_MAX_X; x++) {
            if (world.isAir(x, FLOOR_Y, 4)) supportsSolid = false;
        }
        boolean ok = !threw && !actions.unsafeStep && supportsSolid
                && actions.steppedOntoBridgedCell && self.blockX() >= 14;
        if (ok) {
            System.out.println("PASS  bridge scenario: every step onto a bridged cell had solid support");
        } else {
            failures++;
            System.out.println("FAIL  bridge scenario: threw=" + threw
                    + (thrown == null ? "" : " " + thrown)
                    + " unsafe=" + actions.unsafeStep + " supports=" + supportsSolid
                    + " placed=" + actions.placed + " pos=" + self.x() + "," + self.z());
        }

        // Hold fails half-way: the bot must stop above y=64 and never step into the void.
        BridgeWorld world2 = new BridgeWorld();
        SimSelf self2 = new SimSelf(9.5, FEET_Y, 4.5);
        self2.setTeam("blue");
        SimInventory inv2 = new SimInventory();
        inv2.add("wool", 16);
        FakeClock clock2 = new FakeClock();
        BridgeActions actions2 = new BridgeActions(world2, self2, inv2);
        actions2.holdLimit = 2;
        Blackboard bb2 = new Blackboard(clock2, world2, self2, inv2, actions2, map);
        bb2.generator = new Vec(2, FEET_Y, 2);
        bb2.plannedBedLayers = 0;
        bb2.mission = Mission.BRIDGE_TO_MID;
        bb2.missionTarget = BRIDGE_TARGET;
        BotLoop loop2 = new BotLoop(bb2, new Planner(), new TaskFactory(new Random(7L)), Log.SILENT);
        boolean threw2 = false;
        Throwable thrown2 = null;
        for (int t = 0; t < 100; t++) {
            clock2.set(t);
            try {
                loop2.tick();
            } catch (Throwable e) {
                threw2 = true;
                thrown2 = e;
                break;
            }
        }
        boolean safe = !threw2 && !actions2.unsafeStep && self2.y() >= FEET_Y
                && self2.blockX() <= BRIDGE_GAP_MAX_X
                && !world2.isAir(self2.blockX(), FLOOR_Y, self2.blockZ());
        if (safe) {
            System.out.println("PASS  bridge scenario: wool failure half-way stops safely (y>=" + FEET_Y + ")");
        } else {
            failures++;
            System.out.println("FAIL  bridge scenario wool failure: threw=" + threw2
                    + (thrown2 == null ? "" : " " + thrown2)
                    + " unsafe=" + actions2.unsafeStep + " pos=" + self2.x() + "," + self2.y()
                    + "," + self2.z() + " placed=" + actions2.placed);
        }
        return failures;
    }

    static final class SeedResult {
        final int seed;
        final VariantResult late;
        final VariantResult early;
        final VariantResult destroyed;
        final boolean[] a = new boolean[8];
        final List<String> failures = new ArrayList<String>();

        SeedResult(int seed, VariantResult late, VariantResult early, VariantResult destroyed) {
            this.seed = seed;
            this.late = late;
            this.early = early;
            this.destroyed = destroyed;
        }
    }

    static SeedResult runSeed(int seed) {
        VariantResult late = runVariant(seed, Variant.LATE);
        VariantResult early = runVariant(seed, Variant.EARLY);
        VariantResult destroyed = runVariant(seed, Variant.DESTROYED);
        SeedResult r = new SeedResult(seed, late, early, destroyed);
        for (int i = 1; i <= 7; i++) r.a[i] = true;
        applyFailures(r, late);
        applyFailures(r, early);
        applyFailures(r, destroyed);
        return r;
    }

    private static void applyFailures(SeedResult seed, VariantResult v) {
        for (int i = 0; i < v.failures.size(); i++) {
            String f = v.failures.get(i);
            seed.failures.add("seed=" + seed.seed + " " + v.variant.label + " " + f);
            try {
                int id = Integer.parseInt(f.substring(1, f.indexOf(':')));
                if (id >= 1 && id <= 7) seed.a[id] = false;
            } catch (RuntimeException ignored) {
                // keep the message even if the label was malformed
            }
        }
    }

    static void printReport(List<SeedResult> results, int seedCount) {
        int totalTicks = tickTotal(results, false);
        int allTicks = tickTotal(results, true);
        StringBuilder counts = new StringBuilder();
        for (int i = 1; i <= 7; i++) {
            int pass = 0;
            for (int s = 0; s < results.size(); s++) {
                if (results.get(s).a[i]) pass++;
            }
            if (i > 1) counts.append(' ');
            counts.append('A').append(i).append('=').append(pass).append('/').append(results.size());
        }
        double avgFirstWool = 0;
        int woolCount = 0;
        double avgRing = 0;
        int ringDenom = 0;
        for (int s = 0; s < results.size(); s++) {
            VariantResult late = results.get(s).late;
            if (late.firstWoolTick >= 0) {
                avgFirstWool += late.firstWoolTick;
                woolCount++;
            }
            if (late.ringTotal > 0) {
                avgRing += late.ringFilledEnd / (double) late.ringTotal;
                ringDenom++;
            }
        }
        if (woolCount > 0) avgFirstWool /= woolCount;
        if (ringDenom > 0) avgRing /= ringDenom;

        System.out.println("# BW-Bot full-match simulation report");
        System.out.println("- seeds: " + seedCount);
        System.out.println("- total ticks: " + totalTicks + " main (" + allTicks + " across all variants)");
        System.out.println("- " + counts);
        System.out.println(String.format(Locale.ROOT,
                "- avg ticks-to-first-wool: %.1f | avg ring-filled-at-end: %.1f/%.1f",
                avgFirstWool, avgRing * (results.isEmpty() || results.get(0).late.ringTotal == 0 ? 1.0
                        : results.get(0).late.ringTotal),
                results.isEmpty() ? 0.0 : (double) results.get(0).late.ringTotal));

        int totalFailures = 0;
        for (int s = 0; s < results.size(); s++) {
            SeedResult r = results.get(s);
            VariantResult late = r.late;
            VariantResult destroyed = r.destroyed;
            System.out.println(String.format(Locale.ROOT,
                    "seed=%d ticks=%d ironMax=%d woolMax=%d buys=%d ring=%d/%d bed=%s killedRaiderAt=%d "
                            + "goalChanges=%d rushBedBroken=%s",
                    r.seed, TICKS, late.ironMax, late.woolMax, late.woolBuys,
                    late.ringFilledEnd, late.ringTotal,
                    late.bedSaved ? "SAVED" : "DESTROYED",
                    late.killedRaiderAt, late.goalChanges,
                    destroyed.rushBedBroken ? "yes" : "no"));
            totalFailures += r.failures.size();
        }

        int ironMaxSum = 0;
        int woolMaxSum = 0;
        int buysSum = 0;
        int killedSum = 0;
        int rushBroken = 0;
        for (int s = 0; s < results.size(); s++) {
            SeedResult r = results.get(s);
            ironMaxSum += r.late.ironMax;
            woolMaxSum += r.late.woolMax;
            buysSum += r.late.woolBuys;
            if (r.late.killedRaiderAt >= 0) killedSum++;
            if (r.destroyed.rushBedBroken) rushBroken++;
        }
        System.out.println(String.format(Locale.ROOT,
                "TOTALS seeds=%d ticks=%d ironMaxSum=%d woolMaxSum=%d woolBuys=%d ringAvg=%.1f/%.1f "
                        + "avgFirstWool=%.1f rushBedBroken=%d/%d failures=%d",
                seedCount, totalTicks, ironMaxSum, woolMaxSum, buysSum,
                avgRing * (results.isEmpty() ? 0.0 : results.get(0).late.ringTotal),
                results.isEmpty() ? 0.0 : (double) results.get(0).late.ringTotal,
                avgFirstWool, rushBroken, results.size(), totalFailures));
        for (int s = 0; s < results.size(); s++) {
            List<String> fs = results.get(s).failures;
            for (int i = 0; i < fs.size(); i++) System.out.println("FAIL " + fs.get(i));
        }
    }

    private static int tickTotal(List<SeedResult> results, boolean variants) {
        int sum = 0;
        for (int i = 0; i < results.size(); i++) {
            SeedResult r = results.get(i);
            sum += r.late.ticks;
            if (variants) sum += r.early.ticks + r.destroyed.ticks;
        }
        return sum;
    }

    public static void main(String[] args) {
        int seeds = DEFAULT_SEEDS;
        if (args.length > 0) {
            try {
                seeds = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                System.err.println("usage: FullMatchSim [seeds]");
                System.exit(2);
            }
        }
        if (seeds <= 0) seeds = DEFAULT_SEEDS;
        List<SeedResult> results = new ArrayList<SeedResult>();
        for (int seed = 1; seed <= seeds; seed++) {
            results.add(runSeed(seed));
        }
        printReport(results, seeds);
        int failures = runBridgeScenarios();
        for (int i = 0; i < results.size(); i++) failures += results.get(i).failures.size();
        int rushBroken = 0;
        for (int i = 0; i < results.size(); i++) {
            if (results.get(i).destroyed.rushBedBroken) rushBroken++;
        }
        if (rushBroken < (seeds * 15 + 19) / 20) {
            System.out.println("FAIL A4: rushBedBroken=" + rushBroken + "/" + seeds + " < 15/20 requirement");
            failures++;
        }
        if (failures > 0) {
            System.out.println("FULL MATCH SIM FAILED " + failures + " check(s)");
            System.exit(1);
        }
        System.out.println("FULL MATCH SIM ALL CHECKS PASSED");
    }
}
