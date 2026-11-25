package dev.spdmaker.lua;

import dev.spdmaker.api.HudDraw;
import dev.spdmaker.api.HudFrame;
import dev.spdmaker.api.HudOverlay;
import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.Perf;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.RegisteredFunction;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.squiddev.cobalt.Constants.NIL;
import static org.squiddev.cobalt.Constants.NONE;
import static org.squiddev.cobalt.ValueFactory.valueOf;
import static org.squiddev.cobalt.ValueFactory.varargsOf;

/** Client presentation bindings for one loaded Lua revision. */
final class LuaHud {
    private static final int MAX_POINTS = 512;
    private static final int MAX_TEXT_BYTES = 512;
    private static final LuaString DT = valueOf("dt"), FRAME_MS = valueOf("frame_ms"), FPS = valueOf("fps"),
            SCENE = valueOf("scene"), MULTIPLAYER = valueOf("is_multiplayer"), WIDTH = valueOf("screen_w"),
            HEIGHT = valueOf("screen_h"), USED = valueOf("mem_used_mb"), MAX = valueOf("mem_max_mb"),
            LEFT = valueOf("status_left"), TOP = valueOf("status_top"),
            RIGHT = valueOf("status_right"), BOTTOM = valueOf("status_bottom");

    private final String modId;
    private final Runner runner;
    private final Map<String, HudOverlay> declarations = new LinkedHashMap<>();
    private volatile boolean retired;

    LuaHud(String modId, Runner runner) {
        this.modId = modId;
        this.runner = runner;
    }

    LuaFunction declaration(EntryCheck entry) {
        return RegisteredFunction.ofV("hud", (state, args) -> {
            entry.check("hud", args, 2);
            String id = ScriptRuntime.localId(args.first());
            LuaTable spec = args.arg(2).checkTable();
            for (LuaValue key = spec.next(NIL).first(); !key.isNil(); key = spec.next(key).first()) {
                String field = LuaSandbox.utf8(key, 32, "HUD field");
                if (!field.equals("layer") && !field.equals("on_frame") && !field.equals("on_draw")) {
                    throw new LuaError("unknown HUD field " + field);
                }
            }
            LuaValue layerValue = spec.rawget("layer");
            String layerName = layerValue.isNil() ? "global" : LuaSandbox.utf8(layerValue, 8, "HUD layer");
            HudOverlay.Layer layer;
            if (layerName.equals("global")) layer = HudOverlay.Layer.GLOBAL;
            else if (layerName.equals("gameplay")) layer = HudOverlay.Layer.GAMEPLAY;
            else throw new LuaError("HUD layer must be global or gameplay");
            LuaFunction frame = callback(spec.rawget("on_frame"), "on_frame");
            LuaFunction draw = callback(spec.rawget("on_draw"), "on_draw");
            if (frame == null && draw == null) throw new LuaError("HUD needs on_frame or on_draw");
            if (declarations.containsKey(id)) throw new LuaError("duplicate HUD " + id);
            Canvas scope = draw == null ? null : new Canvas();
            declarations.put(id, new HudOverlay(layer,
                    frame == null ? null : tick -> {
                        if (!retired) invoke(id, "on_frame", frame, context(tick));
                    },
                    draw == null ? null : (tick, canvas) -> {
                        if (retired) return;
                        scope.enter(canvas);
                        try {
                            invoke(id, "on_draw", draw, varargsOf(context(tick), scope.api));
                        } finally {
                            scope.exit();
                        }
                    }));
            return NONE;
        }).create();
    }

    void apply(ModContext context) { declarations.forEach(context::hudOverlay); }

    void retire() { retired = true; }

    private void invoke(String id, String mode, LuaFunction function, Varargs args) {
        try {
            runner.run(function, args);
        } catch (LuaError error) {
            LuaMods.report(modId + ':' + id + " HUD " + mode, error);
        }
    }

    static LuaTable perf() {
        return RegisteredFunction.bind(new RegisteredFunction[]{
                RegisteredFunction.ofV("fps", (vm, args) -> { arity(args, 0); return valueOf(Perf.fps()); }),
                RegisteredFunction.ofV("frame_ms", (vm, args) -> { arity(args, 0); return valueOf(Perf.frameMs()); }),
                RegisteredFunction.ofV("memory_used", (vm, args) -> { arity(args, 0); return valueOf((double) Perf.memoryUsed()); }),
                RegisteredFunction.ofV("memory_max", (vm, args) -> { arity(args, 0); return valueOf((double) Perf.memoryMax()); }),
                RegisteredFunction.ofV("uptime_ms", (vm, args) -> { arity(args, 0); return valueOf((double) Perf.uptimeMs()); })
        });
    }

    private static LuaTable context(HudFrame tick) {
        LuaTable table = new LuaTable(0, 13);
        fill(table, tick);
        return table;
    }

