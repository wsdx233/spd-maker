package dev.spdmaker.api;

import dev.spdmaker.api.hero.ArmorAbilitySpec;
import dev.spdmaker.api.hero.HeroSpec;
import dev.spdmaker.api.hero.SubclassSpec;
import dev.spdmaker.api.hero.TalentEdit;
import dev.spdmaker.api.hero.TalentSpec;
import dev.spdmaker.api.item.EnchantmentSpec;
import dev.spdmaker.api.item.GlyphSpec;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.api.item.RecipeSpec;
import dev.spdmaker.api.level.BlobSpec;
import dev.spdmaker.api.level.FloorSpec;
import dev.spdmaker.api.level.PlantSpec;
import dev.spdmaker.api.level.RoomSpec;
import dev.spdmaker.api.level.TrapSpec;
import dev.spdmaker.api.meta.ActiveSkillSpec;
import dev.spdmaker.api.meta.LootRule;
import dev.spdmaker.api.meta.ShopRule;
import dev.spdmaker.api.world.ItemOptions;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Process-wide shared registry. Live Lua add/remove is limited to a quiescent menu. */
public final class ModRuntime {
    public static final int FIRST_MOD_IMAGE = SpriteRegistry.FIRST_MOD_IMAGE;
    private static final Map<String, ModContext> pending = new TreeMap<>();
    private static Map<String, ModContext> active;
    private static boolean loading;
    private static volatile Registry registry;

    private ModRuntime() { }

    public static synchronized void load(String modId, SpdMod mod, ResourceSource source) {
        if (registry != null || loading) throw new IllegalStateException("Not accepting mods");
        if (!Names.isModId(modId) || pending.containsKey(modId)) throw new IllegalArgumentException("Invalid or duplicate mod id: " + modId);
        if ("vanilla".equals(modId)) throw new IllegalArgumentException("Reserved namespace: " + modId);
        ModContext context = new ModContext(modId, Objects.requireNonNull(source));
        loading = true;
        try {
            mod.register(context);
        } finally {
            context.close();
            loading = false;
        }
        pending.put(modId, context);
    }

    public static synchronized void freeze() {
        if (loading || registry != null) throw new IllegalStateException("Registration is not open");
        Registry next = build(pending);
        active = new TreeMap<>(pending);
        pending.clear();
        registry = next;
    }

    private static Registry build(Map<String, ModContext> contexts) {
        Registry next = new Registry();
        Vfs.Builder assets = new Vfs.Builder();
        SpriteRegistry.Builder sprites = new SpriteRegistry.Builder();
        for (ModContext mod : contexts.values()) {
            assets.addMod(mod.modId, mod.source, mod.overlays, mod.messageFiles, mod.messages);
            for (WeaponSpec spec : mod.weapons.values()) {
                int image = spec.texture == null ? -1 : sprites.item(spec.id, spec.texture);
                WeaponSpec assigned = new WeaponSpec(spec.id, spec.texture, spec.tier, image);
                next.weapons.put(assigned.id, assigned);
                if (image >= FIRST_MOD_IMAGE) next.byImage.add(assigned);
            }
            for (Map.Entry<String, Integer> drop : mod.weaponDrops.entrySet()) {
                WeaponSpec item = next.weapons.get(drop.getKey());
                if (item == null) throw new IllegalStateException("Unregistered weapon in pool: " + drop.getKey());
                next.weaponPools.get(item.tier - 1).add(item, drop.getValue());
            }
            for (ModContext.MobSpawn spawn : mod.mobSpawns) {
                MobSpec mob = mod.mobs.get(spawn.id);
                if (mob == null) throw new IllegalStateException("Unregistered mob in pool: " + spawn.id);
                for (int depth = spawn.firstDepth; depth <= spawn.lastDepth; depth++) {
                    next.mobPools.get(depth - 1).add(mob, spawn.weight);
                }
            }
            if (mod.heroArchetype != null) {
                if (!mod.weapons.containsKey(mod.heroArchetype.starterWeaponId())) {
                    throw new IllegalStateException("Unregistered starter weapon: " + mod.heroArchetype.starterWeaponId());
                }
                if (next.heroArchetype == null) next.heroArchetype = mod.heroArchetype;
            }
            next.heroStart.addAll(mod.heroStart);
        }
        // Allocate new item kinds after every legacy weapon to keep existing weapon slot order.
        contexts.values().forEach(sprites::add);
        next.sprites = sprites.build();
        next.presentation = presentation(assets.build(), contexts);
        return next;
    }

