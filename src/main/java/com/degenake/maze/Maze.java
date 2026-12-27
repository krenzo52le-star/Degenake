package com.degenake.maze;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * The plan of an endless labyrinth, no Minecraft inside. Corridors are 3 wide with walls 3 thick.
 * Every tile of 8x8 cells is a maze of its own with a few openings into its neighbours.
 */
public final class Maze {
    public static final int PITCH = 6;
    private static final int TILE = 8;
    private final long seed;
    private final Map<Long, BitSet> tiles = new HashMap<>();

    public Maze(long seed) {
        this.seed = seed;
    }

    private long hash(int x, int z, int salt) {
        long h = seed + x * 341873128712L + z * 132897987541L + salt * 6571L;
        h = (h ^ (h >>> 30)) * 0xbf58476d1ce4e5b9L;
        h = (h ^ (h >>> 27)) * 0x94d049bb133111ebL;
        return h ^ (h >>> 31);
    }

    /** bit 2n: cell n opens to the east, bit 2n+1: to the south */
    private BitSet tile(int tx, int tz) {
        return tiles.computeIfAbsent(((long) tx << 32) ^ (tz & 0xffffffffL), k -> {
            Random r = new Random(hash(tx, tz, 1));
            BitSet open = new BitSet(TILE * TILE * 2);
            boolean[] seen = new boolean[TILE * TILE];
            int[] stack = new int[TILE * TILE];
            int top = 0;
            stack[0] = r.nextInt(TILE * TILE);
            seen[stack[0]] = true;
            while (top >= 0) {
                int c = stack[top], x = c % TILE, z = c / TILE;
                int[] next = new int[4];
                int n = 0;
                if (x > 0 && !seen[c - 1]) next[n++] = c - 1;
                if (x < TILE - 1 && !seen[c + 1]) next[n++] = c + 1;
                if (z > 0 && !seen[c - TILE]) next[n++] = c - TILE;
                if (z < TILE - 1 && !seen[c + TILE]) next[n++] = c + TILE;
                if (n == 0) {
                    top--;
                    continue;
                }
                int to = next[r.nextInt(n)];
                int low = Math.min(c, to);
                open.set(low * 2 + (Math.abs(to - c) == 1 ? 0 : 1));
                seen[to] = true;
                stack[++top] = to;
            }
            for (int i = 0; i < 6; i++) {                     // loops, so walls cannot simply be followed
                int x = r.nextInt(TILE - 1), z = r.nextInt(TILE - 1);
                open.set((z * TILE + x) * 2 + r.nextInt(2));
            }
            for (int i = 0; i < 2; i++) {
                open.set((r.nextInt(TILE) * TILE + TILE - 1) * 2);
                open.set(((TILE - 1) * TILE + r.nextInt(TILE)) * 2 + 1);
            }
            return open;
        });
    }

    private boolean open(int cx, int cz, int dir) {
        int c = Math.floorMod(cz, TILE) * TILE + Math.floorMod(cx, TILE);
        return tile(Math.floorDiv(cx, TILE), Math.floorDiv(cz, TILE)).get(c * 2 + dir);
    }

    /** is there wall at this block column; offsets 0..2 of each pitch are wall, 3..5 corridor */
    public boolean wall(int x, int z) {
        int cx = Math.floorDiv(x, PITCH), cz = Math.floorDiv(z, PITCH);
        boolean wx = Math.floorMod(x, PITCH) < 3, wz = Math.floorMod(z, PITCH) < 3;
        if (wx && wz) return true;
        if (wx) return !open(cx - 1, cz, 0);
        if (wz) return !open(cx, cz - 1, 1);
        return false;
    }

    /** the inside of a thick wall: nothing to dig through */
    public boolean core(int x, int z) {
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                if (!wall(x + dx, z + dz)) return false;
        return true;
    }

    public boolean exit(int cx, int cz) {
        return Math.floorMod(hash(cx, cz, 7), 80L) == 0;
    }

    /** block coordinate of the middle of a cell */
    public static int middle(int cell) {
        return cell * PITCH + 4;
    }
}
