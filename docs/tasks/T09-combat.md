# T09 — FightTask + Humanizer (pure core, testable headless)

## Scope
New files **only** (`src/core/java/com/m3mo2/bwbot/core/tasks/FightTask.java`,
`src/core/java/com/m3mo2/bwbot/human/Humanizer.java`, and one self-test). **Do not edit `McAdapter` or any
`src/main/java` file** — another task is editing the adapter right now; a conflict there wastes a rebase.

## Humanizer
```java
public final class Humanizer {
    public Humanizer(java.util.Random rng);
    /** Reaction delay in ticks before the first attack on a newly seen enemy: uniform 2..5 ticks (100-250 ms). */
    public int reactionTicks();
    /** Per-hit gaps in ticks: 10..14, never below 10 (a human will not click faster than ~5 cps). */
    public int hitGapTicks();
    /** Strafe direction flip: uniform 8..14 ticks. */
    public int strafeFlipTicks();
    /** Small aim jitter in degrees, uniform -0.6..0.6. */
    public float aimJitterDeg();
}
```
Deterministic when given a fixed `Random(seed)` — the tests rely on it.

## FightTask
`new FightTask()`; `tick(bb)` each tick:
- re-acquire the nearest enemy via `Planner.nearestEnemy(bb)`; if dead/out of 6 blocks for 40 ticks → `DONE`
- **disengage**: if `bb.self.health() <= 8` or 40 ticks passed since the last hit landed → `FAILED("disengage")`
  (the planner's `FLEE` goal then takes over)
- reaction: wait `humanizer.reactionTicks()` from the moment the target was acquired before the first `attack()`
- every tick call `bb.actions.aimAt(e.x, e.y + 1.6, e.z)`; attack only when `aimAt` returned true and at least
  `humanizer.hitGapTicks()` ticks passed since the last hit
- strafe: call `bb.actions.stepToward(...)` to a position ~2 blocks to the target's side, flipping side every
  `strafeFlipTicks()` ticks
- never attack more than once per tick

`TaskFactory`: `FIGHT` → `new FightTask()`.

## Self-test (`FightSelfTest`, wired into `SelfTest.main`)
With a fake `Actions` recording calls and a seeded `Humanizer`:
1. first `attack()` happens no earlier than 2 ticks and no later than 5 ticks after acquisition
2. two consecutive `attack()` calls are never closer than 10 ticks
3. hp <= 8 → the task returns `FAILED` on that tick
4. the target loses isAlive (kill) → `DONE`
5. `aimAt` false → no attack is fired that tick

## Done means
`./build-core.sh` prints `ALL CHECKS PASSED` including these five; zero `net.minecraft` imports in the core; branch
`task/t09-combat`; draft PR with the test output. `./build.sh` must still succeed (core classes are packed too).