    private static Presentation presentation(Vfs.Snapshot assets, Map<String, ModContext> contexts) {
        List<EventBus.Subscription<?>> listeners = new ArrayList<>();
        List<TitleMenuEdit> menus = new ArrayList<>(contexts.size());
        Map<String, ItemSpec> items = new LinkedHashMap<>();
        Map<String, RecipeSpec> recipes = new LinkedHashMap<>();
        Map<String, EnchantmentSpec> enchantments = new LinkedHashMap<>();
        Map<String, GlyphSpec> glyphs = new LinkedHashMap<>();
        List<LootRule> loot = new ArrayList<>();
        List<ShopRule> shop = new ArrayList<>();
        List<HudOverlay.Entry> overlays = new ArrayList<>();
        for (ModContext context : contexts.values()) {
            listeners.addAll(context.listeners);
            menus.add(context.titleMenu);
            items.putAll(context.items);
            recipes.putAll(context.recipes);
            enchantments.putAll(context.enchantments);
            glyphs.putAll(context.glyphs);
            loot.addAll(context.lootRules);
            shop.addAll(context.shopRules);
            context.hudOverlays.forEach((id, overlay) -> overlays.add(new HudOverlay.Entry(id, overlay)));
        }
        EventBus events = new EventBus(listeners);
        return new Presentation(assets, Collections.unmodifiableList(menus), events,
                Collections.unmodifiableMap(items), Collections.unmodifiableMap(recipes),
                Collections.unmodifiableMap(enchantments), Collections.unmodifiableMap(glyphs),
                Collections.unmodifiableList(loot), Collections.unmodifiableList(shop),
                new HeroDefinitions(contexts), new LevelDefinitions(contexts), new GameplayDefinitions(contexts),
                HudOverlay.Hooks.create(overlays, events));
    }

    static List<TitleMenuEdit> titleMenus() {
        Registry r = registry;
        return r == null ? Collections.emptyList() : r.presentation.menus;
    }

    /** Atomic owner-checked replacement used by the Lua host on the render thread. */
    public static synchronized void replaceMods(Map<String, ? extends ResourceSource> expected, List<ModContext> replacements) {
        current();
        if (loading) throw new IllegalStateException("Registration in progress");
        Map<String, ModContext> next = new TreeMap<>(active);
        for (Map.Entry<String, ? extends ResourceSource> entry : expected.entrySet()) {
            ModContext old = next.get(entry.getKey());
            if (old == null || old.source != entry.getValue()) throw new IllegalStateException("Mod revision is no longer active: " + entry.getKey());
            next.remove(entry.getKey());
        }
        for (ModContext context : replacements) {
            if (next.putIfAbsent(context.modId, context) != null) throw new IllegalArgumentException("Duplicate mod ID: " + context.modId);
        }
        Registry revision = build(next);
        active = next;
        registry = revision;
    }

    /** Prepare declarations without publishing them. The returned scope has been closed. */
    public static ModContext prepareMod(String id, SpdMod mod, ResourceSource source) {
        if (!Names.isModId(id) || "vanilla".equals(id)) throw new IllegalArgumentException("Invalid mod ID: " + id);
        ModContext context = new ModContext(id, Objects.requireNonNull(source));
        try { mod.register(context); }
        finally { context.close(); }
        return context;
    }

