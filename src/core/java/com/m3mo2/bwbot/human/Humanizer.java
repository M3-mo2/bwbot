package com.m3mo2.bwbot.human;

import java.util.Random;

/** Timing and aim noise that makes the bot look like a person, deterministic for a fixed seed. */
public final class Humanizer {
    private final Random rng;

    public Humanizer(Random rng) {
        this.rng = rng;
    }

    /** Reaction delay in ticks before the first attack on a newly seen enemy: uniform 2..5 ticks (100-250 ms). */
    public int reactionTicks() {
        return 2 + rng.nextInt(4);
    }

    /** Per-hit gaps in ticks: 10..14, never below 10 (a human will not click faster than ~5 cps). */
    public int hitGapTicks() {
        return 10 + rng.nextInt(5);
    }

    /** Strafe direction flip: uniform 8..14 ticks. */
    public int strafeFlipTicks() {
        return 8 + rng.nextInt(7);
    }

    /** Small aim jitter in degrees, uniform -0.6..0.6. */
    public float aimJitterDeg() {
        return (rng.nextFloat() * 1.2f) - 0.6f;
    }
}
