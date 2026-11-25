package dev.spdmaker.api;

import dev.spdmaker.api.hero.ArmorAbilitySpec;
import dev.spdmaker.api.hero.HeroSpec;
import dev.spdmaker.api.hero.SubclassSpec;
import dev.spdmaker.api.hero.TalentEdit;
import dev.spdmaker.api.hero.TalentSpec;
import dev.spdmaker.api.item.ArmorSpec;
import dev.spdmaker.api.item.ArtifactSpec;
import dev.spdmaker.api.item.CustomItemSpec;
import dev.spdmaker.api.item.EnchantmentSpec;
import dev.spdmaker.api.item.FoodSpec;
import dev.spdmaker.api.item.GlyphSpec;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.api.item.MissileSpec;
import dev.spdmaker.api.item.PotionSpec;
import dev.spdmaker.api.item.RecipeSpec;
import dev.spdmaker.api.item.RingSpec;
import dev.spdmaker.api.item.RunestoneSpec;
import dev.spdmaker.api.item.ScrollSpec;
import dev.spdmaker.api.item.SpellSpec;
import dev.spdmaker.api.item.TrinketSpec;
import dev.spdmaker.api.item.WandSpec;
import dev.spdmaker.api.level.BlobSpec;
import dev.spdmaker.api.level.FloorSpec;
import dev.spdmaker.api.level.PlantSpec;
import dev.spdmaker.api.level.RoomSpec;
import dev.spdmaker.api.level.TrapSpec;
import dev.spdmaker.api.meta.ActiveSkillSpec;
import dev.spdmaker.api.meta.LootRule;
import dev.spdmaker.api.meta.ShopRule;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.Properties;

/** Registration scope. All IDs registered here belong to the owning mod. */
public final class ModContext {
    final String modId;
    final ResourceSource source;
    final Map<String, WeaponSpec> weapons = new LinkedHashMap<>();
    final Map<String, ItemSpec> items = new LinkedHashMap<>();
    final Map<String, RecipeSpec> recipes = new LinkedHashMap<>();
    final Map<String, EnchantmentSpec> enchantments = new LinkedHashMap<>();
    final Map<String, GlyphSpec> glyphs = new LinkedHashMap<>();
    final List<LootRule> lootRules = new ArrayList<>();
    final List<ShopRule> shopRules = new ArrayList<>();
    final Map<String, String> itemImages = new LinkedHashMap<>();
    final Map<SpriteRegistry.IconKind, Map<String, String>> uiIcons = new EnumMap<>(SpriteRegistry.IconKind.class);
    final Map<String, SpriteRegistry.Sheet> spritesheets = new LinkedHashMap<>();
    final Map<String, MobSpec> mobs = new LinkedHashMap<>();
    final Map<String, BuffSpec> buffs = new LinkedHashMap<>();
    final Map<String, NpcSpec> npcs = new LinkedHashMap<>();
    final Map<String, ChallengeSpec> challenges = new LinkedHashMap<>();
    final Map<String, BadgeSpec> badges = new LinkedHashMap<>();
    final Map<String, ActiveSkillSpec> activeSkills = new LinkedHashMap<>();
    final Map<String, List<MobSpec.Loot>> mobLoot = new LinkedHashMap<>();
    final Map<String, Integer> weaponDrops = new LinkedHashMap<>();
    final List<MobSpawn> mobSpawns = new ArrayList<>();
    final Map<String, String> overlays = new LinkedHashMap<>();
    final List<Vfs.MessageFile> messageFiles = new ArrayList<>();
    final List<EventBus.Subscription<?>> listeners = new ArrayList<>();
    final Map<String, HudOverlay> hudOverlays = new LinkedHashMap<>();
    HeroArchetype heroArchetype;
    final Map<String, HeroSpec> heroes = new LinkedHashMap<>();
    final Map<String, TalentSpec> talents = new LinkedHashMap<>();
    final Map<String, SubclassSpec> subclasses = new LinkedHashMap<>();
    final Map<String, ArmorAbilitySpec> armorAbilities = new LinkedHashMap<>();
    final List<TalentEdit> talentEdits = new ArrayList<>();
    final Map<String, FloorSpec> floors = new LinkedHashMap<>();
    final Map<String, RoomSpec> rooms = new LinkedHashMap<>();
    final Map<String, TrapSpec> traps = new LinkedHashMap<>();
    final Map<String, PlantSpec> plants = new LinkedHashMap<>();
    final Map<String, BlobSpec> blobs = new LinkedHashMap<>();
    final Map<String, Map<String, String>> messages = new LinkedHashMap<>();
    final List<HeroStart> heroStart = new ArrayList<>();
    final TitleMenuEdit titleMenu;
    private final Thread owner = Thread.currentThread();
    private boolean closed;

