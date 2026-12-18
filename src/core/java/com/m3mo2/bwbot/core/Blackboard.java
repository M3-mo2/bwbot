package com.m3mo2.bwbot.core;

import com.m3mo2.bwbot.api.Actions;
import com.m3mo2.bwbot.api.Clock;
import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.InventoryView;
import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.SelfView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.core.model.BedStatus;
import com.m3mo2.bwbot.core.model.WorldModel;

import java.util.ArrayList;
import java.util.List;

/**
 * The one mutable snapshot the planner reads. The loop refreshes it once per tick; tasks only read it, so no task can
 * observe a half-updated world.
 */
public final class Blackboard {
    public final Clock clock;
    public final WorldView world;
    public final SelfView self;
    public final InventoryView inventory;
    public final Actions actions;
    public MapProfile map;

    /** Landmarks found by discovery, null when not found. Never walk to a null target. */
    public Vec bed;
    public Vec generator;
    public Vec shop;

    /** Visible enemies; the adapter sorts them nearest first. */
    public final List<EntityView> enemies = new ArrayList<EntityView>();

    // ---- inputs the adapter fills every tick (the planner never queries the world itself) -------------------
    public boolean generatorHasLoot;
    public boolean bedExposed;
    public int bedLayersBuilt;
    /** Map analysis mirrored by the adapter, null before the first discovery run. */
    public WorldModel model;
    public BedStatus bedStatus = BedStatus.UNKNOWN;
    /** Enemy bed candidates (bed blocks outside our base), filled by the adapter from {@link #model}. */
    public List<Vec> enemyBeds = new ArrayList<Vec>();
    /** Explicit mission chosen by the player; AUTO = normal arbiter. */
    public Mission mission = Mission.AUTO;
    public Vec missionTarget;

    // ---- profile knobs (docs/SPEC.md) ----------------------------------------------------------------------
    public int keepIron = 12;
    public int plannedBedLayers = 2;
    public boolean enabled = true;
    /** A goal that kept failing is skipped until {@link #suppressedUntil} so the bot falls through to the next one. */
    public Goal suppressedGoal;
    public long suppressedUntil;

    // ---- bookkeeping --------------------------------------------------------------------------------------
    public Goal activeGoal = Goal.IDLE_AT_BASE;
    public long activeGoalSince;

    public Blackboard(Clock clock, WorldView world, SelfView self, InventoryView inventory, Actions actions,
                      MapProfile map) {
        this.clock = clock;
        this.world = world;
        this.self = self;
        this.inventory = inventory;
        this.actions = actions;
        this.map = map;
    }

    public int iron() { return inventory.count("iron_ingot"); }
}
