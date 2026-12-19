package com.m3mo2.bwbot.sim;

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
import com.m3mo2.bwbot.core.Mission;
import com.m3mo2.bwbot.core.Planner;
import com.m3mo2.bwbot.core.TaskFactory;
import com.m3mo2.bwbot.core.TaskState;
import com.m3mo2.bwbot.core.model.BedStatus;
import com.m3mo2.bwbot.core.model.WorldModel;
import com.m3mo2.bwbot.core.tasks.BuyTask;
import com.m3mo2.bwbot.core.tasks.DefendTask;
import com.m3mo2.bwbot.core.tasks.FightTask;
import com.m3mo2.bwbot.core.tasks.MissionTask;
import com.m3mo2.bwbot.core.tasks.MoveAndFightTask;
import com.m3mo2.bwbot.core.tasks.MoveToTask;
import com.m3mo2.bwbot.core.tasks.SearchTask;
import com.m3mo2.bwbot.human.Humanizer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public final class ScenarioSelfTest {
    private static int failures;

    static final class SClock implements Clock {
        long t;
        @Override public long tick() { return t; }
        void advance(int n) { t += n; }
    }

    static final class SWorld implements WorldView {
        final Map<String, String> blocks = new HashMap<String, String>();
        final Set<String> solid = new HashSet<String>();

        void floor(int x0, int x1, int z0, int z1, int y) {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    solid.add(x + "," + y + "," + z);
                }
            }
        }

        void setBlock(int x, int y, int z, String id) {
            blocks.put(x + "," + y + "," + z, id);
        }

        @Override public String blockId(int x, int y, int z) {
            String key = x + "," + y + "," + z;
            String id = blocks.get(key);
            if (id != null) return id;
            return solid.contains(key) ? "stone" : "air";
        }

        @Override public boolean isAir(int x, int y, int z) {
            return "air".equals(blockId(x, y, z));
        }

        @Override public boolean canModify(int x, int y, int z) { return true; }

        @Override public boolean isSolid(int x, int y, int z) {
            return !isAir(x, y, z);
        }
    }

    static final class SSelf implements SelfView {
        double x, y, z;
        float hp = 20f;
        String team;
        String colour;

        SSelf(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override public double x() { return x; }
        @Override public double y() { return y; }
        @Override public double z() { return z; }
        @Override public float yaw() { return 0f; }
        @Override public float pitch() { return 0f; }
        @Override public float health() { return hp; }
        @Override public boolean onGround() { return true; }
        @Override public boolean isSneaking() { return false; }
        @Override public int selectedSlot() { return 0; }
        @Override public String team() { return team; }
        @Override public String nameColour() { return colour; }
    }

    static final class SInventory implements InventoryView {
        final Map<String, Integer> items = new HashMap<String, Integer>();

        void set(String item, int count) { items.put(item, Integer.valueOf(count)); }

        void add(String item, int delta) {
            int next = count(item) + delta;
            if (next <= 0) items.remove(item);
            else items.put(item, Integer.valueOf(next));
        }

        @Override public int count(String item) {
            Integer n = items.get(item);
            return n == null ? 0 : n.intValue();
        }

        @Override public int freeSlots() { return 36 - items.size(); }
        @Override public String itemInSlot(int slot) { return null; }
    }

    static final class SEntity implements EntityView {
        final String name;
        double x, y, z;
        final float hp;
        final String team;
        final String colour;
        boolean alive = true;

        SEntity(String name, double x, double y, double z, float hp, String team, String colour) {
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.hp = hp;
            this.team = team;
            this.colour = colour;
        }

        @Override public String name() { return name; }
        @Override public double x() { return x; }
        @Override public double y() { return y; }
        @Override public double z() { return z; }
        @Override public float health() { return hp; }
        @Override public String heldItem() { return null; }
        @Override public boolean isAlive() { return alive; }
        @Override public String team() { return team; }
        @Override public String nameColour() { return colour; }
    }

    static final class SActions implements Actions {
        final SClock clock;
        SSelf self;
        SWorld world;
        SInventory inventory;
        MapProfile map;
        boolean moveSelf;
        boolean openShopResult;
        boolean buyEnabled;
        boolean holdEnabled = true;
        boolean holdSwordOnly;
        boolean placedOverlap;
        boolean requireSupport;
        boolean unsafeStep;
        int holdLimit = -1;
        int holdCalls;
        final List<String> steps = new ArrayList<String>();
        final List<String> holds = new ArrayList<String>();
        final List<String> placed = new ArrayList<String>();
        final List<Long> attackTicks = new ArrayList<Long>();
        final List<String> bought = new ArrayList<String>();
        int openShopCalls;
        int releaseCalls;

        SActions(SClock clock) {
            this.clock = clock;
        }

        @Override public boolean aimAt(double x, double y, double z) { return true; }
        @Override public boolean hold(String item) {
            holds.add(item);
            holdCalls++;
            if (!holdEnabled) return false;
            if (holdLimit >= 0 && holdCalls > holdLimit) return false;
            if (holdSwordOnly) return item != null && item.endsWith("_sword");
            return true;
        }
        @Override public boolean stepToward(int x, int y, int z) {
            steps.add(x + "," + y + "," + z);
            if (requireSupport && world != null && world.isAir(x, y - 1, z)) unsafeStep = true;
            if (moveSelf && self != null) {
                self.x = x + 0.5;
                self.y = y;
                self.z = z + 0.5;
                return true;
            }
            return false;
        }
        @Override public boolean jump() { return true; }
        @Override public boolean placeBlock(int x, int y, int z) {
            if (self != null && overlaps(self, x, y, z)) placedOverlap = true;
            if (world != null) world.setBlock(x, y, z, "wool");
            placed.add(x + "," + y + "," + z);
            return true;
        }
        @Override public boolean breakBlock(int x, int y, int z) { return true; }
        @Override public boolean attack() {
            attackTicks.add(Long.valueOf(clock.tick()));
            return true;
        }
        @Override public boolean buy(String item) {
            if (!buyEnabled || item == null || inventory == null || map == null) return false;
            Integer price = map.prices.get(item);
            if (price == null || inventory.count("iron_ingot") < price.intValue()) return false;
            inventory.add("iron_ingot", -price.intValue());
            Integer bundle = map.bundleQty == null ? null : map.bundleQty.get(item);
            int qty = bundle != null ? bundle.intValue() : ("wool".equals(item) ? 16 : 1);
            inventory.add(item, qty);
            bought.add(item);
            return true;
        }
        @Override public boolean openShop() {
            openShopCalls++;
            return openShopResult;
        }
        @Override public void releaseAll() { releaseCalls++; }
    }

    private static boolean overlaps(SelfView self, int x, int y, int z) {
        double half = 0.35;
        return self.x() + half > x && self.x() - half < x + 1.0
                && self.z() + half > z && self.z() - half < z + 1.0
                && self.y() + 1.8 > y && self.y() < y + 1.0;
    }

    private static MapProfile profile() {
        Map<String, Integer> prices = new HashMap<String, Integer>();
        prices.put("wool", Integer.valueOf(4));
        prices.put("stone_sword", Integer.valueOf(10));
        Map<String, Integer> bundles = new HashMap<String, Integer>();
        bundles.put("wool", Integer.valueOf(16));
        bundles.put("stone_sword", Integer.valueOf(1));
        return new MapProfile("scenario", new Vec(0, 64, 0), new Vec(4, 64, 4), new Vec(2, 64, 0),
                new Vec(-6, 64, 0), "north", prices, Arrays.asList("wool", "stone_sword"), bundles);
    }

    private static MapProfile profileWithWoolBundle(int bundle) {
        Map<String, Integer> prices = new HashMap<String, Integer>();
        prices.put("wool", Integer.valueOf(4));
        prices.put("stone_sword", Integer.valueOf(10));
        Map<String, Integer> bundles = new HashMap<String, Integer>();
        bundles.put("wool", Integer.valueOf(bundle));
        bundles.put("stone_sword", Integer.valueOf(1));
        return new MapProfile("bundle", new Vec(0, 64, 0), new Vec(4, 64, 4), new Vec(2, 64, 0),
                new Vec(-6, 64, 0), "north", prices, Arrays.asList("wool", "stone_sword"), bundles);
    }

    private static Blackboard board(SClock clock, SWorld world, SSelf self, SInventory inv,
                                    Actions actions, MapProfile map) {
        return new Blackboard(clock, world, self, inv, actions, map);
    }

    private static void check(String what, boolean ok, String detail) {
        if (ok) {
            System.out.println("PASS  " + what);
        } else {
            failures++;
            System.out.println("FAIL  " + what + (detail == null ? "" : ": " + detail));
        }
    }

    private static void s1() {
        Planner planner = new Planner();
        SClock clock = new SClock();
        SWorld world = new SWorld();
        world.floor(-2, 30, -2, 30, 63);
        SSelf self = new SSelf(0.5, 64, 0.5);
        self.team = "blue";
        SInventory inv = new SInventory();
        inv.set("stone_sword", 1);
        SActions actions = new SActions(clock);
        Blackboard bb = board(clock, world, self, inv, actions, profile());
        bb.bed = new Vec(4, 64, 4);
        bb.bedStatus = BedStatus.OK;
        bb.enemies.add(new SEntity("ally", 4.5, 64, 12.5, 20f, "blue", null));
        Goal teammateGoal = planner.decide(bb);
        check("S1 teammate on our team near bed -> no FIGHT / no DEFEND_BED",
                teammateGoal != Goal.FIGHT && teammateGoal != Goal.DEFEND_BED
                        && planner.score(bb, Goal.FIGHT) == 0
                        && planner.score(bb, Goal.DEFEND_BED) == 0,
                "goal=" + teammateGoal);

        SSelf colourSelf = new SSelf(0.5, 64, 0.5);
        colourSelf.colour = "b";
        SInventory colourInv = new SInventory();
        colourInv.set("stone_sword", 1);
        Blackboard colourBb = board(clock, world, colourSelf, colourInv, new SActions(clock), profile());
        colourBb.bed = new Vec(4, 64, 4);
        colourBb.enemies.add(new SEntity("ally2", 4.5, 64, 12.5, 20f, null, "b"));
        Goal colourGoal = planner.decide(colourBb);
        check("S1 name-colour fallback recognises teammate near bed",
                colourGoal != Goal.FIGHT && colourGoal != Goal.DEFEND_BED
                        && planner.score(colourBb, Goal.FIGHT) == 0
                        && planner.score(colourBb, Goal.DEFEND_BED) == 0,
                "goal=" + colourGoal);

        SInventory npcInv = new SInventory();
        npcInv.set("stone_sword", 1);
        Blackboard npcBb = board(clock, world, self, npcInv, new SActions(clock), profile());
        npcBb.bed = new Vec(4, 64, 4);
        npcBb.enemies.add(new SEntity("Shop_Keeper", 4.5, 64, 12.5, 10f, "red", null));
        check("S1 NPC near bed is never targeted",
                planner.score(npcBb, Goal.FIGHT) == 0 && planner.score(npcBb, Goal.DEFEND_BED) == 0,
                "fight=" + planner.score(npcBb, Goal.FIGHT)
                        + " defend=" + planner.score(npcBb, Goal.DEFEND_BED));

        SSelf enemySelf = new SSelf(0.5, 64, 0.5);
        enemySelf.team = "blue";
        SInventory enemyInv = new SInventory();
        enemyInv.set("stone_sword", 1);
        Blackboard enemyBb = board(clock, world, enemySelf, enemyInv, new SActions(clock), profile());
        enemyBb.bed = new Vec(4, 64, 4);
        enemyBb.enemies.add(new SEntity("rival", 4.5, 64, 12.5, 10f, "red", null));
        Goal fightGoal = planner.decide(enemyBb);
        check("S1 enemy on another team within 12 of bed + sword + hp advantage -> FIGHT",
                fightGoal == Goal.FIGHT && planner.score(enemyBb, Goal.FIGHT) == 900,
                "goal=" + fightGoal + " score=" + planner.score(enemyBb, Goal.FIGHT));

        SInventory weakInv = new SInventory();
        weakInv.set("stone_sword", 1);
        Blackboard weakBb = board(clock, world, enemySelf, weakInv, new SActions(clock), profile());
        weakBb.bed = new Vec(4, 64, 4);
        weakBb.enemies.add(new SEntity("rival", 4.5, 64, 12.5, 20f, "red", null));
        Goal defendGoal = planner.decide(weakBb);
        check("S1 enemy within 12 of bed without hp advantage -> DEFEND_BED",
                defendGoal == Goal.DEFEND_BED,
                "goal=" + defendGoal + " score=" + planner.score(weakBb, Goal.DEFEND_BED));
    }

    private static void s2() {
        Planner planner = new Planner();
        SClock clock = new SClock();
        SWorld world = new SWorld();
        world.floor(-2, 30, -2, 30, 63);
        SSelf self = new SSelf(0.5, 64, 0.5);
        self.team = "blue";

        SInventory woolInv = new SInventory();
        woolInv.set("wool", 16);
        Blackboard goneDef = board(clock, world, self, woolInv, new SActions(clock), profile());
        goneDef.bed = new Vec(4, 64, 4);
        goneDef.bedStatus = BedStatus.GONE;
        goneDef.bedLayersBuilt = 0;
        goneDef.enemies.add(new SEntity("rival", 4.5, 64, 12.5, 20f, "red", null));
        Goal defGoal = planner.decide(goneDef);
        check("S2 bed GONE mid-match -> never DEFEND_BED / BUILD_DEFENCE",
                planner.score(goneDef, Goal.DEFEND_BED) == 0
                        && planner.score(goneDef, Goal.BUILD_DEFENCE) == 0
                        && defGoal != Goal.DEFEND_BED && defGoal != Goal.BUILD_DEFENCE,
                "goal=" + defGoal + " defend=" + planner.score(goneDef, Goal.DEFEND_BED)
                        + " build=" + planner.score(goneDef, Goal.BUILD_DEFENCE));

        Blackboard goneRush = board(clock, world, self, new SInventory(), new SActions(clock), profile());
        goneRush.bed = new Vec(4, 64, 4);
        goneRush.bedStatus = BedStatus.GONE;
        goneRush.enemyBeds.add(new Vec(30, 64, 0));
        Goal rushGoal = planner.decide(goneRush);
        check("S2 bed GONE + enemyBeds known -> RUSH_BED", rushGoal == Goal.RUSH_BED,
                "goal=" + rushGoal + " score=" + planner.score(goneRush, Goal.RUSH_BED));

        SInventory iron10 = new SInventory();
        iron10.set("iron_ingot", 10);
        Blackboard goneBuy = board(clock, world, self, iron10, new SActions(clock), profile());
        goneBuy.bed = new Vec(4, 64, 4);
        goneBuy.bedStatus = BedStatus.GONE;
        Goal buyGoal = planner.decide(goneBuy);
        check("S2 bed GONE, no enemy bed, 10 iron -> BUY sword", buyGoal == Goal.BUY,
                "goal=" + buyGoal);

        SInventory iron4 = new SInventory();
        iron4.set("iron_ingot", 4);
        Blackboard goneGather = board(clock, world, self, iron4, new SActions(clock), profile());
        goneGather.bed = new Vec(4, 64, 4);
        goneGather.bedStatus = BedStatus.GONE;
        Goal gatherGoal = planner.decide(goneGather);
        check("S2 bed GONE, no enemy bed, cannot afford sword -> GATHER", gatherGoal == Goal.GATHER,
                "goal=" + gatherGoal);

        SInventory goneSwordInv = new SInventory();
        goneSwordInv.set("stone_sword", 1);
        Blackboard goneSearch = board(clock, world, self, goneSwordInv, new SActions(clock), profile());
        goneSearch.bed = new Vec(4, 64, 4);
        goneSearch.bedStatus = BedStatus.GONE;
        Goal searchGoal = planner.decide(goneSearch);
        check("S2 bed GONE + sword + no enemyBeds -> SEARCH (not IDLE_AT_BASE)",
                searchGoal == Goal.SEARCH && planner.score(goneSearch, Goal.SEARCH) == 250,
                "goal=" + searchGoal + " score=" + planner.score(goneSearch, Goal.SEARCH));

        SWorld searchWorld = new SWorld();
        searchWorld.floor(0, 20, -10, 10, 63);
        SSelf searchSelf = new SSelf(0.5, 64, 0.5);
        SClock searchClock = new SClock();
        SActions searchActions = new SActions(searchClock);
        SInventory searchInv = new SInventory();
        searchInv.set("stone_sword", 1);
        Blackboard searchBb = board(searchClock, searchWorld, searchSelf, searchInv, searchActions, profile());
        searchBb.bed = new Vec(4, 64, 4);
        searchBb.bedStatus = BedStatus.GONE;
        searchBb.generator = new Vec(2, 64, 0);
        searchBb.shop = new Vec(-6, 64, 0);
        searchBb.model = WorldModel.scan(searchWorld, new Vec(0, 64, 0),
                Collections.<EntityView>emptyList(), 30);
        TaskState searchState = new SearchTask().tick(searchBb);
        int sx = -1, sz = 0;
        if (!searchActions.steps.isEmpty()) {
            String[] parts = searchActions.steps.get(0).split(",");
            sx = Integer.parseInt(parts[0]);
            sz = Integer.parseInt(parts[2]);
        }
        check("S2 bed GONE search scouts the farthest corner/ring point from spawn",
                searchState == TaskState.RUNNING && !searchActions.steps.isEmpty()
                        && sx == 15 && Math.abs(sz) == 5,
                "state=" + searchState + " step=" + (searchActions.steps.isEmpty()
                        ? "-" : searchActions.steps.get(0)));
    }

    private static void s3() {
        SClock clock = new SClock();
        SWorld world = new SWorld();
        world.floor(-10, 10, -10, 10, 63);
        SSelf self = new SSelf(0.5, 64, 0.5);
        SActions actions = new SActions(clock);
        actions.holdSwordOnly = true;
        Blackboard bb = board(clock, world, self, new SInventory(), actions, profile());
        bb.bed = new Vec(4, 64, 4);
        SEntity enemy = new SEntity("rival", 5.5, 64, 0.5, 10f, "red", null);
        bb.enemies.add(enemy);
        FightTask fight = new FightTask(new Humanizer(new Random(42L)));
        for (int i = 0; i < 20; i++) {
            fight.tick(bb);
            clock.advance(1);
        }
        boolean swordHeld = false;
        for (String held : actions.holds) {
            if (held != null && held.endsWith("_sword")) swordHeld = true;
        }
        check("S3 fight holds a sword", swordHeld, "holds=" + actions.holds);
        check("S3 no attack while enemy is 5 blocks away",
                actions.attackTicks.isEmpty() && !actions.steps.isEmpty(),
                "attacks=" + actions.attackTicks.size() + " steps=" + actions.steps.size());

        enemy.x = 2.5;
        for (int i = 0; i < 90; i++) {
            fight.tick(bb);
            clock.advance(1);
        }
        long minGap = Long.MAX_VALUE;
        for (int i = 1; i < actions.attackTicks.size(); i++) {
            long gap = actions.attackTicks.get(i).longValue() - actions.attackTicks.get(i - 1).longValue();
            if (gap < minGap) minGap = gap;
        }
        check("S3 attacks within reach with >= 10 tick gaps",
                actions.attackTicks.size() >= 2 && minGap >= 10,
                "attacks=" + actions.attackTicks.size() + " minGap=" + minGap);

        SActions unarmed = new SActions(clock);
        unarmed.holdEnabled = false;
        Blackboard unarmedBb = board(clock, world, self, new SInventory(), unarmed, profile());
        unarmedBb.enemies.add(new SEntity("rival", 2.0, 64, 0.5, 10f, "red", null));
        FightTask unarmedFight = new FightTask(new Humanizer(new Random(42L)));
        TaskState unarmedState = unarmedFight.tick(unarmedBb);
        check("S3 fight without a sword fails instead of punching",
                unarmedState == TaskState.FAILED && "no sword".equals(unarmedFight.failure())
                        && unarmed.attackTicks.isEmpty(),
                "state=" + unarmedState + " reason=" + unarmedFight.failure());
    }

    private static void s4() {
        SWorld world = new SWorld();
        world.floor(-5, 15, -5, 15, 63);
        world.setBlock(4, 64, 4, "bed");
        world.setBlock(5, 64, 4, "bed");
        SClock clock = new SClock();
        SSelf self = new SSelf(20.5, 64, 0.5);
        SActions actions = new SActions(clock);
        actions.self = self;
        actions.world = world;
        actions.moveSelf = true;
        Blackboard bb = board(clock, world, self, new SInventory(), actions, profile());
        bb.bed = new Vec(4, 64, 4);
        List<int[]> ring = DefendTask.ring(new Vec(4, 64, 4), new Vec(5, 64, 4), "north");
        Set<String> ringKeys = new HashSet<String>();
        for (int i = 0; i < ring.size(); i++) {
            int[] c = ring.get(i);
            ringKeys.add(c[0] + "," + c[1] + "," + c[2]);
        }
        DefendTask task = new DefendTask();
        TaskState state = TaskState.RUNNING;
        for (int i = 0; i < 300 && state == TaskState.RUNNING; i++) {
            state = task.tick(bb);
            clock.advance(1);
        }
        boolean firstStepOutside = !actions.steps.isEmpty()
                && !ringKeys.contains(actions.steps.get(0));
        Set<String> placedKeys = new HashSet<String>(actions.placed);
        check("S4 two-block bed ring has 10 cells", ring.size() == 10,
                "ring=" + ring.size());
        check("S4 first stepToward is outside the ring", firstStepOutside,
                "firstStep=" + (actions.steps.isEmpty() ? "-" : actions.steps.get(0))
                        + " ring=" + ringKeys);
        check("S4 no target cell overlaps the bot body", !actions.placedOverlap,
                "placedOverlap=" + actions.placedOverlap);
        check("S4 all ring cells get placed",
                state == TaskState.DONE && actions.placed.size() == 10
                        && placedKeys.equals(ringKeys),
                "state=" + state + " placed=" + actions.placed);
    }

    private static void s5() {
        MapProfile map = profile();
        SClock clock = new SClock();
        SWorld world = new SWorld();
        world.floor(-5, 20, -5, 20, 63);
        SSelf self = new SSelf(10.5, 64, 0.5);
        SInventory inv = new SInventory();
        inv.set("iron_ingot", 4);
        int ironBefore = inv.count("iron_ingot");
        SActions actions = new SActions(clock);
        actions.inventory = inv;
        actions.map = map;
        actions.openShopResult = true;
        actions.buyEnabled = true;
        Blackboard bb = board(clock, world, self, inv, actions, map);
        bb.shop = new Vec(10, 64, 0);
        BuyTask task = new BuyTask();
        TaskState first = task.tick(bb);
        clock.advance(1);
        TaskState second = task.tick(bb);
        int drop = ironBefore - inv.count("iron_ingot");
        check("S5 after successful purchase wool=16 and iron dropped by 4",
                first == TaskState.RUNNING && second == TaskState.DONE
                        && inv.count("wool") == 16 && drop == 4
                        && actions.bought.contains("wool"),
                "first=" + first + " second=" + second + " wool=" + inv.count("wool")
                        + " drop=" + drop + " bought=" + actions.bought);

        MapProfile bundle8 = profileWithWoolBundle(8);
        SClock clock2 = new SClock();
        SInventory inv2 = new SInventory();
        inv2.set("wool", 8);
        inv2.set("iron_ingot", 4);
        SActions actions2 = new SActions(clock2);
        actions2.inventory = inv2;
        actions2.map = bundle8;
        actions2.openShopResult = true;
        actions2.buyEnabled = true;
        Blackboard bb2 = board(clock2, world, self, inv2, actions2, bundle8);
        bb2.shop = new Vec(10, 64, 0);
        TaskState bundleState = new BuyTask().tick(bb2);
        check("S5 profile bundleQty controls the target stack size",
                bundleState == TaskState.DONE && actions2.bought.isEmpty()
                        && actions2.openShopCalls == 0,
                "state=" + bundleState + " bought=" + actions2.bought
                        + " open=" + actions2.openShopCalls);
    }

    private static void s6() {
        SWorld world = new SWorld();
        world.floor(-10, 10, -10, 10, 63);
        world.floor(35, 45, -5, 5, 63);
        List<EntityView> entities = new ArrayList<EntityView>();
        entities.add(new SEntity("item.emerald", 40.0, 65.0, -5.0, 0f, null, null));
        entities.add(new SEntity("item.emerald", 40.2, 65.0, -4.2, 0f, null, null));
        entities.add(new SEntity("item.emerald", 41.0, 65.0, -5.0, 0f, null, null));
        WorldModel model = WorldModel.scan(world, new Vec(0, 64, 0), entities, 60);
        check("S6 two islands -> mid found",
                model.islands.size() == 2 && model.base != null
                        && model.base.contains(new Vec(0, 64, 0)) && model.mid != null
                        && Math.abs(model.mid.centroid.x - 40) <= 2
                        && Math.abs(model.mid.centroid.z) <= 2,
                "islands=" + model.islands.size() + " mid="
                        + (model.mid == null ? "null" : model.mid.centroid.toString()));
        check("S6 emerald cluster -> one gemSite near (40,-5)",
                model.gemSites.size() == 1
                        && Math.abs(model.gemSites.get(0).pos.x - 40) <= 1
                        && Math.abs(model.gemSites.get(0).pos.z + 5) <= 1,
                "gems=" + model.gemSites.size()
                        + (model.gemSites.isEmpty() ? "" : " pos=" + model.gemSites.get(0).pos));

        SWorld markerWorld = new SWorld();
        markerWorld.floor(-10, 10, -10, 10, 63);
        markerWorld.setBlock(18, 64, 0, "emerald_block");
        WorldModel markerModel = WorldModel.scan(markerWorld, new Vec(0, 64, 0),
                Collections.<EntityView>emptyList(), 60);
        check("S6 emerald marker block fallback -> gemSite at 18,64,0",
                markerModel.gemSites.size() == 1
                        && markerModel.gemSites.get(0).pos.x == 18
                        && markerModel.gemSites.get(0).pos.z == 0,
                "gems=" + markerModel.gemSites.size()
                        + (markerModel.gemSites.isEmpty() ? "" : " pos=" + markerModel.gemSites.get(0).pos));

        SWorld bedWorld = new SWorld();
        bedWorld.floor(-10, 10, -10, 10, 63);
        bedWorld.floor(35, 45, -5, 5, 63);
        bedWorld.setBlock(2, 64, 2, "bed");
        bedWorld.setBlock(40, 64, 0, "bed");
        WorldModel bedModel = WorldModel.scan(bedWorld, new Vec(0, 64, 0),
                Collections.<EntityView>emptyList(), 60);
        check("S6 enemy bed outside base is a rush candidate, our base bed is not",
                bedModel.enemyBeds.size() == 1 && bedModel.enemyBeds.get(0).x == 40
                        && bedModel.enemyBeds.get(0).z == 0,
                "enemyBeds=" + bedModel.enemyBeds);
    }

    private static void s7() {
        SClock clock = new SClock();
        SWorld world = new SWorld();
        world.floor(-10, 10, -10, 10, 63);
        SSelf self = new SSelf(0.5, 64, 0.5);
        SActions actions = new SActions(clock);
        Blackboard bb = board(clock, world, self, new SInventory(), actions, profile());
        bb.bed = new Vec(4, 64, 4);
        bb.bedStatus = BedStatus.GONE;
        bb.enemyBeds.add(new Vec(4, 64, 0));
        SEntity enemy = new SEntity("rival", 5.5, 64, 0.5, 10f, "red", null);
        bb.enemies.add(enemy);
        MoveAndFightTask rush = new MoveAndFightTask(new Humanizer(new Random(42L)));
        for (int i = 0; i < 20; i++) {
            rush.tick(bb);
            clock.advance(1);
        }
        boolean swordHeld = false;
        for (String held : actions.holds) {
            if (held != null && held.endsWith("_sword")) swordHeld = true;
        }
        check("S7 rush holds a sword", swordHeld, "holds=" + actions.holds);
        check("S7 rush no attack while enemy is 5 blocks away",
                actions.attackTicks.isEmpty(),
                "attacks=" + actions.attackTicks.size());
        check("S7 rush walks toward the enemy bed", !actions.steps.isEmpty()
                        && "4,64,0".equals(actions.steps.get(0)),
                "steps=" + actions.steps);

        enemy.x = 2.5;
        for (int i = 0; i < 90; i++) {
            rush.tick(bb);
            clock.advance(1);
        }
        long minGap = Long.MAX_VALUE;
        for (int i = 1; i < actions.attackTicks.size(); i++) {
            long gap = actions.attackTicks.get(i).longValue() - actions.attackTicks.get(i - 1).longValue();
            if (gap < minGap) minGap = gap;
        }
        check("S7 rush attacks within reach with >= 10 tick gaps",
                actions.attackTicks.size() >= 2 && minGap >= 10,
                "attacks=" + actions.attackTicks.size() + " minGap=" + minGap);

        SActions unarmed = new SActions(clock);
        unarmed.holdEnabled = false;
        Blackboard unarmedBb = board(clock, world, self, new SInventory(), unarmed, profile());
        unarmedBb.bedStatus = BedStatus.GONE;
        unarmedBb.enemyBeds.add(new Vec(4, 64, 0));
        unarmedBb.enemies.add(new SEntity("rival", 2.0, 64, 0.5, 10f, "red", null));
        MoveAndFightTask unarmedRush = new MoveAndFightTask(new Humanizer(new Random(42L)));
        TaskState unarmedState = unarmedRush.tick(unarmedBb);
        check("S7 rush without a sword fails instead of punching",
                unarmedState == TaskState.FAILED && "no sword".equals(unarmedRush.failure())
                        && unarmed.attackTicks.isEmpty(),
                "state=" + unarmedState + " reason=" + unarmedRush.failure());
    }

    private static void s8() {
        SWorld world = new SWorld();
        world.floor(0, 9, 0, 8, 63);
        world.floor(14, 24, 0, 8, 63);
        SClock clock = new SClock();
        SSelf self = new SSelf(9.5, 64, 4.5);
        SInventory inv = new SInventory();
        inv.set("wool", 16);
        SActions actions = new SActions(clock);
        actions.self = self;
        actions.world = world;
        actions.moveSelf = true;
        actions.requireSupport = true;
        Blackboard bb = board(clock, world, self, inv, actions, profile());
        bb.mission = Mission.BRIDGE_TO_MID;
        bb.missionTarget = new Vec(18, 64, 4);
        MissionTask task = new MissionTask();
        TaskState state = TaskState.RUNNING;
        for (int i = 0; i < 300 && state == TaskState.RUNNING; i++) {
            state = task.tick(bb);
            clock.advance(1);
        }
        boolean supports = true;
        for (int x = 10; x <= 13; x++) {
            if (!world.isSolid(x, 63, 4)) supports = false;
        }
        check("S8 bridge places support before every step across a 4-block gap",
                state == TaskState.DONE && supports && !actions.unsafeStep
                        && self.x >= 14.0,
                "state=" + state + " supports=" + supports + " unsafe=" + actions.unsafeStep
                        + " placed=" + actions.placed + " pos=" + self.x + "," + self.z);

        SWorld halfWorld = new SWorld();
        halfWorld.floor(0, 9, 0, 8, 63);
        halfWorld.floor(14, 24, 0, 8, 63);
        SClock halfClock = new SClock();
        SSelf halfSelf = new SSelf(9.5, 64, 4.5);
        SInventory halfInv = new SInventory();
        halfInv.set("wool", 16);
        SActions halfActions = new SActions(halfClock);
        halfActions.self = halfSelf;
        halfActions.world = halfWorld;
        halfActions.moveSelf = true;
        halfActions.requireSupport = true;
        halfActions.holdLimit = 2;
        Blackboard halfBb = board(halfClock, halfWorld, halfSelf, halfInv, halfActions, profile());
        halfBb.mission = Mission.BRIDGE_TO_MID;
        halfBb.missionTarget = new Vec(18, 64, 4);
        MissionTask halfTask = new MissionTask();
        TaskState halfState = TaskState.RUNNING;
        boolean halfThrew = false;
        for (int i = 0; i < 40 && halfState == TaskState.RUNNING; i++) {
            try {
                halfState = halfTask.tick(halfBb);
            } catch (Throwable t) {
                halfThrew = true;
                break;
            }
            halfClock.advance(1);
        }
        int halfBlockX = (int) Math.floor(halfSelf.x);
        int halfBlockZ = (int) Math.floor(halfSelf.z);
        boolean underFootSolid = !halfWorld.isAir(halfBlockX, 63, halfBlockZ);
        check("S8 bridge wool failure half-way stops safely at the edge",
                !halfThrew && halfState == TaskState.FAILED && "no wool".equals(halfTask.failure())
                        && !halfActions.unsafeStep && halfSelf.y >= 64.0
                        && halfBlockX <= 10 && underFootSolid,
                "state=" + halfState + " reason=" + halfTask.failure() + " threw=" + halfThrew
                        + " unsafe=" + halfActions.unsafeStep + " pos=" + halfSelf.x + "," + halfSelf.y
                        + "," + halfSelf.z + " underSolid=" + underFootSolid);
    }

    private static void stability() {
        SClock clock = new SClock();
        SWorld airWorld = new SWorld();
        SSelf self = new SSelf(0.5, 64, 0.5);
        SInventory inv = new SInventory();
        SActions actions = new SActions(clock);
        Blackboard bb = board(clock, airWorld, self, inv, actions, profile());
        bb.generator = new Vec(10, 64, 0);
        bb.shop = new Vec(-6, 64, 0);
        BotLoop loop = new BotLoop(bb, new Planner(), new TaskFactory(), Log.SILENT);
        for (int i = 0; i < 12; i++) {
            loop.tick();
            clock.advance(1);
        }
        check("stability failing goal is suppressed and bot stays enabled",
                bb.suppressedGoal == Goal.GATHER && bb.suppressedUntil > 0
                        && bb.activeGoal != Goal.GATHER && bb.enabled,
                "goal=" + bb.activeGoal + " suppressed=" + bb.suppressedGoal
                        + " until=" + bb.suppressedUntil + " enabled=" + bb.enabled);

        SActions release = new SActions(new SClock());
        Blackboard releaseBb = board(new SClock(), airWorld, self, new SInventory(), release, profile());
        new SearchTask().onExit(releaseBb);
        check("stability SearchTask releases input on exit", release.releaseCalls == 1,
                "releaseCalls=" + release.releaseCalls);

        SClock moveClock = new SClock();
        SActions moveActions = new SActions(moveClock);
        Blackboard moveBb = board(moveClock, airWorld, self, new SInventory(), moveActions, profile());
        MoveToTask move = new MoveToTask(100, 64, 100, 10);
        TaskState moveState = TaskState.RUNNING;
        for (int i = 0; i < 20 && moveState == TaskState.RUNNING; i++) {
            moveState = move.tick(moveBb);
            moveClock.advance(1);
        }
        check("stability MoveToTask enforces its deadline",
                moveState == TaskState.FAILED
                        && "no path to 100,64,100".equals(move.failure()),
                "state=" + moveState + " reason=" + move.failure());
    }

    public static int run() {
        failures = 0;
        s1();
        s2();
        s3();
        s4();
        s5();
        s6();
        s7();
        s8();
        stability();
        return failures;
    }

    public static void main(String[] args) {
        int failed = run();
        if (failed > 0) {
            System.out.println("SCENARIO FAILED " + failed + " check(s)");
            System.exit(1);
        }
        System.out.println("SCENARIO ALL CHECKS PASSED");
    }
}
