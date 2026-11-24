package dev.spdmaker.lua;

import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.level.BlobSpec;
import dev.spdmaker.api.level.FloorSpec;
import dev.spdmaker.api.level.PlantSpec;
import dev.spdmaker.api.level.RoomSpec;
import dev.spdmaker.api.level.TrapSpec;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.List;
import java.util.function.Consumer;

import static dev.spdmaker.api.level.FloorSpec.MAX_BRANCH;
import static dev.spdmaker.api.level.FloorSpec.MAX_DEPTH;
import static org.squiddev.cobalt.Constants.TRUE;

/** Typed, revision-aware declarations for the level generator and its fixed proxies. */
final class LuaLevelSpecs {
    private LuaLevelSpecs() { }

    static Consumer<ModContext> parse(String kind, String id, LuaItemFields fields) throws LuaError {
        switch (kind) {
            case "floor": {
                FloorSpec spec = floor(fields);
                return context -> context.floor(id, spec);
            }
            case "room": {
                RoomSpec spec = room(fields);
                return context -> context.room(id, spec);
            }
            case "trap": {
                TrapSpec spec = trap(fields);
                return context -> context.trap(id, spec);
            }
            case "plant": {
                PlantSpec spec = plant(fields);
                return context -> context.plant(id, spec);
            }
            case "blob": {
                BlobSpec spec = blob(fields);
                return context -> context.blob(id, spec);
            }
            default: throw new AssertionError(kind);
        }
    }

    private static FloorSpec floor(LuaItemFields f) throws LuaError {
        FloorSpec.Builder b = new FloorSpec.Builder();
        LuaValue branch = f.value("branch");
        String branchId = f.id("branch_id", null);
        if (branchId != null && !branch.isNil()) throw new LuaError("use branch or branch_id, not both");
        if (branchId != null) b.branchId(branchId);
        else if (branch instanceof LuaNumber) b.branch(f.integer("branch", 0, 0, MAX_BRANCH));
        else if (!branch.isNil()) b.branchId(f.id("branch", null));
        b.depths(depths(f, "depths")).replace(f.bool("replace", false)).chance(f.number("chance", 1, 0, 1))
                .baseTheme(f.choice("base_theme", FloorSpec.Theme.SEWER, FloorSpec.Theme.class))
                .builder(f.choice("builder", FloorSpec.Layout.DEFAULT, FloorSpec.Layout.class));
        if (!f.value("connect_after_depth").isNil()) b.connectAfterDepth(f.integer("connect_after_depth", -1, 1, MAX_DEPTH));
        if (!f.value("entry").isNil()) {
            LuaItemFields entry = f.child("entry", f.value("entry"));
            LuaValue from = entry.value("from_branch");
            int fromBranch = from.isNil() || from instanceof LuaNumber
                    ? entry.integer("from_branch", 0, 0, MAX_BRANCH)
                    : FloorSpec.branchNumber(entry.id("from_branch", null));
            b.entry(entry.integer("from_depth", 0, 1, MAX_DEPTH), fromBranch, entry.text("room", "special"));
            f.structure("entry", entry.finish());
        }
        String tiles = resource(f, "tiles_texture", ".png"), water = resource(f, "water_texture", ".png");
        String music = resource(f, "music", ".ogg");
        if (tiles != null) b.tilesTexture(tiles);
        if (water != null) b.waterTexture(water);
        if (music != null) b.music(music);
        if (!f.value("size").isNil()) {
            LuaItemFields size = f.child("size", f.value("size"));
            range(size, "standard_rooms", 1, 30, b::standardRooms);
            range(size, "special_rooms", 0, 30, b::specialRooms);
            range(size, "secret_rooms", 0, 30, b::secretRooms);
            f.structure("size", size.finish());
        }
        if (!f.value("feelings").isNil()) {
            LuaItemFields feelings = f.child("feelings", f.value("feelings"));
            for (FloorSpec.Feeling feeling : FloorSpec.Feeling.values()) {
                String key = feeling.name().toLowerCase(java.util.Locale.ROOT);
                int weight = feelings.integer(key, 0, 0, 10_000);
                if (weight > 0) b.feeling(feeling, weight);
            }
            f.structure("feelings", feelings.finish());
        }
        if (!f.value("mob_limit").isNil()) b.mobLimit(f.integer("mob_limit", -1, 0, 100));
        if (!f.value("respawn_cooldown").isNil()) b.respawnCooldown(f.number("respawn_cooldown", -1, Float.MIN_VALUE, Float.MAX_VALUE));
        rows(f, "mobs", "weight", b::mob);
        rows(f, "traps", "weight", b::trap);
        rows(f, "plants", "weight", b::plant);
        rows(f, "guaranteed_loot", "count", b::guaranteedLoot);
        if (!f.value("boss").isNil()) {
            LuaItemFields boss = f.child("boss", f.value("boss"));
            b.boss(boss.id("mob", null), boss.bool("seal_on_enter", true), boss.bool("unseal_on_boss_death", true),
                    depths(boss, "enabled_depths"));
            f.structure("boss", boss.finish());
        }
        LuaFunction build = f.callback("on_build_map"), populate = f.callback("on_populate");
        LuaFunction enter = f.callback("on_enter"), exit = f.callback("on_exit");
        if (build != null) b.onBuildMap((ctx, editor) -> f.invokeWithContext(build, ctx, editor) == TRUE);
        if (populate != null) b.onPopulate((ctx, editor) -> f.invokeWithContext(populate, ctx, editor));
        if (enter != null) b.onEnter((ctx, hero) -> f.invokeWithContext(enter, ctx, hero));
        if (exit != null) b.onExit((ctx, hero) -> f.invokeWithContext(exit, ctx, hero));
        return b.build();
    }

