package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Combo;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.GnollGeomancer;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Blacksmith;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Ghost;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Imp;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Wandmaker;
import com.shatteredpixel.shatteredpixeldungeon.effects.TargetedCell;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.journal.Bestiary;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.Chasm;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.quest.vault.VaultRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.quest.vault.treasure.VaultTreasureRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.secret.SecretRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SpecialRoom;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTileSheet;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.AttackIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.BossHealthBar;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Toolbar;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.noosa.Game;
import com.watabou.utils.PathFinder;
import com.watabou.utils.Random;
import com.watabou.utils.Signal;
import com.watabou.utils.SparseArray;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;

/** Root room state. Only the game loop (or the sole headless owner) may mount it. */
final class AuthorityStatics {
    private static final class Layout {
        static final Field ACTOR_THREAD = field(GameScene.class, "actorThread");
        static final Field FLOOR_THREAD = field(InterlevelScene.class, "thread");
        static final Slot ITEM_USER = new Slot(field(Item.class, "curUser"), null);
        static final Slot ITEM_SOURCE = new Slot(field(Item.class, "curItem"), null);
        static final Slot[] SLOTS = slots();
    }

    private final Object[] room;
    private final Object[] foreground;
    private boolean mounted;

    AuthorityStatics() {
        Slot[] slots = Layout.SLOTS;
        room = new Object[slots.length];
        foreground = new Object[slots.length];
        for (int i = 0; i < slots.length; i++) room[i] = slots[i].fresh();
    }

    static Authority.Scope buffPromptContext(Hero hero) {
        Object user = Layout.ITEM_USER.read();
        Object source = Layout.ITEM_SOURCE.read();
        Layout.ITEM_USER.write(hero);
        Layout.ITEM_SOURCE.write(null);
        return () -> {
            Layout.ITEM_SOURCE.write(source);
            Layout.ITEM_USER.write(user);
        };
    }

    static void checkLane(Thread renderThread) {
        if (Game.instance != null) {
            if (Thread.currentThread() != renderThread
                    || Game.scene() instanceof InterlevelScene && !NativePlay.interlevelActive()) {
                throw new IllegalStateException("Graphical dungeon authority must run between scene operations on the render thread");
            }
        }
        Thread actor = (Thread) get(Layout.ACTOR_THREAD, null);
        if (Actor.processing() || actor != null && actor.isAlive()) {
            throw new IllegalStateException("Cannot mount authority while vanilla's actor thread is alive");
        }
        Thread loader = (Thread) get(Layout.FLOOR_THREAD, null);
        if (loader != null && loader.isAlive()) {
            throw new IllegalStateException("Cannot mount authority while vanilla is loading a floor");
        }
    }

    static void stopSoloActor(Thread renderThread) {
        if (Thread.currentThread() != renderThread || Game.scene() instanceof GameScene
                || Game.scene() instanceof InterlevelScene) {
            throw new IllegalStateException("Only the multiplayer lobby can retire the solo actor thread");
        }
        Thread actor = (Thread) get(Layout.ACTOR_THREAD, null);
        if (actor != null && actor.isAlive()) {
            // Actor.process tests the shutdown flag under this same monitor before waiting.
            synchronized (actor) { GameScene.endActorThread(); }
            try {
                actor.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while stopping the solo actor thread", e);
            }
        }
        checkLane(renderThread);
    }

    void mount() {
        if (mounted) throw new IllegalStateException("Authority state is already mounted");
        Slot[] slots = Layout.SLOTS;
        int done = 0;
        try {
            for (; done < slots.length; done++) {
                Slot slot = slots[done];
                foreground[done] = slot.read();
                slot.write(room[done]);
            }
            mounted = true;
        } catch (RuntimeException | Error failure) {
            restore(done);
            throw failure;
        }
    }

    void unmount() {
        if (!mounted) throw new IllegalStateException("Authority state is not mounted");
        Slot[] slots = Layout.SLOTS;
        try {
            for (int i = 0; i < slots.length; i++) room[i] = slots[i].read();
        } finally {
            restore(slots.length);
            mounted = false;
        }
    }

    private void restore(int count) {
        for (int i = count - 1; i >= 0; i--) {
            Layout.SLOTS[i].write(foreground[i]);
            foreground[i] = null;
        }
    }