    /** Replace resources and callbacks without changing durable gameplay registrations. */
    public static synchronized void replacePresentation(String owner, ResourceSource previous, ModContext replacement) throws IOException {
        Registry r = current();
        ModContext old = active.get(owner);
        if (old == null || old.source != previous || !owner.equals(replacement.modId)) throw new IOException("Mod revision is no longer active: " + owner);
        Vfs.Snapshot assets = r.presentation.vfs.withSource(owner, previous, replacement.source);
        Map<String, ModContext> contexts = new TreeMap<>(active);
        contexts.put(owner, replacement);
        Presentation next = presentation(assets, contexts);
        active = contexts;
        r.presentation = next;
    }

    public static WeaponSpec weapon(String qualifiedId) {
        return current().weapons.get(qualifiedId);
    }

    public static WeaponSpec weapon(int imageId) {
        if (imageId < FIRST_MOD_IMAGE) return null;
        List<WeaponSpec> images = current().byImage;
        int index = imageId - FIRST_MOD_IMAGE;
        return index < images.size() ? images.get(index) : null;
    }

    public static Collection<WeaponSpec> weapons() {
        return current().listedWeapons;
    }

    /** Returns the latest compatible item definition, or null for an unknown/legacy item. */
    public static ItemSpec itemSpec(String id) { return itemSpecs().get(id); }

    public static Map<String, ItemSpec> itemSpecs() {
        Registry r = registry;
        return r == null ? Collections.emptyMap() : r.presentation.items;
    }

    public static Map<String, RecipeSpec> recipes() {
        Registry r = registry;
        return r == null ? Collections.emptyMap() : r.presentation.recipes;
    }

    public static Map<String, EnchantmentSpec> enchantments() {
        Registry r = registry;
        return r == null ? Collections.emptyMap() : r.presentation.enchantments;
    }

    public static Map<String, GlyphSpec> glyphs() {
        Registry r = registry;
        return r == null ? Collections.emptyMap() : r.presentation.glyphs;
    }

    public static List<LootRule> lootRules() {
        Registry r = registry;
        return r == null ? Collections.emptyList() : r.presentation.loot;
    }

    public static List<ShopRule> shopRules() {
        Registry r = registry;
        return r == null ? Collections.emptyList() : r.presentation.shop;
    }

    /** A frozen visual snapshot; empty before mods have finished registering. */
    public static SpriteRegistry sprites() {
        Registry r = registry;
        return r == null ? SpriteRegistry.EMPTY : r.sprites;
    }

    public static MobSpec mob(String qualifiedId) {
        return gameplay().mobs.get(qualifiedId);
    }

    public static Collection<MobSpec> mobs() {
        return gameplay().mobs.values();
    }

    public static BuffSpec buff(String qualifiedId) {
        return gameplay().buffs.get(qualifiedId);
    }

    public static boolean hasBuffs() {
        return !gameplay().buffs.isEmpty();
    }

    public static WeaponSpec rollWeapon(int tier, Roll random) {
        return tier < 1 || tier > 5 ? null : current().weaponPools.get(tier - 1).choose(random);
    }

    public static MobSpec rollMob(int depth, Roll random) {
        if (depth < 1 || depth > 26) return null;
        Registry r = current();
        MobSpec rolled = r.mobPools.get(depth - 1).choose(random);
        return rolled == null ? null : r.presentation.gameplay.mobs.get(rolled.id);
    }

    private static GameplayDefinitions gameplay() {
        Registry r = registry;
        return r == null ? GameplayDefinitions.EMPTY : r.presentation.gameplay;
    }

