package com.m3mo2.bwbot.mc;

import com.m3mo2.bwbot.api.EntityView;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class McEntities {
    private McEntities() {
    }

    public static List<EntityView> visiblePlayers(World world, final EntityPlayer self) {
        List<EntityView> out = new ArrayList<EntityView>();
        if (world == null || world.playerEntities == null) return out;
        for (Object entry : world.playerEntities) {
            if (!(entry instanceof EntityPlayer)) continue;
            EntityPlayer player = (EntityPlayer) entry;
            if (self != null && (player == self || player.getEntityId() == self.getEntityId())) continue;
            out.add(new PlayerView(player));
        }
        if (self != null) {
            Collections.sort(out, new Comparator<EntityView>() {
                @Override
                public int compare(EntityView a, EntityView b) {
                    return Double.compare(squaredDistance(a, self), squaredDistance(b, self));
                }
            });
        }
        return out;
    }

    /** Dropped items around the player, named "item.<display name>": the generator and emerald signals. */
    public static List<EntityView> visibleItems(World world, EntityPlayer self, double radius) {
        List<EntityView> out = new ArrayList<EntityView>();
        if (world == null || self == null || world.loadedEntityList == null) return out;
        double r2 = radius * radius;
        for (Object entry : world.loadedEntityList) {
            if (!(entry instanceof EntityItem)) continue;
            EntityItem item = (EntityItem) entry;
            if (item.isDead) continue;
            double dx = item.posX - self.posX, dy = item.posY - self.posY, dz = item.posZ - self.posZ;
            if (dx * dx + dy * dy + dz * dz > r2) continue;
            ItemStack stack = item.getEntityItem();
            String label = stack == null ? "item" : "item." + stack.getDisplayName();
            out.add(new ItemView(item, label));
        }
        return out;
    }

    private static final class ItemView implements EntityView {
        private final EntityItem item;
        private final String label;

        ItemView(EntityItem item, String label) { this.item = item; this.label = label; }
        @Override public String name() { return label; }
        @Override public double x() { return item.posX; }
        @Override public double y() { return item.posY; }
        @Override public double z() { return item.posZ; }
        @Override public float health() { return 0f; }
        @Override public String heldItem() { return null; }
        @Override public boolean isAlive() { return !item.isDead; }
    }

    private static double squaredDistance(EntityView e, EntityPlayer self) {
        double dx = e.x() - self.posX;
        double dy = e.y() - self.posY;
        double dz = e.z() - self.posZ;
        return dx * dx + dy * dy + dz * dz;
    }

    private static final class PlayerView implements EntityView {
        private final EntityPlayer player;

        PlayerView(EntityPlayer player) {
            this.player = player;
        }

        @Override
        public String name() {
            return player.getName();
        }

        @Override
        public double x() {
            return player.posX;
        }

        @Override
        public double y() {
            return player.posY;
        }

        @Override
        public double z() {
            return player.posZ;
        }

        @Override
        public float health() {
            return player.getHealth();
        }

        @Override
        public String heldItem() {
            ItemStack stack = player.getEquipmentInSlot(0);
            return McInventoryView.itemId(stack);
        }

        @Override
        public boolean isAlive() {
            return player.isEntityAlive();
        }
    }
}
