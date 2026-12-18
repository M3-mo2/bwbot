package com.m3mo2.bwbot.discovery;

import com.m3mo2.bwbot.api.Vec;

import java.util.ArrayList;
import java.util.List;

/** Result of a discovery scan. Missing landmarks are explicitly null with confidence 0, never a guessed point. */
public final class DiscoveredMap {
    public Integer spawnY;
    public Vec bed;
    public double bedConfidence;
    public Vec generator;
    public double generatorConfidence;
    public Vec shopKeeper;
    public double shopConfidence;
    public List<Vec> woolBlocks = new ArrayList<Vec>();

    /** One line for the HUD so the owner can see which landmark is still missing. */
    public String hudLine() {
        return "discovery: bed=" + (bed == null ? "?" : bed.toString())
                + " gen=" + (generator == null ? "?" : generator.toString())
                + " shop=" + (shopKeeper == null ? "?" : shopKeeper.toString());
    }
}
