package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.ui.TalentButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.TalentsPane;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.hero.ArmorAbilitySpec;
import dev.spdmaker.api.hero.HeroSpec;
import dev.spdmaker.api.hero.SubclassSpec;
import dev.spdmaker.api.hero.TalentEdit;
import dev.spdmaker.api.hero.TalentSpec;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Qualified identity and native tree construction for patched talent enum slots. */
public final class HeroTalents {
    private static final String RANKS = "spd_bridge.talent_ranks";
    private static final String REPLACEMENTS = "spd_bridge.talent_replacements";
    private static final Map<Hero, TalentSlotBindings> HEROES = new WeakHashMap<>();
    private static final ThreadLocal<TalentSlotBindings> PREVIEW = new ThreadLocal<>();
    private static final String VANILLA = "vanilla:";

    private HeroTalents() { }

    public static synchronized TalentSlotBindings bindings(Hero hero) {
        return HEROES.computeIfAbsent(hero, ignored -> new TalentSlotBindings());
    }

    public static final class Scope implements AutoCloseable {
        private final TalentSlotBindings previous;
        private Scope(TalentSlotBindings bindings) {
            previous = PREVIEW.get();
            if (bindings == null) PREVIEW.remove(); else PREVIEW.set(bindings);
        }
        @Override public void close() {
            if (previous == null) PREVIEW.remove(); else PREVIEW.set(previous);
        }
    }

    public static Scope preview(TalentSlotBindings bindings) { return new Scope(bindings); }
    public static TalentSlotBindings previewBindings() { return PREVIEW.get(); }

    private static String id(TalentSlotBindings bindings, Talent talent) {
        if (talent == null) return null;
        if (TalentSlotBindings.isSlot(talent)) return bindings == null ? null : bindings.id(talent);
        return VANILLA + "talent_" + talent.name().toLowerCase(Locale.ROOT);
    }

    public static String id(Hero hero, Talent talent) { return id(hero == null ? null : bindings(hero), talent); }
    public static String displayId(Talent talent) {
        TalentSlotBindings preview = PREVIEW.get();
        return preview == null ? id(Dungeon.hero, talent) : id(preview, talent);
    }

