package com.m3mo2.bwbot.discovery;

import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.SelfView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Builds a map profile from what is actually around spawn, so the bot works on any server or map without hand-written
 * coordinates. Everything here is pure Java over {@link WorldView} and {@link EntityView}.
 */
public final class MapDiscovery {
    // Marker blocks that typically surround a 1.8 bedwars generator.
    private static final String[] GENERATOR_MARKERS = {"spawner", "redstone", "glass", "hay"};
    // Name fragments that identify a shop keeper without depending on a server-specific entity id.
    private static final String[] SHOP_WORDS = {"shop", "merchant", "villager", "npc"};
    // Floating drops above spawn are named after their item; these words catch common generator loot.
    private static final String[] FLOATING_ITEM_WORDS = {
            "item", "ingot", "iron", "gold", "diamond", "emerald"
    };
    // Marker blocks within this many blocks belong to the same physical generator structure.
    private static final int CLUSTER_LINK_RADIUS = 3;

    /**
     * Scans a bounded box around spawn and returns what it found, each with a confidence 0..1.
     */
    public DiscoveredMap discover(WorldView world, SelfView self, List<EntityView> entities, int radius) {
        DiscoveredMap out = new DiscoveredMap();
        int cx = floor(self.x());
        int cy = floor(self.y());
        int cz = floor(self.z());
        out.spawnY = Integer.valueOf(cy);
        if (entities == null) entities = Collections.<EntityView>emptyList();
        int effectiveRadius = radius < 1 ? 1 : radius;
        out.woolBlocks = new ArrayList<Vec>();

        List<Vec> bedCandidates = new ArrayList<Vec>();
        List<Vec> markerBlocks = new ArrayList<Vec>();
        int r2 = effectiveRadius * effectiveRadius;
        for (int dx = -effectiveRadius; dx <= effectiveRadius; dx++) {
            for (int dy = -effectiveRadius; dy <= effectiveRadius; dy++) {
                for (int dz = -effectiveRadius; dz <= effectiveRadius; dz++) {
                    // Keep the scan inside the same spherical radius used to score distances.
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    int x = cx + dx;
                    int y = cy + dy;
                    int z = cz + dz;
                    String id = world.blockId(x, y, z);
                    if (id == null || id.length() == 0) continue;
                    String lower = id.toLowerCase(Locale.ROOT);
                    // Wool is collected separately for team-colour inference, never treated as a bed.
                    if (lower.contains("wool")) out.woolBlocks.add(new Vec(x, y, z));
                    // Profiles may call it "bed", "minecraft:bed" or "blockBed", so match by substring;
                    // "bedrock" is excluded because it lines every map floor and is not a bed.
                    if (lower.contains("bed") && !lower.contains("bedrock")) {
                        bedCandidates.add(new Vec(x, y, z));
                    }
                    if (isGeneratorMarker(lower)) markerBlocks.add(new Vec(x, y, z));
                }
            }
        }

        pickBed(out, bedCandidates, self, effectiveRadius);
        pickGenerator(out, markerBlocks, entities, self, effectiveRadius);
        pickShop(out, entities, self, effectiveRadius);
        return out;
    }

    private void pickBed(DiscoveredMap out, List<Vec> candidates, SelfView self, int radius) {
        double bestDistance = Double.MAX_VALUE;
        Vec best = null;
        for (Vec v : candidates) {
            double d = v.distanceTo(self.x(), self.y(), self.z());
            if (d < bestDistance) {
                bestDistance = d;
                best = v;
            }
        }
        if (best == null) {
            // Never guess silently: a missing bed is null with confidence 0.
            out.bed = null;
            out.bedConfidence = 0.0;
            return;
        }
        out.bed = best;
        double distanceScore = clamp01(1.0 - bestDistance / (double) radius);
        // A bed on spawn's y-level is more likely the team bed and not decoration or an enemy bed.
        double levelFactor = Math.abs(best.y - out.spawnY.intValue()) <= 1 ? 1.0 : 0.75;
        out.bedConfidence = clamp01(distanceScore * levelFactor);
    }

    private void pickGenerator(DiscoveredMap out, List<Vec> markers, List<EntityView> entities,
                               SelfView self, int radius) {
        List<List<Vec>> clusters = cluster(markers);
        double bestScore = 0.0;
        Vec bestCenter = null;
        for (List<Vec> cluster : clusters) {
            if (cluster.isEmpty()) continue;
            Vec center = centroid(cluster);
            double distance = center.distanceTo(self.x(), self.y(), self.z());
            double proximity = 1.0 / (1.0 + distance);
            double height = Math.max(0.2, 1.0 - Math.abs(center.y - out.spawnY.intValue()) / 8.0);
            // Bigger clusters near spawn at island height are the generator, not distant glass decoration.
            double score = cluster.size() * proximity * height;
            if (score > bestScore) {
                bestScore = score;
                bestCenter = center;
            }
        }
        if (bestCenter != null) {
            out.generator = bestCenter;
            out.generatorConfidence = clamp01(bestScore / 10.0);
            return;
        }

        // Fallback: dropped items on the generator floor are the most reliable signal. Cluster them (3 blocks)
        // and take the biggest cluster; ties go to the nearest. Items float at feet height, so never filter by
        // "above the eyes" (that dropped every real generator).
        List<EntityView> floating = new ArrayList<EntityView>();
        for (EntityView e : entities) {
            if (e == null || !e.isAlive()) continue;
            String name = e.name();
            if (name == null) continue;
            if (!containsAny(name.toLowerCase(Locale.ROOT), FLOATING_ITEM_WORDS)) continue;
            if (e.y() < self.y() - 2.0) continue;
            if (distance(e, self) <= radius) floating.add(e);
        }
        Vec dropSite = null;
        int bestCount = 0;
        double bestDropDist = Double.MAX_VALUE;
        for (EntityView anchor : floating) {
            int count = 0;
            double sx = 0, sy = 0, sz = 0;
            for (EntityView e : floating) {
                double dx = e.x() - anchor.x(), dy = e.y() - anchor.y(), dz = e.z() - anchor.z();
                if (dx * dx + dy * dy + dz * dz <= 9.0) { count++; sx += e.x(); sy += e.y(); sz += e.z(); }
            }
            double d = distance(anchor, self);
            if (count > bestCount || (count == bestCount && d < bestDropDist)) {
                bestCount = count;
                bestDropDist = d;
                dropSite = new Vec(floor(sx / count), floor(sy / count), floor(sz / count));
            }
        }
        if (dropSite != null) {
            out.generator = dropSite;
            out.generatorConfidence = clamp01(0.5 + 0.1 * bestCount);
        } else {
            out.generator = null;
            out.generatorConfidence = 0.0;
        }
    }

