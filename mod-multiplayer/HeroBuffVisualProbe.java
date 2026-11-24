package dev.spdmaker.mp.server;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Barrier;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Levitation;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Light;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Regeneration;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Roots;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.CloakOfShadows;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfFrost;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite.State;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.mp.protocol.MirrorSections;
import dev.spdmaker.mp.protocol.Wire;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Checks the vanilla sprite's pending visual work after each native HERO delta. */
public final class HeroBuffVisualProbe {
    private static final Set<State> PERSISTENT = Set.of(State.ILLUMINATED, State.INVISIBLE,
            State.BURNING, State.LEVITATING, State.SHIELDED);

    private HeroBuffVisualProbe() { }

    public static void run() throws Exception {
        Game previous = Game.instance;
        Camera previousCamera = Camera.main;
        try {
            List<WorldMirror> captures = capture();
            NativePlay.Controller controller = (NativePlay.Controller) Proxy.newProxyInstance(
                    NativePlay.Controller.class.getClassLoader(), new Class<?>[]{NativePlay.Controller.class},
                    (proxy, method, args) -> {
                        if (method.getName().equals("releaseAssets")) return null;
                        throw new AssertionError("unexpected room callback " + method.getName());
                    });
            NativePlay.begin(controller);
            try {
                new Game(null, null);
                Camera.main = new Camera(0, 0, 320, 240, 1f);
                checkMirror(captures);
            } finally {
                NativePlay.beforeSceneCreate(new com.watabou.noosa.Scene());
            }
        } finally {
            Camera.main = previousCamera;
            Game.instance = previous;
        }
        System.out.println("PASS local HERO: motion identity, buff HUD dirtiness, derived state, inventory and FX");
    }

    private static List<WorldMirror> capture() throws Exception {
        try (DungeonWorld world = new DungeonWorld(List.of(new DungeonWorld.Seat(1, "Buff visuals", 2)), 1, Wire.Mode.SPLIT)) {
            Authority authority = (Authority) field(DungeonWorld.class, "authority").get(world);
            LevelWorldContext floor = world.currentFloor(1);
            DungeonWorld.Player player = floor.members.get(0);
            List<Consumer<Hero>> changes = List.of(
                    hero -> {
                        Dungeon.level.viewDistance = hero.viewDistance = 2;
                        hero.buff(Hunger.class).affectHunger(Hunger.STARVING);
                        hero.buff(Hunger.class).id();
                    },
                    HeroBuffVisualProbe::applyBuffs,
                    hero -> hero.HP--,
                    hero -> {
                        hero.HP--;
                        Buff.prolong(hero, Light.class, 30f);
                        hero.buff(Barrier.class).incShield(2);
                    },
                    HeroBuffVisualProbe::toggleCloak,
                    hero -> {
                        Buff.detach(hero, Invisibility.class);
                        Buff.detach(hero, Barrier.class);
                        Buff.affect(hero, Blocking.BlockBuff.class).setShield(4);
                    },
                    hero -> hero.HP--,
                    hero -> {
                        toggleCloak(hero);
                        Buff.detach(hero, Light.class);
                        Buff.detach(hero, Burning.class);
                        Buff.detach(hero, Levitation.class);
                        Buff.detach(hero, Blocking.BlockBuff.class);
                    },
                    hero -> { hero.HP--; hero.exp++; Dungeon.gold++; }, // full restore, no visible buffs
                    hero -> { applyBuffs(hero); new PotionOfFrost().setKnown(); },
                    hero -> Dungeon.quickslot.getItem(1).quantity(12),
                    hero -> Dungeon.quickslot.setSlot(3, Dungeon.quickslot.getItem(1)),
                    hero -> Notes.add(Notes.Landmark.BEACON_LOCATION, 25),
                    hero -> {
                        NativePlay.motionFields(hero, hero.pos, 123.5f);
                        for (int offset : com.watabou.utils.PathFinder.NEIGHBOURS4) {
                            int cell = hero.pos + offset;
                            if (Dungeon.level.passable[cell] && Dungeon.level.heroFOV[cell]) {
                                hero.pos = cell;
                                break;
                            }
                        }
                        hero.resting = true;
                        hero.buff(Hunger.class).affectHunger(-1);
                    },
                    hero -> hero.buff(Light.class).fixTime(1),
                    hero -> hero.buff(Hunger.class).affectHunger(-Hunger.HUNGRY),
                    hero -> hero.buff(Hunger.class).affectHunger(-1),
                    hero -> {
                        Buff.detach(hero, Levitation.class);
                        Buff.affect(hero, Roots.class, 8f);
                        Buff.affect(hero, Paralysis.class, 8f);
                    },
                    hero -> hero.exp++, // replace visible buffs without changing their icons/timers
                    hero -> { Buff.detach(hero, Roots.class); Buff.detach(hero, Paralysis.class); },
                    hero -> hero.HP--);
            WorldMirror[] snapshots = new WorldMirror[changes.size()];
            for (int i = 0; i < changes.size(); i++) {
                try (Authority.Scope entered = authority.enter();
                     Authority.Scope mounted = floor.mount(authority, (Authority.ActorAccess) player.hero, true);
                     Authority.Scope routed = authority.route(player)) {
                    changes.get(i).accept(player.hero);
                }
                snapshots[i] = world.mirror(1);
            }
            return List.of(snapshots);
        }
    }

