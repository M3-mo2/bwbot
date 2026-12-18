package com.m3mo2.bwbot.mc;

import com.m3mo2.bwbot.api.Clock;
import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.BotLoop;
import com.m3mo2.bwbot.core.Log;
import com.m3mo2.bwbot.core.Planner;
import com.m3mo2.bwbot.core.TaskFactory;
import com.m3mo2.bwbot.discovery.DiscoveredMap;
import com.m3mo2.bwbot.discovery.MapDiscovery;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class McAdapter {
    private static final Logger LOG = Logger.getLogger("bwbot");
    private static final long ERROR_LOG_PERIOD = 100L;
    private static final int DISCOVERY_RADIUS = 40;
    private static final int DISCOVERY_PERIOD = 100;

    private final Minecraft mc = Minecraft.getMinecraft();
    private final McSelfView selfView = new McSelfView(mc);
    private final McWorldView worldView = new McWorldView(mc);
    private final McInventoryView inventoryView = new McInventoryView(mc);
    private final McActions actions = new McActions(mc, worldView);
    private final MapDiscovery discovery = new MapDiscovery();
    private final Log log = new Log() {
        @Override
        public void line(String text) {
            LOG.info("[bwbot] " + text);
        }
    };
    private final Clock clock = new Clock() {
        @Override
        public long tick() {
            return clientTicks;
        }
    };

    private KeyBinding toggleKey;
    private Blackboard bb;
    private BotLoop loop;
    private long clientTicks;
    private long lastErrorTick = -ERROR_LOG_PERIOD;
    private long lastDiscoveryTick = Long.MIN_VALUE;
    private boolean discoveryPending = true;
    private Vec enabledSpawn;
    private String discoveryHud;

    public McAdapter() {
    }

    public void register() {
        registerTick();
        registerHud();
        registerKeyBinding();
    }

    private void registerTick() {
        try {
            FMLCommonHandler.instance().bus().register(this);
            LOG.info("[bwbot] tick registered");
        } catch (Throwable t) {
            LOG.log(Level.SEVERE, "[bwbot] tick registration failed", t);
        }
    }

    private void registerHud() {
        try {
            MinecraftForge.EVENT_BUS.register(this);
            LOG.info("[bwbot] hud registered");
        } catch (Throwable t) {
            LOG.log(Level.SEVERE, "[bwbot] hud registration failed", t);
        }
    }

    private void registerKeyBinding() {
        try {
            toggleKey = new KeyBinding("key.bwbot.toggle", Keyboard.KEY_R, "Misc");
            ClientRegistry.registerKeyBinding(toggleKey);
            LOG.info("[bwbot] keybind registered");
        } catch (Throwable t) {
            LOG.log(Level.SEVERE, "[bwbot] keybind registration failed", t);
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        try {
            if (event.phase != TickEvent.Phase.END) return;
            clientTicks++;
            handleToggle();
            actions.tickActions();
            if (mc.thePlayer == null || mc.theWorld == null) return;
            ensureBlackboard();
            if (bb == null || loop == null) return;
            refreshEnemies();
            maybeDiscover();
            loop.tick();
        } catch (Throwable t) {
            logThrottled("tick failed", t);
        }
    }

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        try {
            if (event.type != RenderGameOverlayEvent.ElementType.ALL) return;
            if (bb == null || mc.fontRendererObj == null) return;
            String text = "bwbot: goal=" + bb.activeGoal
                    + " enabled=" + bb.enabled
                    + " iron=" + bb.iron()
                    + " hp=" + bb.self.health();
            mc.fontRendererObj.drawStringWithShadow(text, 4.0F, 4.0F, 0xFFFFFF);
            if (discoveryHud != null) {
                mc.fontRendererObj.drawStringWithShadow(discoveryHud, 4.0F, 14.0F, 0xFFFFFF);
            }
        } catch (Throwable t) {
            logThrottled("hud failed", t);
        }
    }

    private void handleToggle() {
        try {
            if (toggleKey == null || !toggleKey.isPressed()) return;
            if (bb == null) return;
            bb.enabled = !bb.enabled;
            if (bb.enabled) {
                enabledSpawn = currentBlockPos();
                discoveryPending = true;
                lastDiscoveryTick = Long.MIN_VALUE;
            } else {
                bb.actions.releaseAll();
                discoveryPending = false;
            }
            LOG.info("[bwbot] enabled=" + bb.enabled);
        } catch (Throwable t) {
            logThrottled("toggle failed", t);
        }
    }

    private void ensureBlackboard() {
        if (bb != null) return;
        EntityPlayerSP player = mc.thePlayer;
        if (player == null) return;
        int sx = (int) Math.floor(player.posX);
        int sy = (int) Math.floor(player.posY);
        int sz = (int) Math.floor(player.posZ);
        MapProfile map = buildProfile("placeholder", new Vec(sx, sy, sz), null, null, null);
        actions.setShopKeeper(map.shopKeeper);
        bb = new Blackboard(clock, worldView, selfView, inventoryView, actions, map);
        loop = new BotLoop(bb, new Planner(), new TaskFactory(), log);
        enabledSpawn = new Vec(sx, sy, sz);
        discoveryPending = true;
        lastDiscoveryTick = Long.MIN_VALUE;
        LOG.info("[bwbot] blackboard ready at spawn " + sx + "," + sy + "," + sz);
    }

    private void maybeDiscover() {
        if (bb == null || !bb.enabled) return;
        long now = clientTicks;
        if (!discoveryPending && lastDiscoveryTick != Long.MIN_VALUE
                && now - lastDiscoveryTick < DISCOVERY_PERIOD) {
            return;
        }
        discoveryPending = false;
        lastDiscoveryTick = now;
        runDiscovery();
    }

    private void runDiscovery() {
        EntityPlayerSP player = mc.thePlayer;
        if (player == null) return;
        Vec spawn = enabledSpawn != null ? enabledSpawn : currentBlockPos();
        if (spawn == null) return;

        DiscoveredMap found = discovery.discover(worldView, selfView, bb.enemies, DISCOVERY_RADIUS);
        bb.bed = found.bed;
        bb.generator = found.generator;
        bb.shop = found.shopKeeper;
        actions.setShopKeeper(found.shopKeeper);
        bb.map = buildProfile("discovered", spawn, found.bed, found.generator, found.shopKeeper);
        discoveryHud = found.hudLine();
        log.line("discovery bed=" + landmark(found.bed) + " gen=" + landmark(found.generator)
                + " shop=" + landmark(found.shopKeeper)
                + " conf=" + confidence(found.bedConfidence) + "/" + confidence(found.generatorConfidence)
                + "/" + confidence(found.shopConfidence));

        if (found.bed == null || found.generator == null) {
            bb.enabled = false;
            bb.actions.releaseAll();
            String missing = found.bed == null && found.generator == null ? "bed and generator"
                    : (found.bed == null ? "bed" : "generator");
            LOG.info("[bwbot] discovery missing " + missing + " - staying disabled; " + discoveryHud);
        }
    }

    private MapProfile buildProfile(String name, Vec spawn, Vec bed, Vec generator, Vec shopKeeper) {
        Map<String, Integer> prices = new HashMap<String, Integer>();
        prices.put("wool", Integer.valueOf(4));
        prices.put("stone_sword", Integer.valueOf(10));
        List<String> purchaseOrder = new ArrayList<String>(Arrays.asList("wool", "stone_sword"));
        return new MapProfile(name, spawn, bed, generator, shopKeeper, "unknown", prices, purchaseOrder);
    }

    private Vec currentBlockPos() {
        EntityPlayerSP player = mc.thePlayer;
        if (player == null) return null;
        return new Vec((int) Math.floor(player.posX), (int) Math.floor(player.posY),
                (int) Math.floor(player.posZ));
    }

    private static String landmark(Vec v) {
        return v == null ? "?" : v.toString();
    }

    private static String confidence(double v) {
        return String.format(Locale.ROOT, "%.2f", Double.valueOf(v));
    }

    private void refreshEnemies() {
        bb.enemies.clear();
        List<EntityView> visible = McEntities.visiblePlayers(mc.theWorld, mc.thePlayer);
        bb.enemies.addAll(visible);
    }

    private void logThrottled(String what, Throwable t) {
        if (clientTicks - lastErrorTick < ERROR_LOG_PERIOD) return;
        lastErrorTick = clientTicks;
        try {
            LOG.log(Level.SEVERE, "[bwbot] " + what, t);
        } catch (Throwable ignored) {
        }
    }
}
