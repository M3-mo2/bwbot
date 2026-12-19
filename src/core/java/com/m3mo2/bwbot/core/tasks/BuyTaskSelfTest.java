package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.Actions;
import com.m3mo2.bwbot.api.Clock;
import com.m3mo2.bwbot.api.InventoryView;
import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.SelfView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.PurchaseConfirmation;
import com.m3mo2.bwbot.core.TaskState;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Headless checks for BuyTask: walk to the shop, open the GUI at most once per 20 ticks, buy and fail cleanly. */
public final class BuyTaskSelfTest {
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
        final Map<String, Integer> items = new HashMap<String, Integer>();
        @Override public int count(String item) { Integer n = items.get(item); return n == null ? 0 : n; }
        @Override public int freeSlots() { return 8; }
        @Override public String itemInSlot(int slot) { return null; }
        void set(String item, int n) { items.put(item, n); }
    }

    static class FakeActions implements Actions {
        int stepCalls;
        int lastX, lastY, lastZ;
        int openShopCalls;
        boolean openShopResult;
        int buyCalls;
        String lastBuyItem;
        boolean buyResult = true;
        int releaseCalls;

        @Override public boolean aimAt(double x, double y, double z) { return true; }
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
        @Override public boolean buy(String item) {
            buyCalls++;
            lastBuyItem = item;
            return buyResult;
        }
        @Override public boolean openShop() {
            openShopCalls++;
            return openShopResult;
        }
        @Override public void releaseAll() { releaseCalls++; }
    }

    static final class PendingActions extends FakeActions {
        final FakeClock clock;
        final FakeInventory inv;
        final PurchaseConfirmation confirm = new PurchaseConfirmation(15);
        int windowClicks;

        PendingActions(FakeClock clock, FakeInventory inv) {
            this.clock = clock;
            this.inv = inv;
        }

        @Override public boolean buy(String item) {
            if (confirm.isPending()) {
                PurchaseConfirmation.Result r = confirm.poll(clock.tick(), inv.count(item));
                return r == PurchaseConfirmation.Result.SUCCESS;
            }
            if (!confirm.begin(clock.tick(), inv.count(item))) return false;
            windowClicks++;
            return false;
        }

        @Override public boolean buyPending() {
            return confirm.isPending();
        }
    }

    private static void check(String what, boolean ok, String detail) {
        if (ok) {
            System.out.println("PASS  " + what);
        } else {
            failures++;
            System.out.println("FAIL  " + what + (detail == null ? "" : ": " + detail));
        }
    }

    private static Blackboard board(FakeClock clock, FakeSelf self, FakeInventory inv,
                                    FakeActions actions, Vec shop) {
        Map<String, Integer> prices = new HashMap<String, Integer>();
        prices.put("wool", 4);
        prices.put("stone_sword", 10);
        MapProfile map = new MapProfile("test", new Vec(0, 64, 0), new Vec(4, 64, 4),
                new Vec(2, 64, 0), shop, "north", prices, Arrays.asList("wool", "stone_sword"));
        Blackboard bb = new Blackboard(clock, new FakeWorld(), self, inv, actions, map);
        bb.shop = shop;
        return bb;
    }

    public static int run() {
        failures = 0;
        Vec shop = new Vec(10, 64, 0);

        FakeClock clockA = new FakeClock();
        FakeSelf selfA = new FakeSelf();
        FakeInventory invA = new FakeInventory();
        invA.set("iron_ingot", 4);
        FakeActions actionsA = new FakeActions();
        Blackboard bbA = board(clockA, selfA, invA, actionsA, shop);
        TaskState stateA = new BuyTask().tick(bbA);
        check("far from shop walks to the shop, does not open GUI",
                stateA == TaskState.RUNNING && actionsA.stepCalls == 1
                        && actionsA.lastX == shop.x && actionsA.lastY == shop.y && actionsA.lastZ == shop.z
                        && actionsA.openShopCalls == 0,
                "state=" + stateA + " steps=" + actionsA.stepCalls + " open=" + actionsA.openShopCalls);

        FakeClock clockB = new FakeClock();
        FakeSelf selfB = new FakeSelf();
        selfB.x = shop.x; selfB.y = shop.y; selfB.z = shop.z;
        FakeInventory invB = new FakeInventory();
        invB.set("iron_ingot", 4);
        FakeActions actionsB = new FakeActions();
        actionsB.openShopResult = false;
        Blackboard bbB = board(clockB, selfB, invB, actionsB, shop);
        BuyTask taskB = new BuyTask();
        taskB.tick(bbB);
        int afterFirst = actionsB.openShopCalls;
        for (int i = 0; i < 19; i++) {
            clockB.advance(1);
            taskB.tick(bbB);
        }
        int beforePeriod = actionsB.openShopCalls;
        clockB.advance(1);
        taskB.tick(bbB);
        check("openShop at most once per 20 ticks",
                afterFirst == 1 && beforePeriod == 1 && actionsB.openShopCalls == 2,
                "first=" + afterFirst + " after19=" + beforePeriod + " after20=" + actionsB.openShopCalls);

        FakeClock clockC = new FakeClock();
        FakeSelf selfC = new FakeSelf();
        selfC.x = shop.x; selfC.y = shop.y; selfC.z = shop.z;
        FakeInventory invC = new FakeInventory();
        invC.set("iron_ingot", 14);
        FakeActions actionsC = new FakeActions();
        actionsC.openShopResult = true;
        actionsC.buyResult = true;
        Blackboard bbC = board(clockC, selfC, invC, actionsC, shop);
        BuyTask taskC = new BuyTask();
        TaskState openC = taskC.tick(bbC);
        clockC.advance(1);
        TaskState stateC = taskC.tick(bbC);
        check("buys cheapest affordable item and returns DONE on success",
                openC == TaskState.RUNNING && stateC == TaskState.DONE
                        && actionsC.buyCalls == 1 && "wool".equals(actionsC.lastBuyItem),
                "open=" + openC + " state=" + stateC + " buyCalls=" + actionsC.buyCalls
                        + " item=" + actionsC.lastBuyItem);

        FakeClock clockD = new FakeClock();
        FakeSelf selfD = new FakeSelf();
        selfD.x = shop.x; selfD.y = shop.y; selfD.z = shop.z;
        FakeInventory invD = new FakeInventory();
        invD.set("iron_ingot", 4);
        FakeActions actionsD = new FakeActions();
        actionsD.openShopResult = true;
        actionsD.buyResult = false;
        Blackboard bbD = board(clockD, selfD, invD, actionsD, shop);
        BuyTask taskD = new BuyTask();
        TaskState stateD = taskD.tick(bbD);
        for (int i = 0; i < 10 && stateD == TaskState.RUNNING; i++) {
            clockD.advance(1);
            stateD = taskD.tick(bbD);
        }
        check("three refused buys fail with the item in failure()",
                stateD == TaskState.FAILED && actionsD.buyCalls == 3
                        && "shop refused wool".equals(taskD.failure()),
                "state=" + stateD + " buys=" + actionsD.buyCalls + " reason=" + taskD.failure());

        FakeClock clockF = new FakeClock();
        FakeSelf selfF = new FakeSelf();
        selfF.x = shop.x; selfF.y = shop.y; selfF.z = shop.z;
        FakeInventory invF = new FakeInventory();
        invF.set("iron_ingot", 4);
        FakeActions actionsF = new FakeActions();
        Blackboard bbF = board(clockF, selfF, invF, actionsF, null);
        BuyTask taskF = new BuyTask();
        TaskState stateF = taskF.tick(bbF);
        check("no shop known fails with the required reason",
                stateF == TaskState.FAILED && "no shop known".equals(taskF.failure()),
                "state=" + stateF + " reason=" + taskF.failure());

        FakeClock clockG = new FakeClock();
        FakeSelf selfG = new FakeSelf();
        selfG.x = shop.x - 4; selfG.y = shop.y; selfG.z = shop.z;
        FakeInventory invG = new FakeInventory();
        invG.set("iron_ingot", 4);
        FakeActions actionsG = new FakeActions();
        actionsG.openShopResult = true;
        actionsG.buyResult = true;
        Blackboard bbG = board(clockG, selfG, invG, actionsG, shop);
        BuyTask taskG = new BuyTask();
        TaskState stateG0 = taskG.tick(bbG);
        clockG.advance(1);
        TaskState stateG1 = taskG.tick(bbG);
        check("within 5 blocks opens without walking and buys -> DONE",
                stateG0 == TaskState.RUNNING && actionsG.stepCalls == 0 && actionsG.openShopCalls == 1
                        && stateG1 == TaskState.DONE && actionsG.buyCalls == 1,
                "state0=" + stateG0 + " state1=" + stateG1 + " steps=" + actionsG.stepCalls
                        + " open=" + actionsG.openShopCalls + " buys=" + actionsG.buyCalls);

        FakeClock clockH = new FakeClock();
        FakeSelf selfH = new FakeSelf();
        selfH.x = shop.x; selfH.y = shop.y; selfH.z = shop.z;
        FakeInventory invH = new FakeInventory();
        invH.set("iron_ingot", 4);
        FakeActions actionsH = new FakeActions();
        actionsH.openShopResult = true;
        actionsH.buyResult = true;
        Blackboard bbH = board(clockH, selfH, invH, actionsH, shop);
        bbH.shop = null;
        BuyTask taskH = new BuyTask();
        TaskState stateH0 = taskH.tick(bbH);
        clockH.advance(1);
        TaskState stateH1 = taskH.tick(bbH);
        check("bb.shop null falls back to map.shopKeeper",
                stateH0 == TaskState.RUNNING && stateH1 == TaskState.DONE && actionsH.buyCalls == 1,
                "state0=" + stateH0 + " state1=" + stateH1 + " buys=" + actionsH.buyCalls);

        FakeClock clockI = new FakeClock();
        FakeSelf selfI = new FakeSelf();
        selfI.x = shop.x; selfI.y = shop.y; selfI.z = shop.z;
        FakeInventory invI = new FakeInventory();
        invI.set("iron_ingot", 4);
        invI.set("wool", 16);
        FakeActions actionsI = new FakeActions();
        Blackboard bbI = board(clockI, selfI, invI, actionsI, shop);
        TaskState stateI = new BuyTask().tick(bbI);
        check("wool target reached returns DONE without buying",
                stateI == TaskState.DONE && actionsI.buyCalls == 0 && actionsI.openShopCalls == 0,
                "state=" + stateI + " buys=" + actionsI.buyCalls + " open=" + actionsI.openShopCalls);

        FakeClock clockE = new FakeClock();
        FakeSelf selfE = new FakeSelf();
        selfE.x = shop.x; selfE.y = shop.y; selfE.z = shop.z;
        FakeInventory invE = new FakeInventory();
        invE.set("iron_ingot", 4);
        FakeActions actionsE = new FakeActions();
        actionsE.openShopResult = false;
        Blackboard bbE = board(clockE, selfE, invE, actionsE, shop);
        BuyTask taskE = new BuyTask();
        TaskState stateE = TaskState.RUNNING;
        for (int i = 0; i < 300 && stateE == TaskState.RUNNING; i++) {
            stateE = taskE.tick(bbE);
            clockE.advance(1);
        }
        check("returns FAILED after 300 idle ticks",
                stateE == TaskState.FAILED && "shop timeout".equals(taskE.failure()),
                "state=" + stateE + " reason=" + taskE.failure());

        FakeClock clockP = new FakeClock();
        FakeSelf selfP = new FakeSelf();
        selfP.x = shop.x; selfP.y = shop.y; selfP.z = shop.z;
        FakeInventory invP = new FakeInventory();
        invP.set("iron_ingot", 4);
        PendingActions actionsP = new PendingActions(clockP, invP);
        actionsP.openShopResult = true;
        Blackboard bbP = board(clockP, selfP, invP, actionsP, shop);
        BuyTask taskP = new BuyTask();
        TaskState stateP = TaskState.RUNNING;
        boolean pendingSeen = false;
        for (int t = 0; t <= 9; t++) {
            if (t == 9) invP.set("wool", 16);
            stateP = taskP.tick(bbP);
            pendingSeen |= actionsP.buyPending();
            clockP.advance(1);
        }
        check("pending purchase becomes success when the count rises on tick 9 (fake clock)",
                stateP == TaskState.DONE && pendingSeen && actionsP.windowClicks == 1,
                "state=" + stateP + " pendingSeen=" + pendingSeen
                        + " clicks=" + actionsP.windowClicks);
        check("pending purchase never sends a second windowClick",
                actionsP.windowClicks == 1 && !actionsP.buyPending(),
                "clicks=" + actionsP.windowClicks + " pending=" + actionsP.buyPending());

        PurchaseConfirmation confirm = new PurchaseConfirmation(15);
        confirm.begin(0, 0);
        boolean stayedPending = true;
        for (int t = 1; t <= 14; t++) {
            if (confirm.poll(t, 0) != PurchaseConfirmation.Result.PENDING) stayedPending = false;
        }
        PurchaseConfirmation.Result timedOut = confirm.poll(15, 0);
        check("pending purchase is refused after 15 ticks with no change",
                stayedPending && timedOut == PurchaseConfirmation.Result.REFUSED,
                "pending=" + stayedPending + " result=" + timedOut);

        return failures;
    }

    public static void main(String[] args) {
        int failed = run();
        if (failed > 0) {
            System.out.println("BUY FAILED " + failed + " check(s)");
            System.exit(1);
        }
        System.out.println("BUY ALL CHECKS PASSED");
    }
}
