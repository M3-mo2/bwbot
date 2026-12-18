package com.m3mo2.bwbot.mc;

import com.m3mo2.bwbot.api.InventoryView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

public final class McInventoryView implements InventoryView {
    private static final int MAIN_SLOTS = 36;
    private static final int HOTBAR_SLOTS = 9;

    private final Minecraft mc;

    public McInventoryView(Minecraft mc) {
        this.mc = mc;
    }

    @Override
    public int count(String item) {
        String wanted = normalize(item);
        if (wanted == null) return 0;
        InventoryPlayer inv = inventory();
        if (inv == null || inv.mainInventory == null) return 0;
        int total = 0;
        int limit = Math.min(MAIN_SLOTS, inv.mainInventory.length);
        for (int i = 0; i < limit; i++) {
            ItemStack stack = inv.mainInventory[i];
            String id = itemId(stack);
            if (id != null && id.equals(wanted)) total += stack.stackSize;
        }
        return total;
    }

    @Override
    public int freeSlots() {
        InventoryPlayer inv = inventory();
        if (inv == null || inv.mainInventory == null) return 0;
        int free = 0;
        int limit = Math.min(MAIN_SLOTS, inv.mainInventory.length);
        for (int i = 0; i < limit; i++) {
            ItemStack stack = inv.mainInventory[i];
            if (stack == null || stack.getItem() == null) free++;
        }
        return free;
    }

    @Override
    public String itemInSlot(int slot) {
        if (slot < 0 || slot >= HOTBAR_SLOTS) return null;
        InventoryPlayer inv = inventory();
        if (inv == null || inv.mainInventory == null || slot >= inv.mainInventory.length) return null;
        return itemId(inv.mainInventory[slot]);
    }

    static String itemId(ItemStack stack) {
        if (stack == null) return null;
        Item item = stack.getItem();
        if (item == null) return null;
        Object raw = Item.itemRegistry.getNameForObject(item);
        return normalize(raw == null ? null : String.valueOf(raw));
    }

    private static String normalize(String name) {
        if (name == null) return null;
        int colon = name.indexOf(':');
        return colon >= 0 ? name.substring(colon + 1) : name;
    }

    private InventoryPlayer inventory() {
        EntityPlayerSP p = mc.thePlayer;
        return p == null ? null : p.inventory;
    }
}
