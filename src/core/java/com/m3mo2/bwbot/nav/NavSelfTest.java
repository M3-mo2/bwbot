package com.m3mo2.bwbot.nav;

import com.m3mo2.bwbot.api.WorldView;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class NavSelfTest {
    static final class Grid implements WorldView {
        final Set<Long> solid = new HashSet<Long>();

        void block(int x, int y, int z) {
            solid.add(key(x, y, z));
        }

        void floor(int x0, int x1, int z0, int z1, int y) {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    block(x, y, z);
                }
            }
        }

        void fill(int x0, int x1, int y0, int y1, int z0, int z1) {
            for (int x = x0; x <= x1; x++) {
                for (int y = y0; y <= y1; y++) {
                    for (int z = z0; z <= z1; z++) {
                        block(x, y, z);
                    }
                }
            }
        }

        @Override public String blockId(int x, int y, int z) {
            return isSolid(x, y, z) ? "stone" : "air";
        }

        @Override public boolean isAir(int x, int y, int z) {
            return !isSolid(x, y, z);
        }

        @Override public boolean canModify(int x, int y, int z) {
            return true;
        }

        @Override public boolean isSolid(int x, int y, int z) {
            return solid.contains(key(x, y, z));
        }

        private static long key(int x, int y, int z) {
            return (((long) (x & 0x1FFFFF)) << 42)
                    | (((long) (y & 0x1FFFFF)) << 21)
                    | ((long) (z & 0x1FFFFF));
        }
    }

    static int failures;

    static void check(String what, boolean ok, String detail) {
        if (ok) {
            System.out.println("PASS  " + what);
        } else {
            failures++;
            System.out.println("FAIL  " + what + (detail == null ? "" : ": " + detail));
        }
    }

    static int count(List<Step> steps, Step.Kind kind) {
        int n = 0;
        for (Step s : steps) {
            if (s.kind == kind) n++;
        }
        return n;
    }

    public static int run() {
        failures = 0;

        Grid room = new Grid();
        room.floor(0, 15, 0, 15, 63);
        List<Step> flat = new Pathfinder(room).plan(0, 64, 0, 10, 64, 0, 8000);
        boolean flatOk = flat.size() == 10 && count(flat, Step.Kind.WALK) == 10;
        for (int i = 0; i < flat.size(); i++) {
            Step s = flat.get(i);
            if (s.kind != Step.Kind.WALK || s.x != i + 1 || s.y != 64 || s.z != 0) flatOk = false;
        }
        check("flat room straight path", flatOk, "size=" + flat.size() + " path=" + flat);

        Grid doorWorld = new Grid();
        doorWorld.floor(-2, 12, -10, 10, 63);
        doorWorld.fill(5, 5, 64, 65, -10, 10);
        doorWorld.solid.remove(Grid.key(5, 64, 2));
        doorWorld.solid.remove(Grid.key(5, 65, 2));
        List<Step> door = new Pathfinder(doorWorld).plan(0, 64, 0, 10, 64, 0, 8000);
        boolean throughDoor = false;
        for (Step s : door) {
            if (s.x == 5 && s.z == 2 && s.y == 64) throughDoor = true;
        }
        check("wall doorway", !door.isEmpty() && throughDoor, "size=" + door.size() + " path=" + door);

        Grid step = new Grid();
        step.floor(-2, 3, -2, 2, 63);
        step.floor(4, 10, -2, 2, 64);
        List<Step> up = new Pathfinder(step).plan(0, 64, 0, 8, 65, 0, 8000);
        check("one-block step up", count(up, Step.Kind.JUMP_UP) == 1 && up.size() > 0,
                "jumps=" + count(up, Step.Kind.JUMP_UP) + " path=" + up);

        Grid gap1 = new Grid();
        gap1.floor(0, 4, 0, 0, 63);
        gap1.floor(6, 10, 0, 0, 63);
        List<Step> bridged = new Pathfinder(gap1, true).plan(0, 64, 0, 10, 64, 0, 8000);
        List<Step> noBlocks = new Pathfinder(gap1, false).plan(0, 64, 0, 10, 64, 0, 8000);
        check("one-block gap bridges with blocks",
                count(bridged, Step.Kind.BRIDGE) == 1 && !bridged.isEmpty(), "path=" + bridged);
        check("one-block gap empty without blocks", noBlocks.isEmpty(), "path=" + noBlocks);

        Grid gap2 = new Grid();
        gap2.floor(0, 4, 0, 0, 63);
        gap2.floor(7, 10, 0, 0, 63);
        List<Step> two = new Pathfinder(gap2, true).plan(0, 64, 0, 10, 64, 0, 8000);
        List<Step> noBlocksTwo = new Pathfinder(gap2, false).plan(0, 64, 0, 10, 64, 0, 8000);
        check("two-block gap bridges with two BRIDGE steps",
                count(two, Step.Kind.BRIDGE) == 2 && !two.isEmpty() && noBlocksTwo.isEmpty(),
                "path=" + two + " noBlocks=" + noBlocksTwo);

        Grid gap4 = new Grid();
        gap4.floor(0, 4, 0, 0, 63);
        gap4.floor(9, 12, 0, 0, 63);
        List<Step> fourGap = new Pathfinder(gap4, true).plan(0, 64, 0, 12, 64, 0, 8000);
        boolean fourGapOk = count(fourGap, Step.Kind.BRIDGE) == 4 && !fourGap.isEmpty();
        for (int i = 0; i < fourGap.size(); i++) {
            Step s = fourGap.get(i);
            if (s.kind == Step.Kind.BRIDGE && (s.x < 5 || s.x > 8 || s.y != 64 || s.z != 0)) {
                fourGapOk = false;
            }
        }
        check("four-block gap bridges step by step", fourGapOk, "path=" + fourGap);

        Grid walled = new Grid();
        walled.floor(-20, 20, -20, 20, 63);
        walled.fill(9, 9, 63, 65, -2, 2);
        walled.fill(11, 11, 63, 65, -2, 2);
        walled.fill(10, 10, 63, 65, -2, -2);
        walled.fill(10, 10, 63, 65, 2, 2);
        Pathfinder blocked = new Pathfinder(walled);
        List<Step> unreachable = blocked.plan(0, 64, 0, 10, 64, 0, 50);
        check("unreachable target capped", unreachable.isEmpty() && blocked.lastExpanded() == 50,
                "path=" + unreachable + " expanded=" + blocked.lastExpanded());

        Grid drop3 = new Grid();
        drop3.block(0, 63, 0);
        drop3.block(1, 60, 0);
        List<Step> three = new Pathfinder(drop3).plan(0, 64, 0, 1, 61, 0, 8000);
        boolean dropOk = !three.isEmpty() && three.get(three.size() - 1).kind == Step.Kind.DROP
                && three.get(three.size() - 1).y == 61;
        check("three-block drop taken", dropOk, "path=" + three);

        Grid drop4 = new Grid();
        drop4.block(0, 63, 0);
        drop4.block(1, 59, 0);
        List<Step> four = new Pathfinder(drop4).plan(0, 64, 0, 1, 60, 0, 8000);
        check("four-block drop refused", four.isEmpty(), "path=" + four);

        return failures;
    }

    public static void main(String[] args) {
        if (run() > 0) {
            System.out.println("FAILED " + failures + " check(s)");
            System.exit(1);
        }
        System.out.println("ALL CHECKS PASSED");
    }
}
