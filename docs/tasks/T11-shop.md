# T11 — Buying from the shop must actually work, end to end

The v0.2.0 report: `goal=BUY` was shown and nothing happened. Root causes already fixed on main (bot walked to
the NPC's own cell, which is not standable). Finish the job so that a real bedwars shop purchase works.

## Requirements
1. **Reach**: `BuyTask` walks to the standable cell nearest the shop (`Walk.near`, already done) and only opens
   the shop when it is within 5 blocks; if the player is further, keep walking (no clicking from across the map).
2. **Open** (`McActions.openShop`): aim at the shop keeper, press use ONCE per attempt, wait up to 15 ticks for
   `mc.currentScreen instanceof GuiContainer`. If after 15 ticks the GUI is not open, retry up to 3 times, then
   return false. Log one `[bwbot] shop open attempt n → open/closed` line each attempt.
3. **Click** (`McActions.buy`): when the GUI is open, walk `container.inventorySlots`: choose the slot whose
   display name (lowercased, strip colour codes) contains the wanted item ("wool", "sword"), for which we have
   enough iron (`bb.iron() >= price`). Use `PlayerControllerMP.windowClick(container.windowId, slot.slotNumber,
   0, 0, player)`; wait 5 ticks, then close the GUI (`player.closeScreen()`); then re-check
   `inventory.count(item)` — if it did not increase, return false (refused) else true. NEVER click a slot whose
   name doesn't match.
4. **BuyTask**: wants `wool` until `inventory.count("wool") >= 16` (price 4 iron, bundle 16). If a purchase is
   refused 3 times → FAILED("shop refused wool"). If `bb.shop == null` fall back to `bb.map.shopKeeper`. If both
   null → FAILED("no shop known"). After a successful purchase, return DONE immediately (the planner re-decides).
   Keep the existing tests green; add tests for: refuses 3 times, no shop known, successful purchase → DONE.
5. Diagnostics: every failed `buy()` must log the reason (`[bwbot] buy wool: slot not found|refused|no iron`).

## Rules
- `src/core` still must not import `net.minecraft`. Keep every existing check green (`./build-core.sh`).
- `./build.sh` must pass with `verify_srg_symbols.py` PASS; check any new MC method with `javap` (SRG names).
- Branch `task/t11-shop`, PR to main (draft → fill body with evidence), commit as `MoHaMeD <macrogemini27@gmail.com>`.
End with `=== TASK T11 END ===`.
