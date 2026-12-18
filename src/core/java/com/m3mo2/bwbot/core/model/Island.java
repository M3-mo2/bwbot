package com.m3mo2.bwbot.core.model;

import com.m3mo2.bwbot.api.Vec;

import java.util.ArrayList;
import java.util.List;

/** A connected piece of walkable ground found by flood fill. */
public final class Island {
    public final Vec centroid;
    public final int size;
    public final int minY;
    public final int maxY;
    public final List<Vec> cells;

    public Island(Vec centroid, int size, int minY, int maxY, List<Vec> cells) {
        this.centroid = centroid;
        this.size = size;
        this.minY = minY;
        this.maxY = maxY;
        this.cells = cells;
    }

    public boolean contains(Vec v) {
        for (Vec c : cells) {
            if (c.x == v.x && c.y == v.y && c.z == v.z) return true;
        }
        return false;
    }

    static Island of(List<Vec> cells) {
        double sx = 0, sy = 0, sz = 0;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (Vec c : cells) {
            sx += c.x; sy += c.y; sz += c.z;
            if (c.y < minY) minY = c.y;
            if (c.y > maxY) maxY = c.y;
        }
        int n = Math.max(1, cells.size());
        Vec centroid = new Vec((int) Math.round(sx / n), (int) Math.round(sy / n), (int) Math.round(sz / n));
        return new Island(centroid, cells.size(), minY, maxY, new ArrayList<Vec>(cells));
    }
}
