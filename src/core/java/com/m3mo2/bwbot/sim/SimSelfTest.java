package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.Clock;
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
import java.util.Map;

public final class SimSelfTest {
    private static final int TOTAL_TICKS = 6000;
    private static final int TRACE_EVERY = 200;
    private static final int IRON_DEADLINE = 1500;
    private static final int TASK_LIMIT = 600;
    private static final long ENEMY_START_TICK = 2000L;

    static final class SimClock implements Clock {
        long t;
        @Override public long tick() { return t; }
    }

    private static int failures;

    private static void check(String what, boolean ok, String detail) {
        if (ok) {
            System.out.println("PASS  " + what);
        } else {
            failures++;
            System.out.println("FAIL  " + what + (detail == null ? "" : ": " + detail));
        }
    }

    private static List<int[]> ringCells() {
        return DefendTask.ring(FakeWorld.BED, "north");
    }

    private static int ringFilled(FakeWorld world) {
        int filled = 0;
        List<int[]> ring = ringCells();
        for (int i = 0; i < ring.size(); i++) {
            int[] c = ring.get(i);
            if (!world.isAir(c[0], c[1], c[2])) filled++;
        }
        return filled;
    }

    private static boolean ringAllWool(FakeWorld world) {
        List<int[]> ring = ringCells();
        for (int i = 0; i < ring.size(); i++) {
            int[] c = ring.get(i);
            if (!"wool".equals(world.blockId(c[0], c[1], c[2]))) return false;
            if (!world.isSolid(c[0], c[1], c[2])) return false;
        }
        return true;
    }

    private static void updateFlags(Blackboard bb, FakeWorld world, FakeInventory inventory) {
        int filled = ringFilled(world);
        bb.bedLayersBuilt = filled >= 8 ? bb.plannedBedLayers : (filled >= 4 ? 1 : 0);
        bb.bedExposed = bb.bedLayersBuilt < bb.plannedBedLayers;
        bb.generatorHasLoot = inventory.count("iron_ingot") < 12;
    }

    private static void trace(int tick, BotLoop loop, String taskId, FakeInventory inv, FakeSelf self,
                              FakeWorld world) {
        System.out.println("t=" + tick
                + " goal=" + loop.goal()
                + " task=" + taskId
                + " iron=" + inv.count("iron_ingot")
                + " wool=" + inv.count("wool")
                + " pos=(" + (int) Math.floor(self.x) + "," + (int) Math.floor(self.y)
                + "," + (int) Math.floor(self.z) + ")"
                + " ring=" + ringFilled(world));
    }

