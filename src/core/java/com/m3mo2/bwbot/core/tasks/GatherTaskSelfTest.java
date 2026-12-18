package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.Actions;
import com.m3mo2.bwbot.api.Clock;
import com.m3mo2.bwbot.api.InventoryView;
import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.SelfView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.TaskState;

import java.util.Arrays;
import java.util.Collections;

/** Headless checks for GatherTask: walk to the generator, finish on 12 iron, fail after 400 idle ticks. */
public final class GatherTaskSelfTest {
    private static int failures;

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
        @Override public double x() { return x; }
        @Override public double y() { return y; }
        @Override public double z() { return z; }
        @Override public float yaw() { return 0; }
        @Override public float pitch() { return 0; }
        @Override public float health() { return 20f; }
        @Override public boolean onGround() { return true; }
        @Override public boolean isSneaking() { return false; }
        @Override public int selectedSlot() { return 0; }
    }

    static final class FakeInventory implements InventoryView {
        int iron;
        @Override public int count(String item) { return "iron_ingot".equals(item) ? iron : 0; }
        @Override public int freeSlots() { return 8; }
        @Override public String itemInSlot(int slot) { return null; }
    }

    static final class FakeActions implements Actions {
        int stepCalls;
        int lastX, lastY, lastZ;
        int aimCalls;
        int releaseCalls;
        @Override public boolean aimAt(double x, double y, double z) { aimCalls++; return true; }
        @Override public boolean hold(String item) { return true; }
        @Override public boolean stepToward(int x, int y, int z) {
            stepCalls++;
            lastX = x; lastY = y; lastZ = z;
            return false;
        }
        @Override public boolean jump() { return true; }
        @Override public boolean placeBlock(int x, int y, int z) { return true; }
        @Override public boolean breakBlock(int x, int y, int z) { return true; }
        @Override public boolean attack() { return true; }
        @Override public boolean buy(String item) { return true; }
        @Override public void releaseAll() { releaseCalls++; }
    }

    private static void check(String what, boolean ok, String detail) {
        if (ok) {
            System.out.println("PASS  " + what);
        } else {
            failures++;
            System.out.println("FAIL  " + what + (detail == null ? "" : ": " + detail));
        }
    }

    private static Blackboard board(FakeClock clock, FakeSelf self, FakeInventory inv, FakeActions actions, Vec gen) {
        MapProfile map = new MapProfile("test", new Vec(0, 64, 0), new Vec(4, 64, 4), gen, new Vec(-6, 64, 0),
                "north", Collections.<String, Integer>emptyMap(), Arrays.asList("wool"));
        Blackboard bb = new Blackboard(clock, new FakeWorld(), self, inv, actions, map);
        bb.generator = gen;
        return bb;
    }

    public static int run() {
        failures = 0;
        Vec gen = new Vec(10, 64, 0);

        FakeClock clockA = new FakeClock();
        FakeSelf selfA = new FakeSelf();
        FakeActions actionsA = new FakeActions();
        Blackboard bbA = board(clockA, selfA, new FakeInventory(), actionsA, gen);
        TaskState stateA = new GatherTask(12).tick(bbA);
        check("walks to generator when far",
                stateA == TaskState.RUNNING && actionsA.stepCalls == 1
                        && actionsA.lastX == gen.x && actionsA.lastY == gen.y && actionsA.lastZ == gen.z,
                "state=" + stateA + " steps=" + actionsA.stepCalls
                        + " target=" + actionsA.lastX + "," + actionsA.lastY + "," + actionsA.lastZ);

        FakeClock clockB = new FakeClock();
        FakeSelf selfB = new FakeSelf();
        selfB.x = gen.x; selfB.y = gen.y; selfB.z = gen.z;
        FakeInventory invB = new FakeInventory();
        invB.iron = 11;
        Blackboard bbB = board(clockB, selfB, invB, new FakeActions(), gen);
        GatherTask taskB = new GatherTask(12);
        TaskState before = taskB.tick(bbB);
        invB.iron = 12;
        clockB.advance(1);
        TaskState after = taskB.tick(bbB);
        check("returns DONE once 12 iron are in the inventory",
                before == TaskState.RUNNING && after == TaskState.DONE,
                "before=" + before + " after=" + after);

        FakeClock clockC = new FakeClock();
        FakeSelf selfC = new FakeSelf();
        selfC.x = gen.x; selfC.y = gen.y; selfC.z = gen.z;
        Blackboard bbC = board(clockC, selfC, new FakeInventory(), new FakeActions(), gen);
        GatherTask taskC = new GatherTask(12);
        TaskState stateC = TaskState.RUNNING;
        for (int i = 0; i < 400 && stateC == TaskState.RUNNING; i++) {
            clockC.advance(1);
            stateC = taskC.tick(bbC);
        }
        check("returns FAILED after 400 ticks without iron",
                stateC == TaskState.FAILED && "no iron at generator after 400 ticks".equals(taskC.failure()),
                "state=" + stateC + " reason=" + taskC.failure());

        return failures;
    }

    public static void main(String[] args) {
        int failed = run();
        if (failed > 0) {
            System.out.println("GATHER FAILED " + failed + " check(s)");
            System.exit(1);
        }
        System.out.println("GATHER ALL CHECKS PASSED");
    }
}
