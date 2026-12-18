package com.m3mo2.bwbot.api;

/** Read-only view of the bot's inventory. Buying and banking are Actions, not mutations here. */
public interface InventoryView {
    int count(String item);

    default boolean has(String item, int n) { return count(item) >= n; }

    /** Free slots in the 36 main slots (armour and offhand excluded — that is a 1.8 trap). */
    int freeSlots();

    /** Item id in the given hotbar slot, or null. */
    String itemInSlot(int slot);
}
