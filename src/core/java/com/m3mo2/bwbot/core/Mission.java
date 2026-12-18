package com.m3mo2.bwbot.core;

import java.util.Locale;

public enum Mission {
    AUTO,
    GATHER,
    DEFEND,
    RUSH,
    GET_EMERALD,
    BRIDGE_TO_MID;

    public static Mission parse(String name) {
        if (name == null) return null;
        String n = name.toLowerCase(Locale.ROOT);
        if ("auto".equals(n) || "off".equals(n)) return AUTO;
        if ("gather".equals(n)) return GATHER;
        if ("defend".equals(n)) return DEFEND;
        if ("rush".equals(n)) return RUSH;
        if ("get-emerald".equals(n)) return GET_EMERALD;
        if ("bridge-to-mid".equals(n)) return BRIDGE_TO_MID;
        return null;
    }
}
