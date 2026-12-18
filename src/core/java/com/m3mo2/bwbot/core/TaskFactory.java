package com.m3mo2.bwbot.core;

import com.m3mo2.bwbot.core.tasks.BuyTask;
import com.m3mo2.bwbot.core.tasks.DefendTask;
import com.m3mo2.bwbot.core.tasks.FightTask;
import com.m3mo2.bwbot.core.tasks.GatherTask;
import com.m3mo2.bwbot.core.tasks.GetEmeraldTask;
import com.m3mo2.bwbot.core.tasks.IdleTask;
import com.m3mo2.bwbot.core.tasks.MissionTask;
import com.m3mo2.bwbot.core.tasks.MoveAndFightTask;
import com.m3mo2.bwbot.core.tasks.MoveToTask;
import com.m3mo2.bwbot.core.tasks.SearchTask;
import com.m3mo2.bwbot.core.tasks.StopTask;

/** Maps a goal to its first task. As tasks land, this table is the only place that grows. */
public final class TaskFactory {
    public Task create(Goal goal, Blackboard bb) {
        switch (goal) {
            case STOP:
                return new StopTask();
            case FLEE:
                return new MoveToTask(bb.map.spawn.x, bb.map.spawn.y, bb.map.spawn.z, 300);
            case GATHER:
                return new GatherTask(12);
            case SEARCH:
                return new SearchTask();
            case BUY:
                return new BuyTask();
            case FIGHT:
                return new FightTask();
            case DEFEND_BED:
            case BUILD_DEFENCE:
                return new DefendTask();
            case MISSION:
            case BRIDGE_TO_MID:
                return new MissionTask();
            case COLLECT_EMERALD:
                return new GetEmeraldTask();
            case RUSH_BED:
                return new MoveAndFightTask();
            default:
                return new IdleTask(goal.name());
        }
    }
}
