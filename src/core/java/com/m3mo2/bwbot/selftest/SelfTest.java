package com.m3mo2.bwbot.selftest;

import com.m3mo2.bwbot.api.Actions;
import com.m3mo2.bwbot.api.Clock;
import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.InventoryView;
import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.SelfView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.BotLoop;
import com.m3mo2.bwbot.core.Goal;
import com.m3mo2.bwbot.core.Log;
import com.m3mo2.bwbot.core.Planner;
import com.m3mo2.bwbot.core.TaskFactory;
import com.m3mo2.bwbot.core.tasks.BuyTaskSelfTest;
import com.m3mo2.bwbot.core.tasks.DefendTaskSelfTest;
import com.m3mo2.bwbot.core.tasks.GatherTaskSelfTest;
import com.m3mo2.bwbot.core.tasks.MissionTaskSelfTest;
import com.m3mo2.bwbot.discovery.DiscoverySelfTest;
import com.m3mo2.bwbot.nav.NavSelfTest;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Headless proof that the decision ladder and the loop behave: no Minecraft, no display, runs in milliseconds.
 * Every scenario builds a blackboard, ticks the loop, and asserts the goal it landed on.
 */
public final class SelfTest {

    // ---- fakes ---------------------------------------------------------------------------------------------
    static final class FakeClock implements Clock {
        long t;
        @Override public long tick() { return t; }
        void advance(int n) { t += n; }
    }

    static final class FakeWorld implements WorldView {
        @Override public String blockId(int x, int y, int z) { return "air"; }
        @Override public boolean isAir(int x, int y, int z) { return y >= 64; }
        @Override public boolean canModify(int x, int y, int z) { return true; }
        @Override public boolean isSolid(int x, int y, int z) { return false; }
    }

    static final class FakeSelf implements SelfView {
        double x = 0, y = 64, z = 0;
        float hp = 20f;
        @Override public double x() { return x; }
        @Override public double y() { return y; }
        @Override public double z() { return z; }
        @Override public float yaw() { return 0; }
        @Override public float pitch() { return 0; }
        @Override public float health() { return hp; }
        @Override public boolean onGround() { return true; }
        @Override public boolean isSneaking() { return false; }
        @Override public int selectedSlot() { return 0; }
    }

    static final class FakeInventory implements InventoryView {
        final Map<String, Integer> items = new HashMap<String, Integer>();
        @Override public int count(String item) { Integer n = items.get(item); return n == null ? 0 : n; }
        @Override public int freeSlots() { return 8; }
        @Override public String itemInSlot(int slot) { return null; }
        void set(String item, int n) { items.put(item, n); }
    }

    static final class FakeActions implements Actions {
        int releaseCount;
        boolean stepped;
        @Override public boolean aimAt(double x, double y, double z) { return true; }
        @Override public boolean hold(String item) { return true; }
        @Override public boolean stepToward(int x, int y, int z) { stepped = true; return true; }
        @Override public boolean jump() { return true; }
        @Override public boolean placeBlock(int x, int y, int z) { return true; }
        @Override public boolean breakBlock(int x, int y, int z) { return true; }
        @Override public boolean attack() { return true; }
        @Override public boolean buy(String item) { return true; }
        @Override public void releaseAll() { releaseCount++; }
    }

    static final class FakeEnemy implements EntityView {
        final double x, y, z; final float hp;
        FakeEnemy(double x, double y, double z, float hp) { this.x = x; this.y = y; this.z = z; this.hp = hp; }
        @Override public String name() { return "enemy"; }
        @Override public double x() { return x; }
        @Override public double y() { return y; }
        @Override public double z() { return z; }
        @Override public float health() { return hp; }
        @Override public String heldItem() { return "iron_sword"; }
        @Override public boolean isAlive() { return true; }
    }

