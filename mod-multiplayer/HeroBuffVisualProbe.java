package dev.spdmaker.mp.server;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Barrier;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Levitation;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Light;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.CloakOfShadows;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite.State;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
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
        System.out.println("PASS local HERO buff visuals: repeated deltas, cloak overlap, shield handoff, expiry, reapplication");
    }

    private static List<WorldMirror> capture() throws Exception {
        try (DungeonWorld world = new DungeonWorld(List.of(new DungeonWorld.Seat(1, "Buff visuals", 2)), 1, Wire.Mode.SPLIT)) {
            Authority authority = (Authority) field(DungeonWorld.class, "authority").get(world);
            LevelWorldContext floor = world.currentFloor(1);
            DungeonWorld.Player player = floor.members.get(0);
            List<Consumer<Hero>> changes = List.of(
                    hero -> { Dungeon.level.viewDistance = hero.viewDistance = 2; },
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
                    hero -> hero.HP--,
                    HeroBuffVisualProbe::applyBuffs);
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

        int[] invisibility = {0, 1, 1, 1, 2, 1, 1, 0, 0, 1};
        int[] shields = {0, 6, 6, 8, 8, 4, 4, 0, 0, 6};
        for (int i = 1; i < captures.size(); i++) {
            Wire.Mirror delta = captures.get(i).packet(captures.get(i - 1), i + 1, i);
            Wire.MirrorSegment hero = delta.segments.stream().filter(section -> section.id == WorldMirror.HERO)
                    .findFirst().orElseThrow(() -> new AssertionError("fixture has no HERO replacement"));
            // Exercise the HERO-only path even when lighting also changed the server's FOV.
            frame = apply.invoke(null, frame, new Wire.Mirror(i + 1, i, delta.depth, delta.branch, List.of(hero)));
            update.invoke(mirror, frame, null);
            expectStates(additions, removals, i == 1 || i == 9 ? PERSISTENT : Set.of(),
                    i == 7 ? PERSISTENT : Set.of(), i);
            boolean active = i < 7 || i == 9;
            check(Dungeon.hero.sprite == sprite && Dungeon.hero.invisible == invisibility[i]
                    && Dungeon.hero.flying == active && Dungeon.hero.viewDistance == (active ? Light.DISTANCE : 2)
                    && Dungeon.hero.shielding() == shields[i], "HERO delta " + i + " lost derived buff state");
            check((Dungeon.hero.buff(CloakOfShadows.cloakStealth.class) != null) == (i >= 4 && i <= 6),
                    "HERO delta " + i + " failed to restore or remove the active cloak");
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
