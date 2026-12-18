package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.InventoryView;

import java.util.HashMap;
import java.util.Map;

public final class SimInventory implements InventoryView {
    private final Map<String, Integer> items = new HashMap<String, Integer>();

    @Override public int count(String item) {
        Integer n = items.get(item);
        return n == null ? 0 : n.intValue();
    }

    @Override public int freeSlots() { return 36 - items.size(); }

    @Override public String itemInSlot(int slot) { return null; }

    public void add(String item, int delta) {
        int next = count(item) + delta;
        if (next <= 0) {
            items.remove(item);
        } else {
            items.put(item, Integer.valueOf(next));
        }
    }
}