    static void fill(LuaTable table, HudFrame tick) {
        table.rawsetImpl(DT, valueOf(tick.dt));
        table.rawsetImpl(FRAME_MS, valueOf(tick.frameMs));
        table.rawsetImpl(FPS, valueOf(tick.fps));
        table.rawsetImpl(SCENE, valueOf(tick.sceneName));
        table.rawsetImpl(MULTIPLAYER, valueOf(tick.multiplayer));
        table.rawsetImpl(WIDTH, valueOf(tick.screenWidth));
        table.rawsetImpl(HEIGHT, valueOf(tick.screenHeight));
        table.rawsetImpl(USED, valueOf(tick.memoryUsed / 1_048_576.0));
        table.rawsetImpl(MAX, valueOf(tick.memoryMax / 1_048_576.0));
        if (tick.hasStatusPane) {
            table.rawsetImpl(LEFT, valueOf(tick.statusLeft));
            table.rawsetImpl(TOP, valueOf(tick.statusTop));
            table.rawsetImpl(RIGHT, valueOf(tick.statusRight));
            table.rawsetImpl(BOTTOM, valueOf(tick.statusBottom));
        }
    }

    private static LuaFunction callback(LuaValue value, String name) throws LuaError {
        if (value.isNil()) return null;
        if (value instanceof LuaFunction) return (LuaFunction) value;
        throw new LuaError(name + " must be a Lua function");
    }

    private static void arity(Varargs args, int expected) throws LuaError {
        if (args.count() != expected) throw new LuaError("expected " + expected + " arguments");
    }

    private static float coordinate(LuaValue value) throws LuaError {
        return LuaHandles.number(value, -Float.MAX_VALUE, Float.MAX_VALUE, "HUD coordinate");
    }

    private static int color(LuaValue value, boolean alpha) throws LuaError {
        double bits = value.toDouble();
        if (!(value instanceof LuaNumber) || bits != Math.floor(bits)
                || bits < (alpha ? Integer.MIN_VALUE : 0) || bits > (alpha ? 0xffffffffL : 0xffffffL)) {
            throw new LuaError(alpha ? "HUD color must be 32-bit ARGB" : "HUD text color must be 24-bit RGB");
        }
        return (int) (long) bits;
    }

    @FunctionalInterface interface EntryCheck {
        void check(String name, Varargs args, int arity) throws LuaError;
    }

    @FunctionalInterface interface Runner {
        void run(LuaFunction fn, Varargs args) throws LuaError;
    }

    private static final class Canvas {
        final LuaTable api;
        private volatile Thread owner;
        private HudDraw target;
        private float[] points;

        Canvas() {
            api = RegisteredFunction.bind(new RegisteredFunction[]{
                    RegisteredFunction.ofV("panel", (vm, args) -> rect(args, true)),
                    RegisteredFunction.ofV("rect", (vm, args) -> rect(args, false)),
                    RegisteredFunction.ofV("line", (vm, args) -> {
                        HudDraw draw = active();
                        arity(args, 5);
                        draw.line(coordinate(args.arg(1)), coordinate(args.arg(2)), coordinate(args.arg(3)),
                                coordinate(args.arg(4)), color(args.arg(5), true));
                        return NONE;
                    }),
                    RegisteredFunction.ofV("polyline", (vm, args) -> {
                        HudDraw draw = active();
                        arity(args, 2);
                        LuaTable xy = args.first().checkTable();
                        int length = xy.length();
                        if ((length & 1) != 0 || length > MAX_POINTS * 2) {
                            throw new LuaError("polyline expects up to " + MAX_POINTS + " x,y pairs");
                        }
                        if (points == null) points = new float[MAX_POINTS * 2];
                        for (int i = 0; i < length; i++) points[i] = coordinate(xy.rawget(i + 1));
                        draw.polyline(points, length / 2, color(args.arg(2), true));
                        return NONE;
                    }),
                    RegisteredFunction.ofV("text", (vm, args) -> {
                        HudDraw draw = active();
                        arity(args, 5);
                        String text = LuaSandbox.utf8(args.arg(3), MAX_TEXT_BYTES, "HUD text");
                        int size = ScriptRuntime.integer(args.arg(4), 1, 64, "HUD text size");
                        draw.text(coordinate(args.arg(1)), coordinate(args.arg(2)), text, size, color(args.arg(5), false));
                        return NONE;
                    })
            });
        }

        void enter(HudDraw draw) { target = draw; owner = Thread.currentThread(); }
        void exit() { owner = null; target = null; }

        private HudDraw active() throws LuaError {
            if (owner != Thread.currentThread()) throw new LuaError("HUD canvas is only active inside on_draw");
            return target;
        }

        private Varargs rect(Varargs args, boolean panel) throws LuaError {
            HudDraw draw = active();
            arity(args, 5);
            float x = coordinate(args.arg(1)), y = coordinate(args.arg(2));
            float w = coordinate(args.arg(3)), h = coordinate(args.arg(4));
            int argb = color(args.arg(5), true);
            if (panel) draw.panel(x, y, w, h, argb);
            else draw.rect(x, y, w, h, argb);
            return NONE;
        }
    }
}
