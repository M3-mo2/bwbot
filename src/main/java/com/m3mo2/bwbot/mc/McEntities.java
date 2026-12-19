package com.m3mo2.bwbot.mc;

import com.m3mo2.bwbot.api.EntityView;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.Team;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class McEntities {
    private McEntities() {
    }

    /** Name fragments that mean "this is a server NPC (shop keeper, hologram holder)", never a target. */
    private static final String[] NPC_WORDS = {"shop", "merchant", "npc", "keeper", "villager"};

    public static List<EntityView> visiblePlayers(World world, final EntityPlayer self) {
        List<EntityView> out = new ArrayList<EntityView>();
        if (world == null || world.playerEntities == null) return out;
        Scoreboard board = null;
        try {
            board = world.getScoreboard();
        } catch (Throwable ignored) {
        }
        Team myTeam = board == null || self == null ? null : board.getPlayersTeam(self.getName());
        String myTeamName = myTeam == null ? null : myTeam.getRegisteredName();
        String myColour = self == null ? null : nameColour(self);
        for (Object entry : world.playerEntities) {
            if (!(entry instanceof EntityPlayer)) continue;
            EntityPlayer player = (EntityPlayer) entry;
            if (self != null && (player == self || player.getEntityId() == self.getEntityId())) continue;
            String pname = player.getName();
            if (pname == null) continue;
            String lowerName = pname.toLowerCase(java.util.Locale.ROOT);
            boolean npc = false;
            for (int i = 0; i < NPC_WORDS.length; i++) {
                if (lowerName.contains(NPC_WORDS[i])) { npc = true; break; }
            }
            if (npc) continue;
            Team otherTeam = board == null ? null : board.getPlayersTeam(pname);
            String otherTeamName = otherTeam == null ? null : otherTeam.getRegisteredName();
            // Same scoreboard team as the bot = teammate (they wear our colour). Never target them.
            if (myTeamName != null && myTeamName.equals(otherTeamName)) continue;
            // Servers without scoreboard teams: the coloured display name ("§bName") tells the team.
            if (myTeamName == null && otherTeamName == null && myColour != null) {
                String otherColour = nameColour(player);
                if (myColour.equals(otherColour)) continue;
            }
            out.add(new PlayerView(player, otherTeamName));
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

    /**
     * Non-player "talking" entities: villagers, NPC stand-ins and named armour stands. On many bedwars servers the
     * shop keeper is a plain {@link EntityVillager} (Citizens is not installed), so it never showed up in the
     * player list and discovery could not find the shop at all.
     */
    public static List<EntityView> visibleNpcs(World world, EntityPlayer self, double radius) {
        List<EntityView> out = new ArrayList<EntityView>();
        if (world == null || self == null || world.loadedEntityList == null) return out;
        double r2 = radius * radius;
        for (Object entry : world.loadedEntityList) {
            if (!(entry instanceof EntityLivingBase)) continue;
            EntityLivingBase living = (EntityLivingBase) entry;
            if (living == self || living.isDead) continue;
            boolean villager = living instanceof EntityVillager;
            String custom = null;
            try {
                custom = living.getCustomNameTag();
            } catch (Throwable ignored) {
            }
            boolean namedStand = living.getClass().getSimpleName().contains("ArmorStand")
                    && custom != null && custom.length() > 0;
            if (!villager && !namedStand) continue;
            double dx = living.posX - self.posX, dy = living.posY - self.posY, dz = living.posZ - self.posZ;
            if (dx * dx + dy * dy + dz * dz > r2) continue;
            String label = custom != null && custom.length() > 0 ? custom : "Villager";
            out.add(new NpcView(living, label));
        }
        return out;
    }

    private static final class NpcView implements EntityView {
        private final EntityLivingBase entity;
        private final String label;

        NpcView(EntityLivingBase entity, String label) { this.entity = entity; this.label = label; }
        @Override public String name() { return label; }
        @Override public double x() { return entity.posX; }
        @Override public double y() { return entity.posY; }
        @Override public double z() { return entity.posZ; }
        @Override public float health() { return 0f; }
        @Override public String heldItem() { return null; }
        @Override public boolean isAlive() { return !entity.isDead; }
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

    /** First chat colour code of the display name, e.g. "§b" for a blue team player, or null. */
    static String nameColour(EntityPlayer player) {
        try {
            if (player.getDisplayName() == null) return null;
            String text = player.getDisplayName().getFormattedText();
            if (text == null) return null;
            for (int i = 0; i + 1 < text.length(); i++) {
                if (text.charAt(i) == '\u00a7') {
                    char c = Character.toLowerCase(text.charAt(i + 1));
                    if ((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')) return String.valueOf(c);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static final class PlayerView implements EntityView {
        private final EntityPlayer player;
        private final String team;

        PlayerView(EntityPlayer player, String team) {
            this.player = player;
            this.team = team;
        }

        @Override
        public String team() {
            return team;
        }

        @Override
        public String nameColour() {
            return McEntities.nameColour(player);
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
