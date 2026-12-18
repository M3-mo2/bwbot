package com.m3mo2.bwbot.api;

/**
 * Everything the bot can *do*. Implemented by the Minecraft adapter with real input (keys, clicks, GUI), so the
 * server sees normal player actions. Every method returns whether the action was accepted, never a silent void.
 */
public interface Actions {
    /** Turn toward a point, at most the humaniser's max degrees per tick. Returns true when within the dead zone. */
    boolean aimAt(double x, double y, double z);

    /**
     * True when the crosshair is already within the aim dead zone of the point, so a use/attack click would land.
     * Used to tell "still turning the camera" (do not count a failure) from "refused".
     */
    default boolean aimedAt(double x, double y, double z) { return true; }

    /** Select a hotbar slot holding {@code item}; false when the item is not in the hotbar. */
    boolean hold(String item);

    /** Walk toward a block position. The navigator handles obstacles; this is one step. */
    boolean stepToward(int x, int y, int z);

    boolean jump();

    boolean placeBlock(int x, int y, int z);

    boolean breakBlock(int x, int y, int z);

    /** Swing at the entity the bot is aiming at. */
    boolean attack();

    /** Open the shop keeper's GUI and buy one unit of {@code item}; false when it cannot be afforded. */
    boolean buy(String item);

    /** True while a purchase click is waiting for the server to update the inventory. */
    default boolean buyPending() { return false; }

    /** Aim at the shop keeper and press use once; true when a container screen is open on the following tick. */
    default boolean openShop() { return false; }

    /** Stop every held key and pending click. Called on failure, on death, and by the kill switch. */
    void releaseAll();
}
