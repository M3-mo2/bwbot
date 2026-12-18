package com.m3mo2.bwbot.nav;

public final class Step {
    public enum Kind { WALK, JUMP_UP, DROP, BRIDGE }

    public final Kind kind;
    public final int x, y, z;

    public Step(Kind kind, int x, int y, int z) {
        this.kind = kind;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof Step)) return false;
        Step s = (Step) o;
        return kind == s.kind && x == s.x && y == s.y && z == s.z;
    }

    @Override public int hashCode() {
        int h = kind.hashCode();
        h = 31 * h + x;
        h = 31 * h + y;
        h = 31 * h + z;
        return h;
    }

    @Override public String toString() {
        return kind + "(" + x + "," + y + "," + z + ")";
    }
}
