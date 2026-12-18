package com.m3mo2.bwbot.mc;

import com.m3mo2.bwbot.api.Actions;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.nav.Pathfinder;
import com.m3mo2.bwbot.nav.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    private static final int SLOT_QUICK_MOVE = 1;
    private static final Logger LOG = Logger.getLogger("bwbot");

    private final Minecraft mc;
    private final WorldView world;
    private final Pathfinder pathfinder;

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

    private String heldItem;
    private boolean pendingClick;
    private int pendingClickSlot = -1;
    private Vec shopKeeper;
    private long shopUseTick = Long.MIN_VALUE;

    public McActions(Minecraft mc, WorldView world) {
        this.mc = mc;
        this.world = world;
        this.pathfinder = new Pathfinder(world);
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
            if (arrived(player, x, y, z)) {
                releaseMovement();
                path = null;
                pathIndex = 0;
                hasPathTarget = false;
                return true;
            }
            if (!com.m3mo2.bwbot.core.Walk.standable(world, x, y, z)) {
                com.m3mo2.bwbot.api.Vec stand = com.m3mo2.bwbot.core.Walk.near(world, x, y, z, 2);
                if (stand == null) {
                    lastPathLen = 0;
                    lastWhy = "no standable cell near " + x + "," + y + "," + z;
                    releaseMovement();
                    return false;
                }
                x = stand.x; y = stand.y; z = stand.z;
            }
            if (!hasPathTarget || pathTargetX != x || pathTargetY != y || pathTargetZ != z) {
                hasPathTarget = true;
                pathTargetX = x;
                pathTargetY = y;
                pathTargetZ = z;
                path = null;
                pathIndex = 0;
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
                lastWhy = "no path to " + x + "," + y + "," + z;
                releaseMovement();
                return false;
            }
            lastWhy = "walking";
            Step step = path.get(pathIndex);
            if (reachedStep(player, step)) {
                pathIndex++;
                if (pathIndex >= path.size()) {
                    releaseMovement();
                    return arrived(player, x, y, z);
                }
                step = path.get(pathIndex);
            }
            boolean facing = turnYaw(player, step.x + 0.5D, step.z + 0.5D);
            boolean supported = step.kind == Step.Kind.BRIDGE || !world.isAir(step.x, step.y - 1, step.z);
            boolean forward = facing && supported;
            KeyBinding forwardKey = mc.gameSettings.keyBindForward;
            KeyBinding jumpKey = mc.gameSettings.keyBindJump;
            setKey(forwardKey, forward);
            if (step.kind == Step.Kind.JUMP_UP) {
                jumpOneShot = false;
                setKey(jumpKey, true);
            } else {
                setKey(jumpKey, false);
            }
            if (!forward) {
                releaseKey(mc.gameSettings.keyBindBack);
                releaseKey(mc.gameSettings.keyBindLeft);
                releaseKey(mc.gameSettings.keyBindRight);
            }
            return false;
        } catch (Throwable t) {
            logError("stepToward", t);
            return false;
        }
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
            if (heldItem != null && !hold(heldItem)) return false;
            if (!aimAt(x + 0.5D, y + 0.5D, z + 0.5D)) return false;
            setKey(mc.gameSettings.keyBindUseItem, true);
            useOneShot = true;
            return true;
        } catch (Throwable t) {
            logError("placeBlock", t);
            return false;
        }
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

    @Override
    public boolean buy(String item) {
        try {
            markAction();
            if (!alive()) return false;
            GuiScreen screen = mc.currentScreen;
            if (screen == null) return false;
            if (!(screen instanceof GuiContainer)) return false;
            Container container = ((GuiContainer) screen).inventorySlots;
            if (container == null || container.inventorySlots == null) return false;
            PlayerControllerMP controller = mc.playerController;
            if (controller == null) return false;
            EntityPlayerSP player = mc.thePlayer;
            if (item == null) return false;
            String wanted = item.toLowerCase(Locale.ROOT);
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
                String lower = display.toLowerCase(Locale.ROOT);
                if (lower.contains(wanted) || lower.contains(wantedSpaced)) {
                    match = slot;
                    break;
                }
            }
            if (match == null) return false;
            pendingClick = true;
            pendingClickSlot = match.slotNumber;
            controller.windowClick(container.windowId, match.slotNumber, 0, SLOT_QUICK_MOVE, player);
            pendingClick = false;
            pendingClickSlot = -1;
            mc.displayGuiScreen(null);
            return true;
        } catch (Throwable t) {
            pendingClick = false;
            pendingClickSlot = -1;
            logError("buy", t);
            return false;
        }
    }

    /** Position of the discovered shop keeper, used by {@link #openShop()}. */
    public void setShopKeeper(Vec position) {
        this.shopKeeper = position;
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
            if (shopUseTick != Long.MIN_VALUE) {
                boolean open = mc.currentScreen instanceof GuiContainer;
                shopUseTick = Long.MIN_VALUE;
                return open;
            }
            if (mc.currentScreen != null) {
                return mc.currentScreen instanceof GuiContainer;
            }
            Vec shop = shopKeeper;
            if (shop == null) return false;
            if (!aimAt(shop.x + 0.5D, shop.y + 1.0D, shop.z + 0.5D)) return false;
            setKey(mc.gameSettings.keyBindUseItem, true);
            useOneShot = true;
            shopUseTick = tick;
            return false;
        } catch (Throwable t) {
            logError("openShop", t);
            return false;
        }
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
            breaking = false;
            breakStartId = null;
            breakPressEdge = false;
            heldItem = null;
            pendingClick = false;
            pendingClickSlot = -1;
            jumpOneShot = false;
            useOneShot = false;
            attackOneShot = false;
            shopUseTick = Long.MIN_VALUE;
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
