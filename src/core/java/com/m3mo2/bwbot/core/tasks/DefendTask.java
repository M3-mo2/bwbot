package com.m3mo2.bwbot.core.tasks;

import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.Task;
import com.m3mo2.bwbot.core.TaskState;
import com.m3mo2.bwbot.core.Walk;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the eight-cell wool ring around the bed block, starting on the side the enemy rushes from, then stops.
 * Cells that are already filled, unmodifiable, or occupied by the bot's own feet are skipped.
 */
public final class DefendTask implements Task {
    private static final int MAX_PLACE_ATTEMPTS = 3;
    private static final int TIMEOUT_TICKS = 200;

    private List<int[]> cells;
    private int index;
    private int attempts;
    private int ticks;
    private String failure;

    @Override public String id() { return "defend"; }

    @Override public TaskState tick(Blackboard bb) {
        ticks++;
        if (ticks >= TIMEOUT_TICKS) {
            failure = "defence timeout";
            return TaskState.FAILED;
        }

        if (cells == null) {
            MapProfile map = bb.map;
            if (map == null || map.bed == null) {
                failure = "no bed";
                return TaskState.FAILED;
            }
            cells = ring(map.bed, map.rushSide);
            index = 0;
            attempts = 0;
        }

        int botX = (int) Math.floor(bb.self.x());
        int botY = (int) Math.floor(bb.self.y());
        int botZ = (int) Math.floor(bb.self.z());

        while (index < cells.size()) {
            int[] c = cells.get(index);
            boolean skip = !bb.world.isAir(c[0], c[1], c[2])
                    || !bb.world.canModify(c[0], c[1], c[2])
                    || (botX == c[0] && botY == c[1] && botZ == c[2]);
            if (skip) {
                index++;
                attempts = 0;
                continue;
            }

            double reach = Math.sqrt(
                    (c[0] + 0.5 - bb.self.x()) * (c[0] + 0.5 - bb.self.x())
                    + (c[1] + 0.5 - bb.self.y() - 1.0) * (c[1] + 0.5 - bb.self.y() - 1.0)
                    + (c[2] + 0.5 - bb.self.z()) * (c[2] + 0.5 - bb.self.z()));
            if (reach > 4.0) {
                Vec stand = Walk.near(bb.world, c[0], c[1], c[2], 2);
                if (stand != null) bb.actions.stepToward(stand.x, stand.y, stand.z);
                return TaskState.RUNNING;
            }
            if (!bb.actions.hold("wool")) {
                failure = "no wool";
                return TaskState.FAILED;
            }
            if (bb.actions.placeBlock(c[0], c[1], c[2])) {
                index++;
                attempts = 0;
                if (index >= cells.size()) return TaskState.DONE;
                return TaskState.RUNNING;
            }
            attempts++;
            if (attempts >= MAX_PLACE_ATTEMPTS) {
                failure = "cannot place at " + c[0] + "," + c[1] + "," + c[2];
                return TaskState.FAILED;
            }
            return TaskState.RUNNING;
        }
        return TaskState.DONE;
    }

    public static List<int[]> ring(Vec bed, String rushSide) {
        List<int[]> sides = new ArrayList<int[]>();
        List<int[]> corners = new ArrayList<int[]>();
        sides.add(new int[] { bed.x, bed.y, bed.z - 1 });
        sides.add(new int[] { bed.x, bed.y, bed.z + 1 });
        sides.add(new int[] { bed.x + 1, bed.y, bed.z });
        sides.add(new int[] { bed.x - 1, bed.y, bed.z });
        corners.add(new int[] { bed.x - 1, bed.y, bed.z - 1 });
        corners.add(new int[] { bed.x + 1, bed.y, bed.z - 1 });
        corners.add(new int[] { bed.x + 1, bed.y, bed.z + 1 });
        corners.add(new int[] { bed.x - 1, bed.y, bed.z + 1 });

        String side = rushSide == null ? "" : rushSide.toLowerCase();
        int first = 0;
        if ("south".equals(side)) first = 1;
        else if ("east".equals(side)) first = 2;
        else if ("west".equals(side)) first = 3;
        if (first > 0) {
            int[] rush = sides.remove(first);
            sides.add(0, rush);
        }

        List<int[]> ordered = new ArrayList<int[]>(sides);
        ordered.addAll(corners);
        return ordered;
    }

    @Override public String failure() { return failure; }

    @Override public void onExit(Blackboard bb) { bb.actions.releaseAll(); }
}
