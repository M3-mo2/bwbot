package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.Vec;

public final class SimEnemy implements EntityView {
    private double x;
    private double y;
    private double z;
    private float health;
    private final String name;
    private String team;
    private String colour;

    public SimEnemy(String name, double x, double y, double z, float health) {
        this.name = name;
        this.x = x;
        this.y = y;
        this.z = z;
        this.health = health;
    }

    @Override public String name() { return name; }
    @Override public double x() { return x; }
    @Override public double y() { return y; }
    @Override public double z() { return z; }
    @Override public float health() { return health; }
    @Override public String heldItem() { return null; }
    @Override public boolean isAlive() { return health > 0f; }

    @Override public String team() { return team; }
    @Override public String nameColour() { return colour; }
    public void setTeam(String team) { this.team = team; }
    public void setNameColour(String colour) { this.colour = colour; }

    public void damage(float amount) {
        health = Math.max(0f, health - amount);
    }

    public void walkToward(Vec target, double blocksPerTick) {
        double dx = target.x - x;
        double dy = target.y - y;
        double dz = target.z - z;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance <= 1e-9) return;
        double step = Math.min(blocksPerTick, distance);
        x += dx / distance * step;
        y += dy / distance * step;
        z += dz / distance * step;
    }
}
