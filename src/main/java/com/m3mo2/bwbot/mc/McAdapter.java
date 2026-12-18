package com.m3mo2.bwbot.mc;

import com.m3mo2.bwbot.api.Actions;
import com.m3mo2.bwbot.api.Clock;
import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.MapProfile;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.core.Blackboard;
import com.m3mo2.bwbot.core.BotLoop;
import com.m3mo2.bwbot.core.Log;
import com.m3mo2.bwbot.core.Planner;
import com.m3mo2.bwbot.core.TaskFactory;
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
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class McAdapter {
    private static final Logger LOG = Logger.getLogger("bwbot");
    private static final long ERROR_LOG_PERIOD = 100L;

    private final Minecraft mc = Minecraft.getMinecraft();
    private final McSelfView selfView = new McSelfView(mc);
    private final McWorldView worldView = new McWorldView(mc);
    private final McInventoryView inventoryView = new McInventoryView(mc);
    private final Actions actions = new NoopActions();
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
            if (mc.thePlayer == null || mc.theWorld == null) return;
            ensureBlackboard();
            if (bb == null || loop == null) return;
            refreshEnemies();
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
        } catch (Throwable t) {
            logThrottled("hud failed", t);
        }
    }

    private void handleToggle() {
        try {
            if (toggleKey == null || !toggleKey.isPressed()) return;
            if (bb == null) return;
            bb.enabled = !bb.enabled;
            if (!bb.enabled) bb.actions.releaseAll();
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
        Map<String, Integer> prices = new HashMap<String, Integer>();
        prices.put("wool", Integer.valueOf(4));
        prices.put("stone_sword", Integer.valueOf(10));
        List<String> purchaseOrder = new ArrayList<String>(Arrays.asList("wool", "stone_sword"));
        MapProfile map = new MapProfile("placeholder", new Vec(sx, sy, sz), null, null, null, "unknown",
                prices, purchaseOrder);
        bb = new Blackboard(clock, worldView, selfView, inventoryView, actions, map);
        loop = new BotLoop(bb, new Planner(), new TaskFactory(), log);
        LOG.info("[bwbot] blackboard ready at spawn " + sx + "," + sy + "," + sz);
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

    private static final class NoopActions implements Actions {
        @Override
        public boolean aimAt(double x, double y, double z) {
            return false;
        }

        @Override
        public boolean hold(String item) {
            return false;
        }

        @Override
        public boolean stepToward(int x, int y, int z) {
            return false;
        }

        @Override
        public boolean jump() {
            return false;
        }

        @Override
        public boolean placeBlock(int x, int y, int z) {
            return false;
        }

        @Override
        public boolean breakBlock(int x, int y, int z) {
            return false;
        }

        @Override
        public boolean attack() {
            return false;
        }

        @Override
        public boolean buy(String item) {
            return false;
        }

        @Override
        public void releaseAll() {
        }
    }
}
