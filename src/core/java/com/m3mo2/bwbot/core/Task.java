package com.m3mo2.bwbot.core;

/** One resumable step of the plan. Implementations live in the core; they only use api interfaces. */
public interface Task {
    String id();

    TaskState tick(Blackboard bb);

    /** Last failure reason, or null. */
    default String failure() { return null; }

    /** Called when the task ends for any reason: release keys, cancel a pending click. Must never throw. */
    default void onExit(Blackboard bb) { }
}
