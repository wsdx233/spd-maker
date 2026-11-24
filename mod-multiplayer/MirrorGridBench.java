package dev.spdmaker.mp.protocol;

import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.utils.Bundle;
import com.sun.management.ThreadMXBean;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

/** Map section microbenchmark, not a simulation of a whole mirror update. */
class MirrorGridBench {
    private static final int UNKNOWN = 255;
    private static final ThreadMXBean ALLOC = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
    private static volatile Object sink;

    record Cells(int w, int h, int[] tiles, boolean[] visited, boolean[] mapped, boolean[] fov) {
        Cells(int w, int h) {
            this(w, h, new int[w*h], new boolean[w*h], new boolean[w*h], new boolean[w*h]);
        }
    }
    record Sections(byte[] map, byte[] grid) {}

    private static Cells fixture(int w, int h) {
        Cells c = new Cells(w, h);
        for (int i = 0; i < c.tiles.length; i++) {
            int x = i % w, y = i / w;
            c.fov[i] = Math.abs(x - w/2) + Math.abs(y - h/2) <= 7;
            c.visited[i] = c.fov[i] || x < w/2 && y > h/5;
            c.mapped[i] = y < h/3 && (x / 9) % 3 != 0;
            c.tiles[i] = !c.visited[i] && !c.mapped[i] ? UNKNOWN
                    : x % 9 == 0 || y % 7 == 0 ? Terrain.WALL
                    : (x + 3*y) % 19 == 0 ? Terrain.WATER : Terrain.EMPTY;
        }
        return c;
    }

    private static Sections encode(Cells c, boolean binary) {
        // The new format still pays for its map JSON; only the four hot arrays move.
        Bundle map = new Bundle();
        map.put("levelClass", "com.shatteredpixel.shatteredpixeldungeon.levels.SewerLevel");
        map.put("width", c.w);
        map.put("height", c.h);
        map.put("locked", false);
        map.put("viewDistance", 8);
        byte[] grid = null;
        if (binary) {
            grid = MirrorGrid.create(c.w, c.h);
            for (int i = 0; i < c.tiles.length; i++) {
                MirrorGrid.put(grid, i, c.tiles[i], c.visited[i], c.mapped[i], c.fov[i]);
            }
        } else {
            map.put("map", c.tiles);
            map.put("visited", c.visited);
            map.put("mapped", c.mapped);
            map.put("fov", c.fov);
        }
        return new Sections(map.toString().getBytes(StandardCharsets.UTF_8), grid);
    }

    private static Cells parse(Sections s) throws Exception {
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(s.map)).toString();
        JSONTokener tokens = new JSONTokener(text);
        JSONObject map = (JSONObject) tokens.nextValue();
        if (tokens.nextClean() != 0) throw new IllegalArgumentException("trailing JSON");
        int w = map.getInt("width"), h = map.getInt("height");
        if (w < 3 || w > MirrorGrid.MAX_SIDE || h < 3 || h > MirrorGrid.MAX_SIDE || w*h > MirrorGrid.MAX_CELLS) {
            throw new IllegalArgumentException("map extent");
        }
        Cells c = new Cells(w, h);
        if (s.grid == null) {
            JSONArray tiles = map.getJSONArray("map"), visited = map.getJSONArray("visited");
            JSONArray mapped = map.getJSONArray("mapped"), fov = map.getJSONArray("fov");
            for (JSONArray a : new JSONArray[]{tiles, visited, mapped, fov}) {
                if (a.length() != w*h) throw new IllegalArgumentException("array extent");
            }
            for (int i = 0; i < w*h; i++) {
                c.tiles[i] = (Integer) tiles.get(i);
                c.visited[i] = (Boolean) visited.get(i);
                c.mapped[i] = (Boolean) mapped.get(i);
                c.fov[i] = (Boolean) fov.get(i);
            }
        } else {
            MirrorGrid.validate(s.grid);
            MirrorGrid.unpack(s.grid, w, h, Terrain.CUSTOM_DECO_WTR, c.tiles, c.visited, c.mapped, c.fov);
            return c;
        }
        for (int i = 0; i < w*h; i++) {
            int tile = c.tiles[i];
            if (tile == UNKNOWN ? c.fov[i] : tile < 0 || tile > Terrain.CUSTOM_DECO_WTR
                    || !(c.fov[i] || c.visited[i] || c.mapped[i])) throw new IllegalArgumentException("terrain");
        }
        return c;
    }

    private static void verify(Cells input, Cells output) {
        if (input.w != output.w || input.h != output.h || !Arrays.equals(input.tiles, output.tiles)
                || !Arrays.equals(input.visited, output.visited) || !Arrays.equals(input.mapped, output.mapped)
                || !Arrays.equals(input.fov, output.fov)) throw new IllegalStateException("round trip mismatch");
    }

    private static int gzipBytes(byte[] bytes) throws Exception {
        if (bytes == null) return 0;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(out) {{ def.setLevel(Deflater.BEST_SPEED); }}) {
            gzip.write(bytes);
        }
        return out.size();
    }

    private interface Op { Object run() throws Exception; }

    private static void bench(int w, int h) throws Exception {
        Cells input = fixture(w, h);
        Sections json = encode(input, false), binary = encode(input, true);
        for (Sections s : new Sections[]{json, binary}) {
            verify(input, parse(s));
            System.out.printf("%dx%d %s: %d plain B, %d gzip-1 B (sum of sections, no framing)%n",
                    w, h, s.grid == null ? "JSON" : "MirrorGrid", s.map.length + (s.grid == null ? 0 : s.grid.length),
                    gzipBytes(s.map) + gzipBytes(s.grid));
        }
        Op[] ops = {() -> encode(input, false), () -> encode(input, true), () -> parse(json), () -> parse(binary)};
        String[] names = {"JSON encode", "MirrorGrid encode", "JSON parse", "MirrorGrid parse"};
        int samples = 7, reps = Math.max(4, 65536 / (w*h));
        double[][] ns = new double[ops.length][samples], alloc = new double[ops.length][samples];
        // Rotate the order; warm up each operation before retaining batch means.
        for (int batch = 0; batch < 4 + samples; batch++) {
            for (int pos = 0; pos < ops.length; pos++) {
                int j = (batch + pos) % ops.length;
                Op op = ops[j];
                long bytes = ALLOC.getCurrentThreadAllocatedBytes(), start = System.nanoTime();
                for (int r = 0; r < reps; r++) sink = op.run();
                long elapsed = System.nanoTime() - start, delta = ALLOC.getCurrentThreadAllocatedBytes() - bytes;
                if (batch >= 4) {
                    ns[j][batch - 4] = (double) elapsed / reps;
                    alloc[j][batch - 4] = (double) delta / reps;
                }
            }
        }
        for (int j = 0; j < ops.length; j++) {
            Arrays.sort(ns[j]);
            Arrays.sort(alloc[j]);
            System.out.printf(Locale.ROOT, "  %-18s %10.1f us/op %10.0f allocated B/op (median of %dx%d)%n",
                    names[j], ns[j][samples/2] / 1000, alloc[j][samples/2], samples, reps);
        }
    }

    public static void main(String[] args) throws Exception {
        if (ALLOC == null || !ALLOC.isThreadAllocatedMemorySupported()) {
            throw new UnsupportedOperationException("requires thread allocation counters");
        }
        ALLOC.setThreadAllocatedMemoryEnabled(true);
        System.out.println(System.getProperty("java.vm.name") + " " + Runtime.version());
        bench(48, 32);
        bench(128, 128);
    }
}