    public static Map<String, NpcSpec> npcs() { return gameplay().npcs; }
    public static Map<String, ChallengeSpec> challenges() { return gameplay().challenges; }
    public static Map<String, BadgeSpec> badges() { return gameplay().badges; }
    public static Map<String, ActiveSkillSpec> activeSkills() { return gameplay().skills; }
    public static NpcSpec npc(String id) { return npcs().get(id); }
    public static ChallengeSpec challenge(String id) { return challenges().get(id); }
    public static BadgeSpec badge(String id) { return badges().get(id); }
    public static ActiveSkillSpec activeSkill(String id) { return activeSkills().get(id); }
    public static List<MobSpec.Loot> mobLoot(String id) {
        return gameplay().mobLoot.getOrDefault(id, Collections.emptyList());
    }

    @FunctionalInterface
    public interface Roll {
        int nextInt(int bound);
    }

    public static HeroArchetype heroArchetype() {
        Registry r = registry;
        return r == null ? null : r.heroArchetype;
    }

    private static HeroDefinitions heroDefinitions() {
        Registry r = registry;
        return r == null ? HeroDefinitions.EMPTY : r.presentation.heroDefinitions;
    }

    public static Map<String, HeroSpec> heroes() { return heroDefinitions().heroes; }
    public static Map<String, TalentSpec> talents() { return heroDefinitions().talents; }
    public static Map<String, SubclassSpec> subclasses() { return heroDefinitions().subclasses; }
    public static Map<String, ArmorAbilitySpec> armorAbilities() { return heroDefinitions().armorAbilities; }
    public static List<TalentEdit> talentEdits() { return heroDefinitions().edits; }

    public static HeroSpec hero(String id) { return id == null ? null : heroes().get(id); }
    public static TalentSpec talent(String id) { return id == null ? null : talents().get(id); }
    public static SubclassSpec subclass(String id) { return id == null ? null : subclasses().get(id); }
    public static ArmorAbilitySpec armorAbility(String id) { return id == null ? null : armorAbilities().get(id); }

    private static LevelDefinitions levelDefinitions() {
        Registry r = registry;
        return r == null ? LevelDefinitions.EMPTY : r.presentation.levelDefinitions;
    }

    public static Map<String, FloorSpec> floors() { return levelDefinitions().floors; }
    public static Map<String, RoomSpec> rooms() { return levelDefinitions().rooms; }
    public static Map<String, TrapSpec> traps() { return levelDefinitions().traps; }
    public static Map<String, PlantSpec> plants() { return levelDefinitions().plants; }
    public static Map<String, BlobSpec> blobs() { return levelDefinitions().blobs; }

    public static FloorSpec floor(String id) { return id == null ? null : floors().get(id); }
    public static RoomSpec room(String id) { return id == null ? null : rooms().get(id); }
    public static TrapSpec trap(String id) { return id == null ? null : traps().get(id); }
    public static PlantSpec plant(String id) { return id == null ? null : plants().get(id); }
    public static BlobSpec blob(String id) { return id == null ? null : blobs().get(id); }

    public static HeroArchetype legacyHero(String id) {
        return id == null ? null : heroDefinitions().legacy.get(id);
    }

    public static EventBus events() {
        Registry r = registry;
        return r == null ? EventBus.EMPTY : r.presentation.events;
    }

    /** Host render hooks from a single presentation revision, or null when no hooks are registered. */
    public static HudOverlay.Hooks hudHooks() {
        Registry r = registry;
        return r == null ? null : r.presentation.hudHooks;
    }

    /** Whether the active registry can construct an item with this grant ID. */
    public static boolean isRegisteredItem(String id) {
        Registry r = registry;
        return r != null && (r.weapons.containsKey(id) || r.presentation.items.containsKey(id)
                || r.presentation.levelDefinitions.plants.containsKey(id));
    }

    public static void fireHeroStart(HeroStart.Grant grant) {
        fireHeroStart(grant, id -> false);
    }

