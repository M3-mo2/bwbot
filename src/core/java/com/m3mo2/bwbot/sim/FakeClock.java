package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.Clock;

public final class FakeClock implements Clock {
    private long tick;

    @Override public long tick() { return tick; }

    public void advance() { tick++; }

    public void set(long t) { tick = t; }
}
