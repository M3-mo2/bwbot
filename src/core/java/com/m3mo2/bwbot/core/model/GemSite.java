package com.m3mo2.bwbot.core.model;

import com.m3mo2.bwbot.api.Vec;

/** A place where emeralds drop (an emerald generator). */
public final class GemSite {
    public final Vec pos;
    public final double confidence;
    public Island island;

    public GemSite(Vec pos, double confidence) {
        this.pos = pos;
        this.confidence = confidence;
    }
}
