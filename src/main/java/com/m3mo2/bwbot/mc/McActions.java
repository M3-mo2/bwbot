package com.m3mo2.bwbot.mc;

import com.m3mo2.bwbot.api.Actions;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.core.PurchaseConfirmation;
import com.m3mo2.bwbot.nav.MoveSignal;
import com.m3mo2.bwbot.nav.Pathfinder;
import com.m3mo2.bwbot.nav.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class McActions implements Actions {
    public static final float MAX_DEG_PER_TICK = 18.0F;
    public static final float AIM_DEAD_ZONE = 2.0F;

    private static final int MIN_HIT_GAP = 10;
    private static final int MAX_BREAK_TICKS = 200;
    private static final int REPATH_PERIOD = 20;
    private static final int INACTIVITY_TICKS = 100;
    private static final long ERROR_LOG_PERIOD = 100L;
    private static final int SHOP_OPEN_WAIT_TICKS = 15;
    private static final int SHOP_OPEN_MAX_ATTEMPTS = 3;
    private static final int BUY_CONFIRM_TICKS = 15;
    private static final int STUCK_WINDOW_TICKS = 15;
    private static final double STUCK_MIN_MOVE = 0.08D;
    private static final int STUCK_ESCAPE_TICKS = 6;
    private static final int MAX_STUCK_ESCAPES = 3;
    private static final int PLACE_VERIFY_TICKS = 4;
    private static final int MAX_PLACE_FACES = 4;
    private static final int MAX_BRIDGE_REFUSALS = 3;
    private static final Logger LOG = Logger.getLogger("bwbot");

    private final Minecraft mc;
    private final WorldView world;
    private final Pathfinder pathfinder;
    private final McInventoryView inventoryView;

    private long tick;
    private long lastActionTick;
    private float maxDegPerTick = MAX_DEG_PER_TICK;
    private int hitGapMin = MIN_HIT_GAP;
    private long lastHitTick = Long.MIN_VALUE;
    private long lastErrorLogTick = -ERROR_LOG_PERIOD;
    private boolean inactive;
    private boolean jumpOneShot;
    private boolean useOneShot;
    private boolean attackOneShot;

    private boolean hasPathTarget;
    private int pathTargetX;
    private int pathTargetY;
    private int pathTargetZ;
    private List<Step> path;
    private int pathIndex;
    private long lastPlanTick;

    private boolean breaking;
    private int breakX;
    private int breakY;
    private int breakZ;
    private String breakStartId;
    private long breakStartTick;
    private boolean breakPressEdge;

    private boolean stuckSampleValid;
    private long stuckSampleTick;
    private double stuckSampleX;
    private double stuckSampleY;
    private double stuckSampleZ;
    private int escapeTicks;
    private int escapeCount;
    private int escapeSide = 1;

    private boolean placing;
    private int placeX;
    private int placeY;
    private int placeZ;
    private final int[] placeSupportX = new int[6];
    private final int[] placeSupportY = new int[6];
    private final int[] placeSupportZ = new int[6];
    private int placeFaceCount;
    private int placeFaceIndex;
    private int placeFacesTried;
    private boolean placeClicked;
    private long placeClickTick;

    private int bridgeRefusals;

    private String heldItem;
    private boolean pendingClick;
    private int pendingClickSlot = -1;
    private Vec shopKeeper;
    private final Map<String, Integer> shopPrices = new HashMap<String, Integer>();
    private boolean shopOpening;
    private boolean shopAttemptActive;
    private int shopAttemptNumber;
    private long shopAttemptTick;
    private final PurchaseConfirmation purchase = new PurchaseConfirmation(BUY_CONFIRM_TICKS);
    private String buyPendingItem;
    private String buyPendingNorm;

    public McActions(Minecraft mc, WorldView world) {
        this.mc = mc;
        this.world = world;
        this.pathfinder = new Pathfinder(world);
        this.inventoryView = new McInventoryView(mc);
    }

    public void tickActions() {
        try {
            tick++;
            EntityPlayerSP player = player();
            if (player == null || player.isDead) {
                releaseAll();
                return;
            }
            if (jumpOneShot) {
                setKey(mc.gameSettings.keyBindJump, false);
                jumpOneShot = false;
            }
            if (useOneShot) {
                setKey(mc.gameSettings.keyBindUseItem, false);
                useOneShot = false;
            }
            if (attackOneShot) {
                setKey(mc.gameSettings.keyBindAttack, false);
                attackOneShot = false;
            }
            advanceShopOpen();
            if (!inactive && tick - lastActionTick >= INACTIVITY_TICKS) {
                inactive = true;
                releaseAll();
            }
        } catch (Throwable t) {
            logError("tickActions", t);
        }
    }

    public int ticksSinceLastHit() {
        if (lastHitTick == Long.MIN_VALUE) return Integer.MAX_VALUE;
        long delta = tick - lastHitTick;
        return delta > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) delta;
    }

    @Override
    public boolean aimAt(double x, double y, double z) {
        try {
            markAction();
            if (!alive()) return false;
            EntityPlayerSP player = mc.thePlayer;
            double eyeY = player.posY + player.getEyeHeight();
            double dx = x - player.posX;
            double dy = y - eyeY;
            double dz = z - player.posZ;
            double horizontal = Math.sqrt(dx * dx + dz * dz);
            float targetYaw;
            float targetPitch;
            if (horizontal < 1.0E-6D && Math.abs(dy) < 1.0E-6D) {
                targetYaw = player.rotationYaw;
                targetPitch = player.rotationPitch;
            } else {
                targetYaw = (float) (Math.atan2(dz, dx) * 180.0D / Math.PI) - 90.0F;
                if (horizontal < 1.0E-6D) {
                    targetPitch = dy > 0.0D ? -90.0F : 90.0F;
                } else {
                    targetPitch = (float) (-Math.atan2(dy, horizontal) * 180.0D / Math.PI);
                }
            }
            float yawDelta = wrapYaw(targetYaw - player.rotationYaw);
            float pitchDelta = targetPitch - player.rotationPitch;
            float yawStep = clamp(yawDelta, -maxDegPerTick, maxDegPerTick);
            float pitchStep = clamp(pitchDelta, -maxDegPerTick, maxDegPerTick);
            player.rotationYaw = wrapYaw(player.rotationYaw + yawStep);
            player.rotationPitch = clamp(player.rotationPitch + pitchStep, -90.0F, 90.0F);
            float remainingYaw = Math.abs(wrapYaw(targetYaw - player.rotationYaw));
            float remainingPitch = Math.abs(targetPitch - player.rotationPitch);
            return remainingYaw <= AIM_DEAD_ZONE && remainingPitch <= AIM_DEAD_ZONE;
        } catch (Throwable t) {
            logError("aimAt", t);
            return false;
        }
    }

    @Override
    public boolean aimedAt(double x, double y, double z) {
        try {
            if (!alive()) return false;
            EntityPlayerSP player = mc.thePlayer;
            double eyeY = player.posY + player.getEyeHeight();
            double dx = x - player.posX, dy = y - eyeY, dz = z - player.posZ;
            double horizontal = Math.sqrt(dx * dx + dz * dz);
            float wantYaw = (float) (Math.atan2(dz, dx) * 180.0D / Math.PI) - 90.0F;
            float wantPitch = (float) -(Math.atan2(dy, horizontal) * 180.0D / Math.PI);
            if (horizontal < 1.0E-6D) wantPitch = dy > 0 ? -90.0F : 90.0F;
            return Math.abs(wrapYaw(wantYaw - player.rotationYaw)) <= AIM_DEAD_ZONE
                    && Math.abs(wantPitch - player.rotationPitch) <= AIM_DEAD_ZONE;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public boolean hold(String item) {
        try {
            markAction();
            if (!alive()) return false;
            String wanted = normalize(item);
            if (wanted == null) return false;
            InventoryPlayer inventory = mc.thePlayer.inventory;
            if (inventory == null || inventory.mainInventory == null) return false;
            int limit = Math.min(9, inventory.mainInventory.length);
            for (int slot = 0; slot < limit; slot++) {
                String id = McInventoryView.itemId(inventory.mainInventory[slot]);
                if (id != null && id.equalsIgnoreCase(wanted)) {
                    if (inventory.currentItem != slot) {
                        inventory.currentItem = slot;
                    }
                    heldItem = wanted;
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            logError("hold", t);
            return false;
        }
    }

    @Override
    public boolean stepToward(int x, int y, int z) {
        try {
            markAction();
            if (!alive()) return false;
            EntityPlayerSP player = mc.thePlayer;
            if (mc.currentScreen != null) {
                releaseMovement();
                return false;
            }
            if (escapeTicks > 0) {
                lastWhy = "stuck";
                applyEscapeKeys(player);
                escapeTicks--;
                if (escapeTicks == 0) {
                    path = null;
                    pathIndex = 0;
                    hasPathTarget = false;
                    lastPlanTick = 0;
                    releaseMovement();
                    setKey(mc.gameSettings.keyBindSneak, false);
                    resetStuckSample();
                }
                return false;
            }
            if (arrived(player, x, y, z)) {
                releaseMovement();
                path = null;
                pathIndex = 0;
                hasPathTarget = false;
                escapeCount = 0;
                bridgeRefusals = 0;
                resetStuckSample();
                resetPlacement();
                return true;
            }
            if (!com.m3mo2.bwbot.core.Walk.standable(world, x, y, z)) {
                lastPathLen = 0;
                lastWhy = "no standable cell";
                releaseMovement();
                return false;
            }
            if (!hasPathTarget || pathTargetX != x || pathTargetY != y || pathTargetZ != z) {
                hasPathTarget = true;
                pathTargetX = x;
                pathTargetY = y;
                pathTargetZ = z;
                path = null;
                pathIndex = 0;
                escapeCount = 0;
                bridgeRefusals = 0;
                resetStuckSample();
                planPath(player, x, y, z);
                lastPlanTick = tick;
            } else if (path == null || pathIndex >= path.size()) {
                if (tick - lastPlanTick >= REPATH_PERIOD) {
                    planPath(player, x, y, z);
                    lastPlanTick = tick;
                } else {
                    releaseMovement();
                    return false;
                }
            }
            lastPathLen = path == null ? 0 : path.size();
            if (path == null || path.isEmpty() || pathIndex >= path.size()) {
                lastWhy = "no path";
                releaseMovement();
                return false;
            }
            Step step = path.get(pathIndex);
            if (reachedStep(player, step)) {
                if (step.kind == Step.Kind.BRIDGE) {
                    setKey(mc.gameSettings.keyBindSneak, false);
                }
                pathIndex++;
                bridgeRefusals = 0;
                resetStuckSample();
                if (pathIndex >= path.size()) {
                    releaseMovement();
                    boolean ok = arrived(player, x, y, z);
                    if (ok) escapeCount = 0;
                    return ok;
                }
                step = path.get(pathIndex);
            }

            if (step.kind == Step.Kind.BRIDGE) {
                if (!hold("wool")) {
                    failBridge();
                    return false;
                }
                int sx = step.x;
                int sy = step.y - 1;
                int sz = step.z;
                boolean supportSolid = !world.isAir(sx, sy, sz);
                if (!supportSolid) {
                    if (!placeBlock(sx, sy, sz)) {
                        if (isPlacingCell(sx, sy, sz)) {
                            setKey(mc.gameSettings.keyBindSneak, true);
                            lastWhy = "walking";
                            return false;
                        }
                        bridgeRefusals++;
                        if (bridgeRefusals >= MAX_BRIDGE_REFUSALS) {
                            failBridge();
                            return false;
                        }
                        setKey(mc.gameSettings.keyBindSneak, true);
                        lastWhy = "walking";
                        return false;
                    }
                    bridgeRefusals = 0;
                }
                setKey(mc.gameSettings.keyBindSneak, true);
            }

            Step next = pathIndex + 1 < path.size() ? path.get(pathIndex + 1) : null;
            boolean hasBlocks = step.kind == Step.Kind.BRIDGE;
            float startYaw = player.rotationYaw;
            MoveSignal sig = MoveSignal.decide(player.posX, player.posY, player.posZ,
                    player.rotationYaw, player.rotationPitch, step, next,
                    player.onGround, false, hasBlocks);
            float yawError = Math.abs(MoveSignal.wrapYaw(sig.targetYaw - startYaw));
            float yawStep = clamp(MoveSignal.wrapYaw(sig.targetYaw - player.rotationYaw),
                    -maxDegPerTick, maxDegPerTick);
            player.rotationYaw = wrapYaw(player.rotationYaw + yawStep);
            float pitchStep = clamp(sig.targetPitch - player.rotationPitch, -maxDegPerTick, maxDegPerTick);
            player.rotationPitch = clamp(player.rotationPitch + pitchStep, -90.0F, 90.0F);

            setKey(mc.gameSettings.keyBindForward, sig.forward);
            setKey(mc.gameSettings.keyBindBack, sig.back);
            setKey(mc.gameSettings.keyBindLeft, sig.left);
            setKey(mc.gameSettings.keyBindRight, sig.right);
            setKey(mc.gameSettings.keyBindJump, sig.jump);
            setKey(mc.gameSettings.keyBindSprint, sig.sprint);
            setKey(mc.gameSettings.keyBindSneak, sig.sneak || step.kind == Step.Kind.BRIDGE);

            if (sig.forward) {
                if (detectStuck(player)) {
                    if (escapeCount >= MAX_STUCK_ESCAPES) {
                        path = null;
                        pathIndex = 0;
                        hasPathTarget = false;
                        lastWhy = "stuck";
                        releaseMovement();
                        setKey(mc.gameSettings.keyBindSneak, false);
                        resetStuckSample();
                        return false;
                    }
                    escapeCount++;
                    escapeTicks = STUCK_ESCAPE_TICKS;
                    logStuck(player, escapeCount);
                    lastWhy = "stuck";
                    applyEscapeKeys(player);
                    escapeTicks--;
                    resetStuckSample();
                    if (escapeTicks == 0) {
                        path = null;
                        pathIndex = 0;
                        hasPathTarget = false;
                        lastPlanTick = 0;
                        releaseMovement();
                    }
                    return false;
                }
            } else {
                resetStuckSample();
            }

            if (sig.forward) {
                lastWhy = "walking";
            } else if (yawError > 20.0F) {
                lastWhy = "turning";
            } else {
                lastWhy = "walking";
            }
            return false;
        } catch (Throwable t) {
            logError("stepToward", t);
            return false;
        }
    }

    private void applyEscapeKeys(EntityPlayerSP player) {
        escapeSide = -escapeSide;
        setKey(mc.gameSettings.keyBindForward, false);
        setKey(mc.gameSettings.keyBindBack, false);
        setKey(mc.gameSettings.keyBindSprint, false);
        setKey(mc.gameSettings.keyBindLeft, escapeSide < 0);
        setKey(mc.gameSettings.keyBindRight, escapeSide > 0);
        setKey(mc.gameSettings.keyBindJump, true);
    }

    private void logStuck(EntityPlayerSP player, int n) {
        LOG.info("[bwbot] stuck at " + Math.round(player.posX) + "," + Math.round(player.posY) + ","
                + Math.round(player.posZ) + " -> escape " + n);
    }

    private boolean detectStuck(EntityPlayerSP player) {
        if (!stuckSampleValid) {
            stuckSampleValid = true;
            stuckSampleTick = tick;
            stuckSampleX = player.posX;
            stuckSampleY = player.posY;
            stuckSampleZ = player.posZ;
            return false;
        }
        if (tick - stuckSampleTick < STUCK_WINDOW_TICKS) return false;
        double dx = player.posX - stuckSampleX;
        double dy = player.posY - stuckSampleY;
        double dz = player.posZ - stuckSampleZ;
        double moved = Math.sqrt(dx * dx + dy * dy + dz * dz);
        stuckSampleTick = tick;
        stuckSampleX = player.posX;
        stuckSampleY = player.posY;
        stuckSampleZ = player.posZ;
        return moved < STUCK_MIN_MOVE;
    }

    private void resetStuckSample() {
        stuckSampleValid = false;
    }

    private void failBridge() {
        releaseMovement();
        setKey(mc.gameSettings.keyBindSneak, false);
        path = null;
        pathIndex = 0;
        hasPathTarget = false;
        lastPlanTick = 0;
        lastWhy = "bridge no wool";
        bridgeRefusals = 0;
        resetStuckSample();
        resetPlacement();
    }

    @Override
    public boolean jump() {
        try {
            markAction();
            if (!alive()) return false;
            if (mc.currentScreen != null) return false;
            setKey(mc.gameSettings.keyBindJump, true);
            jumpOneShot = true;
            return true;
        } catch (Throwable t) {
            logError("jump", t);
            return false;
        }
    }

    @Override
    public boolean placeBlock(int x, int y, int z) {
        try {
            markAction();
            if (!alive()) return false;
            if (mc.currentScreen != null) return false;
            World mcWorld = mc.theWorld;
            if (mcWorld == null) return false;
            BlockPos pos = new BlockPos(x, y, z);
            if (!mcWorld.isBlockModifiable(mc.thePlayer, pos)) return false;
            // Never try to place a block inside our own body: the server refuses it and the aim/click churn
            // looks like a bot fighting the camera.
            if (overlapsPlayer(mc.thePlayer, x, y, z)) return false;
            if (heldItem != null && !hold(heldItem)) return false;
            if (!placing || placeX != x || placeY != y || placeZ != z) {
                startPlacement(x, y, z);
                if (placeFaceCount == 0) {
                    resetPlacement();
                    return false;
                }
            }
            while (placeFaceIndex < placeFaceCount && placeFacesTried < MAX_PLACE_FACES) {
                int sx = placeSupportX[placeFaceIndex];
                int sy = placeSupportY[placeFaceIndex];
                int sz = placeSupportZ[placeFaceIndex];
                // Face centre = support centre + 0.5 * normal toward the target cell.
                double fx = sx + 0.5D + (x > sx ? 0.5D : (x < sx ? -0.5D : 0.0D));
                double fy = sy + 0.5D + (y > sy ? 0.5D : (y < sy ? -0.5D : 0.0D));
                double fz = sz + 0.5D + (z > sz ? 0.5D : (z < sz ? -0.5D : 0.0D));
                if (!placeClicked) {
                    if (!aimedAt(fx, fy, fz)) {
                        aimAt(fx, fy, fz);
                        return false;
                    }
                    setKey(mc.gameSettings.keyBindUseItem, true);
                    useOneShot = true;
                    placeClicked = true;
                    placeClickTick = tick;
                    placeFacesTried++;
                    return false;
                }
                if (!isAirId(world.blockId(x, y, z))) {
                    resetPlacement();
                    return true;
                }
                if (tick - placeClickTick >= PLACE_VERIFY_TICKS) {
                    placeFaceIndex++;
                    placeClicked = false;
                    continue;
                }
                return false;
            }
            resetPlacement();
            return false;
        } catch (Throwable t) {
            logError("placeBlock", t);
            return false;
        }
    }

    private void startPlacement(int x, int y, int z) {
        placing = true;
        placeX = x;
        placeY = y;
        placeZ = z;
        placeFaceCount = 0;
        placeFaceIndex = 0;
        placeFacesTried = 0;
        placeClicked = false;
        placeClickTick = 0L;
        int[][] offsets = {{0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};
        for (int i = 0; i < offsets.length; i++) {
            int sx = x + offsets[i][0];
            int sy = y + offsets[i][1];
            int sz = z + offsets[i][2];
            String id = world.blockId(sx, sy, sz);
            if (!world.isSolid(sx, sy, sz) || isAirId(id)) continue;
            placeSupportX[placeFaceCount] = sx;
            placeSupportY[placeFaceCount] = sy;
            placeSupportZ[placeFaceCount] = sz;
            placeFaceCount++;
        }
    }

    private void resetPlacement() {
        placing = false;
        placeFaceCount = 0;
        placeFaceIndex = 0;
        placeFacesTried = 0;
        placeClicked = false;
        placeClickTick = 0L;
    }

    private boolean isPlacingCell(int x, int y, int z) {
        return placing && placeX == x && placeY == y && placeZ == z;
    }

    private static boolean isAirId(String id) {
        return id == null || id.length() == 0 || "air".equalsIgnoreCase(id);
    }

    /** True when a block at (x,y,z) would intersect the player's bounding box (feet to head). */
    private static boolean overlapsPlayer(EntityPlayerSP p, int x, int y, int z) {
        if (p == null) return false;
        double half = 0.35D;
        return p.posX + half > x && p.posX - half < x + 1
                && p.posZ + half > z && p.posZ - half < z + 1
                && p.posY + 1.8D > y && p.posY < y + 1;
    }

    @Override
    public boolean breakBlock(int x, int y, int z) {
        try {
            markAction();
            if (!alive()) return false;
            if (mc.currentScreen != null) {
                releaseBreak();
                return false;
            }
            World mcWorld = mc.theWorld;
            if (mcWorld == null) return false;
            BlockPos pos = new BlockPos(x, y, z);
            if (!mcWorld.isBlockModifiable(mc.thePlayer, pos)) {
                releaseBreak();
                return false;
            }
            if (!breaking || breakX != x || breakY != y || breakZ != z) {
                String initial = world.blockId(x, y, z);
                if (initial == null || "air".equals(initial)) return false;
                breaking = true;
                breakX = x;
                breakY = y;
                breakZ = z;
                breakStartId = initial;
                breakStartTick = tick;
                breakPressEdge = false;
                attackOneShot = false;
            } else {
                String current = world.blockId(x, y, z);
                if (current == null || !current.equals(breakStartId)) {
                    releaseBreak();
                    return true;
                }
                if (tick - breakStartTick >= MAX_BREAK_TICKS) {
                    releaseBreak();
                    return false;
                }
            }
            if (aimAt(x + 0.5D, y + 0.5D, z + 0.5D)) {
                KeyBinding attackKey = mc.gameSettings.keyBindAttack;
                setKey(attackKey, true);
                if (!breakPressEdge) {
                    KeyBinding.onTick(attackKey.getKeyCode());
                    breakPressEdge = true;
                }
            } else {
                releaseKey(mc.gameSettings.keyBindAttack);
                breakPressEdge = false;
            }
            return false;
        } catch (Throwable t) {
            logError("breakBlock", t);
            return false;
        }
    }

    @Override
    public boolean attack() {
        try {
            markAction();
            if (!alive()) return false;
            if (mc.currentScreen != null) return false;
            if (lastHitTick != Long.MIN_VALUE && tick - lastHitTick < hitGapMin) return false;
            EntityPlayerSP player = mc.thePlayer;
            // A click resolves to: ray down the current look vector -> attackEntity + swing. Do that directly so
            // the hit does not depend on the frame-old mouse-over and the key polling order.
            Entity target = entityUnderCrosshair(player, 3.6D);
            if (target == null && mc.objectMouseOver != null && mc.objectMouseOver.entityHit != null) {
                target = mc.objectMouseOver.entityHit;
            }
            if (target != null) {
                mc.playerController.attackEntity(player, target);
            }
            player.swingItem();
            KeyBinding attackKey = mc.gameSettings.keyBindAttack;
            setKey(attackKey, true);
            KeyBinding.onTick(attackKey.getKeyCode());
            attackOneShot = true;
            lastHitTick = tick;
            return true;
        } catch (Throwable t) {
            logError("attack", t);
            return false;
        }
    }

    /** Closest living entity within reach along the current look vector (not the frame-old mouse-over). */
    private Entity entityUnderCrosshair(EntityPlayerSP player, double reach) {
        try {
            if (mc.theWorld == null) return null;
            double eyeY = player.posY + player.getEyeHeight();
            net.minecraft.util.Vec3 eye = new net.minecraft.util.Vec3(player.posX, eyeY, player.posZ);
            net.minecraft.util.Vec3 look = player.getLook(1.0F);
            net.minecraft.util.Vec3 end = eye.addVector(look.xCoord * reach, look.yCoord * reach,
                    look.zCoord * reach);
            Entity best = null;
            double bestD = Double.MAX_VALUE;
            List<?> list = mc.theWorld.loadedEntityList;
            for (int i = 0; i < list.size(); i++) {
                Object o = list.get(i);
                if (!(o instanceof net.minecraft.entity.EntityLivingBase)) continue;
                Entity e = (Entity) o;
                if (e == player || e.isDead) continue;
                net.minecraft.util.AxisAlignedBB box = e.getEntityBoundingBox().expand(0.12D, 0.12D, 0.12D);
                net.minecraft.util.MovingObjectPosition mop = box.calculateIntercept(eye, end);
                if (mop == null) continue;
                double d = eye.distanceTo(mop.hitVec);
                if (d < bestD) {
                    bestD = d;
                    best = e;
                }
            }
            return best;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public boolean buy(String item) {
        try {
            markAction();
            if (item == null) {
                logBuy("null", "slot not found");
                return false;
            }
            if (!alive()) {
                logBuy(item, "slot not found");
                return false;
            }
            if (purchase.isPending()) {
                int after = inventoryView.count(buyPendingNorm);
                PurchaseConfirmation.Result result = purchase.poll(tick, after);
                if (result == PurchaseConfirmation.Result.PENDING) {
                    return false;
                }
                EntityPlayerSP player = player();
                if (player != null) {
                    player.closeScreen();
                }
                String bought = buyPendingItem;
                clearBuyPending();
                if (result == PurchaseConfirmation.Result.SUCCESS) {
                    return true;
                }
                logBuy(bought, "refused");
                return false;
            }
            GuiScreen screen = mc.currentScreen;
            if (!(screen instanceof GuiContainer)) {
                logBuy(item, "slot not found");
                return false;
            }
            Container container = ((GuiContainer) screen).inventorySlots;
            if (container == null || container.inventorySlots == null) {
                logBuy(item, "slot not found");
                return false;
            }
            PlayerControllerMP controller = mc.playerController;
            if (controller == null) {
                logBuy(item, "slot not found");
                return false;
            }
            EntityPlayerSP player = mc.thePlayer;
            if (player == null) {
                logBuy(item, "slot not found");
                return false;
            }
            String normalized = normalize(item);
            if (normalized == null) {
                logBuy(item, "slot not found");
                return false;
            }
            String wanted = normalized.toLowerCase(Locale.ROOT);
            Integer price = shopPrices.get(wanted);
            if (price == null) {
                price = shopPrices.get(item);
            }
            int iron = inventoryView.count("iron_ingot");
            if (price != null && iron < price.intValue()) {
                logBuy(item, "no iron");
                return false;
            }
            String wantedSpaced = wanted.replace('_', ' ');
            Slot match = null;
            List slots = container.inventorySlots;
            for (int i = 0; i < slots.size(); i++) {
                Object raw = slots.get(i);
                if (!(raw instanceof Slot)) continue;
                Slot slot = (Slot) raw;
                if (slot.inventory == player.inventory) continue;
                ItemStack stack = slot.getStack();
                if (stack == null) continue;
                String display = stack.getDisplayName();
                if (display == null) continue;
                String cleaned = stripColorCodes(display).toLowerCase(Locale.ROOT);
                if (cleaned.contains(wanted) || cleaned.contains(wantedSpaced)) {
                    match = slot;
                    break;
                }
            }
            if (match == null) {
                logBuy(item, "slot not found");
                return false;
            }
            int before = inventoryView.count(normalized);
            if (!purchase.begin(tick, before)) {
                return false;
            }
            buyPendingItem = item;
            buyPendingNorm = normalized;
            controller.windowClick(container.windowId, match.slotNumber, 0, 0, player);
            return false;
        } catch (Throwable t) {
            String failedItem = purchase.isPending() ? buyPendingItem : item;
            if (failedItem == null) failedItem = "null";
            clearBuyPending();
            logBuy(failedItem, "refused");
            logError("buy", t);
            return false;
        }
    }

    @Override
    public boolean buyPending() {
        return purchase.isPending();
    }

    /** Position of the discovered shop keeper, used by {@link #openShop()}. */
    public void setShopKeeper(Vec position) {
        this.shopKeeper = position;
    }

    /** Prices from the active map profile, used to refuse purchases we cannot afford before clicking. */
    public void setPrices(Map<String, Integer> prices) {
        shopPrices.clear();
        if (prices != null) {
            shopPrices.putAll(prices);
        }
    }

    public void setMaxDegPerTick(float degrees) {
        if (degrees > 0.0F && !Float.isNaN(degrees) && !Float.isInfinite(degrees)) {
            this.maxDegPerTick = degrees;
        }
    }

    public void setHitGapMin(int ticks) {
        if (ticks >= 0) {
            this.hitGapMin = ticks;
        }
    }

    @Override
    public boolean openShop() {
        try {
            markAction();
            if (!alive()) return false;
            GuiScreen screen = mc.currentScreen;
            if (screen instanceof GuiContainer) {
                if (shopOpening) {
                    if (shopAttemptActive && shopAttemptNumber > 0) {
                        logShopAttempt(shopAttemptNumber, true);
                    }
                    resetShopOpen();
                }
                return true;
            }
            if (screen != null) {
                return false;
            }
            if (!shopOpening) {
                shopOpening = true;
                shopAttemptActive = false;
                shopAttemptNumber = 0;
                shopAttemptTick = 0L;
            }
            advanceShopOpen();
            return mc.currentScreen instanceof GuiContainer;
        } catch (Throwable t) {
            logError("openShop", t);
            return false;
        }
    }

    private void advanceShopOpen() {
        if (!shopOpening) return;
        EntityPlayerSP player = player();
        if (player == null || player.isDead) {
            resetShopOpen();
            return;
        }
        GuiScreen screen = mc.currentScreen;
        if (screen instanceof GuiContainer) {
            if (shopAttemptActive && shopAttemptNumber > 0) {
                logShopAttempt(shopAttemptNumber, true);
            }
            resetShopOpen();
            return;
        }
        if (screen != null) {
            if (shopAttemptActive && shopAttemptNumber > 0) {
                logShopAttempt(shopAttemptNumber, false);
            }
            resetShopOpen();
            return;
        }
        if (shopAttemptActive) {
            if (tick - shopAttemptTick < SHOP_OPEN_WAIT_TICKS) {
                return;
            }
            logShopAttempt(shopAttemptNumber, false);
            shopAttemptActive = false;
            if (shopAttemptNumber >= SHOP_OPEN_MAX_ATTEMPTS) {
                resetShopOpen();
                return;
            }
            startShopAttempt();
            return;
        }
        startShopAttempt();
    }

    private void startShopAttempt() {
        if (shopAttemptNumber >= SHOP_OPEN_MAX_ATTEMPTS) {
            resetShopOpen();
            return;
        }
        Vec shop = shopKeeper;
        if (shop == null) {
            resetShopOpen();
            return;
        }
        if (!aimAt(shop.x + 0.5D, shop.y + 1.0D, shop.z + 0.5D)) {
            return;
        }
        shopAttemptNumber++;
        shopAttemptActive = true;
        shopAttemptTick = tick;
        setKey(mc.gameSettings.keyBindUseItem, true);
        useOneShot = true;
    }

    private void resetShopOpen() {
        shopOpening = false;
        shopAttemptActive = false;
        shopAttemptNumber = 0;
        shopAttemptTick = 0L;
    }

    private void logShopAttempt(int attempt, boolean open) {
        LOG.info("[bwbot] shop open attempt " + attempt + " \u2192 " + (open ? "open" : "closed"));
    }

    private void logBuy(String item, String reason) {
        LOG.info("[bwbot] buy " + item + ": " + reason);
    }

    private void clearBuyPending() {
        purchase.clear();
        buyPendingItem = null;
        buyPendingNorm = null;
    }

    private static String stripColorCodes(String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\u00A7') {
                i++;
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    @Override
    public void releaseAll() {
        try {
            try {
                if (mc != null && mc.gameSettings != null) {
                    GameSettings settings = mc.gameSettings;
                    releaseKey(settings.keyBindForward);
                    releaseKey(settings.keyBindBack);
                    releaseKey(settings.keyBindLeft);
                    releaseKey(settings.keyBindRight);
                    releaseKey(settings.keyBindJump);
                    releaseKey(settings.keyBindSneak);
                    releaseKey(settings.keyBindSprint);
                    releaseKey(settings.keyBindAttack);
                    releaseKey(settings.keyBindUseItem);
                }
            } catch (Throwable ignored) {
            }
            for (KeyBinding k : new ArrayList<KeyBinding>(owned)) {
                releaseKey(k);
            }
            path = null;
            pathIndex = 0;
            hasPathTarget = false;
            lastPlanTick = 0;
            escapeTicks = 0;
            escapeCount = 0;
            bridgeRefusals = 0;
            resetStuckSample();
            resetPlacement();
            breaking = false;
            breakStartId = null;
            breakPressEdge = false;
            heldItem = null;
            pendingClick = false;
            pendingClickSlot = -1;
            jumpOneShot = false;
            useOneShot = false;
            attackOneShot = false;
            boolean wasBuying = purchase.isPending();
            clearBuyPending();
            resetShopOpen();
            if (wasBuying) {
                try {
                    EntityPlayerSP player = player();
                    if (player != null && mc.currentScreen instanceof GuiContainer) {
                        player.closeScreen();
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void planPath(EntityPlayerSP player, int x, int y, int z) {
        int sx = (int) Math.floor(player.posX);
        int sy = (int) Math.floor(player.posY);
        int sz = (int) Math.floor(player.posZ);
        path = pathfinder.plan(sx, sy, sz, x, y, z, Pathfinder.DEFAULT_MAX_NODES);
        pathIndex = 0;
    }

    private boolean reachedStep(EntityPlayerSP player, Step step) {
        double dx = player.posX - (step.x + 0.5D);
        double dz = player.posZ - (step.z + 0.5D);
        return dx * dx + dz * dz <= 0.6D * 0.6D && Math.abs(player.posY - step.y) <= 1.0D;
    }

    private boolean arrived(EntityPlayerSP player, int x, int y, int z) {
        double dx = player.posX - (x + 0.5D);
        double dz = player.posZ - (z + 0.5D);
        return dx * dx + dz * dz <= 0.6D * 0.6D && Math.abs(player.posY - y) <= 1.0D;
    }

    private boolean turnYaw(EntityPlayerSP player, double targetX, double targetZ) {
        double dx = targetX - player.posX;
        double dz = targetZ - player.posZ;
        if (dx * dx + dz * dz < 1.0E-6D) return true;
        float targetYaw = (float) (Math.atan2(dz, dx) * 180.0D / Math.PI) - 90.0F;
        float delta = wrapYaw(targetYaw - player.rotationYaw);
        float step = clamp(delta, -maxDegPerTick, maxDegPerTick);
        player.rotationYaw = wrapYaw(player.rotationYaw + step);
        return Math.abs(wrapYaw(targetYaw - player.rotationYaw)) <= AIM_DEAD_ZONE;
    }

    private void releaseBreak() {
        try {
            if (mc != null && mc.gameSettings != null) {
                releaseKey(mc.gameSettings.keyBindAttack);
            }
        } catch (Throwable ignored) {
        }
        breaking = false;
        breakStartId = null;
        breakPressEdge = false;
    }

    private void releaseMovement() {
        try {
            if (mc == null || mc.gameSettings == null) return;
            GameSettings settings = mc.gameSettings;
            releaseKey(settings.keyBindForward);
            releaseKey(settings.keyBindBack);
            releaseKey(settings.keyBindLeft);
            releaseKey(settings.keyBindRight);
            releaseKey(settings.keyBindJump);
            releaseKey(settings.keyBindSneak);
            releaseKey(settings.keyBindSprint);
        } catch (Throwable ignored) {
        }
    }

    private void markAction() {
        lastActionTick = tick;
        inactive = false;
    }

    private boolean alive() {
        EntityPlayerSP player = player();
        if (player == null || player.isDead) {
            releaseAll();
            return false;
        }
        return true;
    }

    private EntityPlayerSP player() {
        return mc == null ? null : mc.thePlayer;
    }

    /** Keys the bot is holding right now. Anything else belongs to the player and must never be touched. */
    private final java.util.Set<KeyBinding> owned = new java.util.HashSet<KeyBinding>();
    private int lastPathLen;
    private String lastWhy = "idle";

    private void setKey(KeyBinding key, boolean down) {
        if (key == null) return;
        if (down) {
            owned.add(key);
            KeyBinding.setKeyBindState(key.getKeyCode(), true);
        } else {
            releaseKey(key);
        }
    }

    private void releaseKey(KeyBinding key) {
        try {
            if (key == null) return;
            if (!owned.remove(key)) return;
            KeyBinding.setKeyBindState(key.getKeyCode(), false);
        } catch (Throwable ignored) {
        }
    }

    public int pathLength() { return lastPathLen; }

    public String why() { return lastWhy; }

    private void logError(String what, Throwable t) {
        try {
            if (tick - lastErrorLogTick < ERROR_LOG_PERIOD) return;
            lastErrorLogTick = tick;
            LOG.log(Level.SEVERE, "[bwbot] actions " + what + " failed", t);
        } catch (Throwable ignored) {
        }
    }

    private static String normalize(String name) {
        if (name == null) return null;
        int colon = name.indexOf(':');
        return colon >= 0 ? name.substring(colon + 1) : name;
    }

    private static float wrapYaw(float yaw) {
        while (yaw <= -180.0F) yaw += 360.0F;
        while (yaw > 180.0F) yaw -= 360.0F;
        return yaw;
    }

    private static float clamp(float value, float min, float max) {
        if (value < min) return min;
        if (value > max) return max;
        return value;
    }
}