    public static int run() {
        failures = 0;

        Map<String, Integer> prices = new HashMap<String, Integer>();
        prices.put("wool", 4);
        prices.put("stone_sword", 10);
        Map<String, Integer> bundles = new HashMap<String, Integer>();
        bundles.put("wool", 16);
        bundles.put("stone_sword", 1);
        MapProfile map = new MapProfile("sim", new Vec(4, 64, 4), FakeWorld.BED, FakeWorld.GENERATOR,
                FakeWorld.SHOP, "north", prices, Arrays.asList("wool", "stone_sword"), bundles);

        SimClock clock = new SimClock();
        FakeWorld world = new FakeWorld();
        FakeSelf self = new FakeSelf(4.5, 64.0, 4.5);
        FakeInventory inventory = new FakeInventory();
        SimEnemy enemy = new SimEnemy(FakeWorld.BED, 14f, ENEMY_START_TICK);
        FakeActions actions = new FakeActions(world, self, inventory, enemy, clock, prices);

        Blackboard bb = new Blackboard(clock, world, self, inventory, actions, map);
        bb.bed = map.bed;
        bb.generator = map.teamGenerator;
        bb.shop = map.shopKeeper;

        BotLoop loop = new BotLoop(bb, new Planner(), new TaskFactory(), Log.SILENT);

        long firstIron12Tick = -1;
        boolean firstIron12AtGenerator = false;
        long firstBuyGoalTick = -1;
        boolean sawBuyGoal = false;
        int throwCount = 0;
        Throwable firstThrow = null;
        long firstThrowTick = -1;
        Task prevTask = null;
        int taskAge = 0;
        int maxTaskAge = 0;
        int longTaskViolations = 0;
        long threatTick = -1;
        long fightTick = -1;
        boolean sawFight = false;
        float initialEnemyHp = enemy.health();
        float minEnemyHp = initialEnemyHp;
        String lastTaskId = "-";
        Goal prevGoal = loop.goal();

        System.out.println("=== T14 simulated match ===");
        for (int tick = 0; tick < TOTAL_TICKS; tick++) {
            clock.t = tick;

            if (tick > 0 && tick % 30 == 0 && inventory.count("iron_ingot") < 12
                    && FakeWorld.GENERATOR.distanceTo(self.x, self.y, self.z) <= 2.5) {
                inventory.add("iron_ingot", 1);
            }

            enemy.step(tick);
            bb.enemies.clear();
            if (enemy.isAlive()) bb.enemies.add(enemy);
            updateFlags(bb, world, inventory);

            try {
                loop.tick();
            } catch (Throwable t) {
                throwCount++;
                if (firstThrow == null) {
                    firstThrow = t;
                    firstThrowTick = tick;
                }
            }

            if (firstIron12Tick < 0 && inventory.count("iron_ingot") >= 12) {
                firstIron12Tick = tick;
                firstIron12AtGenerator = FakeWorld.GENERATOR.distanceTo(self.x, self.y, self.z) <= 3.0;
            }

            Goal goal = loop.goal();
            if (goal != prevGoal) {
                prevGoal = goal;
                lastTaskId = "-";
            }
            if (goal == Goal.BUY) {
                if (firstBuyGoalTick < 0) firstBuyGoalTick = tick;
                sawBuyGoal = true;
            }

            Task current = loop.currentTask();
            if (current != null) lastTaskId = current.id();
            if (current != prevTask) {
                prevTask = current;
                taskAge = 0;
            }
            if (current != null) {
                taskAge++;
                if (taskAge > maxTaskAge) maxTaskAge = taskAge;
                if (taskAge > TASK_LIMIT) {
                    longTaskViolations++;
                    if (longTaskViolations <= 3) {
                        System.out.println("FAIL  task " + current.id() + " stayed RUNNING for "
                                + taskAge + " ticks at tick " + tick);
                    }
                }
            } else {
                prevTask = null;
            }

            if (enemy.isAlive()) {
                if (threatTick < 0 && enemy.distanceToBed() <= Planner.BED_THREAT_RADIUS) {
                    threatTick = tick;
                }
                if (threatTick >= 0 && goal == Goal.FIGHT) {
                    if (fightTick < 0) fightTick = tick;
                    sawFight = true;
                }
                if (enemy.health() < minEnemyHp) minEnemyHp = enemy.health();
            }

            if (tick % TRACE_EVERY == 0) {
                trace(tick, loop, lastTaskId, inventory, self, world);
            }
        }

        if (throwCount > 0) {
            System.out.println("FAIL  tick threw at " + firstThrowTick + ": " + firstThrow);
        }

        boolean aOk = firstIron12Tick >= 0 && firstIron12Tick <= IRON_DEADLINE && firstIron12AtGenerator;
        check("(a) iron reached 12 by tick " + IRON_DEADLINE + " at the generator",
                aOk, "tick=" + firstIron12Tick + " atGenerator=" + firstIron12AtGenerator);

        FakeActions.BuyEvent woolBuy = null;
        for (int i = 0; i < actions.buys.size(); i++) {
            FakeActions.BuyEvent e = actions.buys.get(i);
            if ("wool".equals(e.item)) {
                woolBuy = e;
                break;
            }
        }
        boolean bOk = sawBuyGoal && firstBuyGoalTick >= 0 && woolBuy != null
                && woolBuy.tick >= firstBuyGoalTick
                && woolBuy.beforeIron - woolBuy.afterIron == 4
                && woolBuy.itemAfter >= 16
                && inventory.count("wool") >= 16;
        check("(b) goal=BUY and wool purchase gives 16 wool for 4 iron",
                bOk, "goalTick=" + firstBuyGoalTick
                        + (woolBuy == null ? " noWoolBuy" :
                        " buyTick=" + woolBuy.tick + " iron=" + woolBuy.beforeIron + "->" + woolBuy.afterIron
                                + " wool=" + woolBuy.itemBefore + "->" + woolBuy.itemAfter));

        int filled = ringFilled(world);
        boolean cOk = ringCells().size() == 8 && filled == 8 && ringAllWool(world);
        check("(c) all 8 bed ring cells are solid at the end", cOk, "ring=" + filled + "/8");

        boolean dOk = threatTick >= 0 && sawFight && fightTick >= 0
                && fightTick <= threatTick + 8
                && minEnemyHp <= initialEnemyHp - 4f;
        check("(d) enemy within 12 of bed -> FIGHT pre-empts and hp drops",
                dOk, "threatTick=" + threatTick + " fightTick=" + fightTick
                        + " enemyHp=" + initialEnemyHp + "->" + minEnemyHp);

        boolean eOk = throwCount == 0 && longTaskViolations == 0 && maxTaskAge <= TASK_LIMIT;
        check("(e) no tick threw and no task ran over " + TASK_LIMIT + " ticks",
                eOk, "throws=" + throwCount + " longTasks=" + longTaskViolations
                        + " maxTaskAge=" + maxTaskAge);

        System.out.println("ticks=" + TOTAL_TICKS + " buys=" + actions.buys.size()
                + " placed=" + actions.placed.size()
                + " attacks=" + actions.attackEffects
                + " enemyHp=" + enemy.health()
                + " enemyAlive=" + enemy.isAlive()
                + " ring=" + filled + "/8"
                + " maxTaskAge=" + maxTaskAge);

        if (failures > 0) {
            System.out.println("SIM FAILED " + failures + " check(s)");
        } else {
            System.out.println("SIM ALL CHECKS PASSED");
        }
        return failures;
    }

    public static void main(String[] args) {
        if (run() > 0) System.exit(1);
    }
}
