package com.m3mo2.bwbot.api;

/** Another player, as far as this client is allowed to know it. */
public interface EntityView {
    String name();

    double x();
    double y();
    double z();

    float health();

    /** Held item id, or null. On 1.8 this is the equipment slot 0, never getHeldItem(). */
    String heldItem();

    boolean isAlive();

    /** Scoreboard team name when the server uses teams (same team = teammate, never a target). */
    default String team() { return null; }

    /** Display-name chat colour code (e.g. "b") when the server has no scoreboard teams. */
    default String nameColour() { return null; }
}