    ModContext(String modId, ResourceSource source) {
        this.modId = modId;
        this.source = source;
        this.titleMenu = new TitleMenuEdit(modId, this::checkOpen);
    }

    public String id(String localId) {
        if (!Names.isContentKey(localId)) throw new IllegalArgumentException("Invalid content id: " + localId);
        return modId + ':' + localId;
    }

    /** The mod's package resources, available during registration and from its callbacks. */
    public ResourceSource resources() { return source; }

    public TitleMenuEdit titleMenu() {
        checkOpen();
        return titleMenu;
    }

    /** Registers a client-only overlay in this mod's namespace. */
    public void hudOverlay(String localId, HudOverlay overlay) {
        declare(hudOverlays, localId, overlay);
    }

    /** Registers a weapon with a mod-local PNG (one sprite, not a sprite sheet). */
    public void meleeWeapon(String localId, int tier, String texturePath) {
        checkOpen();
        String key = id(localId);
        if (tier < 1 || tier > 5) throw new IllegalArgumentException("Melee tier must be between 1 and 5: " + key);
        if (!Names.isResourcePath(texturePath) || !texturePath.endsWith(".png")) {
            throw new IllegalArgumentException("Invalid weapon texture path: " + texturePath);
        }
        if (weapons.containsKey(key) || items.containsKey(key) || plants.containsKey(key)) {
            throw new IllegalArgumentException("Duplicate item: " + key);
        }
        if (itemImages.containsKey(key)) throw new IllegalArgumentException("Duplicate item image: " + key);
        weapons.put(key, new WeaponSpec(key, modId + ':' + texturePath, tier, -1));
    }

    public void meleeWeapon(String localId, dev.spdmaker.api.item.WeaponSpec spec) {
        registerItem(localId, ItemSpec.Kind.WEAPON, spec);
    }

    public void meleeWeapon(String localId, Consumer<dev.spdmaker.api.item.WeaponSpec.Builder> configure) {
        dev.spdmaker.api.item.WeaponSpec.Builder builder = new dev.spdmaker.api.item.WeaponSpec.Builder();
        configure.accept(builder);
        meleeWeapon(localId, builder.build());
    }

    public void missileWeapon(String localId, MissileSpec spec) {
        registerItem(localId, ItemSpec.Kind.MISSILE, spec);
    }

    public void missileWeapon(String localId, Consumer<MissileSpec.Builder> configure) {
        MissileSpec.Builder builder = new MissileSpec.Builder();
        configure.accept(builder);
        missileWeapon(localId, builder.build());
    }

    public void armor(String localId, ArmorSpec spec) {
        registerItem(localId, ItemSpec.Kind.ARMOR, spec);
    }

    public void armor(String localId, Consumer<ArmorSpec.Builder> configure) {
        ArmorSpec.Builder builder = new ArmorSpec.Builder();
        configure.accept(builder);
        armor(localId, builder.build());
    }

    public void potion(String localId, PotionSpec spec) {
        registerItem(localId, ItemSpec.Kind.POTION, spec);
    }

    public void potion(String localId, Consumer<PotionSpec.Builder> configure) {
        PotionSpec.Builder builder = new PotionSpec.Builder();
        configure.accept(builder);
        potion(localId, builder.build());
    }

    public void scroll(String localId, ScrollSpec spec) {
        registerItem(localId, ItemSpec.Kind.SCROLL, spec);
    }

