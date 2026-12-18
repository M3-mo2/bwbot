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
import com.m3mo2.bwbot.core.TaskState;
import com.m3mo2.bwbot.core.tasks.FightTask;
import com.m3mo2.bwbot.human.Humanizer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Headless checks for combat timing, aim gating, disengage and kill completion. */
public final class FightSelfTest {
    static int failures;

    static final class FakeClock implements Clock {
        long t;
        @Override public long tick() { return t; }
        void advance() { t++; }
    }

    static final class FakeWorld implements WorldView {
        final List<int[]> airExtra = new ArrayList<int[]>();
        void airAt(int x, int y, int z) { airExtra.add(new int[] { x, y, z }); }
        @Override public String blockId(int x, int y, int z) { return isAir(x, y, z) ? "air" : "stone"; }
        @Override public boolean isAir(int x, int y, int z) {
            if (y >= 64) return true;
            for (int[] a : airExtra) {
                if (a[0] == x && a[1] == y && a[2] == z) return true;
            }
            return false;
        }
        @Override public boolean canModify(int x, int y, int z) { return true; }
        @Override public boolean isSolid(int x, int y, int z) { return !isAir(x, y, z); }
    }

    static final class FakeSelf implements SelfView {
        float hp = 20f;
        @Override public double x() { return 0; }
        @Override public double y() { return 64; }
        @Override public double z() { return 0; }
        @Override public float yaw() { return 0; }
        @Override public float pitch() { return 0; }
        @Override public float health() { return hp; }
        @Override public boolean onGround() { return true; }
        @Override public boolean isSneaking() { return false; }
        @Override public int selectedSlot() { return 0; }
    }

    static final class FakeInventory implements InventoryView {
        @Override public int count(String item) { return 0; }
        @Override public int freeSlots() { return 8; }
        @Override public String itemInSlot(int slot) { return null; }
    }

    static final class FakeActions implements Actions {
        final FakeClock clock;
        final List<Long> attackTicks = new ArrayList<Long>();
        boolean aimOk = true;
        final List<String> holds = new ArrayList<String>();
        int aimed;
        int stepped;
        final List<int[]> steps = new ArrayList<int[]>();

        FakeActions(FakeClock clock) { this.clock = clock; }

        @Override public boolean aimAt(double x, double y, double z) {
            aimed++;
            return aimOk;
        }
        @Override public boolean hold(String item) {
            holds.add(item);
            return item != null && item.endsWith("_sword");
        }
        @Override public boolean stepToward(int x, int y, int z) {
            stepped++;
            steps.add(new int[] { x, y, z });
            return true;
        }
        @Override public boolean jump() { return true; }
        @Override public boolean placeBlock(int x, int y, int z) { return true; }
        @Override public boolean breakBlock(int x, int y, int z) { return true; }
        @Override public boolean attack() {
            attackTicks.add(clock.tick());
            return true;
        }
        @Override public boolean buy(String item) { return true; }
        @Override public void releaseAll() { }
    }

    static final class FakeEnemy implements EntityView {
        boolean alive = true;
        double x = 2.5;
        double y = 64;
        double z = 0;
        @Override public String name() { return "enemy"; }
        @Override public double x() { return x; }
        @Override public double y() { return y; }
        @Override public double z() { return z; }
        @Override public float health() { return 10f; }
        @Override public String heldItem() { return "iron_sword"; }
        @Override public boolean isAlive() { return alive; }
    }

    static final class Fixture {
        final FakeClock clock = new FakeClock();
        final FakeWorld world = new FakeWorld();
        final FakeSelf self = new FakeSelf();
        final FakeActions actions = new FakeActions(clock);
        final FakeEnemy enemy = new FakeEnemy();
        final Blackboard bb;
        final FightTask task;

        Fixture() {
            Map<String, Integer> prices = new HashMap<String, Integer>();
            MapProfile map = new MapProfile("test", new Vec(0, 64, 0), new Vec(4, 64, 4), new Vec(2, 64, 0),
                    new Vec(-6, 64, 0), "north", prices, Arrays.asList("wool", "stone_sword"));
            bb = new Blackboard(clock, world, self, new FakeInventory(), actions, map);
            bb.enemies.add(enemy);
            task = new FightTask(new Humanizer(new Random(42L)));
        }

        TaskState step() {
            TaskState state = task.tick(bb);
            clock.advance();
            return state;
        }
    }

    static void check(String what, boolean ok, String detail) {
        if (ok) {
            System.out.println("PASS  " + what);
        } else {
            failures++;
            System.out.println("FAIL  " + what + (detail == null ? "" : ": " + detail));
        }
    }

