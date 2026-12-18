package com.m3mo2.bwbot.mc;

import com.m3mo2.bwbot.api.SelfView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;

public final class McSelfView implements SelfView {
    private final Minecraft mc;

    public McSelfView(Minecraft mc) {
        this.mc = mc;
    }

    private EntityPlayerSP player() {
        return mc.thePlayer;
    }

    @Override
    public double x() {
        EntityPlayerSP p = player();
        return p == null ? 0.0 : p.posX;
    }

    @Override
    public double y() {
        EntityPlayerSP p = player();
        return p == null ? 0.0 : p.posY;
    }

    @Override
    public double z() {
        EntityPlayerSP p = player();
        return p == null ? 0.0 : p.posZ;
    }

    @Override
    public float yaw() {
        EntityPlayerSP p = player();
        return p == null ? 0.0F : p.rotationYaw;
    }

    @Override
    public float pitch() {
        EntityPlayerSP p = player();
        return p == null ? 0.0F : p.rotationPitch;
    }

    @Override
    public float health() {
        EntityPlayerSP p = player();
        return p == null ? 0.0F : p.getHealth();
    }

    @Override
    public boolean onGround() {
        EntityPlayerSP p = player();
        return p != null && p.onGround;
    }

    @Override
    public boolean isSneaking() {
        EntityPlayerSP p = player();
        return p != null && p.isSneaking();
    }

    @Override
    public int selectedSlot() {
        EntityPlayerSP p = player();
        if (p == null || p.inventory == null) return 0;
        return p.inventory.currentItem;
    }
}
