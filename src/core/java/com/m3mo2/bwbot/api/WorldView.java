package com.m3mo2.bwbot.api;

/** What the bot may know about blocks. A Minecraft adapter implements this; the core never sees World. */
public interface WorldView {
    /** Block id at the position, or 0 for air/unknown. Ids are the profile's own names, not numeric Minecraft ids. */
    String blockId(int x, int y, int z);

    boolean isAir(int x, int y, int z);

    /** True when the bot is allowed to change this block (spawn protection, claims, other players' builds). */
    boolean canModify(int x, int y, int z);

    /** Block under the given feet position, used by the navigator for support checks. */
    boolean isSolid(int x, int y, int z);
}
