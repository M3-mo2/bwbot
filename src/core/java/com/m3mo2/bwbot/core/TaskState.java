package com.m3mo2.bwbot.core;

/** A leaf behaviour's outcome. FAILED always carries a reason so the HUD can say what went wrong. */
public enum TaskState {
    RUNNING, DONE, FAILED
}
