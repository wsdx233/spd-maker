package dev.spdmaker.lua;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.squiddev.cobalt.Constants.NONE;

public class FpsStatsTest {
    @Test public void elapsedWindowAndGraphRetainSlowFrames() throws Exception {
        verify("local s = stats.new(4, 100)\n"
                + "assert(s:summary() == 0)\n"
                + "s:push(0); s:push(0/0); assert(s.count == 0)\n"
                + "s:push(25); s:push(90); assert(s.count == 2)\n"
                + "local out = {}; s:bucketize(out, 4); assert(out[1] == 25 and out[4] == 90)\n"
                + "s:push(10); assert(s.count == 2)\n"
                + "s:bucketize(out, 4); assert(out[1] == 0 and out[4] == 90)\n"
                + "s:push(300); local now, avg, low, high, tail = s:summary()\n"
                + "assert(s.count == 1 and now == 300 and avg == 300 and low == 300 and high == 300 and tail == 300)\n"
                + "s:clear(); s:bucketize(out, 4); assert(s.count == 0 and out[4] == 0)");
    }

    @Test public void slowestOnePercentUsesCeilingAndOnlyRecentSamples() throws Exception {
        verify("local s = stats.new(101, 3000)\n"
                + "for i = 1, 99 do s:push(10) end; s:push(20); s:push(100)\n"
                + "local now, avg, low, high, tail = s:summary()\n"
                + "assert(now == 100 and avg == 1110/101 and low == 10 and high == 100 and tail == 60)\n"
                + "for i = 1, 101 do s:push(12) end\n"
                + "now, avg, low, high, tail = s:summary()\n"
                + "assert(s.count == 101 and now == 12 and avg == 12 and low == 12 and high == 12 and tail == 12)");
    }

    private static void verify(String body) throws Exception {
        Path directory = Path.of("mods", "fps-indicator");
        if (!Files.isDirectory(directory)) directory = Path.of("..").resolve(directory);
        LuaSandbox sandbox = new LuaSandbox("fps_stats_test");
        sandbox.env.rawset("stats", sandbox.run(sandbox.load("stats.lua", Files.readAllBytes(directory.resolve("stats.lua"))),
                NONE, 0).first());
        sandbox.run(sandbox.load("stats_test", body.getBytes(StandardCharsets.UTF_8)), NONE, 0);
    }
}