    public void scroll(String localId, Consumer<ScrollSpec.Builder> configure) {
        ScrollSpec.Builder builder = new ScrollSpec.Builder();
        configure.accept(builder);
        scroll(localId, builder.build());
    }

    public void artifact(String localId, ArtifactSpec spec) {
        registerItem(localId, ItemSpec.Kind.ARTIFACT, spec);
    }

    public void artifact(String localId, Consumer<ArtifactSpec.Builder> configure) {
        ArtifactSpec.Builder builder = new ArtifactSpec.Builder();
        configure.accept(builder);
        artifact(localId, builder.build());
    }

    public void wand(String localId, WandSpec spec) {
        registerItem(localId, ItemSpec.Kind.WAND, spec);
    }

    public void wand(String localId, Consumer<WandSpec.Builder> configure) {
        WandSpec.Builder builder = new WandSpec.Builder();
        configure.accept(builder);
        wand(localId, builder.build());
    }

    public void ring(String localId, RingSpec spec) {
        registerItem(localId, ItemSpec.Kind.RING, spec);
    }

    public void ring(String localId, Consumer<RingSpec.Builder> configure) {
        RingSpec.Builder builder = new RingSpec.Builder();
        configure.accept(builder);
        ring(localId, builder.build());
    }

    public void food(String localId, FoodSpec spec) {
        registerItem(localId, ItemSpec.Kind.FOOD, spec);
    }

    public void food(String localId, Consumer<FoodSpec.Builder> configure) {
        FoodSpec.Builder builder = new FoodSpec.Builder();
        configure.accept(builder);
        food(localId, builder.build());
    }

    public void runestone(String localId, RunestoneSpec spec) {
        registerItem(localId, ItemSpec.Kind.RUNESTONE, spec);
    }

    public void runestone(String localId, Consumer<RunestoneSpec.Builder> configure) {
        RunestoneSpec.Builder builder = new RunestoneSpec.Builder();
        configure.accept(builder);
        runestone(localId, builder.build());
    }

    public void spell(String localId, SpellSpec spec) {
        registerItem(localId, ItemSpec.Kind.SPELL, spec);
    }

    public void spell(String localId, Consumer<SpellSpec.Builder> configure) {
        SpellSpec.Builder builder = new SpellSpec.Builder();
        configure.accept(builder);
        spell(localId, builder.build());
    }

    public void trinket(String localId, TrinketSpec spec) {
        registerItem(localId, ItemSpec.Kind.TRINKET, spec);
    }

    public void trinket(String localId, Consumer<TrinketSpec.Builder> configure) {
        TrinketSpec.Builder builder = new TrinketSpec.Builder();
        configure.accept(builder);
        trinket(localId, builder.build());
    }

    public void item(String localId, CustomItemSpec spec) {
        registerItem(localId, ItemSpec.Kind.ITEM, spec);
    }

    public void item(String localId, Consumer<CustomItemSpec.Builder> configure) {
        CustomItemSpec.Builder builder = new CustomItemSpec.Builder();
        configure.accept(builder);
        item(localId, builder.build());
    }

    private void registerItem(String localId, ItemSpec.Kind kind, ItemSpec spec) {
        checkOpen();
        String key = id(localId);
        if (spec.kind != kind || weapons.containsKey(key) || items.containsKey(key) || plants.containsKey(key)
                || spec.texture != null && itemImages.containsKey(key)) {
            throw new IllegalArgumentException("Invalid or duplicate item: " + key);
        }
        if (kind == ItemSpec.Kind.WEAPON) {
            dev.spdmaker.api.item.WeaponSpec weapon = (dev.spdmaker.api.item.WeaponSpec) spec;
            weapons.put(key, new WeaponSpec(key, spec.texture == null ? null
                    : SpriteRegistry.qualifyPng(modId, spec.texture), weapon.tier, -1));
        } else if (spec.texture != null) {
            itemImages.put(key, SpriteRegistry.qualifyPng(modId, spec.texture));
        }
        items.put(key, spec);
    }

