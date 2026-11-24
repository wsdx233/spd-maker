package dev.spdmaker.api;

import dev.spdmaker.api.hero.ArmorAbilitySpec;
import dev.spdmaker.api.hero.HeroSpec;
import dev.spdmaker.api.hero.SubclassSpec;
import dev.spdmaker.api.hero.TalentEdit;
import dev.spdmaker.api.hero.TalentSpec;
import dev.spdmaker.api.world.ItemOptions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One ordered, immutable presentation revision, including Lua's replaceable callbacks. */
final class HeroDefinitions {
    static final HeroDefinitions EMPTY = new HeroDefinitions(Collections.emptyMap());

    final Map<String, HeroSpec> heroes;
    final Map<String, HeroArchetype> legacy;
    final Map<String, TalentSpec> talents;
    final Map<String, SubclassSpec> subclasses;
    final Map<String, ArmorAbilitySpec> armorAbilities;
    final List<TalentEdit> edits;

    HeroDefinitions(Map<String, ModContext> contexts) {
        Map<String, HeroSpec> heroes = new LinkedHashMap<>();
        Map<String, HeroArchetype> legacy = new LinkedHashMap<>();
        Map<String, TalentSpec> talents = new LinkedHashMap<>();
        Map<String, SubclassSpec> subclasses = new LinkedHashMap<>();
        Map<String, ArmorAbilitySpec> abilities = new LinkedHashMap<>();
        List<TalentEdit> edits = new ArrayList<>();
        for (ModContext mod : contexts.values()) {
            HeroArchetype old = mod.heroArchetype;
            if (old != null) {
                if (mod.heroes.containsKey(old.id())) throw new IllegalArgumentException("Duplicate hero: " + old.id());
                legacy.put(old.id(), old);
                HeroSpec.Entry weapon = new HeroSpec.Entry(old.starterWeaponId(), new ItemOptions(1, 0, true, null, -1));
                heroes.put(old.id(), new HeroSpec.Builder()
                        .kit(new HeroSpec.Kit(weapon, null, null, List.of(), List.of())).build());
            }
            heroes.putAll(mod.heroes);
            talents.putAll(mod.talents);
            subclasses.putAll(mod.subclasses);
            abilities.putAll(mod.armorAbilities);
            edits.addAll(mod.talentEdits);
        }
        this.heroes = Collections.unmodifiableMap(heroes);
        this.legacy = Collections.unmodifiableMap(legacy);
        this.talents = Collections.unmodifiableMap(talents);
        this.subclasses = Collections.unmodifiableMap(subclasses);
        this.armorAbilities = Collections.unmodifiableMap(abilities);
        this.edits = Collections.unmodifiableList(edits);
    }
}
