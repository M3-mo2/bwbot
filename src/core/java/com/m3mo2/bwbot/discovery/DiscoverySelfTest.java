package com.m3mo2.bwbot.discovery;

import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.SelfView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Headless checks for map discovery: synthetic flat islands with beds, wool, shops and generator markers.
 */
public final class DiscoverySelfTest {
    private static int failures;

    static final class FakeWorld implements WorldView {
        final Map<String, String> blocks = new HashMap<String, String>();

        void set(int x, int y, int z, String id) { blocks.put(key(x, y, z), id); }

        @Override public String blockId(int x, int y, int z) {
            String id = blocks.get(key(x, y, z));
            return id == null ? "air" : id;
        }

        @Override public boolean isAir(int x, int y, int z) { return "air".equals(blockId(x, y, z)); }
        @Override public boolean canModify(int x, int y, int z) { return true; }
        @Override public boolean isSolid(int x, int y, int z) { return !isAir(x, y, z); }

        private static String key(int x, int y, int z) { return x + "," + y + "," + z; }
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

    private static void check(String what, boolean ok) {
        if (ok) {
            System.out.println("PASS  " + what);
        } else {
            failures++;
            System.out.println("FAIL  " + what);
        }
    }

    private static boolean at(Vec v, int x, int y, int z) {
        return v != null && v.x == x && v.y == y && v.z == z;
    }

    public static int run() {
        failures = 0;
        MapDiscovery discovery = new MapDiscovery();
        FakeSelf self = new FakeSelf();

        // 1. synthetic flat island: bed at (4,64,4), villager at (-6,64,0)
        FakeWorld island = new FakeWorld();
        island.set(4, 64, 4, "minecraft:bed");
        List<EntityView> islandEntities = new ArrayList<EntityView>();
        islandEntities.add(new FakeEntity("Villager", -6, 64, 0));
        DiscoveredMap found = discovery.discover(island, self, islandEntities, 16);
        check("flat island: bed found at 4,64,4", at(found.bed, 4, 64, 4));
        check("flat island: bed confidence in (0,1]", found.bedConfidence > 0 && found.bedConfidence <= 1);
        check("flat island: shop found at -6,64,0", at(found.shopKeeper, -6, 64, 0));
        check("flat island: shop confidence in (0,1]", found.shopConfidence > 0 && found.shopConfidence <= 1);
        check("flat island: spawnY is 64", found.spawnY != null && found.spawnY.intValue() == 64);
        check("flat island: missing generator is null with 0 confidence",
                found.generator == null && found.generatorConfidence == 0);

        // 2. two beds (own + enemy 30 blocks away): the nearer one wins
        FakeWorld twoBeds = new FakeWorld();
        twoBeds.set(4, 64, 4, "bed");
        twoBeds.set(4, 64, 34, "blockBed");
        DiscoveredMap nearest = discovery.discover(twoBeds, self, Arrays.<EntityView>asList(), 40);
        check("two beds: nearer bed at 4,64,4 wins", at(nearest.bed, 4, 64, 4));

        // 3. no bed in radius
        FakeWorld empty = new FakeWorld();
        DiscoveredMap none = discovery.discover(empty, self, Arrays.<EntityView>asList(), 8);
        check("no bed: bed is null", none.bed == null);
        check("no bed: bedConfidence is 0", none.bedConfidence == 0.0);

        // 4. a cluster of 40 wool blocks is collected and never confused with a bed
        FakeWorld woolWorld = new FakeWorld();
        int placed = 0;
        for (int x = 2; x < 10 && placed < 40; x++) {
            for (int z = 2; z < 7 && placed < 40; z++) {
                woolWorld.set(x, 64, z, "minecraft:white_wool");
                placed++;
            }
        }
        DiscoveredMap woolMap = discovery.discover(woolWorld, self, Arrays.<EntityView>asList(), 16);
        check("wool: collected exactly 40 wool blocks", woolMap.woolBlocks.size() == 40);
        check("wool: not mistaken for a bed", woolMap.bed == null && woolMap.bedConfidence == 0.0);

        // extra: a generator marker cluster is detected and scored
        FakeWorld genWorld = new FakeWorld();
        genWorld.set(2, 64, 0, "spawner");
        genWorld.set(2, 64, 1, "redstone_block");
        genWorld.set(3, 64, 0, "glass");
        DiscoveredMap genMap = discovery.discover(genWorld, self, Arrays.<EntityView>asList(), 16);
        check("generator: marker cluster found at 2,64,0", at(genMap.generator, 2, 64, 0));
        check("generator: confidence in (0,1]",
                genMap.generatorConfidence > 0 && genMap.generatorConfidence <= 1);

        return failures;
    }

    public static void main(String[] args) {
        int failed = run();
        if (failed > 0) {
            System.out.println("DISCOVERY FAILED " + failed + " check(s)");
            System.exit(1);
        }
        System.out.println("DISCOVERY ALL CHECKS PASSED");
    }
}
