package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.Actions;
import com.m3mo2.bwbot.api.Clock;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Walk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

public final class FakeActions implements Actions {
    private static final int[] DX = {1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 1, -1};

    public static final class BuyEvent {
        public final String item;
        public final int beforeIron;
        public final int afterIron;
        public final int itemBefore;
        public final int itemAfter;
        public final long tick;

        BuyEvent(String item, int beforeIron, int afterIron, int itemBefore, int itemAfter, long tick) {
            this.item = item;
            this.beforeIron = beforeIron;
            this.afterIron = afterIron;
            this.itemBefore = itemBefore;
            this.itemAfter = itemAfter;
            this.tick = tick;
        }
    }

    private final FakeWorld world;
    private final FakeSelf self;
    private final FakeInventory inventory;
    private final SimEnemy enemy;
    private final Clock clock;
    private final Map<String, Integer> prices;

    public final List<Vec> placed = new ArrayList<Vec>();
    public final List<BuyEvent> buys = new ArrayList<BuyEvent>();
    public final int hitGap;
    public int attackEffects;
    public int releaseCount;

    private boolean hasAttacked;
    private long lastAttackTick;

    public FakeActions(FakeWorld world, FakeSelf self, FakeInventory inventory, SimEnemy enemy,
                       Clock clock, Map<String, Integer> prices, int hitGap) {
        this.world = world;
        this.self = self;
        this.inventory = inventory;
        this.enemy = enemy;
        this.clock = clock;
        this.prices = prices;
        this.hitGap = hitGap;
    }

    public FakeActions(FakeWorld world, FakeSelf self, FakeInventory inventory, SimEnemy enemy,
                       Clock clock, Map<String, Integer> prices) {
        this(world, self, inventory, enemy, clock, prices, 10);
    }

    @Override public boolean aimAt(double x, double y, double z) {
        return true;
    }

    @Override public boolean hold(String item) {
        return item != null && inventory.count(item) > 0;
    }

    @Override public boolean stepToward(int x, int y, int z) {
        int cx = (int) Math.floor(self.x);
        int cy = (int) Math.floor(self.y);
        int cz = (int) Math.floor(self.z);
        if (cx == x && cy == y && cz == z) return true;
        if (cy != y) return false;
        if (!Walk.standable(world, x, y, z)) return false;
        if (!Walk.standable(world, cx, cy, cz)) return false;
        int[] next = firstStep(cx, cy, cz, x, y, z);
        if (next == null) return false;
        self.x = next[0] + 0.5;
        self.y = next[1];
        self.z = next[2] + 0.5;
        return next[0] == x && next[1] == y && next[2] == z;
    }

    private int[] firstStep(int sx, int sy, int sz, int tx, int ty, int tz) {
        Queue<int[]> queue = new ArrayDeque<int[]>();
        Set<Long> seen = new HashSet<Long>();
        seen.add(FakeWorld.key(sx, sy, sz));
        for (int i = 0; i < 4; i++) {
            int nx = sx + DX[i];
            int nz = sz + DZ[i];
            if (!Walk.standable(world, nx, sy, nz)) continue;
            long k = FakeWorld.key(nx, sy, nz);
            if (!seen.add(k)) continue;
            if (nx == tx && sy == ty && nz == tz) return new int[] { nx, sy, nz };
            queue.add(new int[] { nx, nz, nx, nz });
        }
        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            for (int i = 0; i < 4; i++) {
                int nx = cur[0] + DX[i];
                int nz = cur[1] + DZ[i];
                if (!Walk.standable(world, nx, sy, nz)) continue;
                long k = FakeWorld.key(nx, sy, nz);
                if (!seen.add(k)) continue;
                if (nx == tx && sy == ty && nz == tz) return new int[] { cur[2], sy, cur[3] };
                queue.add(new int[] { nx, nz, cur[2], cur[3] });
            }
        }
        return null;
    }

    @Override public boolean jump() {
        return true;
    }

    @Override public boolean placeBlock(int x, int y, int z) {
        if (!world.isAir(x, y, z)) return false;
        world.setWool(x, y, z);
        placed.add(new Vec(x, y, z));
        return true;
    }

    @Override public boolean breakBlock(int x, int y, int z) {
        if (world.isAir(x, y, z)) return false;
        world.clearBlock(x, y, z);
        return true;
    }

    @Override public boolean attack() {
        if (enemy == null || !enemy.isAlive()) return false;
        long now = clock == null ? 0L : clock.tick();
        if (hasAttacked && now - lastAttackTick < hitGap) return false;
        hasAttacked = true;
        lastAttackTick = now;
        enemy.damage(4f);
        attackEffects++;
        return true;
    }

    @Override public boolean buy(String item) {
        if (item == null || prices == null) return false;
        Integer priceObj = prices.get(item);
        if (priceObj == null) return false;
        int price = priceObj.intValue();
        int beforeIron = inventory.count("iron_ingot");
        if (beforeIron < price) return false;
        int beforeItem = inventory.count(item);
        inventory.remove("iron_ingot", price);
        int qty = "wool".equals(item) ? 16 : 1;
        inventory.add(item, qty);
        int afterIron = inventory.count("iron_ingot");
        int afterItem = inventory.count(item);
        long now = clock == null ? 0L : clock.tick();
        buys.add(new BuyEvent(item, beforeIron, afterIron, beforeItem, afterItem, now));
        return true;
    }

    @Override public boolean openShop() {
        return true;
    }

    @Override public void releaseAll() {
        releaseCount++;
    }
}
