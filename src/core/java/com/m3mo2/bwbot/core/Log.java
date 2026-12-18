package com.m3mo2.bwbot.core;

/** One line per decision transition. The arena for "it did nothing" vs "it decided not to act". */
public interface Log {
    void line(String text);

    Log SILENT = new Log() {
        @Override public void line(String text) { }
    };
}
