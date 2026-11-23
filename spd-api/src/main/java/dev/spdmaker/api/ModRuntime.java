package dev.spdmaker.api;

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
    public static final int FIRST_MOD_IMAGE = 10000;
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
        List<EventBus.Subscription<?>> listeners = new ArrayList<>();
        List<TitleMenuEdit> menus = new ArrayList<>();
        for (ModContext mod : contexts.values()) {
            menus.add(mod.titleMenu);
            assets.addMod(mod.modId, mod.source, mod.overlays, mod.messageFiles, mod.messages);
            for (WeaponSpec spec : mod.weapons.values()) {
                WeaponSpec assigned = new WeaponSpec(spec.id, spec.texture, spec.tier, FIRST_MOD_IMAGE + next.byImage.size());
                next.weapons.put(assigned.id, assigned);
                next.byImage.add(assigned);
            }
            next.mobs.putAll(mod.mobs);
            next.buffs.putAll(mod.buffs);
            for (Map.Entry<String, Integer> drop : mod.weaponDrops.entrySet()) {
                WeaponSpec item = next.weapons.get(drop.getKey());
                if (item == null) throw new IllegalStateException("Unregistered weapon in pool: " + drop.getKey());
                next.weaponPools.get(item.tier - 1).add(item, drop.getValue());
            }
            for (ModContext.MobSpawn spawn : mod.mobSpawns) {
                MobSpec mob = next.mobs.get(spawn.id);
                if (mob == null) throw new IllegalStateException("Unregistered mob in pool: " + spawn.id);
                for (int depth = spawn.firstDepth; depth <= spawn.lastDepth; depth++) {
                    next.mobPools.get(depth - 1).add(mob, spawn.weight);
                }
            }
            if (mod.heroArchetype != null) {
                if (next.heroArchetype != null) throw new IllegalStateException("Only one registered hero class is supported per instance");
                if (!mod.weapons.containsKey(mod.heroArchetype.starterWeaponId())) {
                    throw new IllegalStateException("Unregistered starter weapon: " + mod.heroArchetype.starterWeaponId());
                }
                next.heroArchetype = mod.heroArchetype;
            }
            listeners.addAll(mod.listeners);
            next.heroStart.addAll(mod.heroStart);
        }
        next.vfs = assets.build();
        next.events = new EventBus(listeners);
        next.menus = Collections.unmodifiableList(menus);
        return next;
    }

    static List<TitleMenuEdit> titleMenus() {
        Registry r = registry;
        return r == null ? Collections.emptyList() : r.menus;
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

    /** Replace resources and title callbacks without rebuilding the gameplay registries. */
    public static synchronized void replacePresentation(String owner, ResourceSource previous, ModContext replacement) throws IOException {
        Registry r = current();
        ModContext old = active.get(owner);
        if (old == null || old.source != previous || !owner.equals(replacement.modId)) throw new IOException("Mod revision is no longer active: " + owner);
        Vfs.Snapshot assets = r.vfs.withSource(owner, previous, replacement.source);
        active.put(owner, replacement);
        List<TitleMenuEdit> menus = new ArrayList<>(active.size());
        for (ModContext context : active.values()) menus.add(context.titleMenu);
        r.vfs = assets;
        r.menus = Collections.unmodifiableList(menus);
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

    public static MobSpec mob(String qualifiedId) {
        return current().mobs.get(qualifiedId);
    }

    public static Collection<MobSpec> mobs() {
        return current().listedMobs;
    }

    public static BuffSpec buff(String qualifiedId) {
        return current().buffs.get(qualifiedId);
    }

    public static boolean hasBuffs() {
        Registry r = registry;
        return r != null && !r.buffs.isEmpty();
    }

    public static WeaponSpec rollWeapon(int tier, Roll random) {
        return tier < 1 || tier > 5 ? null : current().weaponPools.get(tier - 1).choose(random);
    }

    public static MobSpec rollMob(int depth, Roll random) {
        return depth < 1 || depth > 26 ? null : current().mobPools.get(depth - 1).choose(random);
    }

    @FunctionalInterface
    public interface Roll {
        int nextInt(int bound);
    }

    public static HeroArchetype heroArchetype() {
        Registry r = registry;
        return r == null ? null : r.heroArchetype;
    }

    public static EventBus events() {
        Registry r = registry;
        return r == null ? EventBus.EMPTY : r.events;
    }

    public static void fireHeroStart(HeroStart.Grant grant) {
        Registry r = current();
        HeroStart.Grant checked = id -> {
            if (!r.weapons.containsKey(id)) throw new IllegalArgumentException("Not a registered weapon: " + id);
            grant.accept(id);
        };
        for (HeroStart listener : r.heroStart) listener.onStart(checked);
    }

    public static InputStream open(String qualifiedResource) throws IOException {
        return current().vfs.open(qualifiedResource);
    }

    public static String text(String qualifiedKey, String language) {
        return current().vfs.text(qualifiedKey, language);
    }

    static Vfs.Snapshot vfs() {
        Registry r = registry;
        return r == null ? null : r.vfs;
    }

    static synchronized void replaceResources(String owner, ResourceSource previous, ResourceSource replacement) throws IOException {
        Registry current = current();
        current.vfs = current.vfs.withSource(owner, previous, replacement);
    }

    private static Registry current() {
        Registry r = registry;
        if (r == null) throw new IllegalStateException("Mod registry is not frozen");
        return r;
    }

    private static final class Registry {
        final Map<String, WeaponSpec> weapons = new LinkedHashMap<>();
        final List<WeaponSpec> byImage = new ArrayList<>();
        final Collection<WeaponSpec> listedWeapons = Collections.unmodifiableList(byImage);
        final Map<String, MobSpec> mobs = new LinkedHashMap<>();
        final Collection<MobSpec> listedMobs = Collections.unmodifiableCollection(mobs.values());
        final Map<String, BuffSpec> buffs = new LinkedHashMap<>();
        final List<WeightedPool<WeaponSpec>> weaponPools = pools(5);
        final List<WeightedPool<MobSpec>> mobPools = pools(26);
        final List<HeroStart> heroStart = new ArrayList<>();
        volatile Vfs.Snapshot vfs;
        volatile List<TitleMenuEdit> menus;
        EventBus events;
        HeroArchetype heroArchetype;
    }

    private static <T> List<WeightedPool<T>> pools(int size) {
        List<WeightedPool<T>> result = new ArrayList<>(size);
        for (int i = 0; i < size; i++) result.add(new WeightedPool<>());
        return result;
    }
}