    private void pickShop(DiscoveredMap out, List<EntityView> entities, SelfView self, int radius) {
        Vec best = null;
        double bestDistance = Double.MAX_VALUE;
        boolean named = false;
        for (EntityView e : entities) {
            if (e == null || !e.isAlive()) continue;
            String name = e.name();
            if (name == null) continue;
            String lower = name.toLowerCase(Locale.ROOT);
            if (!containsAny(lower, SHOP_WORDS)) continue;
            double d = distance(e, self);
            if (d <= radius && d < bestDistance) {
                bestDistance = d;
                best = toVec(e);
                named = true;
            }
        }
        if (best == null && out.bed != null) {
            // Fallback: a villager more than 3 blocks from the bed is probably the island shop, not a bed-side prop.
            for (EntityView e : entities) {
                if (e == null || !e.isAlive()) continue;
                String name = e.name();
                if (name == null) continue;
                if (!name.toLowerCase(Locale.ROOT).contains("villager")) continue;
                double bx = e.x() - out.bed.x;
                double by = e.y() - out.bed.y;
                double bz = e.z() - out.bed.z;
                if (Math.sqrt(bx * bx + by * by + bz * bz) <= 3.0) continue;
                double d = distance(e, self);
                if (d <= radius && d < bestDistance) {
                    bestDistance = d;
                    best = toVec(e);
                }
            }
        }
        if (best != null) {
            out.shopKeeper = best;
            double distanceScore = clamp01(1.0 - bestDistance / (double) radius);
            // A shop-like name is stronger evidence than the villager-away-from-bed fallback.
            out.shopConfidence = clamp01((named ? 0.8 : 0.5) + 0.2 * distanceScore);
        } else {
            out.shopKeeper = null;
            out.shopConfidence = 0.0;
        }
    }

    private static List<List<Vec>> cluster(List<Vec> points) {
        List<List<Vec>> clusters = new ArrayList<List<Vec>>();
        boolean[] used = new boolean[points.size()];
        int link2 = CLUSTER_LINK_RADIUS * CLUSTER_LINK_RADIUS;
        for (int i = 0; i < points.size(); i++) {
            if (used[i]) continue;
            List<Vec> cluster = new ArrayList<Vec>();
            List<Integer> queue = new ArrayList<Integer>();
            used[i] = true;
            queue.add(Integer.valueOf(i));
            cluster.add(points.get(i));
            int head = 0;
            while (head < queue.size()) {
                Vec a = points.get(queue.get(head++).intValue());
                for (int j = 0; j < points.size(); j++) {
                    if (used[j]) continue;
                    Vec b = points.get(j);
                    int dx = a.x - b.x;
                    int dy = a.y - b.y;
                    int dz = a.z - b.z;
                    if (dx * dx + dy * dy + dz * dz <= link2) {
                        used[j] = true;
                        queue.add(Integer.valueOf(j));
                        cluster.add(b);
                    }
                }
            }
            clusters.add(cluster);
        }
        return clusters;
    }

    private static Vec centroid(List<Vec> cluster) {
        double sx = 0, sy = 0, sz = 0;
        for (Vec v : cluster) {
            sx += v.x;
            sy += v.y;
            sz += v.z;
        }
        int n = cluster.size();
        return new Vec((int) Math.round(sx / n), (int) Math.round(sy / n), (int) Math.round(sz / n));
    }

    private static boolean isGeneratorMarker(String lowerId) {
        return containsAny(lowerId, GENERATOR_MARKERS);
    }

    private static boolean containsAny(String text, String[] needles) {
        for (String needle : needles) {
            if (text.contains(needle)) return true;
        }
        return false;
    }

    private static Vec toVec(EntityView e) {
        return new Vec(floor(e.x()), floor(e.y()), floor(e.z()));
    }

    private static double distance(EntityView e, SelfView self) {
        double dx = e.x() - self.x();
        double dy = e.y() - self.y();
        double dz = e.z() - self.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }

    private static double clamp01(double v) {
        if (v < 0.0) return 0.0;
        if (v > 1.0) return 1.0;
        return v;
    }
}