    public static Talent vanilla(String id) {
        if (id == null || !id.startsWith(VANILLA)) return null;
        String key = id.substring(VANILLA.length()).toUpperCase(Locale.ROOT);
        if (key.startsWith("TALENT_")) key = key.substring(7);
        try {
            Talent result = Talent.valueOf(key);
            return TalentSlotBindings.isSlot(result) ? null : result;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String canonical(String id) {
        Talent talent = vanilla(id);
        return talent == null ? id : id((TalentSlotBindings) null, talent);
    }

    private static Talent resolve(TalentSlotBindings bindings, String id) {
        if (id == null) return null;
        if (id.startsWith(VANILLA)) return vanilla(id);
        return ModRuntime.talent(id) == null ? null : bindings.bind(id);
    }

    public static int points(Hero hero, String id) {
        if (hero == null || id == null) return 0;
        Talent talent = id.startsWith(VANILLA) ? vanilla(id) : bindings(hero).slot(id);
        return talent == null ? 0 : hero.pointsInTalent(talent);
    }

    public static final class Learned {
        public final String id;
        public final TalentSpec spec;
        public final int points;
        private Learned(String id, TalentSpec spec, int points) {
            this.id = id;
            this.spec = spec;
            this.points = points;
        }
    }

    /** Snapshot in tree order, safe to traverse across callbacks that mutate the hero. */
    public static List<Learned> learned(Hero hero) {
        if (hero == null || ModRuntime.talents().isEmpty()) return List.of();
        TalentSlotBindings bindings = bindings(hero);
        ArrayList<Learned> result = new ArrayList<>();
        for (Map<Talent, Integer> tier : hero.talents) {
            for (Map.Entry<Talent, Integer> entry : tier.entrySet()) {
                if (entry.getValue() <= 0 || !TalentSlotBindings.isSlot(entry.getKey())) continue;
                String id = bindings.id(entry.getKey());
                TalentSpec spec = ModRuntime.talent(id);
                if (spec != null) result.add(new Learned(id, spec, entry.getValue()));
            }
        }
        return result;
    }

    private static void ensureTiers(ArrayList<LinkedHashMap<Talent, Integer>> talents) {
        while (talents.size() < Talent.MAX_TALENT_TIERS) talents.add(new LinkedHashMap<>());
    }

    private static List<LinkedHashMap<String, Integer>> classLayout(HeroClass base, String heroId, HeroSpec spec) {
        ArrayList<LinkedHashMap<Talent, Integer>> nativeLayout = new ArrayList<>();
        Talent.initClassTalents(base, nativeLayout, new LinkedHashMap<>());
        List<LinkedHashMap<String, Integer>> layout = new ArrayList<>();
        for (Map<Talent, Integer> tier : nativeLayout) {
            LinkedHashMap<String, Integer> ids = new LinkedHashMap<>();
            for (Talent talent : tier.keySet()) ids.put(id((TalentSlotBindings) null, talent), 0);
            layout.add(ids);
        }
        // Edits target the selected vanilla hero, not every custom hero sharing its base.
        if (spec == null) {
            for (TalentEdit edit : ModRuntime.talentEdits()) {
                if (!edit.heroId.equals(heroId) || ModRuntime.talent(edit.talentId) == null) continue;
                if (edit.replacedId == null) layout.get(edit.tier - 1).put(edit.talentId, 0);
                else {
                    String replacedId = canonical(edit.replacedId);
                    for (int i = 0; i < layout.size(); i++) {
                        if (!layout.get(i).containsKey(replacedId)) continue;
                        LinkedHashMap<String, Integer> replaced = new LinkedHashMap<>();
                        for (String id : layout.get(i).keySet()) replaced.put(id.equals(replacedId) ? edit.talentId : id, 0);
                        layout.set(i, replaced);
                        break;
                    }
                }
            }
        } else {
            replaceTier(layout.get(0), spec.tier1);
            replaceTier(layout.get(1), spec.tier2);
            replaceTier(layout.get(2), spec.tier3);
        }
        return layout;
    }

    private static void replaceTier(Map<String, Integer> tier, List<String> ids) {
        if (ids == null) return;
        tier.clear();
        for (String id : ids) tier.put(canonical(id), 0);
    }

    private static void fillClass(TalentSlotBindings bindings, List<LinkedHashMap<String, Integer>> layout,
                                  ArrayList<LinkedHashMap<Talent, Integer>> talents, Map<String, String> replacements,
                                  Map<Talent, Talent> nativeReplacements) {
        ensureTiers(talents);
        Set<String> sources = new HashSet<>(), live = new HashSet<>();
        for (Map<String, Integer> tier : layout) sources.addAll(tier.keySet());
        for (int i = 0; i < layout.size(); i++) {
            for (String id : layout.get(i).keySet()) {
                if (live.contains(id)) continue;
                Talent source = resolve(bindings, id);
                Talent chosen = source;
                String target = replacements.get(id);
                // Do not let a restored replacement overwrite another native tree entry.
                if (source != null && target != null && !sources.contains(target) && !live.contains(target)) {
                    Talent replacement = resolve(bindings, target);
                    if (replacement != null) {
                        chosen = replacement;
                        nativeReplacements.put(source, chosen);
                        bindings.inactiveReplacements.remove(id);
                    }
                }
                if (chosen != null) {
                    talents.get(i).putIfAbsent(chosen, 0);
                    live.add(id);
                    live.add(id(bindings, chosen));
                }
            }
        }
    }

    private static String vanillaHeroId(HeroClass cls) { return VANILLA + cls.name().toLowerCase(Locale.ROOT); }

    private static List<LinkedHashMap<String, Integer>> classLayout(Hero hero) {
        HeroClass base = HeroArchetypes.base(hero);
        HeroSpec spec = HeroArchetypes.spec(hero);
        return classLayout(base, spec == null ? vanillaHeroId(base) : HeroArchetypes.id(hero), spec);
    }

    public static TalentSlotBindings previewClass(HeroClass cls, ArrayList<LinkedHashMap<Talent, Integer>> talents) {
        TalentSlotBindings bindings = new TalentSlotBindings();
        HeroClass base = HeroArchetypes.base(cls);
        HeroSpec spec = ModRuntime.hero(HeroArchetypes.id(cls));
        fillClass(bindings, classLayout(base, vanillaHeroId(base), spec), talents, Map.of(), new LinkedHashMap<>());
        return bindings;
    }

    public static TalentsPane.TalentTierPane previewSubclass(HeroClass cls, String subclassId) {
        ArrayList<LinkedHashMap<Talent, Integer>> talents = new ArrayList<>();
        TalentSlotBindings bindings = previewClass(cls, talents);
        SubclassSpec spec = ModRuntime.subclass(subclassId);
        if (spec != null) append(bindings, talents, 2, spec.tier3Talents);
        try (Scope ignored = preview(bindings)) {
            return new TalentsPane.TalentTierPane(talents.get(2), 3, TalentButton.Mode.INFO);
        }
    }

    public static TalentSlotBindings previewArmor(ArmorAbilitySpec spec, ArrayList<LinkedHashMap<Talent, Integer>> talents) {
        TalentSlotBindings bindings = new TalentSlotBindings();
        append(bindings, talents, 3, spec.tier4Talents);
        return bindings;
    }

    private static void append(TalentSlotBindings bindings, ArrayList<LinkedHashMap<Talent, Integer>> talents,
                               int tier, List<String> ids) {
        ensureTiers(talents);
        for (String id : ids) append(talents, tier, resolve(bindings, id));
    }

    private static void append(ArrayList<LinkedHashMap<Talent, Integer>> talents, int tier, Talent talent) {
        if (talent == null) return;
        for (Map<Talent, Integer> current : talents) if (current.containsKey(talent)) return;
        talents.get(tier).put(talent, 0);
    }

    public static void appendNativeTier(ArrayList<LinkedHashMap<Talent, Integer>> talents,
                                        ArrayList<LinkedHashMap<Talent, Integer>> nativeTalents, int tier) {
        ensureTiers(talents);
        if (nativeTalents.size() > tier) {
            for (Talent talent : nativeTalents.get(tier).keySet()) append(talents, tier, talent);
        }
    }

    private static Map<String, String> replacements(Hero hero, TalentSlotBindings bindings) {
        Map<String, String> ids = new LinkedHashMap<>(bindings.inactiveReplacements);
        for (Map.Entry<Talent, Talent> entry : hero.metamorphedTalents.entrySet()) {
            String source = id(bindings, entry.getKey()), target = id(bindings, entry.getValue());
            if (source != null && target != null) ids.put(source, target);
        }
        return ids;
    }

    public static void initClass(Hero hero) {
        TalentSlotBindings bindings = bindings(hero);
        Map<String, String> replacements = replacements(hero, bindings);
        hero.metamorphedTalents.clear();
        bindings.inactiveReplacements.putAll(replacements);
        fillClass(bindings, classLayout(hero), hero.talents, replacements, hero.metamorphedTalents);
        recoverRanks(hero);
    }

    public static void initSubclass(Hero hero) {
        SubclassSpec spec = ModRuntime.subclass(HeroProgression.subclassId(hero));
        if (spec != null) append(bindings(hero), hero.talents, 2, spec.tier3Talents);
        else {
            ArrayList<LinkedHashMap<Talent, Integer>> nativeTalents = new ArrayList<>();
            Talent.initSubclassTalents(hero.subClass, nativeTalents);
            appendNativeTier(hero.talents, nativeTalents, 2);
        }
        recoverRanks(hero);
    }

    public static void initArmor(Hero hero) {
        ArmorAbilitySpec spec = ModRuntime.armorAbility(HeroProgression.armorAbilityId(hero));
        if (spec != null) append(bindings(hero), hero.talents, 3, spec.tier4Talents);
        else {
            ArrayList<LinkedHashMap<Talent, Integer>> nativeTalents = new ArrayList<>();
            Talent.initArmorTalents(hero.armorAbility, nativeTalents);
            appendNativeTier(hero.talents, nativeTalents, 3);
        }
        recoverRanks(hero);
    }

    public static void recoverRanks(Hero hero) {
        TalentSlotBindings bindings = bindings(hero);
        if (bindings.unboundRanks.isEmpty()) return;
        for (Map<Talent, Integer> tier : hero.talents) for (Map.Entry<Talent, Integer> entry : tier.entrySet()) {
            String id = id(bindings, entry.getKey());
            Integer rank = bindings.unboundRanks.remove(id);
            if (rank != null) entry.setValue(Math.min(rank, maxPoints(bindings, entry.getKey())));
        }
    }

    public static boolean restore(Bundle bundle, Hero hero) {
        synchronized (HeroTalents.class) { HEROES.remove(hero); }
        if (!bundle.contains(RANKS)) return false; // native migration for legacy enum-name saves
        TalentSlotBindings bindings = bindings(hero);
        hero.talents.clear();
        hero.metamorphedTalents.clear();
        ensureTiers(hero.talents);
        Bundle ranks = bundle.getBundle(RANKS);
        for (String id : ranks.getKeys()) {
            int rank = ranks.getInt(id);
            if (rank > 0) bindings.unboundRanks.put(id, rank);
        }
        if (bundle.contains(REPLACEMENTS)) {
            Bundle replacements = bundle.getBundle(REPLACEMENTS);
            for (String source : replacements.getKeys()) bindings.inactiveReplacements.put(source, replacements.getString(source));
        }
        if (hero.heroClass != null) Talent.initClassTalents(hero);
        if (hero.subClass != null) Talent.initSubclassTalents(hero);
        if (hero.armorAbility != null) Talent.initArmorTalents(hero);
        recoverRanks(hero);
        return true;
    }

    public static void store(Bundle bundle, Hero hero) {
        TalentSlotBindings bindings = bindings(hero);
        Bundle ranks = new Bundle();
        for (Map.Entry<String, Integer> entry : bindings.unboundRanks.entrySet()) ranks.put(entry.getKey(), entry.getValue());
        for (Map<Talent, Integer> tier : hero.talents) for (Map.Entry<Talent, Integer> entry : tier.entrySet()) {
            String id = id(bindings, entry.getKey());
            if (id != null && entry.getValue() > 0) ranks.put(id, entry.getValue());
        }
        bundle.put(RANKS, ranks);
        Bundle replacements = new Bundle();
        for (Map.Entry<String, String> entry : replacements(hero, bindings).entrySet()) replacements.put(entry.getKey(), entry.getValue());
        bundle.put(REPLACEMENTS, replacements);
    }

    public static void metamorphChoose(Hero hero, ArrayList<LinkedHashMap<Talent, Integer>> talents) {
        TalentSlotBindings bindings = bindings(hero);
        Set<Talent> live = new HashSet<>(hero.metamorphedTalents.keySet());
        live.addAll(hero.metamorphedTalents.values());
        for (Map<Talent, Integer> tier : hero.talents) live.addAll(tier.keySet());
        bindings.retain(live);
        ensureTiers(talents);
        List<LinkedHashMap<String, Integer>> layout = classLayout(hero);
        for (int i = 0; i < layout.size(); i++) for (String id : layout.get(i).keySet()) {
            Talent source = id.startsWith(VANILLA) ? vanilla(id) : bindings.slot(id);
            if (source == null) continue;
            Talent current = hero.metamorphedTalents.getOrDefault(source, source);
            // A missing or inactive replacement must not hide its existing source.
            if (hero.talents.get(i).containsKey(current) && hasMetamorphOptions(hero, current, i + 1)) {
                talents.get(i).put(current, hero.talents.get(i).get(current));
            }
        }
    }

    private static List<LinkedHashMap<String, Integer>> candidateGroups(int tier) {
        List<LinkedHashMap<String, Integer>> groups = new ArrayList<>();
        for (HeroClass cls : HeroArchetypes.builtins()) groups.add(classLayout(cls, vanillaHeroId(cls), null).get(tier - 1));
        for (Map.Entry<String, HeroSpec> entry : ModRuntime.heroes().entrySet()) {
            HeroClass base = HeroClass.valueOf(entry.getValue().base.name());
            groups.add(classLayout(base, entry.getKey(), entry.getValue()).get(tier - 1));
        }
        return groups;
    }

    private static List<List<String>> candidateIds(Hero hero, Talent replacing, int tier) {
        String replacedId = id(hero, replacing);
        Set<String> occupied = new HashSet<>();
        for (Map<Talent, Integer> current : hero.talents) for (Talent talent : current.keySet()) occupied.add(id(hero, talent));
        // A different metamorph origin must not become a second occurrence of that ID.
        for (Map.Entry<Talent, Talent> entry : hero.metamorphedTalents.entrySet()) {
            if (entry.getValue() != replacing) occupied.add(id(hero, entry.getKey()));
        }
        List<List<String>> result = new ArrayList<>();
        for (Map<String, Integer> group : candidateGroups(tier)) {
            if (group.containsKey(replacedId)) continue;
            ArrayList<String> choices = new ArrayList<>();
            for (String id : group.keySet()) if (!occupied.contains(id)
                    && (id.startsWith(VANILLA) ? vanilla(id) != null : ModRuntime.talent(id) != null)) choices.add(id);
            if (!choices.isEmpty()) result.add(choices);
        }
        return result;
    }

    private static boolean hasMetamorphOptions(Hero hero, Talent replacing, int tier) {
        return !candidateIds(hero, replacing, tier).isEmpty();
    }

    public static void metamorphOptions(Hero hero, Talent replacing, int tier, LinkedHashMap<Talent, Integer> options) {
        TalentSlotBindings bindings = bindings(hero);
        Set<Talent> live = new HashSet<>(hero.metamorphedTalents.keySet());
        live.addAll(hero.metamorphedTalents.values());
        for (Map<Talent, Integer> current : hero.talents) live.addAll(current.keySet());
        bindings.retain(live);
        for (List<String> choices : candidateIds(hero, replacing, tier)) {
            Talent choice = resolve(bindings, Random.element(choices));
            if (choice != null) options.put(choice, hero.pointsInTalent(replacing));
        }
    }

    /** The native scroll already updated the live tree and flattened its replacement chain. */
    public static void metamorphed(Hero hero, Talent oldTalent, Talent newTalent) {
        HeroSkillTag.invalidate();
        TalentSlotBindings bindings = bindings(hero);
        bindings.inactiveReplacements.remove(id(bindings, oldTalent));
        bindings.inactiveReplacements.remove(id(bindings, newTalent));
        for (Map.Entry<Talent, Talent> entry : hero.metamorphedTalents.entrySet()) {
            if (entry.getValue() == newTalent) bindings.inactiveReplacements.remove(id(bindings, entry.getKey()));
        }
    }

    public static int maxPoints(TalentSlotBindings bindings, Talent talent) {
        if (!TalentSlotBindings.isSlot(talent)) return talent.maxPoints();
        TalentSpec spec = ModRuntime.talent(id(bindings, talent));
        return spec == null ? 2 : spec.maxPoints;
    }

    public static String title(String id) { return id == null ? "" : ModRuntime.text(id + ".name", Messages.lang().code()); }

    public static String description(String id) {
        if (id == null) return "";
        Hero hero = PREVIEW.get() == null ? Dungeon.hero : null;
        TalentSpec spec = ModRuntime.talent(id);
        if (spec != null && spec.description != null && hero != null && !NativePlay.active() && MirrorBundles.active() == null) {
            try {
                String result = spec.description.get(GameWorld.context(owner(id), hero, null), GameWorld.hero(hero), points(hero, id));
                if (result != null) return result;
            } catch (RuntimeException ex) {
                ShatteredPixelDungeon.reportException(ex);
            }
        }
        return ModRuntime.text(id + ".desc", Messages.lang().code());
    }

    public static String iconPath(Talent talent) {
        String id = displayId(talent);
        TalentSpec spec = ModRuntime.talent(id);
        return spec == null || spec.icon == null || spec.icon.startsWith(VANILLA) ? null : owner(id) + ':' + spec.icon;
    }

    public static int icon(Talent talent) {
        TalentSpec spec = ModRuntime.talent(displayId(talent));
        Talent nativeIcon = spec == null ? null : vanilla(spec.icon);
        return nativeIcon == null ? 0 : nativeIcon.icon();
    }

    public static void upgraded(Hero hero, Talent slot) {
        HeroSkillTag.invalidate();
        String id = id(hero, slot);
        TalentSpec spec = ModRuntime.talent(id);
        int points = hero.pointsInTalent(slot);
        if (spec == null || spec.onUpgrade == null || points <= 0 || NativePlay.active() || MirrorBundles.active() != null) return;
        try {
            dev.spdmaker.api.world.ActionContext ctx = GameWorld.context(owner(id), hero, null);
            spec.onUpgrade.run(ctx, ctx.hero(), points);
        } catch (RuntimeException ex) {
            ShatteredPixelDungeon.reportException(ex);
        }
    }

    private static String owner(String id) { return id.substring(0, id.indexOf(':')); }
}