    public void recipe(String localId, RecipeSpec spec) {
        checkOpen();
        SpriteRegistry.add(recipes, id(localId), Objects.requireNonNull(spec, "spec"));
    }

    public void recipe(String localId, Consumer<RecipeSpec.Builder> configure) {
        RecipeSpec.Builder builder = new RecipeSpec.Builder();
        configure.accept(builder);
        recipe(localId, builder.build());
    }

    public void enchantment(String localId, EnchantmentSpec spec) {
        checkOpen();
        SpriteRegistry.add(enchantments, id(localId), Objects.requireNonNull(spec, "spec"));
    }

    public void enchantment(String localId, Consumer<EnchantmentSpec.Builder> configure) {
        EnchantmentSpec.Builder builder = new EnchantmentSpec.Builder();
        configure.accept(builder);
        enchantment(localId, builder.build());
    }

    public void glyph(String localId, GlyphSpec spec) {
        checkOpen();
        SpriteRegistry.add(glyphs, id(localId), Objects.requireNonNull(spec, "spec"));
    }

    public void glyph(String localId, Consumer<GlyphSpec.Builder> configure) {
        GlyphSpec.Builder builder = new GlyphSpec.Builder();
        configure.accept(builder);
        glyph(localId, builder.build());
    }

    public void addLoot(String poolCategory, String itemId, int weight) {
        checkOpen();
        lootRules.add(new LootRule(poolCategory, qualified(itemId), weight));
    }

    public void addShopItem(int chapter, String itemId, float chance, int price) {
        checkOpen();
        shopRules.add(new ShopRule(chapter, qualified(itemId), chance, price));
    }

    private String qualified(String itemId) {
        return Names.isQualifiedId(itemId) ? itemId : id(itemId);
    }

    /** Registers a whole PNG for a custom item. Melee weapons already register their own image. */
    public void itemImage(String localId, String texturePath) {
        checkOpen();
        String key = id(localId);
        if (weapons.containsKey(key)) throw new IllegalArgumentException("Duplicate item image: " + key);
        SpriteRegistry.add(itemImages, key, SpriteRegistry.qualifyPng(modId, texturePath));
    }

    /** Registers a mod-local PNG for one UI icon domain. The same ID may be used in other domains. */
    public void uiIcon(SpriteRegistry.IconKind kind, String localId, String texturePath) {
        checkOpen();
        String key = id(localId);
        String texture = SpriteRegistry.qualifyPng(modId, texturePath);
        SpriteRegistry.add(uiIcons.computeIfAbsent(kind, ignored -> new LinkedHashMap<>()), key, texture);
    }

    /** Registers animation metadata or a static PNG under a mod-local visual ID. */
    public void spritesheet(String localId, SpriteRegistry.Sheet sheet) {
        checkOpen();
        SpriteRegistry.add(spritesheets, id(localId), sheet.qualify(modId));
    }

    /** Adds a registered melee weapon to the pool for its tier. Vanilla weight is 100. */
    public void weaponDrop(String localId, int weight) {
        checkOpen();
        String key = id(localId);
        if (weight <= 0 || weaponDrops.containsKey(key)) throw new IllegalArgumentException("Invalid weapon drop: " + key);
        weaponDrops.put(key, weight);
    }

    public void mob(String localId, MobSpec spec) {
        declare(mobs, localId, Objects.requireNonNull(spec).withId(id(localId)));
    }

    public void mob(String localId, int health, int accuracy, int defense, int minDamage, int maxDamage) {
        checkOpen();
        String key = id(localId);
        if (health < 1 || accuracy < 1 || defense < 0 || minDamage < 0 || maxDamage < minDamage
                || maxDamage > 1000 || mobs.containsKey(key)) {
            throw new IllegalArgumentException("Invalid mob stats or duplicate mob: " + key);
        }
        mobs.put(key, new MobSpec(key, health, accuracy, defense, minDamage, maxDamage));
    }

