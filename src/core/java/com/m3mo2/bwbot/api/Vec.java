package com.m3mo2.bwbot.api;

/** Block or exact position. Kept in the core so tests never need a Minecraft class. */
public final class Vec {
    public final int x, y, z;

    public Vec(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }

    public Vec add(int dx, int dy, int dz) { return new Vec(x + dx, y + dy, z + dz); }

    public double distanceTo(Vec o) {
        double dx = x - o.x, dy = y - o.y, dz = z - o.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public double distanceTo(double ox, double oy, double oz) {
        double dx = x - ox, dy = y - oy, dz = z - oz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Override public String toString() { return x + "," + y + "," + z; }
}