    static Blackboard board(FakeSelf self, FakeInventory inv, FakeActions actions) {
        Map<String, Integer> prices = new HashMap<String, Integer>();
        prices.put("wool", 4);
        prices.put("stone_sword", 10);
        MapProfile map = new MapProfile("test", new Vec(0, 64, 0), new Vec(4, 64, 4), new Vec(2, 64, 0),
                new Vec(-6, 64, 0), "north", prices, Arrays.asList("wool", "stone_sword"));
        return new Blackboard(new FakeClock(), new FakeWorld(), self, inv, actions, map);
    }

    static int failures;

    static void expect(String what, Blackboard bb, Goal want) {
        BotLoop loop = new BotLoop(bb, new Planner(), new TaskFactory(), Log.SILENT);
        loop.tick();   // decides
        loop.tick();   // runs the first task step
        Goal got = loop.goal();
        if (got == want) {
            System.out.println("PASS  " + what + " -> " + got);
        } else {
            failures++;
            System.out.println("FAIL  " + what + ": wanted " + want + ", got " + got);
        }
    }

    public static void main(String[] args) {
        FakeSelf self = new FakeSelf();
        FakeInventory inv = new FakeInventory();
        FakeActions actions = new FakeActions();

        FakeSelf hurt = new FakeSelf(); hurt.hp = 4f;
        expect("low health flees", board(hurt, new FakeInventory(), new FakeActions()), Goal.FLEE);

        Blackboard defend = board(new FakeSelf(), new FakeInventory(), new FakeActions());
        defend.bedExposed = true;
        defend.enemies.add(new FakeEnemy(10, 64, 0, 20));
        expect("exposed bed + enemy near -> defend", defend, Goal.DEFEND_BED);

        FakeInventory rich = new FakeInventory(); rich.set("iron_ingot", 4);
        expect("four iron and no enemy -> buy", board(new FakeSelf(), rich, new FakeActions()), Goal.BUY);

        FakeInventory wool = new FakeInventory(); wool.set("wool", 16);
        expect("wool in hand, bed bare -> build", board(new FakeSelf(), wool, new FakeActions()), Goal.BUILD_DEFENCE);

        FakeInventory fightInv = new FakeInventory(); fightInv.set("stone_sword", 1);
        Blackboard fight = board(new FakeSelf(), fightInv, new FakeActions());
        fight.enemies.add(new FakeEnemy(4, 64, 0, 10));
        expect("healthy with sword, enemy weak -> fight", fight, Goal.FIGHT);

        Blackboard gather = board(new FakeSelf(), new FakeInventory(), new FakeActions());
        gather.generatorHasLoot = true;
        expect("iron on the generator -> gather", gather, Goal.GATHER);

        FakeInventory richTwo = new FakeInventory(); richTwo.set("iron_ingot", 4);
        Blackboard sup = board(new FakeSelf(), richTwo, new FakeActions());
        sup.suppressedGoal = Goal.BUY; sup.suppressedUntil = 1000L;
        expect("buy suppressed after failures -> falls through to gather", sup, Goal.GATHER);

        FakeActions offActions = new FakeActions();
        Blackboard off = board(new FakeSelf(), new FakeInventory(), offActions);
        off.enabled = false;
        expect("kill switch -> stop", off, Goal.STOP);
        if (offActions.releaseCount == 0) { failures++; System.out.println("FAIL  stop did not release input"); }
        else System.out.println("PASS  stop released input (" + offActions.releaseCount + "x)");

        failures += NavSelfTest.run();
        failures += DiscoverySelfTest.run();
        failures += GatherTaskSelfTest.run();
        failures += BuyTaskSelfTest.run();
        failures += DefendTaskSelfTest.run();
        failures += FightSelfTest.run();
        failures += WorldModelSelfTest.run();
        failures += MissionTaskSelfTest.run();

        if (failures > 0) {
            System.out.println("FAILED " + failures + " check(s)");
            System.exit(1);
        }
        System.out.println("ALL CHECKS PASSED");
    }
}
