package dev.spdmaker.api;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/** Registration scope. All IDs registered here belong to the owning mod. */
public final class ModContext {
    final String modId;
    final ResourceSource source;
    final Map<String, WeaponSpec> weapons = new LinkedHashMap<>();
    final Map<String, MobSpec> mobs = new LinkedHashMap<>();
    final Map<String, BuffSpec> buffs = new LinkedHashMap<>();
    final Map<String, Integer> weaponDrops = new LinkedHashMap<>();
    final List<MobSpawn> mobSpawns = new ArrayList<>();
    final Map<String, String> overlays = new LinkedHashMap<>();
    final List<Vfs.MessageFile> messageFiles = new ArrayList<>();
    final List<EventBus.Subscription<?>> listeners = new ArrayList<>();
    HeroArchetype heroArchetype;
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

    public TitleMenuEdit titleMenu() {
        checkOpen();
        return titleMenu;
    }

    /** Registers a weapon with a mod-local PNG (one sprite, not a sprite sheet). */
    public void meleeWeapon(String localId, int tier, String texturePath) {
        checkOpen();
        String key = id(localId);
        if (tier < 1 || tier > 5) throw new IllegalArgumentException("Melee tier must be between 1 and 5: " + key);
        if (!Names.isResourcePath(texturePath) || !texturePath.endsWith(".png")) {
            throw new IllegalArgumentException("Invalid weapon texture path: " + texturePath);
        }
        if (weapons.containsKey(key)) throw new IllegalArgumentException("Duplicate weapon: " + key);
        weapons.put(key, new WeaponSpec(key, modId + ':' + texturePath, tier, -1));
    }

    /** Adds a registered melee weapon to the pool for its tier. Vanilla weight is 100. */
    public void weaponDrop(String localId, int weight) {
        checkOpen();
        String key = id(localId);
        if (weight <= 0 || weaponDrops.containsKey(key)) throw new IllegalArgumentException("Invalid weapon drop: " + key);
        weaponDrops.put(key, weight);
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

    /** The prototype exposes one non-vanilla class slot per instance. */
    public void heroArchetype(String localId, String starterWeaponId) {
        checkOpen();
        String key = id(localId);
        if (heroArchetype != null || !Names.isQualifiedId(starterWeaponId)
                || !starterWeaponId.startsWith(modId + ':')) {
            throw new IllegalArgumentException("Invalid or duplicate archetype: " + key);
        }
        heroArchetype = new HeroArchetype(key, starterWeaponId);
    }

    /** Replaces an exact vanilla asset path with a file from this mod. */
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
