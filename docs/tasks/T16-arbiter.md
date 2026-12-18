# T16 — Arbiter: scored goals, bed-gone policy, new goals

Replace the if-ladder of `Planner.decide` with a scorer per `docs/AI.md` section 2, keeping every existing check
green (`src/core/.../selftest/SelfTest.java`). Pure core.

## Goals (extend the enum)
Keep STOP, FLEE, DEFEND_BED, GATHER, BUY, BUILD_DEFENCE, FIGHT, IDLE_AT_BASE. Add `COLLECT_EMERALD`,
`RUSH_BED`, `BRIDGE_TO_MID`, `MISSION`.

## Rules
- `bb.bedStatus` (`WorldModel.bedStatus` result or a field mirrored by the adapter) — add to Blackboard as
  `public BedStatus bedStatus = BedStatus.UNKNOWN;` (enum in core).
- If `bedStatus == GONE`: score(DEFEND_BED)=0, score(BUILD_DEFENCE)=0, score(RUSH_BED)= (enemy bed known ? 650 :
  0), score(BUY)= 520 if can afford a sword and no sword in inventory, score(GATHER)=300 if no sword and iron<10.
- If bedStatus != GONE: current ladder with these scores: FLEE 1000; bed threat (enemy within 12 of bed): FIGHT
  900 if canFight else DEFEND_BED 900; FIGHT winnable 600; BUY 500; BUILD_DEFENCE 400; COLLECT_EMERALD 350 if
  model has gemSites and iron >= 12; GATHER 300; IDLE 0.
- Enemy bed candidates: add to Blackboard `public List<Vec> enemyBeds` (filled by the adapter from WorldModel).
- `bb.mission` (String, null = auto) adds +700 to its mapped goal (see T17) but never beats FLEE or the bed-threat
  rule.
- Keep `suppressedGoal` logic: suppressed goal scores 0.
- Provide `public Goal decide(Blackboard bb)` unchanged signature; also `public int score(Blackboard bb, Goal g)`
  public for tests.

## Tests (add to SelfTest, keep the old ones)
- bed GONE -> never DEFEND_BED/BUILD_DEFENCE; goes RUSH_BED when enemyBeds known, else BUY sword then GATHER.
- bed GONE + enemy near + can fight -> FIGHT.
- COLLECT_EMERALD chosen when gemSites present and iron >= 12.
- mission "gather" with iron 4 and shop known -> still GATHER? (mission +700 over BUY 500) -> yes, GATHER.
- FLEE still wins over any mission.
`./build-core.sh` green; `./build.sh` + verify_srg_symbols PASS; branch `task/t16-arbiter`; draft PR;
commit `MoHaMeD <macrogemini27@gmail.com>`; end with `=== TASK T16 END ===`.