    public static int run() {
        failures = 0;

        Fixture reaction = new Fixture();
        while (reaction.actions.attackTicks.isEmpty() && reaction.clock.tick() < 20) {
            reaction.step();
        }
        long first = reaction.actions.attackTicks.isEmpty() ? -1 : reaction.actions.attackTicks.get(0);
        check("first attack after 2..5 tick reaction",
                first >= 2 && first <= 5, "firstAttackTick=" + first);

        Fixture spacing = new Fixture();
        for (int i = 0; i < 200; i++) spacing.step();
        long minGap = Long.MAX_VALUE;
        for (int i = 1; i < spacing.actions.attackTicks.size(); i++) {
            long gap = spacing.actions.attackTicks.get(i) - spacing.actions.attackTicks.get(i - 1);
            if (gap < minGap) minGap = gap;
        }
        check("consecutive attacks at least 10 ticks apart",
                spacing.actions.attackTicks.size() >= 2 && minGap >= 10,
                "attacks=" + spacing.actions.attackTicks.size() + " minGap=" + minGap);

        Fixture lowHp = new Fixture();
        lowHp.step();
        lowHp.self.hp = 8f;
        TaskState hpState = lowHp.task.tick(lowHp.bb);
        check("hp <= 8 returns FAILED on that tick",
                hpState == TaskState.FAILED && "disengage".equals(lowHp.task.failure()),
                "state=" + hpState + " reason=" + lowHp.task.failure());

        Fixture kill = new Fixture();
        kill.step();
        kill.enemy.alive = false;
        TaskState killState = kill.task.tick(kill.bb);
        check("dead target returns DONE", killState == TaskState.DONE, "state=" + killState);

        Fixture noAim = new Fixture();
        noAim.actions.aimOk = false;
        for (int i = 0; i < 20; i++) noAim.step();
        boolean noneWhileAimingFailed = noAim.actions.attackTicks.isEmpty();
        noAim.actions.aimOk = true;
        for (int i = 0; i < 5 && noAim.actions.attackTicks.isEmpty(); i++) noAim.step();
        check("aimAt false suppresses attack, true allows it",
                noneWhileAimingFailed && !noAim.actions.attackTicks.isEmpty(),
                "attacksWhileFalse=" + noAim.actions.attackTicks.size());

        Fixture unsafeSide = new Fixture();
        unsafeSide.enemy.x = 3;
        unsafeSide.world.airAt(3, 63, 2);
        for (int i = 0; i < 5; i++) unsafeSide.step();
        boolean steppedIntoAirBelow = false;
        boolean steppedSafeSide = false;
        for (int[] step : unsafeSide.actions.steps) {
            if (step[0] == 3 && step[1] == 64 && step[2] == 2) steppedIntoAirBelow = true;
            if (step[0] == 3 && step[1] == 64 && step[2] == -2) steppedSafeSide = true;
        }
        check("does not step on a cell with air below",
                !unsafeSide.actions.steps.isEmpty() && !steppedIntoAirBelow && steppedSafeSide,
                "steps=" + unsafeSide.actions.steps.size()
                        + " intoAirBelow=" + steppedIntoAirBelow + " safeSide=" + steppedSafeSide);

        Fixture chase = new Fixture();
        chase.enemy.x = 5;
        chase.step();
        boolean chased = !chase.actions.steps.isEmpty()
                && chase.actions.steps.get(0)[0] == 5
                && chase.actions.steps.get(0)[1] == 64
                && chase.actions.steps.get(0)[2] == 0;
        check("chases when enemy is 5 blocks away", chased,
                "steps=" + chase.actions.steps.size()
                        + (chase.actions.steps.isEmpty() ? ""
                        : " first=" + chase.actions.steps.get(0)[0] + ","
                          + chase.actions.steps.get(0)[1] + "," + chase.actions.steps.get(0)[2]));

        Fixture blocked = new Fixture();
        blocked.enemy.x = 3;
        blocked.world.airAt(3, 63, 2);
        blocked.world.airAt(3, 63, -2);
        for (int i = 0; i < 10; i++) blocked.step();
        check("stops moving when both sides are unsafe",
                blocked.actions.stepped == 0 && blocked.actions.aimed > 0,
                "stepped=" + blocked.actions.stepped + " aimed=" + blocked.actions.aimed);

        Fixture armed = new Fixture();
        armed.step();
        boolean triedSword = false;
        for (String h : armed.actions.holds) if (h != null && h.endsWith("_sword")) triedSword = true;
        check("fight holds a sword before swinging (not wool / empty hand)", triedSword,
                "holds=" + armed.actions.holds);

        Fixture outOfReach = new Fixture();
        outOfReach.enemy.x = 5.5;
        for (int i = 0; i < 25; i++) outOfReach.step();
        check("no swing while the enemy is out of reach (5.5 blocks) -> walks instead",
                outOfReach.actions.attackTicks.isEmpty() && outOfReach.actions.stepped > 0,
                "attacks=" + outOfReach.actions.attackTicks.size() + " steps=" + outOfReach.actions.stepped);

        return failures;
    }

    public static void main(String[] args) {
        if (run() > 0) {
            System.out.println("FAILED " + failures + " check(s)");
            System.exit(1);
        }
        System.out.println("ALL CHECKS PASSED");
    }
}
