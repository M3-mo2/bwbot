# T10 — Config, `/bw` command, readable HUD, version 0.2.0, release on tag

## Scope (small, mostly wiring; `src/main/java` + one version bump)
1. **Config** `config/bwbot.cfg` via `java.util.Properties` with an explicit UTF-8 reader/writer (no JSON/YAML — a
   parse error inside `init` kills the game at the loading screen). Keys: `enabled=false` (start state),
   `maxDegPerTick=18`, `hitGapMin=10`, `reactionMinMs=100`, `reactionMaxMs=250`. Missing file → write defaults.
   Any unreadable/garbage file → log once and use defaults; never throw.
2. **`/bw` client command** registered with `ClientCommandHandler.instance` (cast to the class that *declares*
   `registerCommand` for the SRG remap — see the repo's PreSight lineage; verify the call reads `func_71560_a` in the
   compiled class via `javap`). Subcommands: `on`, `off`, `status` (prints the same line as the HUD to chat),
   `reload` (re-reads the config).
3. **HUD** (one line, `drawStringWithShadow`): `bwbot <version> | on/off | goal=<G> task=<id> | hp=<n> iron=<n> |
   bed=<found|?> gen=<found|?> shop=<found|?> | t=<ticks on goal>`. Update at most every 2 ticks.
4. **Bump** the version to `0.2.0` in `build.sh` (the `VERSION=` line) and anywhere else it is hard-coded.
5. **Release workflow**: add `.github/workflows/release.yml` — on `push: tags: ['v*']` it runs the same mod build
   steps as `build.yml` and attaches `build/bwbot-*.jar` to the GitHub release for that tag
   (`softprops/action-gh-release@v2`, `permissions: contents: write`, `files: build/bwbot-*.jar`).

## Rules
- Every hook (`init`, command registration, config load) in its own `try/catch (Throwable)` with a `[bwbot]` log line.
- `src/core/java` untouched. Keep the existing log lines.
- `./build.sh` must succeed and `verify_srg_symbols.py` must PASS; `./build-core.sh` must stay green.

## Done means
Both CI jobs green on the PR; the PR body shows the `/bw status` text, the HUD line format and the jar name.
Branch `task/t10-ux`.