    private static Slot[] slots() {
        ArrayList<Slot> result = new ArrayList<>();
        // These are gameplay state owners, not engine services or content registries.
        for (Class<?> owner : new Class<?>[]{Dungeon.class, Actor.class, Notes.class, Statistics.class,
                PathFinder.class, Random.class, Generator.class, SecretRoom.class, SpecialRoom.class,
                Ghost.Quest.class, Wandmaker.Quest.class, Blacksmith.Quest.class, Imp.Quest.class, Chasm.class,
                InterlevelScene.class}) {
            for (Field f : owner.getDeclaredFields()) {
                int flags = f.getModifiers();
                if (owner == SecretRoom.class && f.getName().equals("baseRegionSecrets")) continue;
                if (Modifier.isStatic(flags) && !Modifier.isFinal(flags) && !f.isSynthetic() && !f.getName().contains("$")) {
                    result.add(new Slot(f, null));
                }
            }
        }
        // The shared throw listener is stateless; only its current seat and item are mounted.
        result.add(Layout.ITEM_USER);
        result.add(Layout.ITEM_SOURCE);
        add(result, Char.class, "hitMissIcon");
        add(result, Level.class, "heroMindFov", "modifiableBlocking");
        add(result, Mob.class, "heldAllies");
        add(result, GamesInProgress.class, "selectedClass", "curSlot");
        add(result, Badges.class, "local");
        add(result, Bestiary.class, "skipCountingEncounters");
        add(result, GnollGeomancer.class, "rocksInFlight", "knockedChars");
        add(result, VaultRoom.class, "chances");
        add(result, VaultTreasureRoom.class, "treasuresToSpawn");
        add(result, Potion.class, "handler");
        add(result, Scroll.class, "handler");
        add(result, Ring.class, "handler");
        for (Field field : RoomPrompts.identificationFields()) result.add(new Slot(field, null));
        add(result, TargetedCell.class, "cells");
        add(result, DungeonTileSheet.class, "tileVariance");
        // Several vanilla static GameScene helpers bypass Game.scene(). Mount no UI instance
        // during simulation, including during Dungeon.init and its quickslot reset.
        add(result, GameScene.class, "scene", "cellSelector", "updateItemDisplays", "updateTags", "tagDisappeared", "lastOffset");
        add(result, Toolbar.class, "instance", "swappedQuickslots", "SWAP_INSTANCE");
        add(result, QuickSlotButton.class, "instance", "targetingSlot", "lastTarget", "lastVisible");
        add(result, ActionIndicator.class, "instance", "action");
        add(result, Combo.class, "moveBeingUsed");
        add(result, AttackIndicator.class, "instance", "delay");
        add(result, BuffIndicator.class, "heroInstance", "bossInstance");
        add(result, BossHealthBar.class, "instance", "boss", "bleeding");
        add(result, GLog.class, "update");
        for (Dungeon.LimitedDrops drop : Dungeon.LimitedDrops.values()) {
            result.add(new Slot(field(Dungeon.LimitedDrops.class, "count"), drop));
        }
        for (Generator.Category category : Generator.Category.values()) {
            for (String key : new String[]{"probs", "using2ndProbs", "seed", "dropped"}) {
                result.add(new Slot(field(Generator.Category.class, key), category));
            }
        }
        return result.toArray(new Slot[0]);
    }

    private static void add(ArrayList<Slot> result, Class<?> owner, String... fields) {
        for (String name : fields) result.add(new Slot(field(owner, name), null));
    }

    private static Field field(Class<?> owner, String name) {
        try { return owner.getDeclaredField(name); }
        catch (NoSuchFieldException e) { throw new IllegalStateException("Vanilla state layout changed: " + owner.getName() + "." + name, e); }
    }

    private static Object get(Field f, Object object) {
        try {
            f.setAccessible(true);
            return f.get(object);
        } catch (IllegalAccessException e) { throw new IllegalStateException("Cannot read " + f, e); }
    }

    private static final class Slot {
        final Field field;
        final Object target;

        Slot(Field field, Object target) {
            this.field = field;
            this.target = target;
            field.setAccessible(true);
        }

        Object read() {
            try { return field.get(target); }
            catch (IllegalAccessException e) { throw new IllegalStateException("Cannot read " + field, e); }
        }

        void write(Object value) {
            try { field.set(target, value); }
            catch (IllegalAccessException e) { throw new IllegalStateException("Cannot write " + field, e); }
        }

        Object fresh() {
            Object current = read();
            Class<?> type = field.getType();
            if (type.isPrimitive()) {
                if (field.getName().equals("targetingSlot") || field.getName().equals("hitMissIcon")) return -1;
                if (field.getName().equals("lastVisible")) return QuickSlot.SIZE;
                return java.lang.reflect.Array.get(java.lang.reflect.Array.newInstance(type, 1), 0);
            }
            if (type == QuickSlot.class) return new QuickSlot();
            if (type == Signal.class) return new Signal<>();
            if (type == ArrayList.class) return new ArrayList<>();
            if (type == HashSet.class) return new HashSet<>();
            if (type == HashMap.class) return current instanceof LinkedHashMap ? new LinkedHashMap<>() : new HashMap<>();
            if (type == SparseArray.class) return new SparseArray<>();
            if (type == ArrayDeque.class) {
                ArrayDeque<java.util.Random> generators = new ArrayDeque<>();
                generators.add(new java.util.Random());
                return generators;
            }
            if (type == QuickSlotButton[].class) return new QuickSlotButton[QuickSlot.SIZE];
            // SecretRoom.initForRun fills the existing array instead of replacing it.
            if (field.getDeclaringClass() == SecretRoom.class && field.getName().equals("regionSecretsThisRun")) {
                return new int[((int[]) current).length];
            }
            if (target instanceof Generator.Category && current instanceof float[]) return ((float[]) current).clone();
            return null; // Dungeon.init and level creation install the remaining per-run references.
        }
    }
}
