package com.m3mo2.bwbot.core;

/** The single active intention. One goal at a time, by design: a bot that tries two things does neither. */
public enum Goal {
    STOP,
    FLEE,
    DEFEND_BED,
    GATHER,
    BUY,
    BUILD_DEFENCE,
    FIGHT,
    IDLE_AT_BASE
}
