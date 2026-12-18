package com.m3mo2.bwbot.sim;

import com.m3mo2.bwbot.api.InventoryView;

import java.util.HashMap;
import java.util.Map;

public final class FakeInventory implements InventoryView {
    private final Map<String, Integer> items = new HashMap<String, Integer>();

    public void set(String item, int n) {
        if (n <= 0) items.remove(item);
        else items.put(item, n);
    }

    public void add(String item, int n) {
        set(item, count(item) + n);
    }

    public boolean remove(String item, int n) {
        if (count(item) < n) return false;
        set(item, count(item) - n);
        return true;
    }

    @Override public int count(String item) {
        Integer n = items.get(item);
        return n == null ? 0 : n.intValue();
    }

    @Override public int freeSlots() {
        return 36 - items.size();
    }

    @Override public String itemInSlot(int slot) {
        return null;
    }
}
