package dev.spdmaker.lua;

import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.NpcSpec;
import dev.spdmaker.api.level.FloorSpec;
import dev.spdmaker.api.level.RoomSpec;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.function.Consumer;

final class LuaNpcSpecs {
    private LuaNpcSpecs() { }

    static Consumer<ModContext> parse(String id, LuaItemFields f) throws LuaError {
        NpcSpec.Builder spec = NpcSpec.builder().sprite(LuaSprites.parse(f))
                .invulnerable(f.bool("invulnerable", true)).questId(f.id("quest_id", null));
        LuaValue spawn = f.value("spawn");
        if (!spawn.isNil()) {
            LuaItemFields s = f.child("spawn", spawn);
            spec.spawn(s.integer("depth", 0, 1, FloorSpec.MAX_DEPTH), s.integer("branch", 0, 0, FloorSpec.MAX_BRANCH),
                    s.choice("room_kind", null, RoomSpec.Kind.class));
            f.structure("spawn", s.finish());
        }
        LuaFunction interact = f.callback("on_interact");
        if (interact != null) spec.onInteract((ctx, hero, npc) -> f.invoke(interact, ctx, hero, npc));
        NpcSpec ready = spec.build();
        return ctx -> ctx.npc(id, ready);
    }
}
