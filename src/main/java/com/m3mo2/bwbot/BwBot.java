package com.m3mo2.bwbot;

import com.m3mo2.bwbot.mc.McAdapter;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;

import java.util.logging.Level;
import java.util.logging.Logger;

@Mod(modid = "bwbot", name = "BW-Bot", version = "0.2.0")
public class BwBot {
    public static final String VERSION = "0.4.5";
    private static final Logger LOG = Logger.getLogger("bwbot");

    private McAdapter adapter;

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        try {
            adapter = new McAdapter();
            adapter.register();
            LOG.info("[bwbot] loaded");
        } catch (Throwable t) {
            try {
                LOG.log(Level.SEVERE, "[bwbot] init failed", t);
            } catch (Throwable ignored) {
            }
        }
    }
}
