package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.SelfView;

public final class FakeSelf implements SelfView {
    public double x;
    public double y;
    public double z;
    public float health = 20f;

    public FakeSelf(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    @Override public double x() { return x; }
    @Override public double y() { return y; }
    @Override public double z() { return z; }
    @Override public float yaw() { return 0; }
    @Override public float pitch() { return 0; }
    @Override public float health() { return health; }
    @Override public boolean onGround() { return true; }
    @Override public boolean isSneaking() { return false; }
    @Override public int selectedSlot() { return 0; }
}
