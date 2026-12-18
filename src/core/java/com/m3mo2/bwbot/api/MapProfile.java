package com.m3mo2.bwbot.api;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Data, not code: everything that is specific to one bedwars map on one server. */
public final class MapProfile {
    public final String name;
    public final Vec spawn;
    public final Vec bed;
    public final Vec teamGenerator;
    public final Vec shopKeeper;
    /** Which horizontal side the enemy team rushes from, used to order the defence ring. */
    public final String rushSide;
    /** item id -> iron price (gold priced items are marked with the catalogue, not here). */
    public final Map<String, Integer> prices;
    public final List<String> purchaseOrder;
    /** How many items one purchase gives (bedwars: wool = 4 iron -> 16 blocks). Missing key = 1. */
    public final Map<String, Integer> bundleQty;

    public MapProfile(String name, Vec spawn, Vec bed, Vec teamGenerator, Vec shopKeeper, String rushSide,
                      Map<String, Integer> prices, List<String> purchaseOrder) {
        this(name, spawn, bed, teamGenerator, shopKeeper, rushSide, prices, purchaseOrder,
                Collections.<String, Integer>emptyMap());
    }

    public MapProfile(String name, Vec spawn, Vec bed, Vec teamGenerator, Vec shopKeeper, String rushSide,
                      Map<String, Integer> prices, List<String> purchaseOrder, Map<String, Integer> bundleQty) {
        this.name = name;
        this.spawn = spawn;
        this.bed = bed;
        this.teamGenerator = teamGenerator;
        this.shopKeeper = shopKeeper;
        this.rushSide = rushSide;
        this.prices = Collections.unmodifiableMap(prices);
        this.purchaseOrder = Collections.unmodifiableList(purchaseOrder);
        this.bundleQty = Collections.unmodifiableMap(bundleQty);
    }
}