    private static RoomSpec room(LuaItemFields f) throws LuaError {
        RoomSpec.Builder b = new RoomSpec.Builder().kind(f.choice("kind", RoomSpec.Kind.STANDARD, RoomSpec.Kind.class))
                .weight(f.number("weight", 1, 0, Float.MAX_VALUE))
                .uniquePerRun(f.bool("unique_per_run", false));
        b.dimensions(f.integer("min_width", 5, 4, 18), f.integer("max_width", 10, 4, 18),
                     f.integer("min_height", 5, 4, 18), f.integer("max_height", 10, 4, 18));
        range(f, "depths", 1, MAX_DEPTH, b::depths);
        LuaFunction paint = f.callback("on_paint");
        if (paint != null) b.onPaint((context, room) -> f.invoke(paint, null, context, room));
        return b.build();
    }

    private static TrapSpec trap(LuaItemFields f) throws LuaError {
        TrapSpec.Builder b = new TrapSpec.Builder().name(f.text("name", null)).description(f.text("description", null))
                .color(f.integer("color", 0, 0, 8)).shape(f.integer("shape", 0, 0, 6))
                .texture(resource(f, "texture", ".png")).visible(f.bool("visible", false))
                .searchable(f.bool("searchable", true)).weight(f.number("weight", 0, 0, Float.MAX_VALUE));
        range(f, "depths", 1, MAX_DEPTH, b::depths);
        LuaFunction trigger = f.callback("on_trigger");
        if (trigger != null) b.onTrigger((ctx, cell, actor) -> f.invoke(trigger, ctx, cell, actor));
        return b.build();
    }

    private static PlantSpec plant(LuaItemFields f) throws LuaError {
        PlantSpec.Builder b = new PlantSpec.Builder().name(f.text("name", null)).description(f.text("description", null))
                .plantTexture(resource(f, "plant_texture", ".png")).seedTexture(resource(f, "seed_texture", ".png"))
                .image(f.integer("image", 0, 0, 15)).seedImage(f.integer("seed_image", -1, -1, 255))
                .dropWeight(f.number("drop_weight", 0, 0, Float.MAX_VALUE)).alchemyPotion(f.id("alchemy_potion", null));
        LuaFunction trigger = f.callback("on_trigger");
        if (trigger != null) b.onTrigger((ctx, cell, actor) -> f.invoke(trigger, ctx, cell, actor));
        return b.build();
    }

    private static BlobSpec blob(LuaItemFields f) throws LuaError {
        BlobSpec.Builder b = new BlobSpec.Builder().name(f.text("name", null)).description(f.text("description", null))
                .color(f.integer("color", 0xaaaaaa, 0, 0xffffff)).particleStyle(f.text("particle_style", "mist"))
                .decay(f.integer("decay", 1, 0, Integer.MAX_VALUE));
        LuaFunction turn = f.callback("on_cell_turn");
        if (turn != null) b.onCellTurn((ctx, cell, volume, actor) -> f.invoke(turn, ctx, cell, volume, actor));
        return b.build();
    }

    @FunctionalInterface private interface Range { void set(int first, int last); }
    @FunctionalInterface private interface Row { void set(String id, int amount); }

    private static void range(LuaItemFields f, String key, int min, int max, Range set) throws LuaError {
        if (f.value(key).isNil()) return;
        List<LuaValue> a = f.array(key, 2);
        if (a.size() != 2) throw new LuaError(key + " must contain two bounds");
        int first = ScriptRuntime.integer(a.get(0), min, max, key);
        int last = ScriptRuntime.integer(a.get(1), first, max, key);
        f.structure(key, List.of(first, last));
        set.set(first, last);
    }

    private static int[] depths(LuaItemFields f, String key) throws LuaError {
        List<LuaValue> a = f.array(key, MAX_DEPTH);
        int[] result = new int[a.size()];
        for (int i = 0; i < result.length; i++) result[i] = ScriptRuntime.integer(a.get(i), 1, MAX_DEPTH, key);
        f.structure(key, java.util.Arrays.toString(result));
        return result;
    }

    private static void rows(LuaItemFields f, String key, String amountKey, Row add) throws LuaError {
        List<Object> shape = new java.util.ArrayList<>();
        for (LuaValue row : f.array(key, 64)) {
            LuaItemFields entry = f.child(key, row);
            String id = entry.id("id", null);
            if (id == null) throw new LuaError(key + " entry requires id");
            add.set(id, entry.integer(amountKey, 1, 1, 10_000));
            shape.add(entry.finish());
        }
        f.structure(key, List.copyOf(shape));
    }

    private static String resource(LuaItemFields f, String key, String extension) throws LuaError {
        String path = f.resource(key, null);
        if (path != null && !path.endsWith(extension)) throw new LuaError(key + " must end in " + extension);
        return path;
    }
}
