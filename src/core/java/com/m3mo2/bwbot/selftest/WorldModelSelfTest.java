package com.m3mo2.bwbot.selftest;

import com.m3mo2.bwbot.api.EntityView;
import com.m3mo2.bwbot.api.Vec;
import com.m3mo2.bwbot.api.WorldView;
import com.m3mo2.bwbot.core.model.BedStatus;
import com.m3mo2.bwbot.core.model.GemSite;
import com.m3mo2.bwbot.core.model.Island;
import com.m3mo2.bwbot.core.model.WorldModel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Checks the map analysis: islands, mid detection, emerald sites, bed status. */
public final class WorldModelSelfTest {
    private static int failures;

    static final class FakeWorld implements WorldView {
        final Set<String> ground = new HashSet<String>();
        final Map<String, String> blocks = new HashMap<String, String>();

        void island(int x0, int x1, int z0, int z1, int floorY) {
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) ground.add(x + "," + floorY + "," + z);
        }
        void pillar(int x, int z, int yBase, int height) {
            for (int i = 0; i < height; i++) ground.add(x + "," + (yBase + i) + "," + z);
        }
        @Override public String blockId(int x, int y, int z) {
            String b = blocks.get(x + "," + y + "," + z);
            if (b != null) return b;
            return ground.contains(x + "," + y + "," + z) ? "stone" : "";
        }
        @Override public boolean isAir(int x, int y, int z) {
            String k = x + "," + y + "," + z;
            return !ground.contains(k) && !blocks.containsKey(k);
        }
        @Override public boolean canModify(int x, int y, int z) { return true; }
        @Override public boolean isSolid(int x, int y, int z) {
            return ground.contains(x + "," + y + "," + z) || blocks.containsKey(x + "," + y + "," + z);
        }
    }

    static final class FakeEntity implements EntityView {
        final String name; final double x, y, z;
        FakeEntity(String name, double x, double y, double z) { this.name = name; this.x = x; this.y = y; this.z = z; }
        @Override public String name() { return name; }
        @Override public double x() { return x; }
        @Override public double y() { return y; }
        @Override public double z() { return z; }
        @Override public float health() { return 20f; }
        @Override public String heldItem() { return null; }
        @Override public boolean isAlive() { return true; }
    }

    private static void check(String what, boolean ok, String detail) {
        if (ok) System.out.println("PASS  " + what);
        else { failures++; System.out.println("FAIL  " + what + (detail == null ? "" : ": " + detail)); }
    }

    public static int run() {
        failures = 0;
        Vec spawn = new Vec(0, 64, 0);

        // 1) base 20x20 + mid 10x10 40 blocks east + two emerald entities well apart
        FakeWorld w1 = new FakeWorld();
        w1.island(-10, 10, -10, 10, 63);
        w1.island(35, 45, -5, 5, 63);
        List<EntityView> ents1 = new ArrayList<EntityView>();
        ents1.add(new FakeEntity("item.emerald", 40, 66, -5));
        ents1.add(new FakeEntity("item.emerald", 40, 66, 5));
        WorldModel m1 = WorldModel.scan(w1, spawn, ents1, 60);
        check("two islands found", m1.islands.size() == 2, "islands=" + m1.islands.size());
        check("base is the spawn island", m1.base != null && m1.base.contains(spawn), "base=" + (m1.base == null ? "null" : m1.base.centroid));
        check("mid centroid near (40,64,0)", m1.mid != null
                && Math.abs(m1.mid.centroid.x - 40) <= 2 && Math.abs(m1.mid.centroid.z) <= 2,
                "mid=" + (m1.mid == null ? "null" : m1.mid.centroid));
        check("two emerald sites", m1.gemSites.size() == 2, "gems=" + m1.gemSites.size());
        check("no other islands", m1.others.isEmpty(), "others=" + m1.others.size());

        // 2) only the base island
        FakeWorld w2 = new FakeWorld();
        w2.island(-10, 10, -10, 10, 63);
        WorldModel m2 = WorldModel.scan(w2, spawn, Collections.<EntityView>emptyList(), 60);
        check("no second island -> mid null", m2.mid == null && m2.midPoint() == null, "mid=" + m2.mid);
        check("no emerald -> no sites", m2.gemSites.isEmpty(), "gems=" + m2.gemSites.size());

        // 3) emerald marker block fallback
        FakeWorld w3 = new FakeWorld();
        w3.island(-10, 10, -10, 10, 63);
        w3.blocks.put("18,64,0", "emerald_block");
        WorldModel m3 = WorldModel.scan(w3, spawn, Collections.<EntityView>emptyList(), 60);
        check("emerald marker block -> one site", m3.gemSites.size() == 1
                && m3.gemSites.get(0).pos.x == 18 && m3.gemSites.get(0).pos.z == 0,
                "gems=" + m3.gemSites.size());

        // 4) bed status
        FakeWorld w4 = new FakeWorld();
        w4.blocks.put("5,64,5", "bed");
        Vec bed = new Vec(5, 64, 5);
        check("bed present -> OK", WorldModel.bedStatus(w4, bed) == BedStatus.OK, "got=" + WorldModel.bedStatus(w4, bed));
        w4.blocks.remove("5,64,5");
        check("bed replaced by air -> GONE", WorldModel.bedStatus(w4, bed) == BedStatus.GONE, "got=" + WorldModel.bedStatus(w4, bed));
        w4.blocks.put("5,64,5", "wool");
        check("bed replaced by wool -> GONE", WorldModel.bedStatus(w4, bed) == BedStatus.GONE, "got=" + WorldModel.bedStatus(w4, bed));
        check("no bed recorded -> UNKNOWN", WorldModel.bedStatus(w4, null) == BedStatus.UNKNOWN, "got=" + WorldModel.bedStatus(w4, null));

        // 5) pillar is not an island
        FakeWorld w5 = new FakeWorld();
        w5.island(-10, 10, -10, 10, 63);
        w5.pillar(24, 24, 64, 5);
        WorldModel m5 = WorldModel.scan(w5, spawn, Collections.<EntityView>emptyList(), 60);
        check("5-cell pillar is not an island", m5.islands.size() == 1, "islands=" + m5.islands.size());

        // 6) enemy bed candidates exclude the bed on our own base island
        FakeWorld w6 = new FakeWorld();
        w6.island(-10, 10, -10, 10, 63);
        w6.island(35, 45, -5, 5, 63);
        w6.blocks.put("0,64,0", "bed");
        w6.blocks.put("40,64,0", "bed");
        WorldModel m6 = WorldModel.scan(w6, spawn, Collections.<EntityView>emptyList(), 60);
        check("enemy bed candidate outside base only", m6.enemyBeds.size() == 1
                && m6.enemyBeds.get(0).x == 40 && m6.enemyBeds.get(0).z == 0,
                "enemyBeds=" + m6.enemyBeds);

        return failures;
    }

    public static void main(String[] args) {
        int failed = run();
        if (failed > 0) {
            System.out.println("WORLDMODEL FAILED " + failed + " check(s)");
            System.exit(1);
        }
        System.out.println("WORLDMODEL ALL CHECKS PASSED");
    }
}
