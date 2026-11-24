package dev.spdmaker.lua;

import dev.spdmaker.api.BadgeSpec;
import dev.spdmaker.api.ChallengeSpec;
import dev.spdmaker.api.ModContext;
import org.squiddev.cobalt.LuaError;

import java.util.function.Consumer;

/** Declarative progress definitions participate in the normal reload shape and resource tracking. */
final class LuaProgressSpecs {
    private LuaProgressSpecs() { }

    static Consumer<ModContext> parse(String kind, String id, LuaItemFields fields) throws LuaError {
        String name = fields.text("name", id);
        if (name.trim().isEmpty()) throw new LuaError("name must not be blank");
        String desc = fields.text("desc", "");
        String icon = fields.resource("icon", null);
        if (icon != null && !icon.endsWith(".png")) throw new LuaError("icon must end in .png");
        switch (kind) {
            case "challenge": {
                ChallengeSpec spec = new ChallengeSpec(name, desc, icon);
                return context -> context.challenge(id, spec);
            }
            case "badge": {
                BadgeSpec spec = new BadgeSpec(name, desc, icon,
                        fields.integer("tier", 1, 1, Integer.MAX_VALUE));
                return context -> context.badge(id, spec);
            }
            default: throw new LuaError("unknown progress spec: " + kind);
        }
    }
}
