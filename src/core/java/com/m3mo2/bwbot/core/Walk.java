package com.m3mo2.bwbot.core;

import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;

/**
 * Turns "go to this block" into "go to a cell you can actually stand in". The generator is a marker block and the
 * shop is an entity, so their own coordinates are never standable; the navigator would return an empty path and the
 * bot would stand still forever.
 */
public final class Walk {
    /** A cell the bot can occupy: air at the feet, air for the head, solid support below. */
    public static boolean standable(WorldView world, int x, int y, int z) {
        return world.isAir(x, y, z) && world.isAir(x, y + 1, z) && !world.isAir(x, y - 1, z);
    }

    /**
     * The nearest standable cell to (x,y,z), searching radius 0..max first at y, then y-1, y+1, y-2, y-3
     * (generator markers usually sit one block above their floor). Returns null when nothing is found.
     */
    public static Vec near(WorldView world, int x, int y, int z, int max) {
        int[] dys = {0, -1, 1, -2, -3, 2};
        for (int dy : dys) {
            for (int r = 0; r <= max; r++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        if (standable(world, x + dx, y + dy, z + dz)) {
                            return new Vec(x + dx, y + dy, z + dz);
                        }
                    }
                }
            }
        }
        return null;
    }
}