    /** The game bridge also accepts items supplied by portable low-level Lua classes. */
    public static void fireHeroStart(HeroStart.Grant grant, java.util.function.Predicate<String> extraItem) {
        Registry r = current();
        HeroStart.Grant checked = new HeroStart.Grant() {
            private void check(String id) {
                if (!isRegisteredItem(id) && !extraItem.test(id) && !(Names.isQualifiedId(id) && id.startsWith("vanilla:"))) {
                    throw new IllegalArgumentException("Not a registered or vanilla item: " + id);
                }
            }

            @Override public void accept(String id) {
                check(id);
                grant.accept(id);
            }

            @Override public void accept(String id, ItemOptions options) {
                check(id);
                grant.accept(id, Objects.requireNonNull(options, "options"));
            }
        };
        for (HeroStart listener : r.heroStart) listener.onStart(checked);
    }

    public static InputStream open(String qualifiedResource) throws IOException {
        return current().presentation.vfs.open(qualifiedResource);
    }

    public static String text(String qualifiedKey, String language) {
        return current().presentation.vfs.text(qualifiedKey, language);
    }

    static Vfs.Snapshot vfs() {
        Registry r = registry;
        return r == null ? null : r.presentation.vfs;
    }

    static synchronized void replaceResources(String owner, ResourceSource previous, ResourceSource replacement) throws IOException {
        Registry current = current();
        Presentation old = current.presentation;
        current.presentation = new Presentation(old.vfs.withSource(owner, previous, replacement), old.menus, old.events,
                old.items, old.recipes, old.enchantments, old.glyphs, old.loot, old.shop,
                old.heroDefinitions, old.levelDefinitions, old.gameplay, old.hudHooks);
    }

    private static Registry current() {
        Registry r = registry;
        if (r == null) throw new IllegalStateException("Mod registry is not frozen");
        return r;
    }

    private static final class Presentation {
        final Vfs.Snapshot vfs;
        final List<TitleMenuEdit> menus;
        final EventBus events;
        final Map<String, ItemSpec> items;
        final Map<String, RecipeSpec> recipes;
        final Map<String, EnchantmentSpec> enchantments;
        final Map<String, GlyphSpec> glyphs;
        final List<LootRule> loot;
        final List<ShopRule> shop;
        final HeroDefinitions heroDefinitions;
        final LevelDefinitions levelDefinitions;
        final GameplayDefinitions gameplay;
        final HudOverlay.Hooks hudHooks;

        Presentation(Vfs.Snapshot vfs, List<TitleMenuEdit> menus, EventBus events,
                     Map<String, ItemSpec> items, Map<String, RecipeSpec> recipes,
                     Map<String, EnchantmentSpec> enchantments, Map<String, GlyphSpec> glyphs,
                     List<LootRule> loot, List<ShopRule> shop, HeroDefinitions heroDefinitions,
                     LevelDefinitions levelDefinitions, GameplayDefinitions gameplay, HudOverlay.Hooks hudHooks) {
            this.vfs = vfs;
            this.menus = menus;
            this.events = events;
            this.items = items;
            this.recipes = recipes;
            this.enchantments = enchantments;
            this.glyphs = glyphs;
            this.loot = loot;
            this.shop = shop;
            this.heroDefinitions = heroDefinitions;
            this.levelDefinitions = levelDefinitions;
            this.gameplay = gameplay;
            this.hudHooks = hudHooks;
        }
    }

    private static final class Registry {
        final Map<String, WeaponSpec> weapons = new LinkedHashMap<>();
        final List<WeaponSpec> byImage = new ArrayList<>();
        final Collection<WeaponSpec> listedWeapons = Collections.unmodifiableCollection(weapons.values());
        final List<WeightedPool<WeaponSpec>> weaponPools = pools(5);
        final List<WeightedPool<MobSpec>> mobPools = pools(26);
        final List<HeroStart> heroStart = new ArrayList<>();
        SpriteRegistry sprites;
        volatile Presentation presentation;
        HeroArchetype heroArchetype;
    }

    private static <T> List<WeightedPool<T>> pools(int size) {
        List<WeightedPool<T>> result = new ArrayList<>(size);
        for (int i = 0; i < size; i++) result.add(new WeightedPool<>());
        return result;
    }
}