    private static void applyBuffs(Hero hero) {
        Buff.affect(hero, Light.class, 20f);
        Buff.affect(hero, Invisibility.class, 20f);
        Buff.affect(hero, Levitation.class, 20f);
        Buff.affect(hero, Burning.class).reignite(hero);
        Buff.affect(hero, Barrier.class).setShield(6);
    }

    private static void toggleCloak(Hero hero) {
        CloakOfShadows cloak = hero.belongings.getItem(CloakOfShadows.class);
        check(cloak != null && cloak.isEquipped(hero), "Rogue fixture needs its equipped cloak");
        cloak.execute(hero, CloakOfShadows.AC_STEALTH);
    }

    private static void checkMirror(List<WorldMirror> captures) throws Exception {
        Class<?> frameType = Class.forName("dev.spdmaker.mp.client.MirrorState");
        Class<?> mirrorType = Class.forName("dev.spdmaker.mp.client.NativeMirror");
        var constructor = mirrorType.getDeclaredConstructor();
        var apply = frameType.getDeclaredMethod("apply", frameType, Wire.Mirror.class);
        var install = mirrorType.getDeclaredMethod("install", frameType);
        var update = mirrorType.getDeclaredMethod("update", frameType, NativePlay.SceneAccess.class);
        constructor.setAccessible(true);
        for (var method : List.of(apply, install, update)) method.setAccessible(true);
        Object mirror = constructor.newInstance();
        Object frame = apply.invoke(null, null, captures.get(0).packet(null, 1, 0));
        install.invoke(mirror, frame);
        HeroSprite sprite = new HeroSprite();
        Set<?> additions = (Set<?>) field(CharSprite.class, "stateAdditions").get(sprite);
        Set<?> removals = (Set<?>) field(CharSprite.class, "stateRemovals").get(sprite);
        expectStates(additions, removals, Set.of(), Set.of(), 0);
        // The real widget queues layout; inspect the request without constructing GL icons in this probe.
        BuffIndicator indicator = new BuffIndicator(Dungeon.hero, false);
        Field dirty = field(BuffIndicator.class, "needsRefresh");

        int[] invisibility = {0, 1, 1, 1, 2, 1, 1, 0, 0};
        int[] shields = {0, 6, 6, 8, 8, 4, 4, 0, 0};
        Field[] globals = {field(Potion.class, "handler"), field(Ring.class, "handler"),
                field(Scroll.class, "handler"), field(Notes.class, "records")};
        Object[] baseline = new Object[globals.length];
        for (int j = 0; j < globals.length; j++) baseline[j] = globals[j].get(null);
        for (int i = 1; i < captures.size(); i++) {
            Wire.Mirror delta = captures.get(i).packet(captures.get(i - 1), i + 1, i);
            // Keep floor/entity state fixed even when a hero's lighting also changed authoritative FOV.
            List<Wire.MirrorSegment> self = delta.segments.stream().filter(s -> s.id == MirrorSections.HERO
                    || s.id == MirrorSections.INVENTORY || s.id == MirrorSections.JOURNAL)
                    .collect(java.util.stream.Collectors.toList());
            check(!self.isEmpty(), "fixture has no seat replacement at step " + i);
            frame = apply.invoke(null, frame, new Wire.Mirror(i + 1, i, delta.depth, delta.branch, self));
            if (i == 20) Dungeon.hero.remove(Dungeon.hero.buff(Regeneration.class)); // stale local membership
            Light previousLight = Dungeon.hero.buff(Light.class);
            String previousTimer = previousLight == null ? "" : previousLight.iconTextDisplay();
            Hunger previousHunger = Dungeon.hero.buff(Hunger.class);
            int previousPos = Dungeon.hero.pos;
            var slots = Dungeon.quickslot;
            boolean pendingHud = i == 12;
            dirty.setBoolean(indicator, pendingHud);
            GameScene.updateItemDisplays = i == 3; // Simulate an unrelated, already pending refresh.
            update.invoke(mirror, frame, null);
            boolean retainedBuffs = i == 2 || i == 6 || i >= 10 && i <= 16;
            check((previousHunger == Dungeon.hero.buff(Hunger.class)) == retainedBuffs,
                    "Seat delta " + i + " did not reconcile buff identity");
            if (retainedBuffs) check(previousLight == Dungeon.hero.buff(Light.class), "replaced stable buff button target");
            if (retainedBuffs && i != 10 && i != 11) check(Dungeon.quickslot == slots, "non-inventory delta rebound quickslots");
            if (i == 18) check(previousLight != Dungeon.hero.buff(Light.class), "fixture needs new button targets");
            if (i == 20) check(Dungeon.hero.buff(Regeneration.class) != null, "motion accepted a stale buff baseline");
            boolean changedHud = !retainedBuffs && i != 8 || i == 14 || i == 15;
            check(dirty.getBoolean(indicator) == (changedHud || pendingHud), "HERO delta " + i + " incorrect HUD request");
            if (i == 13) check(Dungeon.hero.pos != previousPos && Dungeon.hero.resting
                    && field(Char.class, "previousPos").getInt(Dungeon.hero) == previousPos
                    && ((Authority.ActorAccess) Dungeon.hero).authorityTime() == 123.5f
                    && previousHunger.hunger() == 1, "incomplete motion or hidden hunger tick");
            if (i == 14) check(!previousTimer.equals(previousLight.iconTextDisplay()), "stale timer on retained buff");
            if (i == 15 || i == 16) check(previousHunger.icon() == BuffIndicator.HUNGER, "stale hunger threshold");
            if (retainedBuffs && i != 10 && i != 11) check(!GameScene.updateItemDisplays, "simple delta repainted inventory");
            if (i == 3 || i >= 8 && i <= 11) check(GameScene.updateItemDisplays,
                    "HERO delta " + i + " lost an item display refresh");
            if (i == 10) check(Dungeon.quickslot.getItem(1).quantity() == 12, "stale slot quantity");
            if (i == 11) check(Dungeon.quickslot.getItem(1) == null && Dungeon.quickslot.getItem(3).quantity() == 12,
                    "stale quickslot binding");
            for (int j = 0; j < globals.length; j++) {
                boolean shouldRestore = i == 9 && j == 0 || i == 12 && j == 3;
                check((globals[j].get(null) != baseline[j]) == shouldRestore, "wrong restore for " + globals[j]);
                if (shouldRestore) baseline[j] = globals[j].get(null);
            }
            expectStates(additions, removals, i == 1 || i == 9 ? PERSISTENT : Set.of(),
                    i == 7 ? PERSISTENT : i == 17 ? Set.of(State.LEVITATING) : Set.of(), i);
            boolean active = i < 7 || i >= 9;
            check(Dungeon.hero.sprite == sprite && Dungeon.hero.invisible == (i < 9 ? invisibility[i] : 1)
                    && Dungeon.hero.flying == (active && i < 17) && Dungeon.hero.viewDistance == (active ? Light.DISTANCE : 2)
                    && Dungeon.hero.shielding() == (i < 9 ? shields[i] : 6), "HERO delta " + i + " lost derived buff state");
            boolean immobilized = i == 17 || i == 18;
            check(Dungeon.hero.paralysed == (immobilized ? 1 : 0) && Dungeon.hero.rooted == immobilized
                            && sprite.paused == immobilized,
                    "HERO delta " + i + " accumulated or retained movement restrictions");
            check((Dungeon.hero.buff(CloakOfShadows.cloakStealth.class) != null) == (i >= 4 && i <= 6),
                    "HERO delta " + i + " failed to restore or remove the active cloak");
        }
        indicator.destroy();
        install.invoke(mirror, frame); // Same records, but a full floor install starts a new baseline.
        for (int j = 0; j < globals.length; j++) {
            check(globals[j].get(null) != baseline[j], "full install retained stale " + globals[j]);
        }
    }

    private static void expectStates(Set<?> additions, Set<?> removals, Set<State> added, Set<State> removed, int frame) {
        for (State state : PERSISTENT) {
            check(additions.contains(state) == added.contains(state) && removals.contains(state) == removed.contains(state),
                    "HERO delta " + frame + " queued incorrect work for " + state + ": " + additions + " / " + removals);
        }
        // A render tick would consume these queues; clear them here without allocating GL resources.
        additions.clear();
        removals.clear();
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
