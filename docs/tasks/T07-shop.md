# T07 — BuyTask: walk to the shop keeper, open the GUI, click the item by name

## Scope
- **api change (small)**: add to `Actions`:
  `default boolean openShop() { return false; }` — implemented in `McActions`: aim at the shop keeper entity (from
  the `DiscoveredMap`/`MapProfile.shopKeeper` position + 1.0 y), wait until `aimAt` is within the dead zone, then
  press use for one tick; return true when a `GuiChest`/`GuiContainer` screen is open on the following tick.
- **`core/tasks/BuyTask`** (pure Java):
  - decides *what* to buy from `bb.map.purchaseOrder` + `bb.map.prices`: first item whose price <= `bb.iron()`
    (when the item is a block like wool it should aim for a stack: 16 — treat the catalogue entry as the unit price and
    buy until either the item count reaches 16 or the iron is spent, whichever comes first)
  - if the shop is not in range (> 3.5 blocks) → `stepToward(shop.x, shop.y, shop.z)`
  - else if no screen: `bb.actions.openShop()` at most once per 20 ticks
  - else: `bb.actions.buy(itemId)` — on true, `DONE`; on false three times in a row → `FAILED("buy refused: <item>")`
  - hard timeout 300 ticks → `FAILED("shop timeout")`
- `TaskFactory`: `BUY` → `new BuyTask()`.
- The item ids used with `buy()` must be the **registry names** the `MapProfile.prices` keys use (e.g. `wool`,
  `stone_sword`); document the mapping in the PR.

## Self-test (`BuyTaskSelfTest`, wired into `SelfTest.main`)
With a fake `Actions` + inventory + a shop position:
1. far from the shop → `stepToward` called with the shop coordinates, `openShop` not called
2. at the shop, no screen → `openShop` called once, then not again for 20 ticks
3. `buy("wool")` returns true → task `DONE` and the purchase was for the cheapest affordable item
4. `buy` false ×3 → `FAILED` with the message in `failure()`
5. 300 ticks idle → `FAILED("shop timeout")`

## Done means
`./build-core.sh` prints `ALL CHECKS PASSED` (all suites), `./build.sh` succeeds + `verify_srg_symbols.py` PASS
(McActions touched), zero `net.minecraft` imports under `src/core`. Branch `task/t07-shop`, draft PR, evidence pasted.
