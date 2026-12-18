package com.m3mo2.bwbot.api;

/** The client tick count. All bot timers are ticks, never wall clock: the game and the server share it. */
public interface Clock {
    long tick();
}
