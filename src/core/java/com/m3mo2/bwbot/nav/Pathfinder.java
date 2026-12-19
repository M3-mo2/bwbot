package com.m3mo2.bwbot.nav;

import com.m3mo2.bwbot.api.WorldView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

public final class Pathfinder {
    public static final int DEFAULT_MAX_NODES = 8000;

    private static final int[] DX = {1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 1, -1};

    private final WorldView world;
    private final boolean hasBlocks;
    private int lastExpanded;

    public Pathfinder(WorldView world) {
        this(world, false);
    }

    public Pathfinder(WorldView world, boolean hasBlocks) {
        this.world = world;
        this.hasBlocks = hasBlocks;
    }

    public int lastExpanded() {
        return lastExpanded;
    }

    public List<Step> plan(int sx, int sy, int sz, int tx, int ty, int tz, int maxNodes) {
        int cap = maxNodes > 0 ? maxNodes : DEFAULT_MAX_NODES;
        lastExpanded = 0;

        PriorityQueue<Node> open = new PriorityQueue<Node>(new Comparator<Node>() {
            @Override public int compare(Node a, Node b) {
                int c = Integer.compare(a.f, b.f);
                if (c != 0) return c;
                c = Integer.compare(a.h, b.h);
                if (c != 0) return c;
                c = Integer.compare(a.g, b.g);
                if (c != 0) return c;
                return Long.compare(a.seq, b.seq);
            }
        });
        Map<Long, Integer> best = new HashMap<Long, Integer>();

        int startH = heuristic(sx, sy, sz, tx, ty, tz);
        Node start = new Node(sx, sy, sz, 0, startH, startH, 0, null, null);
        open.add(start);
        best.put(key(sx, sy, sz), 0);
        long seq = 1;

        while (!open.isEmpty()) {
            if (lastExpanded >= cap) return Collections.emptyList();
            Node cur = open.poll();
            Integer known = best.get(key(cur.x, cur.y, cur.z));
            if (known == null || known.intValue() != cur.g) continue;
            lastExpanded++;

            if (cur.x == tx && cur.y == ty && cur.z == tz) {
                return rebuild(cur);
            }

            for (int i = 0; i < 4; i++) {
                int dx = DX[i];
                int dz = DZ[i];
                int nx = cur.x + dx;
                int nz = cur.z + dz;

                if (canStand(nx, cur.y, nz)) {
                    seq = offer(open, best, cur, Step.Kind.WALK, nx, cur.y, nz, tx, ty, tz, seq);
                }

                if (canStand(nx, cur.y + 1, nz)) {
                    seq = offer(open, best, cur, Step.Kind.JUMP_UP, nx, cur.y + 1, nz, tx, ty, tz, seq);
                }

                for (int drop = 1; drop <= 3; drop++) {
                    int ny = cur.y - drop;
                    if (canStand(nx, ny, nz) && clearFall(nx, ny, cur.y, nz)) {
                        seq = offer(open, best, cur, Step.Kind.DROP, nx, ny, nz, tx, ty, tz, seq);
                    }
                }

                if (hasBlocks) {
                    int mx = cur.x + dx;
                    int mz = cur.z + dz;
                    boolean gap = !world.isSolid(mx, cur.y - 1, mz)
                            && world.isAir(mx, cur.y, mz)
                            && world.isAir(mx, cur.y + 1, mz);
                    if (gap) {
                        // The BRIDGE step is the gap cell itself: callers place its support at
                        // (step.x, step.y - 1, step.z) before stepping onto it. Chaining these steps
                        // bridges multi-block gaps one cell at a time.
                        seq = offer(open, best, cur, Step.Kind.BRIDGE, mx, cur.y, mz, tx, ty, tz, seq);
                    }
                }
            }
        }
        return Collections.emptyList();
    }

    private long offer(PriorityQueue<Node> open, Map<Long, Integer> best, Node parent,
                       Step.Kind kind, int x, int y, int z,
                       int tx, int ty, int tz, long seq) {
        long k = key(x, y, z);
        int ng = parent.g + 1;
        Integer old = best.get(k);
        if (old != null && old.intValue() <= ng) return seq;
        best.put(k, ng);
        int h = heuristic(x, y, z, tx, ty, tz);
        open.add(new Node(x, y, z, ng, h, ng + h, seq, parent, kind));
        return seq + 1;
    }

    private List<Step> rebuild(Node goal) {
        List<Step> steps = new ArrayList<Step>();
        Node n = goal;
        while (n.parent != null) {
            steps.add(new Step(n.kind, n.x, n.y, n.z));
            n = n.parent;
        }
        Collections.reverse(steps);
        return steps;
    }

    private boolean canStand(int x, int y, int z) {
        return world.isSolid(x, y - 1, z) && world.isAir(x, y, z) && world.isAir(x, y + 1, z);
    }

    private boolean clearFall(int x, int yBottom, int yTop, int z) {
        for (int y = yBottom; y <= yTop; y++) {
            if (!world.isAir(x, y, z)) return false;
        }
        return true;
    }

    private static int heuristic(int x, int y, int z, int tx, int ty, int tz) {
        return Math.abs(tx - x) + Math.abs(ty - y) + Math.abs(tz - z);
    }

    private static long key(int x, int y, int z) {
        return (((long) (x & 0x1FFFFF)) << 42)
                | (((long) (y & 0x1FFFFF)) << 21)
                | ((long) (z & 0x1FFFFF));
    }

    private static final class Node {
        final int x, y, z;
        final int g, h, f;
        final long seq;
        final Node parent;
        final Step.Kind kind;

        Node(int x, int y, int z, int g, int h, int f, long seq, Node parent, Step.Kind kind) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.g = g;
            this.h = h;
            this.f = f;
            this.seq = seq;
            this.parent = parent;
            this.kind = kind;
        }
    }
}
