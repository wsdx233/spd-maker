package dev.spdmaker.mp.protocol;

import java.io.IOException;

/** v28 native grid: u16be width, u16be height, then row-major (unsigned terrain, knowledge bits). */
public final class MirrorGrid {
    public static final int SEGMENT = 5;
    public static final int FOV = 1, VISITED = 2, MAPPED = 4;
    public static final int MAX_SIDE = 160, MAX_CELLS = 16_384;
    public static final int MAX_BYTES = 4 + MAX_CELLS * 2;

    private MirrorGrid() {}

    private static boolean dimensions(int width, int height) {
        return width >= 3 && width <= MAX_SIDE && height >= 3 && height <= MAX_SIDE && width * height <= MAX_CELLS;
    }

    public static byte[] create(int width, int height) {
        if (!dimensions(width, height)) throw new IllegalArgumentException("Invalid mirror grid dimensions");
        byte[] grid = new byte[4 + 2 * width * height];
        grid[0] = (byte) (width >>> 8);
        grid[1] = (byte) width;
        grid[2] = (byte) (height >>> 8);
        grid[3] = (byte) height;
        return grid;
    }

    public static void put(byte[] grid, int cell, int terrain, boolean visited, boolean mapped, boolean fov) {
        if ((terrain & ~255) != 0) throw new IllegalArgumentException("Invalid mirror terrain byte");
        int offset = 4 + cell * 2;
        grid[offset] = (byte) terrain;
        grid[offset + 1] = (byte) ((visited ? VISITED : 0) | (mapped ? MAPPED : 0) | (fov ? FOV : 0));
    }

    public static int width(byte[] grid) { return (grid[0] & 255) << 8 | grid[1] & 255; }
    public static int height(byte[] grid) { return (grid[2] & 255) << 8 | grid[3] & 255; }
    public static int terrain(byte[] grid, int cell) { return grid[4 + 2 * cell] & 255; }
    public static int flags(byte[] grid, int cell) { return grid[5 + 2 * cell] & 255; }

    private static void extent(byte[] grid) throws IOException {
        if (grid.length < 4) throw new IOException("Truncated mirror grid header");
        int w = width(grid), h = height(grid);
        if (!dimensions(w, h) || grid.length != 4 + 2 * w * h) throw new IOException("Invalid mirror grid extent");
    }

    public static void validate(byte[] grid) throws IOException {
        extent(grid);
        for (int i = 5; i < grid.length; i += 2) {
            if ((grid[i] & ~(VISITED | MAPPED | FOV)) != 0) throw new IOException("Invalid mirror grid flags");
        }
    }

    /** Unpack exactly one validated projection. 255 means unknown; known terrain needs a knowledge bit. */
    public static void unpack(byte[] grid, int width, int height, int maxTerrain, int[] terrain,
                              boolean[] visited, boolean[] mapped, boolean[] fov) throws IOException {
        extent(grid);
        if (width(grid) != width || height(grid) != height) throw new IOException("Grid dimensions differ from metadata");
        int cells = width * height;
        if (terrain.length != cells || visited.length != cells || mapped.length != cells || fov.length != cells) {
            throw new IOException("Invalid grid destination extent");
        }
        for (int i = 0; i < cells; i++) {
            int tile = terrain(grid, i), flags = flags(grid, i);
            if ((flags & ~(VISITED | MAPPED | FOV)) != 0 || (tile == 255 ? (flags & FOV) != 0 : tile > maxTerrain || flags == 0)) {
                throw new IOException("Terrain outside map knowledge");
            }
            terrain[i] = tile;
            visited[i] = (flags & VISITED) != 0;
            mapped[i] = (flags & MAPPED) != 0;
            fov[i] = (flags & FOV) != 0;
        }
    }
}
