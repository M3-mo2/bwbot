package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Mission;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskState;
import com.m3mo2.bwbot.core.model.WorldModel;

public final class MissionTask implements Task {
    private static final double MID_DONE_DISTANCE = 3.0;
    private static final int MAX_PLACE_ATTEMPTS = 3;

    private String failure;
    private Vec lastPlace;
    private int placeAttempts;
    private Vec pendingSupport;
    private GetEmeraldTask emerald;

    @Override public String id() { return "mission"; }

    @Override public TaskState tick(Blackboard bb) {
        Mission mission = bb.mission == null ? Mission.AUTO : bb.mission;
        if (mission == Mission.GET_EMERALD) {
            if (emerald == null) emerald = new GetEmeraldTask();
            return emerald.tick(bb);
        }
        if (mission == Mission.BRIDGE_TO_MID) return bridgeToMid(bb);
        return TaskState.RUNNING;
    }

    private TaskState bridgeToMid(Blackboard bb) {
        WorldModel model = bb.model;
        Vec mid = bb.missionTarget != null ? bb.missionTarget
                : (model == null ? null : model.midPoint());
        if (mid == null) {
            failure = "no mid";
            return TaskState.FAILED;
        }

        int bx = (int) Math.floor(bb.self.x());
        int by = (int) Math.floor(bb.self.y());
        int bz = (int) Math.floor(bb.self.z());
        if ((model != null && model.mid != null && model.mid.contains(new Vec(bx, by, bz)))
                || mid.distanceTo(bb.self.x(), bb.self.y(), bb.self.z()) <= MID_DONE_DISTANCE) {
            pendingSupport = null;
            return TaskState.DONE;
        }

        int dx = mid.x - bx;
        int dz = mid.z - bz;
        int nx = bx;
        int nz = bz;
        if (Math.abs(dx) >= Math.abs(dz) && dx != 0) {
            nx += dx > 0 ? 1 : -1;
        } else if (dz != 0) {
            nz += dz > 0 ? 1 : -1;
        }
        if (nx == bx && nz == bz) return TaskState.RUNNING;

        if (!bb.actions.hold("wool")) {
            failure = "no wool";
            return TaskState.FAILED;
        }

        Vec next = new Vec(nx, by, nz);
        Vec below = new Vec(next.x, next.y - 1, next.z);
        if (pendingSupport != null) {
            Vec support = pendingSupport;
            pendingSupport = null;
            if (!bb.world.isAir(support.x, support.y, support.z)) {
                lastPlace = null;
                placeAttempts = 0;
            } else {
                if (support.equals(lastPlace)) {
                    placeAttempts++;
                } else {
                    lastPlace = support;
                    placeAttempts = 1;
                }
                if (placeAttempts >= MAX_PLACE_ATTEMPTS) {
                    failure = "cannot place at " + support.x + "," + support.y + "," + support.z;
                    return TaskState.FAILED;
                }
                return TaskState.RUNNING;
            }
        }
        if (bb.world.isAir(below.x, below.y, below.z)) {
            if (!bb.actions.placeBlock(below.x, below.y, below.z)) {
                if (below.equals(lastPlace)) {
                    placeAttempts++;
                } else {
                    lastPlace = below;
                    placeAttempts = 1;
                }
                if (placeAttempts >= MAX_PLACE_ATTEMPTS) {
                    failure = "cannot place at " + below.x + "," + below.y + "," + below.z;
                    return TaskState.FAILED;
                }
                return TaskState.RUNNING;
            }
            // Wait for the next tick to verify the cell is no longer air before stepping onto it.
            pendingSupport = below;
            lastPlace = null;
            placeAttempts = 0;
            return TaskState.RUNNING;
        }

        bb.actions.stepToward(next.x, next.y, next.z);
        return TaskState.RUNNING;
    }

    @Override public String failure() { return failure; }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
