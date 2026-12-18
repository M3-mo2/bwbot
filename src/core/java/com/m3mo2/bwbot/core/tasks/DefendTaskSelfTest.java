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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Headless checks for DefendTask: bed ring order, skipping, wool failure, retries and placement failure. */
public final class DefendTaskSelfTest {
    private static int failures;

    static final class FakeClock implements Clock {
        long t;
        @Override public long tick() { return t; }
    }

    static final class FakeWorld implements WorldView {
        final Set<String> filled = new HashSet<String>();
        @Override public String blockId(int x, int y, int z) { return isAir(x, y, z) ? "air" : "wool"; }
        @Override public boolean isAir(int x, int y, int z) { return y >= 64 && !filled.contains(x + "," + y + "," + z); }
        @Override public boolean canModify(int x, int y, int z) { return true; }
        @Override public boolean isSolid(int x, int y, int z) { return false; }
    }

    static final class FakeSelf implements SelfView {
        double x = 4.5, y = 64, z = 2.5;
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
        @Override public int count(String item) { return 0; }
        @Override public int freeSlots() { return 8; }
        @Override public String itemInSlot(int slot) { return null; }
    }

    static final class FakeActions implements Actions {
        final List<String> placed = new ArrayList<String>();
        final List<String> holds = new ArrayList<String>();
        boolean holdOk = true;
        String refuseCell;
        @Override public boolean aimAt(double x, double y, double z) { return true; }
        @Override public boolean hold(String item) { holds.add(item); return holdOk; }
        @Override public boolean stepToward(int x, int y, int z) { return true; }
        @Override public boolean jump() { return true; }
        @Override public boolean placeBlock(int x, int y, int z) {
            String key = x + "," + y + "," + z;
            if (key.equals(refuseCell)) return false;
            placed.add(key);
            return true;
        }
        @Override public boolean breakBlock(int x, int y, int z) { return true; }
        @Override public boolean attack() { return true; }
        @Override public boolean buy(String item) { return true; }
        @Override public void releaseAll() { }
    }

    private static void check(String what, boolean ok, String detail) {
        if (ok) {
            System.out.println("PASS  " + what);
        } else {
            failures++;
            System.out.println("FAIL  " + what + (detail == null ? "" : ": " + detail));
        }
    }

    private static Blackboard board(FakeWorld world, FakeSelf self, FakeActions actions, String rushSide) {
        Map<String, Integer> prices = new HashMap<String, Integer>();
        MapProfile map = new MapProfile("test", new Vec(0, 64, 0), new Vec(4, 64, 4), new Vec(2, 64, 0),
                new Vec(-6, 64, 0), rushSide, prices, Arrays.asList("wool", "stone_sword"));
        return new Blackboard(new FakeClock(), world, self, new FakeInventory(), actions, map);
    }

    private static TaskState runToEnd(DefendTask task, Blackboard bb) {
        TaskState state = TaskState.RUNNING;
        for (int i = 0; i < 250 && state == TaskState.RUNNING; i++) {
            state = task.tick(bb);
        }
        return state;
    }

    public static int run() {
        failures = 0;

        FakeWorld worldA = new FakeWorld();
        FakeActions actionsA = new FakeActions();
        DefendTask taskA = new DefendTask();
        TaskState stateA = runToEnd(taskA, board(worldA, new FakeSelf(), actionsA, "north"));
        check("empty world places 8 blocks, first on rush side, DONE",
                stateA == TaskState.DONE && actionsA.placed.size() == 8
                        && "4,64,3".equals(actionsA.placed.get(0)),
                "state=" + stateA + " placed=" + actionsA.placed);

        FakeWorld worldB = new FakeWorld();
        worldB.filled.add("4,64,3");
        FakeActions actionsB = new FakeActions();
        DefendTask taskB = new DefendTask();
        TaskState stateB = runToEnd(taskB, board(worldB, new FakeSelf(), actionsB, "north"));
        check("one filled cell is skipped (7 placements)",
                stateB == TaskState.DONE && actionsB.placed.size() == 7
                        && !actionsB.placed.contains("4,64,3"),
                "state=" + stateB + " placed=" + actionsB.placed);

        FakeActions actionsC = new FakeActions();
        actionsC.holdOk = false;
        DefendTask taskC = new DefendTask();
        TaskState stateC = taskC.tick(board(new FakeWorld(), new FakeSelf(), actionsC, "north"));
        check("hold(\"wool\") false fails no wool on first tick",
                stateC == TaskState.FAILED && "no wool".equals(taskC.failure()),
                "state=" + stateC + " reason=" + taskC.failure());

        FakeSelf selfD = new FakeSelf();
        selfD.x = 4.5; selfD.y = 64; selfD.z = 3.5;
        FakeActions actionsD = new FakeActions();
        DefendTask taskD = new DefendTask();
        TaskState stateD = runToEnd(taskD, board(new FakeWorld(), selfD, actionsD, "north"));
        check("bot feet on ring cell skips that cell",
                stateD == TaskState.DONE && actionsD.placed.size() == 7
                        && !actionsD.placed.contains("4,64,3"),
                "state=" + stateD + " placed=" + actionsD.placed);

        FakeActions actionsE = new FakeActions();
        actionsE.refuseCell = "4,64,3";
        DefendTask taskE = new DefendTask();
        TaskState stateE = runToEnd(taskE, board(new FakeWorld(), new FakeSelf(), actionsE, "north"));
        check("cell refusing 3 times fails naming coordinates",
                stateE == TaskState.FAILED && "cannot place at 4,64,3".equals(taskE.failure())
                        && actionsE.holds.size() == 3,
                "state=" + stateE + " reason=" + taskE.failure() + " attempts=" + actionsE.holds.size());

        return failures;
    }

    public static void main(String[] args) {
        int failed = run();
        if (failed > 0) {
            System.out.println("DEFEND FAILED " + failed + " check(s)");
            System.exit(1);
        }
        System.out.println("DEFEND ALL CHECKS PASSED");
    }
}