    /** Adds an independent loot roll to a registered or vanilla mob. */
    public void addMobLoot(String mobId, String itemId, float chance) {
        checkOpen();
        if (!Names.isQualifiedId(mobId)) throw new IllegalArgumentException("Invalid mob ID: " + mobId);
        MobSpec.Loot rule = new MobSpec.Loot(itemId, chance);
        mobLoot.computeIfAbsent(mobId, key -> new ArrayList<>()).add(rule);
    }

    /** Adds a registered enemy to the normal level spawn pool at inclusive depths 1–26. */
    public void mobSpawn(String localId, int firstDepth, int lastDepth, int weight) {
        checkOpen();
        String key = id(localId);
        if (firstDepth < 1 || lastDepth > 26 || firstDepth > lastDepth || weight <= 0) {
            throw new IllegalArgumentException("Invalid mob spawn: " + key);
        }
        mobSpawns.add(new MobSpawn(key, firstDepth, lastDepth, weight));
    }

    public void buff(String localId, float duration, int meleeProtection) {
        checkOpen();
        String key = id(localId);
        if (!(duration > 0) || Float.isInfinite(duration) || meleeProtection < 0 || buffs.containsKey(key)) {
            throw new IllegalArgumentException("Invalid buff stats or duplicate buff: " + key);
        }
        buffs.put(key, new BuffSpec(key, duration, meleeProtection));
    }

    public void buff(String localId, BuffSpec spec) {
        declare(buffs, localId, Objects.requireNonNull(spec).withId(id(localId)));
    }

    public void npc(String localId, NpcSpec spec) { declare(npcs, localId, spec); }
    public void challenge(String localId, ChallengeSpec spec) { declare(challenges, localId, spec); }
    public void badge(String localId, BadgeSpec spec) { declare(badges, localId, spec); }
    public void activeSkill(String localId, ActiveSkillSpec spec) { declare(activeSkills, localId, spec); }

    /** Registers a Warrior-derived class using the original starter weapon contract. */
    public void heroArchetype(String localId, String starterWeaponId) {
        checkOpen();
        String key = id(localId);
        if (heroArchetype != null || !Names.isQualifiedId(starterWeaponId)
                || !starterWeaponId.startsWith(modId + ':')) {
            throw new IllegalArgumentException("Invalid or duplicate archetype: " + key);
        }
        heroArchetype = new HeroArchetype(key, starterWeaponId);
    }

    public void hero(String localId, HeroSpec spec) { declare(heroes, localId, spec); }
    public void talent(String localId, TalentSpec spec) { declare(talents, localId, spec); }
    public void subclass(String localId, SubclassSpec spec) { declare(subclasses, localId, spec); }
    public void armorAbility(String localId, ArmorAbilitySpec spec) { declare(armorAbilities, localId, spec); }

    public void hero(String localId, Consumer<HeroSpec.Builder> configure) {
        HeroSpec.Builder builder = new HeroSpec.Builder(); configure.accept(builder); hero(localId, builder.build());
    }
    public void talent(String localId, Consumer<TalentSpec.Builder> configure) {
        TalentSpec.Builder builder = new TalentSpec.Builder(); configure.accept(builder); talent(localId, builder.build());
    }
    public void subclass(String localId, Consumer<SubclassSpec.Builder> configure) {
        SubclassSpec.Builder builder = new SubclassSpec.Builder(); configure.accept(builder); subclass(localId, builder.build());
    }
    public void armorAbility(String localId, Consumer<ArmorAbilitySpec.Builder> configure) {
        ArmorAbilitySpec.Builder builder = new ArmorAbilitySpec.Builder(); configure.accept(builder); armorAbility(localId, builder.build());
    }

    public void floor(String localId, FloorSpec spec) { declare(floors, localId, spec); }
    public void room(String localId, RoomSpec spec) { declare(rooms, localId, spec); }
    public void trap(String localId, TrapSpec spec) { declare(traps, localId, spec); }
    public void plant(String localId, PlantSpec spec) {
        String key = id(localId);
        if (weapons.containsKey(key) || items.containsKey(key) || itemImages.containsKey(key)) {
            throw new IllegalArgumentException("Duplicate item: " + key);
        }
        String texture = spec.seedTexture == null ? null : SpriteRegistry.qualifyPng(modId, spec.seedTexture);
        declare(plants, localId, spec);
        if (texture != null) itemImages.put(key, texture);
    }
    public void blob(String localId, BlobSpec spec) { declare(blobs, localId, spec); }

