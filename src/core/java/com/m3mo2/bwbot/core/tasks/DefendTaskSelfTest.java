package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.Actions;
import com.m3mo2.bwbot.api.Clock;
import com.m3mo2.bwbot.api.InventoryView;
import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.SelfView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Goal;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskFactory;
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
        final Map<String, String> ids = new HashMap<String, String>();
        @Override public String blockId(int x, int y, int z) {
            String id = ids.get(x + "," + y + "," + z);
            return id != null ? id : (isAir(x, y, z) ? "air" : "wool");
        }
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
        final List<String> steps = new ArrayList<String>();
        boolean holdOk = true;
        FakeSelf moveSelf;
        FakeWorld world;
        int aimDelayTicks;
        String refuseCell;
        @Override public boolean aimAt(double x, double y, double z) { return true; }
        @Override public boolean aimedAt(double x, double y, double z) {
            if (aimDelayTicks > 0) { aimDelayTicks--; return false; }
            return true;
        }
        @Override public boolean hold(String item) { holds.add(item); return holdOk; }
        @Override public boolean stepToward(int x, int y, int z) {
            steps.add(x + "," + y + "," + z);
            if (moveSelf != null) { moveSelf.x = x + 0.5; moveSelf.y = y; moveSelf.z = z + 0.5; }
            return true;
        }
        @Override public boolean jump() { return true; }
        @Override public boolean placeBlock(int x, int y, int z) {
            String key = x + "," + y + "," + z;
            if (key.equals(refuseCell)) return false;
            placed.add(key);
            if (world != null) world.filled.add(key);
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
        actions.moveSelf = self;
        actions.world = world;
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
        check("bot feet on a ring cell steps off the ring, then places all 8 (never walls itself in)",
                stateD == TaskState.DONE && actionsD.placed.size() == 8
                        && !actionsD.steps.isEmpty() && !"4,64,3".equals(actionsD.steps.get(0)),
                "state=" + stateD + " placed=" + actionsD.placed.size() + " firstStep="
                        + (actionsD.steps.isEmpty() ? "-" : actionsD.steps.get(0)));

        FakeActions actionsAim = new FakeActions();
        actionsAim.aimDelayTicks = 5;
        DefendTask taskAim = new DefendTask();
        Blackboard boardAim = board(new FakeWorld(), new FakeSelf(), actionsAim, "north");
        TaskState early = TaskState.RUNNING;
        boolean failedWhileTurning = false;
        for (int i = 0; i < 5; i++) {
            early = taskAim.tick(boardAim);
            if (early == TaskState.FAILED) failedWhileTurning = true;
        }
        TaskState stateAim = runToEnd(taskAim, boardAim);
        check("turning the camera is not a failed placement (5 ticks of aiming -> still places all 8)",
                !failedWhileTurning && early == TaskState.RUNNING && actionsAim.aimDelayTicks == 0
                        && stateAim == TaskState.DONE && actionsAim.placed.size() == 8,
                "early=" + early + " failedWhileTurning=" + failedWhileTurning + " state=" + stateAim
                        + " placed=" + actionsAim.placed.size());

        FakeActions actionsE = new FakeActions();
        actionsE.refuseCell = "4,64,3";
        DefendTask taskE = new DefendTask();
        TaskState stateE = runToEnd(taskE, board(new FakeWorld(), new FakeSelf(), actionsE, "north"));
        check("cell refusing 3 times fails naming coordinates",
                stateE == TaskState.FAILED && "cannot place at 4,64,3".equals(taskE.failure())
                        && actionsE.holds.size() == 3,
                "state=" + stateE + " reason=" + taskE.failure() + " attempts=" + actionsE.holds.size());

        FakeWorld worldF = new FakeWorld();
        worldF.ids.put("5,64,4", "bed");
        FakeActions actionsF = new FakeActions();
        DefendTask taskF = new DefendTask();
        TaskState stateF = runToEnd(taskF, board(worldF, new FakeSelf(), actionsF, "north"));
        Set<String> uniqueF = new HashSet<String>(actionsF.placed);
        check("two-cell bed places 10 unique ring cells, first on rush side, DONE",
                stateF == TaskState.DONE && actionsF.placed.size() == 10
                        && uniqueF.size() == 10
                        && "4,64,3".equals(actionsF.placed.get(0))
                        && !actionsF.placed.contains("4,64,4")
                        && !actionsF.placed.contains("5,64,4"),
                "state=" + stateF + " placed=" + actionsF.placed);

        FakeWorld worldG = new FakeWorld();
        worldG.ids.put("4,64,3", "wool");
        FakeActions actionsZ = new FakeActions();
        DefendTask taskZ = new DefendTask();
        TaskState stateZ = runToEnd(taskZ, board(worldG, new FakeSelf(), actionsZ, "north"));
        check("non-air block id is treated as filled and skipped",
                stateZ == TaskState.DONE && actionsZ.placed.size() == 7
                        && !actionsZ.placed.contains("4,64,3"),
                "state=" + stateZ + " placed=" + actionsZ.placed);

        FakeSelf selfH = new FakeSelf();
        selfH.x = 20.5; selfH.y = 64; selfH.z = 2.5;
        FakeActions actionsH = new FakeActions();
        DefendTask taskH = new DefendTask();
        TaskState stateH = taskH.tick(board(new FakeWorld(), selfH, actionsH, "north"));
        String firstStepH = actionsH.steps.isEmpty() ? "" : actionsH.steps.get(0);
        boolean stepIsRingCell = false;
        for (int[] r : DefendTask.ring(new Vec(4, 64, 4), "north")) {
            if (firstStepH.equals(r[0] + "," + r[1] + "," + r[2])) stepIsRingCell = true;
        }
        check("far cell walks to a standable cell OUTSIDE the ring instead of placing",
                stateH == TaskState.RUNNING && actionsH.placed.isEmpty() && !actionsH.steps.isEmpty()
                        && !stepIsRingCell,
                "state=" + stateH + " steps=" + actionsH.steps + " placed=" + actionsH.placed);

        WorldView noFloor = new WorldView() {
            @Override public String blockId(int x, int y, int z) { return "air"; }
            @Override public boolean isAir(int x, int y, int z) { return true; }
            @Override public boolean canModify(int x, int y, int z) { return true; }
            @Override public boolean isSolid(int x, int y, int z) { return false; }
        };
        FakeActions actionsI = new FakeActions();
        DefendTask taskI = new DefendTask();
        FakeSelf selfI = new FakeSelf();
        Map<String, Integer> pricesI = new HashMap<String, Integer>();
        MapProfile mapI = new MapProfile("test", new Vec(0, 64, 0), new Vec(4, 64, 4), new Vec(2, 64, 0),
                new Vec(-6, 64, 0), "north", pricesI, Arrays.asList("wool"));
        Blackboard boardI = new Blackboard(new FakeClock(), noFloor, selfI, new FakeInventory(), actionsI, mapI);
        TaskState stateI = runToEnd(taskI, boardI);
        check("cell with no standable spot nearby is skipped",
                stateI == TaskState.DONE && actionsI.placed.isEmpty() && actionsI.steps.isEmpty(),
                "state=" + stateI + " placed=" + actionsI.placed + " steps=" + actionsI.steps);

        TaskFactory factory = new TaskFactory();
        Task buildTask = factory.create(Goal.BUILD_DEFENCE,
                board(new FakeWorld(), new FakeSelf(), new FakeActions(), "north"));
        check("BUILD_DEFENCE uses DefendTask", "defend".equals(buildTask.id()), "task=" + buildTask.id());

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
