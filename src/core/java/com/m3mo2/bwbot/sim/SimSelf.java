package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.SelfView;

public final class SimSelf implements SelfView {
    private double x;
    private double y;
    private double z;
    private float health = 20f;
    private String team;
    private String colour;

    public SimSelf(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    @Override public double x() { return x; }
    @Override public double y() { return y; }
    @Override public double z() { return z; }
    @Override public float yaw() { return 0f; }
    @Override public float pitch() { return 0f; }
    @Override public float health() { return health; }
    @Override public boolean onGround() { return true; }
    @Override public boolean isSneaking() { return false; }
    @Override public int selectedSlot() { return 0; }
    @Override public String team() { return team; }
    @Override public String nameColour() { return colour; }

    public void set(float health) { this.health = health; }
    public void setTeam(String team) { this.team = team; }
    public void setNameColour(String colour) { this.colour = colour; }

    public void moveToBlock(int bx, int by, int bz) {
        this.x = bx + 0.5;
        this.y = by;
        this.z = bz + 0.5;
    }

    public int blockX() { return (int) Math.floor(x); }
    public int blockY() { return (int) Math.floor(y); }
    public int blockZ() { return (int) Math.floor(z); }
}
