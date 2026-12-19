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
import com.m3mo2.bwbot.core.model.BedStatus;
import com.m3mo2.bwbot.core.model.WorldModel;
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

    static final class FakeNamedEntity implements EntityView {
        final String name; final double x, y, z;
        FakeNamedEntity(String name, double x, double y, double z) {
            this.name = name; this.x = x; this.y = y; this.z = z;
        }
        @Override public String name() { return name; }
        @Override public double x() { return x; }
        @Override public double y() { return y; }
        @Override public double z() { return z; }
        @Override public float health() { return 20f; }
        @Override public String heldItem() { return null; }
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

        Map<String, Integer> noGenPrices = new HashMap<String, Integer>();
        noGenPrices.put("wool", 4);
        MapProfile noGenMap = new MapProfile("nog", new Vec(0, 64, 0), new Vec(4, 64, 4), null,
                new Vec(-6, 64, 0), "north", noGenPrices, Arrays.asList("wool"));
        Blackboard noGen = new Blackboard(new FakeClock(), new FakeWorld(), new FakeSelf(),
                new FakeInventory(), new FakeActions(), noGenMap);
        expect("generator unknown -> search instead of standing idle", noGen, Goal.SEARCH);

        FakeInventory fullPocket = new FakeInventory(); fullPocket.set("iron_ingot", 12);
        Blackboard noShop = new Blackboard(new FakeClock(), new FakeWorld(), new FakeSelf(), fullPocket,
                new FakeActions(), noGenMap);
        noShop.map = new MapProfile("nog", new Vec(0, 64, 0), new Vec(4, 64, 4), new Vec(2, 64, 0), null,
                "north", noGenPrices, Arrays.asList("wool"));
        expect("12 iron and no shop -> search for the shop", noShop, Goal.SEARCH);

        Blackboard searchDone = board(new FakeSelf(), new FakeInventory(), new FakeActions());
        searchDone.shop = new Vec(-6, 64, 0);
        com.m3mo2.bwbot.core.TaskState searchState = new com.m3mo2.bwbot.core.tasks.SearchTask().tick(searchDone);
        if (searchState == com.m3mo2.bwbot.core.TaskState.DONE) {
            System.out.println("PASS  search ends as soon as the shop is known");
        } else {
            failures++;
            System.out.println("FAIL  search with shop known: " + searchState);
        }

        FakeActions offActions = new FakeActions();
        Blackboard off = board(new FakeSelf(), new FakeInventory(), offActions);
        off.enabled = false;
        expect("kill switch -> stop", off, Goal.STOP);
        if (offActions.releaseCount == 0) { failures++; System.out.println("FAIL  stop did not release input"); }
        else System.out.println("PASS  stop released input (" + offActions.releaseCount + "x)");

        Planner planner = new Planner();

        FakeInventory goneWool = new FakeInventory(); goneWool.set("wool", 16);
        Blackboard goneNoDefence = board(new FakeSelf(), goneWool, new FakeActions());
        goneNoDefence.bedStatus = BedStatus.GONE;
        goneNoDefence.bed = new Vec(4, 64, 4);
        goneNoDefence.enemies.add(new FakeEnemy(10, 64, 0, 20));
        if (planner.score(goneNoDefence, Goal.DEFEND_BED) != 0
                || planner.score(goneNoDefence, Goal.BUILD_DEFENCE) != 0) {
            failures++;
            System.out.println("FAIL  bed GONE still scores DEFEND_BED/BUILD_DEFENCE");
        } else {
            System.out.println("PASS  bed GONE scores DEFEND_BED/BUILD_DEFENCE as 0");
        }
        expect("bed GONE + wool + enemy near -> does not defend/build", goneNoDefence, Goal.GATHER);

        Blackboard goneRush = board(new FakeSelf(), new FakeInventory(), new FakeActions());
        goneRush.bedStatus = BedStatus.GONE;
        goneRush.bed = new Vec(4, 64, 4);
        goneRush.enemyBeds.add(new Vec(30, 64, 0));
        expect("bed GONE + enemy bed known -> rush enemy bed", goneRush, Goal.RUSH_BED);

        FakeInventory goneBuyInv = new FakeInventory(); goneBuyInv.set("iron_ingot", 10);
        Blackboard goneBuy = board(new FakeSelf(), goneBuyInv, new FakeActions());
        goneBuy.bedStatus = BedStatus.GONE;
        expect("bed GONE, no enemy bed, 10 iron -> buy sword", goneBuy, Goal.BUY);

        FakeInventory goneGatherInv = new FakeInventory(); goneGatherInv.set("iron_ingot", 4);
        Blackboard goneGather = board(new FakeSelf(), goneGatherInv, new FakeActions());
        goneGather.bedStatus = BedStatus.GONE;
        expect("bed GONE, no enemy bed, cannot afford sword -> gather", goneGather, Goal.GATHER);

        FakeInventory goneFightInv = new FakeInventory(); goneFightInv.set("stone_sword", 1);
        Blackboard goneFight = board(new FakeSelf(), goneFightInv, new FakeActions());
        goneFight.bedStatus = BedStatus.GONE;
        goneFight.bed = new Vec(4, 64, 4);
        goneFight.enemies.add(new FakeEnemy(10, 64, 0, 10));
        expect("bed GONE + enemy near + can fight -> fight", goneFight, Goal.FIGHT);

        FakeInventory gemInv = new FakeInventory(); gemInv.set("iron_ingot", 12);
        Blackboard gem = board(new FakeSelf(), gemInv, new FakeActions());
        gem.suppressedGoal = Goal.BUY; gem.suppressedUntil = 1000L;
        gem.model = WorldModel.scan(new FakeWorld(), new Vec(0, 64, 0),
                Arrays.<EntityView>asList(new FakeNamedEntity("item.emerald", 0, 66, 0)), 40);
        expect("gemSites + 12 iron -> collect emerald", gem, Goal.COLLECT_EMERALD);

        FakeInventory missionInv = new FakeInventory(); missionInv.set("iron_ingot", 4);
        Blackboard missionGather = board(new FakeSelf(), missionInv, new FakeActions());
        missionGather.mission = com.m3mo2.bwbot.core.Mission.parse("gather");
        if (planner.score(missionGather, Goal.GATHER) != 1000
                || planner.score(missionGather, Goal.BUY) != 500) {
            failures++;
            System.out.println("FAIL  mission gather should score 1000 over BUY 500 (gather="
                    + planner.score(missionGather, Goal.GATHER) + ", buy="
                    + planner.score(missionGather, Goal.BUY) + ")");
        } else {
            System.out.println("PASS  mission gather scores 1000 over BUY 500");
        }
        expect("mission gather + 4 iron + shop known -> gather", missionGather, Goal.GATHER);

        FakeSelf missionHurt = new FakeSelf(); missionHurt.hp = 4f;
        String[] missions = {"gather", "defend", "rush", "get-emerald", "bridge-to-mid"};
        for (String mission : missions) {
            Blackboard fleeMission = board(missionHurt, new FakeInventory(), new FakeActions());
            fleeMission.mission = com.m3mo2.bwbot.core.Mission.parse(mission);
            expect("FLEE still wins over mission " + mission, fleeMission, Goal.FLEE);
        }

        failures += NavSelfTest.run();
        failures += DiscoverySelfTest.run();
        failures += GatherTaskSelfTest.run();
        failures += BuyTaskSelfTest.run();
        failures += DefendTaskSelfTest.run();
        failures += FightSelfTest.run();
        failures += WorldModelSelfTest.run();
        failures += ItemDiscoverySelfTest.run();
        failures += MissionTaskSelfTest.run();

        if (failures > 0) {
            System.out.println("FAILED " + failures + " check(s)");
            System.exit(1);
        }
        System.out.println("ALL CHECKS PASSED");
    }
}
