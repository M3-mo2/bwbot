package com.m3mo2.bwbot.mc;

import com.m3mo2.bwbot.BwBot;
import com.m3mo2.bwbot.Config;
import com.m3mo2.bwbot.api.Clock;
import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.BotLoop;
import com.m3mo2.bwbot.core.Log;
import com.m3mo2.bwbot.core.Mission;
import com.m3mo2.bwbot.core.Planner;
import com.m3mo2.bwbot.core.TaskFactory;
import com.m3mo2.bwbot.core.model.WorldModel;
import com.m3mo2.bwbot.core.model.BedStatus;
import com.m3mo2.bwbot.core.tasks.DefendTask;
import com.m3mo2.bwbot.discovery.DiscoveredMap;
import com.m3mo2.bwbot.discovery.MapDiscovery;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.command.CommandHandler;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

import java.io.File;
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
    private final Config config;
    private final McSelfView selfView = new McSelfView(mc);
    private final McWorldView worldView = new McWorldView(mc);
    private final McInventoryView inventoryView = new McInventoryView(mc);
    private final McActions actions = new McActions(mc, worldView);
    private final MapDiscovery discovery = new MapDiscovery();
    private final List<EntityView> itemViews = new ArrayList<EntityView>();
    private final List<EntityView> npcViews = new ArrayList<EntityView>();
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
    private boolean pendingEnabled;
    private Mission pendingMission = Mission.AUTO;
    private long lastHudTick = Long.MIN_VALUE;
    private String hudLine;

    public McAdapter() {
        this.config = new Config(mc != null && mc.mcDataDir != null ? mc.mcDataDir : new File("."));
    }

    public void register() {
        registerConfig();
        registerCommand();
        registerTick();
        registerHud();
        registerKeyBinding();
    }

    private void registerConfig() {
        try {
            config.load();
            pendingEnabled = config.enabled();
            applyConfig();
            LOG.info("[bwbot] config applied enabled=" + config.enabled()
                    + " maxDegPerTick=" + config.maxDegPerTick()
                    + " hitGapMin=" + config.hitGapMin()
                    + " reactionMinMs=" + config.reactionMinMs()
                    + " reactionMaxMs=" + config.reactionMaxMs());
        } catch (Throwable t) {
            LOG.log(Level.SEVERE, "[bwbot] config load failed; using defaults", t);
        }
    }

    private void registerCommand() {
        try {
            ((CommandHandler) ClientCommandHandler.instance).registerCommand(new BwCommand(this));
            LOG.info("[bwbot] command registered");
        } catch (Throwable t) {
            LOG.log(Level.SEVERE, "[bwbot] command registration failed", t);
        }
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
            updateLiveFlags();
            loop.tick();
            maybeDiag();
        } catch (Throwable t) {
            logThrottled("tick failed", t);
        }
    }

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        try {
            if (event.type != RenderGameOverlayEvent.ElementType.ALL) return;
            if (bb == null || mc.fontRendererObj == null) return;
            if (lastHudTick == Long.MIN_VALUE || clientTicks - lastHudTick >= 2) {
                lastHudTick = clientTicks;
                hudLine = statusLine();
            }
            if (hudLine == null) hudLine = statusLine();
            mc.fontRendererObj.drawStringWithShadow(hudLine, 4.0F, 4.0F, 0xFFFFFF);
        } catch (Throwable t) {
            logThrottled("hud failed", t);
        }
    }

    private void handleToggle() {
        try {
            if (toggleKey == null || !toggleKey.isPressed()) return;
            if (bb == null) return;
            setEnabled(!bb.enabled);
        } catch (Throwable t) {
            logThrottled("toggle failed", t);
        }
    }

    void setEnabled(boolean on) {
        pendingEnabled = on;
        if (bb != null) {
            bb.enabled = on;
            if (on) {
                enabledSpawn = currentBlockPos();
                discoveryPending = true;
                lastDiscoveryTick = Long.MIN_VALUE;
            } else {
                bb.actions.releaseAll();
                discoveryPending = false;
            }
        } else {
            discoveryPending = on;
        }
        LOG.info("[bwbot] enabled=" + on);
    }

    void setMission(Mission mission) {
        pendingMission = mission == null ? Mission.AUTO : mission;
        if (bb != null) {
            bb.mission = pendingMission;
            bb.missionTarget = pendingMission == Mission.BRIDGE_TO_MID && bb.model != null
                    ? bb.model.midPoint() : null;
        }
        LOG.info("[bwbot] mission=" + pendingMission.name());
    }

    void reloadConfig() {
        try {
            config.load();
            applyConfig();
            setEnabled(config.enabled());
            LOG.info("[bwbot] config reloaded");
        } catch (Throwable t) {
            LOG.log(Level.SEVERE, "[bwbot] config reload failed; keeping previous settings", t);
        }
    }

    private void applyConfig() {
        actions.setMaxDegPerTick(config.maxDegPerTick());
        actions.setHitGapMin(config.hitGapMin());
    }

    String statusLine() {
        try {
            if (bb == null) {
                return "bwbot " + BwBot.VERSION + " | " + (pendingEnabled ? "on" : "off")
                        + " | goal=- task=none | hp=0 iron=0 | bed=? gen=? shop=? | t=0"
                        + " mission=" + pendingMission.name();
            }
            String taskId = loop != null && loop.currentTask() != null
                    ? loop.currentTask().id() : "none";
            long onGoal = bb.clock.tick() - bb.activeGoalSince;
            if (onGoal < 0) onGoal = 0;
            Mission mission = bb.mission == null ? Mission.AUTO : bb.mission;
            return "bwbot " + BwBot.VERSION
                    + " | " + (bb.enabled ? "on" : "off")
                    + " | goal=" + bb.activeGoal
                    + " task=" + taskId
                    + " | hp=" + bb.self.health()
                    + " iron=" + bb.iron()
                    + " | bed=" + (bb.bed == null ? "?" : (bb.bedStatus == BedStatus.GONE ? "GONE" : "found"))
                    + " gen=" + (bb.generator == null ? "?" : "found")
                    + " shop=" + (bb.shop == null ? "?" : "found")
                    + " wool=" + bb.inventory.count("wool")
                    + " ring=" + bb.bedLayersBuilt + "/" + bb.plannedBedLayers
                    + " path=" + actions.pathLength()
                    + " | t=" + onGoal
                    + " mission=" + mission.name();
        } catch (Throwable t) {
            logThrottled("status failed", t);
            return "bwbot " + BwBot.VERSION + " | off | error";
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
        actions.setPrices(map.prices);
        bb = new Blackboard(clock, worldView, selfView, inventoryView, actions, map);
        loop = new BotLoop(bb, new Planner(), new TaskFactory(), log);
        bb.enabled = pendingEnabled;
        bb.mission = pendingMission;
        enabledSpawn = new Vec(sx, sy, sz);
        discoveryPending = pendingEnabled;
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

        List<EntityView> world = allEntities();
        DiscoveredMap found = discovery.discover(worldView, selfView, world, DISCOVERY_RADIUS);
        // Our bed is locked once found: if it is destroyed the nearest remaining bed block belongs to someone
        // else, and adopting it would make the bot defend (and report "bed=found" for) the enemy's bed.
        if (bb.bed == null) {
            bb.bed = found.bed;
        } else if (WorldModel.bedStatus(worldView, bb.bed) != BedStatus.OK
                && bb.bedStatus != BedStatus.GONE) {
            bb.bed = found.bed;   // first runs: discovery was still settling, allow the better candidate
        }
        bb.generator = found.generator;
        bb.shop = found.shopKeeper;
        actions.setShopKeeper(found.shopKeeper);
        MapProfile discovered = buildProfile("discovered", spawn, bb.bed, found.generator, found.shopKeeper);
        bb.map = discovered;
        actions.setPrices(discovered.prices);
        // One scan per discovery run feeds the arbiter: islands/mid/gem sites, enemy beds, bed status.
        WorldModel model = WorldModel.scan(worldView, spawn, world, DISCOVERY_RADIUS);
        bb.model = model;
        bb.bedStatus = WorldModel.bedStatus(worldView, bb.bed);
        bb.enemyBeds.clear();
        bb.enemyBeds.addAll(model.enemyBeds);
        if (bb.mission == Mission.BRIDGE_TO_MID) bb.missionTarget = model.midPoint();
        discoveryHud = found.hudLine();
        log.line("discovery bed=" + landmark(found.bed) + " gen=" + landmark(found.generator)
                + " shop=" + landmark(found.shopKeeper)
                + " conf=" + confidence(found.bedConfidence) + "/" + confidence(found.generatorConfidence)
                + "/" + confidence(found.shopConfidence));

        if (found.bed == null || found.generator == null) {
            String missing = found.bed == null && found.generator == null ? "bed and generator"
                    : (found.bed == null ? "bed" : "generator");
            // Stay enabled: discovery retries every DISCOVERY_PERIOD, and one landmark is still useful.
            LOG.info("[bwbot] discovery missing " + missing + " - still trying; " + discoveryHud);
        }
    }

    private MapProfile buildProfile(String name, Vec spawn, Vec bed, Vec generator, Vec shopKeeper) {
        Map<String, Integer> prices = new HashMap<String, Integer>();
        prices.put("wool", Integer.valueOf(4));
        prices.put("stone_sword", Integer.valueOf(10));
        List<String> purchaseOrder = new ArrayList<String>(Arrays.asList("wool", "stone_sword"));
        Map<String, Integer> bundles = new HashMap<String, Integer>();
        bundles.put("wool", Integer.valueOf(16));   // 4 iron buys 16 wool on bedwars shops
        bundles.put("stone_sword", Integer.valueOf(1));
        return new MapProfile(name, spawn, bed, generator, shopKeeper, "unknown", prices, purchaseOrder, bundles);
    }

    /** Writes the live world state the planner reads: bed ring coverage and loot on the generator. */
    private void updateLiveFlags() {
        try {
            if (bb == null) return;
            bb.bedStatus = WorldModel.bedStatus(worldView, bb.bed);
            int filled = 0;
            int total = 0;
            if (bb.bed != null) {
                Vec second = DefendTask.secondBedCell(bb.bed, worldView);
                List<int[]> ring = second == null
                        ? DefendTask.ring(bb.bed, "north")
                        : DefendTask.ring(bb.bed, second, "north");
                total = ring.size();
                for (int i = 0; i < ring.size(); i++) {
                    int[] c = ring.get(i);
                    if (!worldView.isAir(c[0], c[1], c[2])) filled++;
                }
            }
            bb.bedLayersBuilt = total > 0 && filled >= total
                    ? bb.plannedBedLayers : (filled >= 4 ? 1 : 0);
            bb.bedExposed = bb.bed != null && bb.bedLayersBuilt < bb.plannedBedLayers;
            bb.generatorHasLoot = bb.generator != null && lootNearGenerator(bb.generator);
        } catch (Throwable t) {
            logThrottled("live flags failed", t);
        }
    }

    private boolean lootNearGenerator(Vec gen) {
        try {
            if (mc.theWorld == null) return false;
            double gx = gen.x + 0.5D, gy = gen.y + 0.5D, gz = gen.z + 0.5D;
            List<?> entities = mc.theWorld.loadedEntityList;
            for (int i = 0; i < entities.size(); i++) {
                Object o = entities.get(i);
                if (!(o instanceof EntityItem)) continue;
                EntityItem item = (EntityItem) o;
                if (item.isDead) continue;
                double dx = item.posX - gx, dy = item.posY - gy, dz = item.posZ - gz;
                if (dx * dx + dy * dy + dz * dz <= 25.0D) return true;
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    /** One diagnostic line every 40 ticks, so a user log says WHY the bot is standing still. */
    private void maybeDiag() {
        try {
            if (bb == null || !bb.enabled) return;
            if (clientTicks % 40L != 0L) return;
            String taskId = loop != null && loop.currentTask() != null ? loop.currentTask().id() : "none";
            String why = loop != null && loop.currentTask() != null && loop.currentTask().failure() != null
                    ? loop.currentTask().failure() : actions.why();
            log.line("diag goal=" + bb.activeGoal + " task=" + taskId
                    + " pos=" + Math.round(bb.self.x()) + "," + Math.round(bb.self.y()) + "," + Math.round(bb.self.z())
                    + " iron=" + bb.iron() + " wool=" + bb.inventory.count("wool")
                    + " path=" + actions.pathLength() + " why=" + why
                    + " ring=" + bb.bedLayersBuilt + " loot=" + bb.generatorHasLoot
                    + " bed=" + landmark(bb.bed) + " gen=" + landmark(bb.generator) + " shop=" + landmark(bb.shop));
        } catch (Throwable t) {
            logThrottled("diag failed", t);
        }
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
        itemViews.clear();
        itemViews.addAll(McEntities.visibleItems(mc.theWorld, mc.thePlayer, 48.0D));
        npcViews.clear();
        npcViews.addAll(McEntities.visibleNpcs(mc.theWorld, mc.thePlayer, 48.0D));
    }

    /** Players + dropped items: discovery and the world model read both (generator loot, emerald drops). */
    private List<EntityView> allEntities() {
        List<EntityView> all = new ArrayList<EntityView>(bb.enemies);
        all.addAll(npcViews);
        all.addAll(itemViews);
        return all;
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
