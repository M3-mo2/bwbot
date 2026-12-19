package com.m3mo2.bwbot.selftest;

import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.SelfView;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.discovery.DiscoveredMap;
import com.m3mo2.bwbot.discovery.MapDiscovery;
import com.m3mo2.bwbot.core.NpcNames;

import java.util.ArrayList;
import java.util.List;

/** Dropped items at feet height must identify the generator (the old code skipped them by eye height). */
public final class ItemDiscoverySelfTest {
    private static int failures;

    static final class Flat implements WorldView {
        @Override public String blockId(int x, int y, int z) { return y < 64 ? "stone" : ""; }
        @Override public boolean isAir(int x, int y, int z) { return y >= 64; }
        @Override public boolean canModify(int x, int y, int z) { return true; }
        @Override public boolean isSolid(int x, int y, int z) { return y < 64; }
    }

    static final class Me implements SelfView {
        @Override public double x() { return 0.5; } @Override public double y() { return 64; }
        @Override public double z() { return 0.5; } @Override public float yaw() { return 0; }
        @Override public float pitch() { return 0; } @Override public float health() { return 20; }
        @Override public boolean onGround() { return true; } @Override public boolean isSneaking() { return false; }
        @Override public int selectedSlot() { return 0; }
    }

    static final class Item implements EntityView {
        final String n; final double x, y, z;
        Item(String n, double x, double y, double z) { this.n = n; this.x = x; this.y = y; this.z = z; }
        @Override public String name() { return n; } @Override public double x() { return x; }
        @Override public double y() { return y; } @Override public double z() { return z; }
        @Override public float health() { return 0; } @Override public String heldItem() { return null; }
        @Override public boolean isAlive() { return true; }
    }

    public static int run() {
        failures = 0;
        List<EntityView> items = new ArrayList<EntityView>();
        items.add(new Item("item.Iron Ingot", 5.2, 64.2, 3.1));
        items.add(new Item("item.Iron Ingot", 5.6, 64.3, 3.5));
        items.add(new Item("item.Iron Ingot", 6.0, 64.2, 3.0));
        DiscoveredMap d = new MapDiscovery().discover(new Flat(), new Me(), items, 20);
        boolean ok = d.generator != null && Math.abs(d.generator.x - 5) <= 1 && Math.abs(d.generator.z - 3) <= 1
                && d.generatorConfidence > 0.5;
        if (ok) System.out.println("PASS  three iron drops at feet height identify the generator " + d.generator);
        else { failures++; System.out.println("FAIL  drop cluster -> generator (got " + d.generator + ")"); }

        List<EntityView> scattered = new ArrayList<EntityView>();
        scattered.add(new Item("item.Iron Ingot", 5.2, 64.2, 3.1));
        scattered.add(new Item("item.Iron Ingot", -8.0, 64.2, -4.0));
        scattered.add(new Item("item.Iron Ingot", 12.0, 64.2, 9.0));
        DiscoveredMap d2 = new MapDiscovery().discover(new Flat(), new Me(), scattered, 20);
        if (d2.generator != null) System.out.println("PASS  scattered drops still give a drop site " + d2.generator);
        else { failures++; System.out.println("FAIL  scattered drops gave no generator"); }
        List<EntityView> npc = new ArrayList<EntityView>();
        npc.add(new Item("Villager", -6.5, 64.0, 2.5));
        DiscoveredMap d3 = new MapDiscovery().discover(new Flat(), new Me(), npc, 20);
        if (d3.shopKeeper != null) System.out.println("PASS  a plain villager (no Citizens NPC) is found as the shop " + d3.shopKeeper);
        else { failures++; System.out.println("FAIL  villager shop not found"); }

        List<EntityView> npc2 = new ArrayList<EntityView>();
        npc2.add(new Item("Item Shop", 8.5, 64.0, -3.5));
        DiscoveredMap d4 = new MapDiscovery().discover(new Flat(), new Me(), npc2, 20);
        if (d4.shopKeeper != null) System.out.println("PASS  an NPC named 'Item Shop' is found " + d4.shopKeeper);
        else { failures++; System.out.println("FAIL  named shop NPC not found"); }

        expectIsNpc("Item Shop", true);
        expectIsNpc("Villager", true);
        expectIsNpc("npcslayer", false);
        expectIsNpc("shopkeeper1", false);
        expectIsNpc("[Shop] Keeper", true);
        return failures;
    }

    private static void expectIsNpc(String name, boolean want) {
        boolean got = NpcNames.isNpc(name);
        if (got == want) {
            System.out.println("PASS  isNpc(\"" + name + "\") is " + want);
        } else {
            failures++;
            System.out.println("FAIL  isNpc(\"" + name + "\") wanted " + want + " got " + got);
        }
    }

    public static void main(String[] args) {
        int f = run();
        if (f > 0) { System.out.println("ITEMDISC FAILED " + f); System.exit(1); }
        System.out.println("ITEMDISC ALL CHECKS PASSED");
    }
}
