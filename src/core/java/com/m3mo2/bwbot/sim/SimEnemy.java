package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.Vec;

public final class SimEnemy implements EntityView {
    public static final double SPEED = 0.2;

    private final Vec bed;
    private final long startTick;
    private final String name;
    private double x = 18.0;
    private double y = 64.0;
    private double z = 18.0;
    private float health;
    private boolean alive = true;

    public SimEnemy(Vec bed, float health, long startTick) {
        this.bed = bed;
        this.health = health;
        this.startTick = startTick;
        this.name = "sim_enemy";
    }

    public SimEnemy(Vec bed) {
        this(bed, 14f, 0L);
    }

    public void step(long tick) {
        if (!alive || tick < startTick) return;
        double dx = bed.x - x;
        double dz = bed.z - z;
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d <= 1e-6) return;
        double move = Math.min(SPEED, d);
        x += dx / d * move;
        z += dz / d * move;
        y = bed.y;
    }

    public void damage(float amount) {
        if (!alive) return;
        health -= amount;
        if (health <= 0f) {
            health = 0f;
            alive = false;
        }
    }

    public double distanceToBed() {
        double dx = x - bed.x;
        double dy = y - bed.y;
        double dz = z - bed.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Override public String name() { return name; }
    @Override public double x() { return x; }
    @Override public double y() { return y; }
    @Override public double z() { return z; }
    @Override public float health() { return health; }
    @Override public String heldItem() { return "iron_sword"; }
    @Override public boolean isAlive() { return alive; }
}
