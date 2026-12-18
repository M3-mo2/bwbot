package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskState;
import com.m3mo2.bwbot.core.Walk;

/**
 * Walks to the shop keeper, opens the shop GUI and buys the first affordable item from the map's purchase order.
 * Blocks such as wool are bought up to a full stack (16) or until the iron is spent, whichever comes first.
 */
public final class BuyTask implements Task {
    private static final double SHOP_RANGE = 3.5;
    private static final int OPEN_PERIOD = 20;
    private static final int TIMEOUT_TICKS = 300;
    private static final int STACK_TARGET = 16;
    private static final int BUY_REFUSED_LIMIT = 3;

    private boolean started;
    private long startTick;
    private int elapsedTicks;
    private boolean openAttempted;
    private long lastOpenTick;
    private boolean screenOpen;
    private int buyFailures;
    private String lastItem;
    private String failure;

    @Override public String id() { return "buy"; }

    @Override public TaskState tick(Blackboard bb) {
        long now = bb.clock.tick();
        if (!started) {
            started = true;
            startTick = now;
        }
        elapsedTicks++;
        if (elapsedTicks >= TIMEOUT_TICKS || now - startTick >= TIMEOUT_TICKS) {
            failure = "shop timeout";
            return TaskState.FAILED;
        }

        Vec shop = bb.shop != null ? bb.shop : (bb.map == null ? null : bb.map.shopKeeper);
        if (shop == null) {
            failure = "no shop";
            return TaskState.FAILED;
        }

        if (shop.distanceTo(bb.self.x(), bb.self.y(), bb.self.z()) > SHOP_RANGE) {
            Vec stand = Walk.near(bb.world, shop.x, shop.y, shop.z, 2);
            if (stand == null) {
                failure = "no standable cell at shop " + shop;
                return TaskState.FAILED;
            }
            bb.actions.stepToward(stand.x, stand.y, stand.z);
            return TaskState.RUNNING;
        }

        String item = chooseItem(bb);
        if (item == null) return TaskState.DONE;
        if (!item.equals(lastItem)) {
            lastItem = item;
            buyFailures = 0;
        }

        if (!screenOpen) {
            if (!openAttempted || now - lastOpenTick >= OPEN_PERIOD) {
                openAttempted = true;
                lastOpenTick = now;
                if (bb.actions.openShop()) {
                    screenOpen = true;
                }
            }
            return TaskState.RUNNING;
        }

        if (bb.actions.buy(item)) {
            buyFailures = 0;
            return TaskState.DONE;
        }
        buyFailures++;
        if (buyFailures >= BUY_REFUSED_LIMIT) {
            failure = "buy refused: " + item;
            return TaskState.FAILED;
        }
        return TaskState.RUNNING;
    }

    private String chooseItem(Blackboard bb) {
        if (bb.map == null) return null;
        int iron = bb.iron();
        for (String item : bb.map.purchaseOrder) {
            Integer price = bb.map.prices.get(item);
            if (price == null || price > iron) continue;
            if (bb.inventory.count(item) >= targetCount(item)) continue;
            return item;
        }
        return null;
    }

    private static int targetCount(String item) {
        return isBlockItem(item) ? STACK_TARGET : 1;
    }

    private static boolean isBlockItem(String item) {
        if (item == null) return false;
        if (item.endsWith("_sword") || item.endsWith("_pickaxe") || item.endsWith("_axe")
                || item.endsWith("_shovel") || item.endsWith("_hoe") || item.endsWith("_helmet")
                || item.endsWith("_chestplate") || item.endsWith("_leggings") || item.endsWith("_boots")) {
            return false;
        }
        return !(item.equals("bow") || item.equals("arrow") || item.equals("shears")
                || item.equals("golden_apple") || item.equals("ender_pearl")
                || item.equals("fireball") || item.equals("tnt"));
    }

    @Override public String failure() { return failure; }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