    public void floor(String localId, Consumer<FloorSpec.Builder> configure) {
        FloorSpec.Builder builder = new FloorSpec.Builder(); configure.accept(builder); floor(localId, builder.build());
    }
    public void room(String localId, Consumer<RoomSpec.Builder> configure) {
        RoomSpec.Builder builder = new RoomSpec.Builder(); configure.accept(builder); room(localId, builder.build());
    }
    public void trap(String localId, Consumer<TrapSpec.Builder> configure) {
        TrapSpec.Builder builder = new TrapSpec.Builder(); configure.accept(builder); trap(localId, builder.build());
    }
    public void plant(String localId, Consumer<PlantSpec.Builder> configure) {
        PlantSpec.Builder builder = new PlantSpec.Builder(); configure.accept(builder); plant(localId, builder.build());
    }
    public void blob(String localId, Consumer<BlobSpec.Builder> configure) {
        BlobSpec.Builder builder = new BlobSpec.Builder(); configure.accept(builder); blob(localId, builder.build());
    }

    public void injectTalent(String heroId, int tier, String talentId) {
        checkOpen();
        talentEdits.add(new TalentEdit(heroId, tier, null, talentId));
    }

    public void replaceTalent(String heroId, String replacedId, String talentId) {
        checkOpen();
        talentEdits.add(new TalentEdit(heroId, 0, Objects.requireNonNull(replacedId), talentId));
    }

    private <T> void declare(Map<String, T> entries, String localId, T spec) {
        checkOpen();
        String key = id(localId);
        if (entries.putIfAbsent(key, Objects.requireNonNull(spec)) != null) {
            throw new IllegalArgumentException("Duplicate declaration: " + key);
        }
    }

    public void overlay(String vanillaPath, String modPath) {
        checkOpen();
        Vfs.validateOverlay(vanillaPath, modPath);
        overlays.put(vanillaPath, modPath);
    }

    /** Loads UTF-8 translations from the mod archive. Untranslated keys fall back to English. */
    public void messages(String language, String relativePath) {
        checkOpen();
        if (language == null || language.isEmpty() || !Names.isResourcePath(relativePath)) {
            throw new IllegalArgumentException("Invalid translation source: " + relativePath);
        }
        Properties props = new Properties();
        try (Reader in = new InputStreamReader(source.open(relativePath), StandardCharsets.UTF_8)) {
            props.load(in);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot load " + modId + ':' + relativePath, e);
        }
        String tag = language.toLowerCase(Locale.ROOT).replace('-', '_');
        Map<String, String> map = messages.get(tag);
        if (map == null) {
            map = new LinkedHashMap<>();
            messages.put(tag, map);
        }
        for (String key : props.stringPropertyNames()) map.put(id(key), props.getProperty(key));
        messageFiles.add(new Vfs.MessageFile(tag, relativePath));
    }

    /** Higher priority runs first; ties retain mod-ID and registration order. */
    public <E extends Events.Event> void on(Class<E> type, int priority, EventBus.Listener<? super E> listener) {
        checkOpen();
        listeners.add(new EventBus.Subscription<>(type, priority, listener));
    }

    public void onHeroStart(HeroStart listener) {
        checkOpen();
        heroStart.add(Objects.requireNonNull(listener));
    }

    private void checkOpen() {
        if (Thread.currentThread() != owner || closed) throw new IllegalStateException("Not registering " + modId);
    }

    void close() {
        closed = true;
    }

    static final class MobSpawn {
        final String id;
        final int firstDepth;
        final int lastDepth;
        final int weight;

        MobSpawn(String id, int firstDepth, int lastDepth, int weight) {
            this.id = id;
            this.firstDepth = firstDepth;
            this.lastDepth = lastDepth;
            this.weight = weight;
        }
    }
}
