package com.m3mo2.bwbot.api;

/** The bot's own body. */
public interface SelfView {
    double x();
    double y();
    double z();

    float yaw();
    float pitch();

    float health();

    boolean onGround();

    boolean isSneaking();

    /** Held hotbar slot, 0..8. */
    int selectedSlot();

    /** Our scoreboard team name, or null when the server has no teams. */
    default String team() { return null; }

    /** Our display-name chat colour code, or null when unavailable. */
    default String nameColour() { return null; }
}
