package dev.spdmaker.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import dev.spdmaker.api.meta.ActiveSkillSpec;

/** Callback-bearing definitions published with the current presentation revision. */
final class GameplayDefinitions {
    static final GameplayDefinitions EMPTY = new GameplayDefinitions(Collections.emptyMap());
    final Map<String, MobSpec> mobs;
    final Map<String, BuffSpec> buffs;
    final Map<String, NpcSpec> npcs;
    final Map<String, ChallengeSpec> challenges;
    final Map<String, BadgeSpec> badges;
    final Map<String, ActiveSkillSpec> skills;
    final Map<String, List<MobSpec.Loot>> mobLoot;

    GameplayDefinitions(Map<String, ModContext> contexts) {
        mobs = merge(contexts, mod -> mod.mobs);
        buffs = merge(contexts, mod -> mod.buffs);
        npcs = merge(contexts, mod -> mod.npcs);
        for (String id : npcs.keySet()) {
            if (mobs.containsKey(id)) throw new IllegalArgumentException("NPC and mob share content ID: " + id);
        }
        challenges = merge(contexts, mod -> mod.challenges);
        badges = merge(contexts, mod -> mod.badges);
        skills = merge(contexts, mod -> mod.activeSkills);
        Map<String, List<MobSpec.Loot>> loot = new LinkedHashMap<>();
        for (ModContext context : contexts.values()) {
            for (Map.Entry<String, List<MobSpec.Loot>> entry : context.mobLoot.entrySet()) {
                loot.computeIfAbsent(entry.getKey(), id -> new ArrayList<>()).addAll(entry.getValue());
            }
        }
        loot.replaceAll((id, rules) -> Collections.unmodifiableList(rules));
        mobLoot = Collections.unmodifiableMap(loot);
    }

    private static <T> Map<String, T> merge(Map<String, ModContext> contexts,
                                          Function<ModContext, Map<String, T>> select) {
        Map<String, T> all = new LinkedHashMap<>();
        for (ModContext context : contexts.values()) all.putAll(select.apply(context));
        return Collections.unmodifiableMap(all);
    }
}
