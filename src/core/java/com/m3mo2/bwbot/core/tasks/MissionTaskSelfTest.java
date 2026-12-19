package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.Actions;
import com.m3mo2.bwbot.api.Clock;
import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.InventoryView;
import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.SelfView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Goal;
import com.m3mo2.bwbot.core.Mission;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskFactory;
import com.m3mo2.bwbot.core.TaskState;
import com.m3mo2.bwbot.core.model.WorldModel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MissionTaskSelfTest {
    private static int failures;

    static final class FakeClock implements Clock {
        long t;
        @Override public long tick() { return t; }
        void advance(int n) { t += n; }
    }

    static final class FakeWorld implements WorldView {
        final Set<String> solid = new HashSet<String>();

        void floor(int x0, int x1, int z0, int z1, int y) {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) solid.add(x + "," + y + "," + z);
            }
        }

        @Override public String blockId(int x, int y, int z) {
            return isSolid(x, y, z) ? "stone" : "air";
        }
        @Override public boolean isAir(int x, int y, int z) { return !isSolid(x, y, z); }
        @Override public boolean canModify(int x, int y, int z) { return true; }
        @Override public boolean isSolid(int x, int y, int z) { return solid.contains(x + "," + y + "," + z); }
    }

    static final class FakeSelf implements SelfView {
        double x = 0.5, y = 64, z = 0.5;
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
        final Map<String, Integer> items = new HashMap<String, Integer>();
        @Override public int count(String item) {
            Integer n = items.get(item);
            return n == null ? 0 : n.intValue();
        }
        @Override public int freeSlots() { return 8; }
        @Override public String itemInSlot(int slot) { return null; }
        void set(String item, int n) { items.put(item, Integer.valueOf(n)); }
    }

    static final class FakeActions implements Actions {
        boolean holdOk = true;
        FakeWorld world;
        final List<String> holds = new ArrayList<String>();
        final List<String> placed = new ArrayList<String>();
        final List<String> steps = new ArrayList<String>();
        int attackCalls;
        @Override public boolean aimAt(double x, double y, double z) { return true; }
        @Override public boolean hold(String item) {
            holds.add(item);
            return holdOk;
        }
        @Override public boolean stepToward(int x, int y, int z) {
            steps.add(x + "," + y + "," + z);
            return false;
        }
        @Override public boolean jump() { return true; }
        @Override public boolean placeBlock(int x, int y, int z) {
            placed.add(x + "," + y + "," + z);
            if (world != null) world.solid.add(x + "," + y + "," + z);
            return true;
        }
        @Override public boolean breakBlock(int x, int y, int z) { return true; }
        @Override public boolean attack() { attackCalls++; return true; }
        @Override public boolean buy(String item) { return true; }
        @Override public void releaseAll() { }
    }

    static final class FakeEntity implements EntityView {
        final String name;
        final double x, y, z;
        FakeEntity(String name, double x, double y, double z) {
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
        }
        @Override public String name() { return name; }
        @Override public double x() { return x; }
        @Override public double y() { return y; }
        @Override public double z() { return z; }
        @Override public float health() { return 20f; }
        @Override public String heldItem() { return null; }
        @Override public boolean isAlive() { return true; }
    }

    private static void check(String what, boolean ok, String detail) {
        if (ok) {
            System.out.println("PASS  " + what);
        } else {
            failures++;
            System.out.println("FAIL  " + what + (detail == null ? "" : ": " + detail));
        }
    }

    private static Blackboard board(FakeClock clock, FakeWorld world, FakeSelf self,
                                    FakeInventory inv, FakeActions actions) {
        Map<String, Integer> prices = new HashMap<String, Integer>();
        MapProfile map = new MapProfile("test", new Vec(0, 64, 0), new Vec(4, 64, 4), new Vec(2, 64, 0),
                new Vec(-6, 64, 0), "north", prices, Arrays.asList("wool", "stone_sword"));
        actions.world = world;
        return new Blackboard(clock, world, self, inv, actions, map);
    }

    private static WorldModel bridgeModel(FakeWorld world) {
        return WorldModel.scan(world, new Vec(0, 64, 0), Collections.<EntityView>emptyList(), 20);
    }

    public static int run() {
        failures = 0;

        FakeWorld bridgeWorld = new FakeWorld();
        bridgeWorld.floor(-3, 0, -3, 3, 63);
        bridgeWorld.floor(8, 12, -2, 2, 63);
        FakeClock bridgeClock = new FakeClock();
        FakeSelf bridgeSelf = new FakeSelf();
        FakeInventory bridgeInv = new FakeInventory();
        bridgeInv.set("wool", 16);
        FakeActions bridgeActions = new FakeActions();
        Blackboard bridgeBb = board(bridgeClock, bridgeWorld, bridgeSelf, bridgeInv, bridgeActions);
        bridgeBb.model = bridgeModel(bridgeWorld);
        bridgeBb.mission = Mission.BRIDGE_TO_MID;
        MissionTask bridgeTask = new MissionTask();
        TaskState bridgeFirst = bridgeTask.tick(bridgeBb);
        bridgeClock.advance(1);
        TaskState bridgeState = bridgeTask.tick(bridgeBb);
        check("bridge places a block under the next step when there is air below",
                bridgeFirst == TaskState.RUNNING && bridgeState == TaskState.RUNNING
                        && bridgeActions.placed.contains("1,63,0")
                        && bridgeActions.steps.contains("1,64,0")
                        && bridgeActions.holds.contains("wool"),
                "state=" + bridgeState + " placed=" + bridgeActions.placed
                        + " steps=" + bridgeActions.steps + " holds=" + bridgeActions.holds);

        FakeClock noWoolClock = new FakeClock();
        FakeActions noWoolActions = new FakeActions();
        noWoolActions.holdOk = false;
        Blackboard noWoolBb = board(noWoolClock, bridgeWorld, new FakeSelf(), new FakeInventory(), noWoolActions);
        noWoolBb.model = bridgeModel(bridgeWorld);
        noWoolBb.mission = Mission.BRIDGE_TO_MID;
        MissionTask noWoolTask = new MissionTask();
        TaskState noWoolState = noWoolTask.tick(noWoolBb);
        check("bridge fails with no wool",
                noWoolState == TaskState.FAILED && "no wool".equals(noWoolTask.failure()),
                "state=" + noWoolState + " reason=" + noWoolTask.failure());

        FakeWorld gemWorld = new FakeWorld();
        gemWorld.floor(-3, 8, -3, 3, 63);
        List<EntityView> gemEntities = new ArrayList<EntityView>();
        gemEntities.add(new FakeEntity("item.emerald", 5, 65, 0));
        WorldModel gemModel = WorldModel.scan(gemWorld, new Vec(0, 64, 0), gemEntities, 20);
        FakeClock gemClock = new FakeClock();
        FakeInventory gemInv = new FakeInventory();
        FakeActions gemActions = new FakeActions();
        Blackboard gemBb = board(gemClock, gemWorld, new FakeSelf(), gemInv, gemActions);
        gemBb.model = gemModel;
        GetEmeraldTask gemTask = new GetEmeraldTask();
        TaskState gemBefore = gemTask.tick(gemBb);
        gemInv.set("emerald", 1);
        gemClock.advance(1);
        TaskState gemAfter = gemTask.tick(gemBb);
        check("get-emerald walks to the site and finishes when emerald count grows",
                gemBefore == TaskState.RUNNING && gemAfter == TaskState.DONE
                        && !gemActions.steps.isEmpty(),
                "before=" + gemBefore + " after=" + gemAfter + " steps=" + gemActions.steps);

        FakeClock timeoutClock = new FakeClock();
        Blackboard timeoutBb = board(timeoutClock, gemWorld, new FakeSelf(), new FakeInventory(), new FakeActions());
        GetEmeraldTask timeoutTask = new GetEmeraldTask();
        TaskState timeoutState = TaskState.RUNNING;
        for (int i = 0; i < 200 && timeoutState == TaskState.RUNNING; i++) {
            timeoutClock.advance(1);
            timeoutState = timeoutTask.tick(timeoutBb);
        }
        check("get-emerald fails no emerald after 200 ticks",
                timeoutState == TaskState.FAILED && "no emerald".equals(timeoutTask.failure()),
                "state=" + timeoutState + " reason=" + timeoutTask.failure());

        TaskFactory factory = new TaskFactory();
        Blackboard factoryBb = board(new FakeClock(), bridgeWorld, new FakeSelf(),
                new FakeInventory(), new FakeActions());
        boolean allNonNull = true;
        StringBuilder missing = new StringBuilder();
        for (Goal goal : Goal.values()) {
            Task task = factory.create(goal, factoryBb);
            if (task == null) {
                allNonNull = false;
                missing.append(goal).append(" ");
            }
        }
        check("TaskFactory returns non-null for every goal", allNonNull, "missing=" + missing);

        return failures;
    }

    public static void main(String[] args) {
        int failed = run();
        if (failed > 0) {
            System.out.println("MISSIONS FAILED " + failed + " check(s)");
            System.exit(1);
        }
        System.out.println("MISSIONS ALL CHECKS PASSED");
    }
}
