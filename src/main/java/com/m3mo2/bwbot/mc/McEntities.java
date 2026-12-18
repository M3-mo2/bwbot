package com.m3mo2.bwbot.mc;

import com.m3mo2.bwbot.api.EntityView;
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
