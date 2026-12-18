package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.BotLoop;
import com.m3mo2.bwbot.core.Goal;
import com.m3mo2.bwbot.core.Log;
import com.m3mo2.bwbot.core.Planner;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskFactory;
import com.m3mo2.bwbot.core.tasks.DefendTask;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SimSelfTest {
    private static final int TOTAL_TICKS = 6000;
    private static final int TRACE_PERIOD = 200;
    private static final int IRON_PERIOD = 30;
    private static final long ENEMY_SPAWN_TICK = 1800L;
    private static final int HIT_GAP = 10;
    private static final double GENERATOR_RANGE = 2.5;
    private static final double ENEMY_SPEED = 0.2;
    private static final float ENEMY_START_HP = 10f;

    private static int failures;

    private static void check(String what, boolean ok, String detail) {
        if (ok) {
            System.out.println("PASS  " + what + (detail == null ? "" : " (" + detail + ")"));
        } else {
            failures++;
            System.out.println("FAIL  " + what + (detail == null ? "" : ": " + detail));
        }
    }

    public static int run() {
        failures = 0;
        Blackboard bb = null;
        FakeWorld world = null;
        SimInventory inv = null;
        SimSelf self = null;
        SimEnemy enemy = null;
        BotLoop loop = null;
        FakeClock clock = null;
        FakeActions actions = null;
        List<int[]> ring = null;

        try {
            clock = new FakeClock();
            world = new FakeWorld();
            self = new SimSelf(FakeWorld.SPAWN.x + 0.5, FakeWorld.SPAWN.y, FakeWorld.SPAWN.z + 0.5);
            inv = new SimInventory();
            enemy = new SimEnemy("SimEnemy", 18.0, 64.0, 18.0, ENEMY_START_HP);

            Map<String, Integer> prices = new HashMap<String, Integer>();
            prices.put("wool", Integer.valueOf(4));
            prices.put("stone_sword", Integer.valueOf(10));
            Map<String, Integer> bundles = new HashMap<String, Integer>();
            bundles.put("wool", Integer.valueOf(16));
            bundles.put("stone_sword", Integer.valueOf(1));
            MapProfile map = new MapProfile("sim", FakeWorld.SPAWN, FakeWorld.BED, FakeWorld.GENERATOR,
                    FakeWorld.SHOP, "north", prices, Arrays.asList("wool", "stone_sword"), bundles);

            actions = new FakeActions(world, self, inv, map, clock, enemy, HIT_GAP);
            bb = new Blackboard(clock, world, self, inv, actions, map);
            bb.bed = FakeWorld.BED;
            bb.generator = FakeWorld.GENERATOR;
            bb.shop = FakeWorld.SHOP;
            bb.plannedBedLayers = 2;
            loop = new BotLoop(bb, new Planner(), new TaskFactory(), Log.SILENT);
            ring = DefendTask.ring(FakeWorld.BED, "north");

            long firstIron12Tick = -1;
            boolean sawBuyGoal = false;
            int ironAtBuyGoal = -1;
            boolean woolPurchaseVerified = false;
            int ironAtWoolPurchase = -1;
            boolean sawFightNearBed = false;
            float minEnemyHp = ENEMY_START_HP;
            boolean tickThrew = false;
            Throwable thrown = null;
            Task trackedTask = null;
            int trackedTicks = 0;
            int maxTaskTicks = 0;
            String maxTaskId = "none";
            int generatorTicks = 0;
            boolean enemySpawned = false;
            int ringFilled = 0;

            for (int t = 0; t < TOTAL_TICKS; t++) {
                clock.set(t);

                if (selfDistanceTo(self, FakeWorld.GENERATOR) <= GENERATOR_RANGE) {
                    generatorTicks++;
                    if (generatorTicks >= IRON_PERIOD) {
                        generatorTicks = 0;
                        inv.add("iron_ingot", 1);
                    }
                } else {
                    generatorTicks = 0;
                }

                if (t >= ENEMY_SPAWN_TICK) {
                    enemySpawned = true;
                    enemy.walkToward(FakeWorld.BED, ENEMY_SPEED);
                    bb.enemies.clear();
                    bb.enemies.add(enemy);
                } else {
                    bb.enemies.clear();
                }

                ringFilled = countRingFilled(world, ring);
                bb.bedLayersBuilt = ringFilled >= ring.size()
                        ? bb.plannedBedLayers : (ringFilled >= 4 ? 1 : 0);
                bb.bedExposed = bb.bedLayersBuilt < bb.plannedBedLayers;

                try {
                    loop.tick();
                } catch (Throwable th) {
                    tickThrew = true;
                    thrown = th;
                    break;
                }

                Goal goal = loop.goal();
                Task task = loop.currentTask();
                if (task != null) {
                    if (task == trackedTask) {
                        trackedTicks++;
                    } else {
                        trackedTask = task;
                        trackedTicks = 1;
                    }
                    if (trackedTicks > maxTaskTicks) {
                        maxTaskTicks = trackedTicks;
                        maxTaskId = task.id();
                    }
                } else {
                    trackedTask = null;
                    trackedTicks = 0;
                }

                int iron = inv.count("iron_ingot");
                int wool = inv.count("wool");
                if (firstIron12Tick < 0 && iron >= 12) firstIron12Tick = t;

                if (goal == Goal.BUY && !sawBuyGoal) {
                    sawBuyGoal = true;
                    ironAtBuyGoal = iron;
                }
                if (sawBuyGoal && !woolPurchaseVerified && wool >= 16) {
                    int drop = ironAtBuyGoal - iron;
                    ironAtWoolPurchase = iron;
                    woolPurchaseVerified = drop == 4;
                }

                if (enemy.health() < minEnemyHp) minEnemyHp = enemy.health();
                if (goal == Goal.FIGHT && enemySpawned && distanceToVec(enemy.x(), enemy.y(), enemy.z(),
                        FakeWorld.BED) <= 12.0) {
                    sawFightNearBed = true;
                }

                if (t % TRACE_PERIOD == 0) {
                    String taskId = task == null ? "none" : task.id();
                    System.out.println(String.format(Locale.ROOT,
                            "TRACE t=%d goal=%s task=%s iron=%d wool=%d pos=%.1f,%.1f,%.1f ring=%d/%d enemyHp=%.1f",
                            t, goal, taskId, iron, wool, self.x(), self.y(), self.z(),
                            ringFilled, ring.size(), enemy.health()));
                }
            }

            ringFilled = countRingFilled(world, ring);
            check("(a) iron reached 12 by tick 1500 at the generator",
                    firstIron12Tick >= 0 && firstIron12Tick <= 1500,
                    "firstIron12Tick=" + firstIron12Tick);
            check("(b) goal=BUY then wool>=16 and iron dropped by exactly 4",
                    sawBuyGoal && woolPurchaseVerified && ironAtBuyGoal >= 0 && ironAtWoolPurchase >= 0,
                    "ironAtBuyGoal=" + ironAtBuyGoal + " ironAfterWool=" + ironAtWoolPurchase
                            + " wool=" + inv.count("wool"));
            check("(c) the 8 bed ring cells are solid at the end",
                    ring.size() == 8 && ringFilled == 8,
                    "ringFilled=" + ringFilled + "/" + ring.size());
            check("(d) enemy within 12 of the bed -> FIGHT and enemy hp drops",
                    sawFightNearBed && minEnemyHp < ENEMY_START_HP,
                    "sawFightNearBed=" + sawFightNearBed + " minEnemyHp=" + minEnemyHp);
            check("(e) no tick threw and no task stayed RUNNING more than 600 ticks",
                    !tickThrew && maxTaskTicks <= 600,
                    "tickThrew=" + tickThrew + (thrown == null ? "" : " " + thrown)
                            + " maxTaskTicks=" + maxTaskTicks + " (" + maxTaskId + ")");

            System.out.println("FINAL t=" + (TOTAL_TICKS - 1)
                    + " goal=" + loop.goal()
                    + " iron=" + inv.count("iron_ingot")
                    + " wool=" + inv.count("wool")
                    + " sword=" + inv.count("stone_sword")
                    + " ring=" + ringFilled + "/" + ring.size()
                    + " placed=" + actions.placedBlocks().size()
                    + " bought=" + actions.boughtItems()
                    + " enemyHp=" + enemy.health()
                    + " enemyAlive=" + enemy.isAlive());
        } catch (Throwable th) {
            failures++;
            System.out.println("FAIL  simulation aborted: " + th);
        }

        if (failures > 0) {
            System.out.println("SIM FAILED " + failures + " check(s)");
            return failures;
        }
        System.out.println("SIM ALL CHECKS PASSED");
        return 0;
    }

    private static int countRingFilled(FakeWorld world, List<int[]> ring) {
        int filled = 0;
        for (int[] c : ring) {
            if (!world.isAir(c[0], c[1], c[2])) filled++;
        }
        return filled;
    }

    private static double selfDistanceTo(SimSelf self, Vec p) {
        double dx = self.x() - p.x;
        double dy = self.y() - p.y;
        double dz = self.z() - p.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static double distanceToVec(double x, double y, double z, Vec p) {
        double dx = x - p.x;
        double dy = y - p.y;
        double dz = z - p.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static void main(String[] args) {
        if (run() > 0) {
            System.out.println("SIM FAILED");
            System.exit(1);
        }
    }
}
