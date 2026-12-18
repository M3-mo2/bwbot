# T18 — Behaviour audit + CI verification job (use GitHub Actions to prove it)

Act as an auditor. The owner asked whether the bot is smart enough on these specific behaviours; prove each one
with code + tests + a green GitHub Actions run, and list every real bug you find.

## Deliverables
1. **`docs/AUDIT.md`** — one row per behaviour, with the file(s) + test name(s) that prove it, and a clearly
   separated **bug/risk list**: severity (high/med/low), `file:line`, what goes wrong in a live match, and the
   fix (done or TODO). Behaviours to cover:
   - recognises the shop, walks to it, right-clicks the keeper, picks the wool slot, buys, verifies the inventory
   - buys the bundle correctly (wool 4 iron -> 16)
   - defends the 2-block bed: 10-cell ring, skips filled cells, never places inside its own body, stands OUTSIDE
     the ring, aims at the same cell until the crosshair is on it
   - recognises teammates (scoreboard team, name colour fallback), never targets them or NPCs
   - fights: holds a sword, only swings within 3.2 blocks, humaniser timings, chases, does not step on air
   - knows its bed is destroyed: bedStatus OK/GONE per tick, our bed is locked (never adopts a neighbour's bed),
     arbiter zeroes DEFEND/BUILD_DEFENCE, buys sword, rushes enemy bed when known
   - world model: islands, mid, emerald sites, enemy beds, enemy bed candidates
   - stability: never switches itself off, suppresses a failing goal, releases keys it owns only
2. **`src/core/java/com/m3mo2/bwbot/sim/ScenarioSelfTest.java`** — scenario checks, wired into `build-core.sh`:
   - S1 teammate on our team near the bed -> no FIGHT / no DEFEND_BED from him; enemy on another team within 12
     blocks of the bed -> FIGHT (sword + hp advantage) else DEFEND_BED.
   - S2 bedStatus GONE mid-match -> goal is never DEFEND_BED/BUILD_DEFENCE; RUSH_BED when enemyBeds known,
     otherwise BUY a sword then GATHER.
   - S3 fight: `hold` receives a sword name, no `attack` while enemy is 5 blocks away, attacks within reach with
     >= 10 tick gaps.
   - S4 defend: no target cell overlaps the bot's body; the first `stepToward` is a cell outside the ring; all
     ring cells get placed.
   - S5 shop: after a successful purchase wool count is 16 and iron dropped by 4.
   - S6 world model: two islands -> mid found; emerald cluster -> gemSites; emerald marker block fallback.
   Print `SCENARIO ALL CHECKS PASSED` and exit 1 on failure.
3. **`verify.sh`** at the repo root + a **GitHub Actions job `behaviour`** in `.github/workflows/build.yml`
   (on push, PR and workflow_dispatch) that runs:
   - `./build-core.sh`
   - `./verify.sh` -> runs the scenario suite and the static checks in Python:
     * `src/core` has zero `net.minecraft` imports
     * every `Goal` value is handled by `TaskFactory.create` (reflection over the enum, non-null, no exception)
     * every method of `com.m3mo2.bwbot.api.Actions` has an implementation in `McActions` (match by name)
     * `McAdapter` does not call `System.exit` / does not disable the bot on failures (grep for `bb.enabled = false`
       outside the toggle path)
4. **Use GitHub Actions for real**: push your branch, open the draft PR, poll the run status with the GitHub API
   (token at `/home/zerops/.gh_token` on the box you run on — read it from the file, never print it), fix until
   both `core`/`mod`/`behaviour` are green, and put the run ids + URLs in the PR body. Do not claim green without
   the run list.
5. Any real bug you find: fix it with a regression test (or, if it needs the live game, document it in AUDIT.md
   with the exact symptom + where to look).

## Rules
- `src/core` stays free of `net.minecraft`; keep every existing check green; `./build.sh` + `verify_srg_symbols.py`
  must PASS.
- Commit as `MoHaMeD <macrogemini27@gmail.com>`, branch `task/t18-verify`, draft PR to main, final line
  `=== TASK T18 END ===`.
