package dev.spdmaker.lua;

import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.meta.ActiveSkillSpec;
import dev.spdmaker.api.world.Targeting;
import org.squiddev.cobalt.LuaBoolean;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.function.Consumer;

final class LuaActiveSkillSpecs {
    private LuaActiveSkillSpecs() { }

    static Consumer<ModContext> parse(String kind, String id, LuaItemFields f) throws LuaError {
        if (!kind.equals("active_skill")) throw new AssertionError(kind);
        LuaFunction cast = f.callback("on_cast");
        if (cast == null) throw new LuaError("on_cast is required");
        Targeting targeting = f.choice("targeting", Targeting.NONE, Targeting.class);
        ActiveSkillSpec.Builder builder = new ActiveSkillSpec.Builder().icon(LuaHeroSpecs.icon(f))
                .hero(f.id("hero", null)).subclass(f.id("subclass", null)).talent(f.id("talent", null))
                .cooldown(f.integer("cooldown", 0, 0, ActiveSkillSpec.MAX_COOLDOWN))
                .charges(f.integer("charges", 1, 1, ActiveSkillSpec.MAX_CHARGES))
                .targeting(targeting)
                .onCast((ctx, hero, target, points) -> f.invokeWithContext(cast, ctx, hero, target, points));
        LuaFunction filter = f.callback("item_filter");
        if (filter != null) {
            if (targeting != Targeting.ITEM) throw new LuaError("item_filter requires item targeting");
            builder.itemFilter(item -> {
                LuaValue result = f.invoke(filter, null, item);
                return result instanceof LuaBoolean && result.toBoolean();
            });
        }
        ActiveSkillSpec spec = builder.build();
        return context -> context.activeSkill(id, spec);
    }
}
