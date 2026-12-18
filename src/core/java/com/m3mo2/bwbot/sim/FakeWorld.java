package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;

import java.util.HashMap;
import java.util.Map;

public final class FakeWorld implements WorldView {
    public static final int MIN_XZ = -10;
    public static final int MAX_XZ = 19;
    public static final int GROUND_Y = 64;
    public static final Vec BED = new Vec(6, 64, 6);
    public static final Vec GENERATOR = new Vec(2, 64, 2);
    public static final Vec SHOP = new Vec(-4, 64, 10);

    private final Map<Long, String> blocks = new HashMap<Long, String>();

    public FakeWorld() {
        blocks.put(key(BED.x, BED.y, BED.z), "bed");
        blocks.put(key(GENERATOR.x, GENERATOR.y, GENERATOR.z), "generator");
        for (int z = MIN_XZ; z <= 8; z++) {
            blocks.put(key(0, 64, z), "stone");
            blocks.put(key(0, 65, z), "stone");
        }
    }

    public static long key(int x, int y, int z) {
        return (((long) (x & 0x1FFFFF)) << 42)
                | (((long) (y & 0x1FFFFF)) << 21)
                | ((long) (z & 0x1FFFFF));
    }

    public boolean inIsland(int x, int z) {
        return x >= MIN_XZ && x <= MAX_XZ && z >= MIN_XZ && z <= MAX_XZ;
    }

    public void setBlock(int x, int y, int z, String id) {
        blocks.put(key(x, y, z), id);
    }

    public void setWool(int x, int y, int z) {
        blocks.put(key(x, y, z), "wool");
    }

    public void clearBlock(int x, int y, int z) {
        if (y >= GROUND_Y) blocks.remove(key(x, y, z));
    }

    @Override public String blockId(int x, int y, int z) {
        String id = blocks.get(key(x, y, z));
        if (id != null) return id;
        if (y < GROUND_Y && inIsland(x, z)) return "stone";
        return "air";
    }

    @Override public boolean isAir(int x, int y, int z) {
        return "air".equals(blockId(x, y, z));
    }

    @Override public boolean canModify(int x, int y, int z) {
        return true;
    }

    @Override public boolean isSolid(int x, int y, int z) {
        return !isAir(x, y, z);
    }
}
