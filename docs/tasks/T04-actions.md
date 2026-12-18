# T04 — McActions: real input (aim, hold, walk, jump, attack, place, break, GUI click, releaseAll)

## Scope
`com.m3mo2.bwbot.mc.actions.McActions implements Actions`, wired into `McAdapter` (replace `NoopActions`). Everything
here must look to the server exactly like a player pressing keys and clicking. Targets MC **1.8** + Forge
**11.14.4.1563** (maps: `tools/v18/`).

## Contract (one paragraph each, but the behaviour is the spec)
- **aimAt(x,y,z)**: compute the yaw/pitch to the point (eye height `player.posY + player.getEyeHeight()`), move at
  most `MAX_DEG_PER_TICK = 18` degrees this tick per axis, wrap yaw to (-180,180], return `true` only when both axes
  are within a 2° dead zone. **Never** set yaw/pitch straight to the target — that is the single most obvious bot
  signature.
- **hold(item)**: find the hotbar slot 0..8 whose stack's registry name equals `item`; if none, return false. If it
  differs from `inventory.currentItem`, set it and remember it (1.8 sends the C09 packet from the player's own update
  tick — do not send packets by hand here).
- **stepToward(x,y,z)**: on a new target, ask `nav.Pathfinder` for a path; follow it by *pressing keys*
  (`KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), true)`), guarding against falling
  (release forward when the next block is air and there is no bridge step), and holding jump
  (`keyBindJump`) for JUMP_UP steps. Return true on arrival (within 0.6 blocks horizontally and y within 1).
  Re-path at most every 20 ticks. Never move while `mc.currentScreen != null`.
- **jump()**: press jump for one tick.
- **placeBlock(x,y,z)**: aimAt the block, `hold` whatever block the caller selected before, then press use
  (`keyBindUseItem`) for one tick; return false if `: !world.canEntityModifyAt`.
- **breakBlock(x,y,z)**: aimAt and hold the attack key down until the block at the position changes (max 200 ticks),
  then release; uses the normal player controller path (`mc.playerController`), not direct block removal.
- **attack()**: aim is the caller's job; press the attack key for one tick, respecting a **minimum 10-tick gap**
  between hits (human ~5 cps). Count and expose the ticks since the last hit.
- **buy(item)**: if `mc.currentScreen` is a `GuiChest`/`GuiContainer`, find the slot whose display name contains
  `item` (case-insensitive), click it through `mc.playerController.windowClick(containerId, slotId, 0,
  SlotActionType.QUICK_MOVE or PICKUP, player)`, then `mc.displayGuiScreen(null)`. Return false when no screen is open
  — opening the shop keeper's GUI is the caller's job.
- **releaseAll()**: set every movement/attack/use key state to false in one place and clear the current path and
  pending click. It is called on death, on task failure ant on the kill switch, so it must be idempotent and must
  never throw.

## Wiring
- `McAdapter`: construct `McActions`, pass to `Blackboard` instead of `NoopActions`; add a `tickActions()` call
  that clears per-tick key presses that were only meant for one tick.
- Add the two safety guards in `McActions`: **if `mc.thePlayer == null || mc.thePlayer.isDead` → `releaseAll()`**,
  and **if no `Actions` method was called for 100 ticks → releaseAll()** (a stuck key is worse than no bot).

## Rules
- Every public method is wrapped in its own `try/catch (Throwable)` returning false, and logs at most once per
  100 ticks on errors (no log spam from a tick path).
- No `System.out`. No packet construction beyond what vanilla does (no `C0F`/reach hacks, no invented packets).
- `src/core/java` untouched.
- Check every vanilla name with `javap -cp tools/v18/mc-readable18.jar net.minecraft.client.settings.KeyBinding`
  (and friends) before writing it; the toolchain is already in `tools/` on this host.

## Done means
`./build.sh` succeeds (compile -> reobf -> verify -> `build/bwbot-0.1.0.jar`) and
`python3 tools/verify_srg_symbols.py build/classes tools/v18/deobf18.srg` PASSES. Branch `task/t04-actions`, draft PR
with the build output and a short table: method -> which Minecraft call it ends up using.
