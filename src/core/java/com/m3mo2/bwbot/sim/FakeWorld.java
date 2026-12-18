package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.api.Vec;

import java.util.HashMap;
import java.util.Map;

public final class FakeWorld implements WorldView {
    public static final int ISLAND_MIN_X = -10;
    public static final int ISLAND_MAX_X = 9;
    public static final int ISLAND_MIN_Z = -10;
    public static final int ISLAND_MAX_Z = 9;
    public static final int FLOOR_Y = 63;
    public static final int FEET_Y = 64;

    public static final Vec SPAWN = new Vec(4, FEET_Y, 4);
    public static final Vec BED = new Vec(6, FEET_Y, 6);
    public static final Vec GENERATOR = new Vec(2, FEET_Y, 2);
    public static final Vec SHOP = new Vec(-4, FEET_Y, 10);

    private final Map<String, String> blocks = new HashMap<String, String>();

    public FakeWorld() {
        blocks.put(key(BED.x, BED.y, BED.z), "bed");
        blocks.put(key(GENERATOR.x, GENERATOR.y, GENERATOR.z), "spawner");
        for (int y = FEET_Y; y <= FEET_Y + 1; y++) {
            for (int z = 0; z <= 7; z++) {
                blocks.put(key(0, y, z), "stone");
            }
        }
    }

    public void setBlock(int x, int y, int z, String id) {
        blocks.put(key(x, y, z), id);
    }

    public void setWool(int x, int y, int z) {
        blocks.put(key(x, y, z), "wool");
    }

    @Override public String blockId(int x, int y, int z) {
        String id = blocks.get(key(x, y, z));
        if (id != null) return id;
        if (isFloor(x, y, z)) return "stone";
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

    private static boolean isFloor(int x, int y, int z) {
        return y == FLOOR_Y
                && x >= ISLAND_MIN_X && x <= ISLAND_MAX_X
                && z >= ISLAND_MIN_Z && z <= ISLAND_MAX_Z;
    }

    private static String key(int x, int y, int z) {
        return x + "," + y + "," + z;
    }
}
