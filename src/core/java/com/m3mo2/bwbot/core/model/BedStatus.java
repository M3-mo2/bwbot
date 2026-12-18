package com.m3mo2.bwbot.core.model;

/** What we currently know about OUR bed. */
public enum BedStatus {
    /** The bed block we recorded is still there. */
    OK,
    /** It is gone: air or a different block where the bed used to be. */
    GONE,
    /** No bed recorded yet. */
    UNKNOWN
}
