package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.Actions;
import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.core.Walk;

import java.util.ArrayList;
import java.util.List;

public final class FakeActions implements Actions {
    private final FakeWorld world;
    private final SimSelf self;
    private final SimInventory inventory;
    private final MapProfile map;
    private final FakeClock clock;
    private final SimEnemy enemy;
    private final int hitGap;
    private final List<String> placed = new ArrayList<String>();
    private final List<String> bought = new ArrayList<String>();
    private long lastAttackTick = Long.MIN_VALUE / 2;
    private int releaseCount;

    public FakeActions(FakeWorld world, SimSelf self, SimInventory inventory, MapProfile map,
                       FakeClock clock, SimEnemy enemy, int hitGap) {
        this.world = world;
        this.self = self;
        this.inventory = inventory;
        this.map = map;
        this.clock = clock;
        this.enemy = enemy;
        this.hitGap = hitGap;
    }

    @Override public boolean aimAt(double x, double y, double z) { return true; }

    @Override public boolean hold(String item) { return inventory.count(item) > 0; }

    @Override public boolean stepToward(int x, int y, int z) {
        int cx = self.blockX();
        int cy = self.blockY();
        int cz = self.blockZ();
        if (cx == x && cy == y && cz == z) return true;

        int[] dxs = {1, -1, 0, 0};
        int[] dzs = {0, 0, 1, -1};
        int bestX = 0;
        int bestY = 0;
        int bestZ = 0;
        double bestDistance = Double.MAX_VALUE;
        boolean found = false;
        for (int i = 0; i < dxs.length; i++) {
            int nx = cx + dxs[i];
            int nz = cz + dzs[i];
            if (!Walk.standable(world, nx, cy, nz)) continue;
            double dx = nx - x;
            double dy = cy - y;
            double dz = nz - z;
            double d = dx * dx + dy * dy + dz * dz;
            if (d < bestDistance) {
                bestDistance = d;
                bestX = nx;
                bestY = cy;
                bestZ = nz;
                found = true;
            }
        }
        if (!found) return false;
        self.moveToBlock(bestX, bestY, bestZ);
        return bestX == x && bestY == y && bestZ == z;
    }

    @Override public boolean jump() { return true; }

    @Override public boolean placeBlock(int x, int y, int z) {
        if (!world.canModify(x, y, z) || !world.isAir(x, y, z)) return false;
        world.setWool(x, y, z);
        placed.add(x + "," + y + "," + z);
        return true;
    }

    @Override public boolean breakBlock(int x, int y, int z) {
        if (!world.canModify(x, y, z)) return false;
        world.setBlock(x, y, z, "air");
        return true;
    }

    @Override public boolean attack() {
        if (enemy == null || !enemy.isAlive()) return false;
        long now = clock.tick();
        if (now - lastAttackTick < hitGap) return false;
        lastAttackTick = now;
        enemy.damage(4f);
        return true;
    }

    @Override public boolean buy(String item) {
        if (item == null || map == null) return false;
        Integer priceBox = map.prices.get(item);
        if (priceBox == null) return false;
        int price = priceBox.intValue();
        if (inventory.count("iron_ingot") < price) return false;
        inventory.add("iron_ingot", -price);
        if ("wool".equals(item)) {
            inventory.add("wool", 16);
        } else if (item.endsWith("_sword") || "sword".equals(item)) {
            inventory.add(item, 1);
        } else {
            inventory.add(item, 1);
        }
        bought.add(item);
        return true;
    }

    @Override public boolean openShop() { return true; }

    @Override public void releaseAll() { releaseCount++; }

    public List<String> placedBlocks() { return placed; }
    public List<String> boughtItems() { return bought; }
    public int releaseCount() { return releaseCount; }
}
