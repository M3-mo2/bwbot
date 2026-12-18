# T00 — Forge 1.8 toolchain (Minecraft 1.8, Forge 11.14.4.1563)

## Why this task exists
Gradle from that era cannot run on this host (SIGSEGV in `setenv` from `native-platform.so` before any task).
The build must be done by hand: compile against MCP-named 1.8 jars, then remap MCP -> SRG with FART, then verify
every SRG symbol exists in 1.8's own map. `tools/fetch-toolchain-1.8.sh` is the skeleton of that pipeline; make it
work and prove it.

## Inputs already in this repo
- `tools/fetch-toolchain-1.8.sh` — downloads JDK 8, Forge `1.8-11.14.4.1563` universal, the vanilla 1.8 client
  (URL read from piston-meta), MCP stable-22 names, FART; derives `deobf18.srg`, `readable18.srg`,
  `reverse18.srg`; remaps the client and Forge jars to MCP names.
- `M3-mo2/presight` — the older 1.8.9 build of the same pipeline: take `tools/build_maps.py`,
  `tools/verify_srg_symbols.py`, `tools/check_both.py`, `tools/fart.jar`, `tools/lwjgl*.jar`, `tools/guava.jar`
  and its `.srg` files as reference. **Do not copy its 1.8.9-mapped jars as the 1.8 ones** — they differ and that
  is exactly the bug this task prevents.

## Deliverables
1. `tools/build_maps18.py` — derives, from Forge 1.8's `deobfuscation_data-1.8.lzma` plus the MCP csv pair:
   - `tools/v18/deobf18.srg` (obf -> SRG)
   - `tools/v18/readable18.srg` (obf -> MCP)
   - `tools/v18/reverse18.srg` (MCP -> SRG, descriptors remapped, identity lines omitted)
   It must assert line counts and fail loudly on an empty map.
2. `tools/v18/mc-readable18.jar` and `tools/v18/forge18-universal.jar` (MCP-named).
3. `tools/hello18/` — a five-line mod (`@Mod(modid="hello18", version="0.0.1")`, one `init` that calls
   `Minecraft.getMinecraft().thePlayer != null`) built by `tools/hello18/build.sh` using the same three steps.
4. Output `tools/v18/hello18.jar` plus the check output proving:
   - every `func_`/`field_` in the jar exists in `deobf18.srg`
   - no readable MCP name survived in the shipped classes
   - the jar contains `mcmod.info` with `mcversion: 1.8` (literal, not `${version}`)

## Done means
Paste into the final message: the `ls -l tools/v18`, the exact `javac` command that compiled the hello mod, the
FART command that reobfuscated it, and the verifier output (`PASS` lines, zero warnings about readable names).
If something cannot be made to work, say which step and what the error was — do not hand back a pipeline that was
never run.
