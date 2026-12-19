package com.m3mo2.bwbot.core;

/** Tracks one pending purchase click and polls the inventory for up to the confirmation window. */
public final class PurchaseConfirmation {
    public static final int DEFAULT_WINDOW_TICKS = 15;

    public enum Result { NONE, PENDING, SUCCESS, REFUSED }

    private final int windowTicks;
    private boolean pending;
    private int before;
    private long startTick;

    public PurchaseConfirmation() {
        this(DEFAULT_WINDOW_TICKS);
    }

    public PurchaseConfirmation(int windowTicks) {
        this.windowTicks = windowTicks > 0 ? windowTicks : DEFAULT_WINDOW_TICKS;
    }

    /** Starts a single pending click; false when one is already pending so a second click is never sent. */
    public boolean begin(long tick, int beforeCount) {
        if (pending) return false;
        pending = true;
        before = beforeCount;
        startTick = tick;
        return true;
    }

    public boolean isPending() {
        return pending;
    }

    public int before() {
        return before;
    }

    public Result poll(long tick, int currentCount) {
        if (!pending) return Result.NONE;
        if (currentCount > before) {
            pending = false;
            return Result.SUCCESS;
        }
        if (tick - startTick >= windowTicks) {
            pending = false;
            return Result.REFUSED;
        }
        return Result.PENDING;
    }

    public void clear() {
        pending = false;
        before = 0;
        startTick = 0L;
    }
}
