package com.degenake;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** Path through open cells that stay near rock, so floors, walls and ceilings are all roads. */
public final class ShadeNav {
    public interface Rock {
        boolean solid(int x, int y, int z);
    }

    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private static final class Node implements Comparable<Node> {
        final int x, y, z;
        final double cost, guess;
        final Node from;

        Node(int x, int y, int z, double cost, double guess, Node from) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.cost = cost;
            this.guess = guess;
            this.from = from;
        }

        @Override
        public int compareTo(Node o) {
            return Double.compare(cost + guess, o.cost + o.guess);
        }
    }

    private static long key(int x, int y, int z) {
        return ((x & 0x3FFFFFFL) << 38) | ((z & 0x3FFFFFFL) << 12) | (y & 0xFFF);
    }

    private static boolean held(Rock rock, int x, int y, int z) {
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -2; dy <= 2; dy++)
                for (int dz = -2; dz <= 2; dz++)
                    if (rock.solid(x + dx, y + dy, z + dz)) return true;
        return false;
    }

    public static boolean touching(Rock rock, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = -1; dy <= 1; dy++)
                for (int dz = -1; dz <= 1; dz++)
                    if (rock.solid(x + dx, y + dy, z + dz)) return true;
        return false;
    }

    /** Cells from start towards goal; ends at the closest reachable cell when the goal is sealed off. */
    public static List<int[]> find(Rock rock, int[] start, int[] goal, int limit) {
        return find(rock, start, goal, limit, false);
    }

    /** With 'clinging' set, only cells touching a surface are allowed: no crossing open air. */
    public static List<int[]> find(Rock rock, int[] start, int[] goal, int limit, boolean clinging) {
        PriorityQueue<Node> open = new PriorityQueue<>();
        Map<Long, Double> seen = new HashMap<>();
        Node first = new Node(start[0], start[1], start[2], 0, far(start[0], start[1], start[2], goal), null);
        open.add(first);
        seen.put(key(first.x, first.y, first.z), 0.0);
        Node best = first;
        for (int n = 0; n < limit && !open.isEmpty(); n++) {
            Node at = open.poll();
            if (at.guess < best.guess) best = at;
            if (at.guess == 0) break;
            for (int[] s : SIDES) {
                int x = at.x + s[0], y = at.y + s[1], z = at.z + s[2];
                if (y < 1 || y > 254 || rock.solid(x, y, z)) continue;
                if (clinging && !touching(rock, x, y, z)) continue;
                double cost = at.cost + (clinging || held(rock, x, y, z) ? 1 : 5);
                Double old = seen.get(key(x, y, z));
                if (old != null && old <= cost) continue;
                seen.put(key(x, y, z), cost);
                open.add(new Node(x, y, z, cost, far(x, y, z, goal), at));
            }
        }
        List<int[]> path = new ArrayList<>();
        for (Node a = best; a.from != null; a = a.from) path.add(new int[]{a.x, a.y, a.z});
        Collections.reverse(path);
        return path;
    }

    private static double far(int x, int y, int z, int[] g) {
        return Math.abs(x - g[0]) + Math.abs(y - g[1]) + Math.abs(z - g[2]);
    }
}
