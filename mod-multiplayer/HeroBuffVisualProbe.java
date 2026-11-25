package dev.spdmaker.mp.server;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Barrier;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Bleeding;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Levitation;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Light;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Momentum;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Poison;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Regeneration;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Roots;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.CloakOfShadows;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HornOfPlenty;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.MagicalHolster;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfFrost;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfFrost;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfMagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Dagger;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite.State;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.utils.Bundle;
import com.watabou.utils.PathFinder;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.mp.protocol.MirrorSections;
import dev.spdmaker.mp.protocol.Wire;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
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
            List<ChargeCapture> chargeTicks = captureChargeTicks();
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
                checkChargeTicks(chargeTicks);
            } finally {
                NativePlay.beforeSceneCreate(new com.watabou.noosa.Scene());
            }
        } finally {
            Camera.main = previousCamera;
            Game.instance = previous;
        }
        System.out.println("PASS local HERO: motion identity, buff HUD dirtiness, derived state, charge ticks, inventory and FX");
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

    @FunctionalInterface
    private interface ChargeStep { void run(Hero hero) throws Exception; }

    private static final class ChargeCapture {
        final WorldMirror mirror;
        final List<Object> state;

        ChargeCapture(WorldMirror mirror, List<Object> state) {
            this.mirror = mirror;
            this.state = state;
        }
    }

    private static final class ChargeView {
        final Hero hero;
        final MagesStaff staff;
        final Wand wand, imbued;
        final MagicalHolster holster;
        final CloakOfShadows cloak;
        final HornOfPlenty horn;
        final DriedRose rose;
        final Poison poison;
        final Burning burning;
        final Momentum momentum;
        final Bleeding bleeding;

        ChargeView(Hero hero) throws ReflectiveOperationException {
            this.hero = hero;
            staff = (MagesStaff) hero.belongings.weapon;
            imbued = (Wand) field(MagesStaff.class, "wand").get(staff);
            wand = hero.belongings.getItem(WandOfFrost.class);
            holster = hero.belongings.getItem(MagicalHolster.class);
            cloak = hero.belongings.getItem(CloakOfShadows.class);
            horn = hero.belongings.getItem(HornOfPlenty.class);
            rose = hero.belongings.getItem(DriedRose.class);
            poison = hero.buff(Poison.class);
            burning = hero.buff(Burning.class);
            momentum = hero.buff(Momentum.class);
            bleeding = hero.buff(Bleeding.class);
        }

        List<Object> scalars() throws ReflectiveOperationException {
            return List.of(hero.pos, field(Char.class, "previousPos").getInt(hero), hero.HP,
                    ((Authority.ActorAccess) hero).authorityTime(), hero.incomingDOT(),
                    bundled(poison), bundled(burning), bundled(momentum), bundled(bleeding),
                    imbued.curCharges, imbued.maxCharges, imbued.partialCharge, imbued.curChargeKnown, staff.status(),
                    wand.curCharges, wand.maxCharges, wand.partialCharge, wand.curChargeKnown, wand.status(),
                    field(Artifact.class, "charge").getInt(cloak), field(Artifact.class, "partialCharge").getFloat(cloak),
                    cloak.status(), horn.image(), field(Artifact.class, "charge").getInt(horn),
                    field(Artifact.class, "charge").getInt(rose));
        }
    }

    private static String bundled(Buff buff) {
        Bundle bundle = new Bundle();
        buff.storeInBundle(bundle);
        return bundle.toString();
    }

    private static List<ChargeCapture> captureChargeTicks() throws Exception {
        List<ChargeStep> steps = List.of(
                hero -> {
                    MagesStaff staff = new MagesStaff(new WandOfMagicMissile());
                    hero.belongings.weapon = staff;
                    staff.activate(hero);
                    WandOfFrost wand = new WandOfFrost();
                    wand.levelKnown = wand.cursedKnown = true; // But current charges are not known yet.
                    wand.curCharges = 0;
                    MagicalHolster holster = new MagicalHolster();
                    hero.belongings.backpack.items.add(holster);
                    holster.items.add(wand);
                    hero.belongings.backpack.items.add(new HornOfPlenty());
                    DriedRose rose = new DriedRose();
                    rose.identify();
                    field(DriedRose.class, "weapon").set(rose, new Dagger());
                    field(Artifact.class, "charge").setInt(rose, 0);
                    hero.belongings.backpack.items.add(rose);
                    CloakOfShadows cloak = hero.belongings.getItem(CloakOfShadows.class);
                    cloak.identify();
                    hero.talents.get(2).put(Talent.LIGHT_CLOAK, 3);
                    ((Wand) field(MagesStaff.class, "wand").get(staff)).curCharges = 0;
                    field(Artifact.class, "charge").setInt(cloak, 0);
                    Dungeon.quickslot.setSlot(0, staff);
                    Dungeon.quickslot.setSlot(1, wand);
                    Dungeon.quickslot.setSlot(2, cloak);
                    Buff.affect(hero, Levitation.class, 20f).id();
                    Buff.affect(hero, Poison.class).set(7f);
                    Buff.affect(hero, Burning.class).reignite(hero);
                    field(Burning.class, "nextHit").setInt(hero.buff(Burning.class), 1);
                    Buff.affect(hero, Bleeding.class).extend(3f);
                    Momentum momentum = Buff.affect(hero, Momentum.class);
                    for (int i = 0; i < 4; i++) momentum.gainStack();
                    for (Buff buff : hero.buffs()) buff.id();
                },
                hero -> {
                    ChargeView gear = new ChargeView(hero);
                    gear.imbued.gainCharge(.25f, false);
                    gear.wand.gainCharge(.25f, false);
                    gear.cloak.charge(hero, 1);
                },
                hero -> new ChargeView(hero).wand.gainCharge(1, false), // A whole but still hidden charge.
                hero -> {
                    ChargeView gear = new ChargeView(hero);
                    gear.imbued.gainCharge(1, false);
                    gear.wand.curChargeKnown = true;
                    gear.cloak.charge(hero, 4);
                },
                hero -> {
                    int from = hero.pos;
                    for (int offset : PathFinder.NEIGHBOURS4) {
                        int cell = from + offset;
                        if (Dungeon.level.passable[cell] && Dungeon.level.heroFOV[cell]) {
                            NativePlay.motionFields(hero, from, 124.5f);
                            hero.pos = cell;
                            break;
                        }
                    }
                    check(hero.pos != from, "moving charge fixture needs a visible neighbor");
                    ChargeView gear = new ChargeView(hero);
                    gear.imbued.gainCharge(.25f, false);
                    gear.cloak.charge(hero, 1);
                    gear.poison.act();
                    gear.burning.act();
                    gear.bleeding.act();
                    gear.momentum.gainStack();
                    gear.momentum.act();
                },
                hero -> hero.buff(Momentum.class).doAction(),
                hero -> {
                    toggleCloak(hero);
                    CloakOfShadows cloak = hero.belongings.getItem(CloakOfShadows.class);
                    check(cloak.doUnequip(hero, true, false) && !cloak.isEquipped(hero)
                            && hero.buff(CloakOfShadows.cloakStealth.class) != null, "expected active Light Cloak in pack");
                    Dungeon.quickslot.setSlot(2, cloak);
                },
                hero -> new ChargeView(hero).cloak.charge(hero, 1),
                hero -> {
                    ChargeView gear = new ChargeView(hero);
                    gear.cloak.charge(hero, 4);
                    gear.wand.gainCharge(.25f, false);
                    Dungeon.quickslot.setSlot(3, gear.wand);
                },
                hero -> new ChargeView(hero).cloak.execute(hero, CloakOfShadows.AC_STEALTH),
                hero -> new ChargeView(hero).imbued.gainCharge(.125f, false),
                hero -> new ChargeView(hero).horn.charge(hero, 8), // Hidden charge, visible horn image.
                hero -> new ChargeView(hero).rose.charge(hero, .25f));
        List<ChargeCapture> captures = new ArrayList<>();
        try (DungeonWorld world = new DungeonWorld(List.of(new DungeonWorld.Seat(1, "Charge ticks", 2)), 1, Wire.Mode.SPLIT)) {
            Authority authority = (Authority) field(DungeonWorld.class, "authority").get(world);
            LevelWorldContext floor = world.currentFloor(1);
            DungeonWorld.Player player = floor.members.get(0);
            for (ChargeStep step : steps) {
                List<Object> scalars;
                try (Authority.Scope entered = authority.enter();
                     Authority.Scope mounted = floor.mount(authority, (Authority.ActorAccess) player.hero, true);
                     Authority.Scope routed = authority.route(player)) {
                    step.run(player.hero);
                    scalars = new ChargeView(player.hero).scalars();
                }
                captures.add(new ChargeCapture(world.mirror(1), scalars));
            }
        }
        return captures;
    }

    private static void checkChargeTicks(List<ChargeCapture> captures) throws Exception {
        Class<?> frameType = Class.forName("dev.spdmaker.mp.client.MirrorState");
        Class<?> mirrorType = Class.forName("dev.spdmaker.mp.client.NativeMirror");
        var constructor = mirrorType.getDeclaredConstructor();
        Method apply = frameType.getDeclaredMethod("apply", frameType, Wire.Mirror.class);
        Method install = mirrorType.getDeclaredMethod("install", frameType);
        Method update = mirrorType.getDeclaredMethod("update", frameType, NativePlay.SceneAccess.class);
        constructor.setAccessible(true);
        for (Method method : List.of(apply, install, update)) method.setAccessible(true);
        Object mirror = constructor.newInstance();
        Object frame = apply.invoke(null, null, captures.get(0).mirror.delta(null, 1, 0).packet());
        install.invoke(mirror, frame);
        Hero hero = Dungeon.hero;
        ChargeView before = new ChargeView(hero);
        HeroSprite sprite = new HeroSprite();
        Set<?> additions = (Set<?>) field(CharSprite.class, "stateAdditions").get(sprite);
        Set<?> removals = (Set<?>) field(CharSprite.class, "stateRemovals").get(sprite);
        expectStates(additions, removals, Set.of(State.BURNING, State.LEVITATING), Set.of(), 0);
        Field charger = field(Wand.class, "charger");
        Field passive = field(Artifact.class, "passiveBuff");
        Field active = field(Artifact.class, "activeBuff");
        Field moved = field(Momentum.class, "movedLastTurn");
        Field dirty = field(BuffIndicator.class, "needsRefresh");
        Field ghostWeapon = field(DriedRose.class, "weapon");
        Field ghostId = field(DriedRose.class, "ghostID");
        BuffIndicator indicator = new BuffIndicator(hero, false);
        try {
            for (int i = 1; i < captures.size(); i++) {
                ChargeCapture capture = captures.get(i);
                Wire.Mirror delta = capture.mirror.delta(captures.get(i - 1).mirror, i + 1, i).packet();
                List<Wire.MirrorSegment> self = delta.segments.stream().filter(s -> s.id == MirrorSections.HERO
                        || s.id == MirrorSections.INVENTORY).collect(java.util.stream.Collectors.toList());
                check(!self.isEmpty(), "no charge fixture delta at step " + i);
                frame = apply.invoke(null, frame, new Wire.Mirror(i + 1, i, delta.depth, delta.branch, self));
                var slots = Dungeon.quickslot;
                var attached = hero.buffs();
                Buff previousCharger = (Buff) charger.get(before.imbued);
                Buff previousPassive = (Buff) passive.get(before.cloak);
                Buff previousActive = (Buff) active.get(before.cloak);
                Object previousGhostWeapon = ghostWeapon.get(before.rose);
                if (i == 12) ghostId.setInt(before.rose, Integer.MAX_VALUE); // A pending local link must not be resolved by a repaint check.
                moved.setBoolean(before.momentum, true); // A nonserialized flag that restore would reset.
                dirty.setBoolean(indicator, false);
                GameScene.updateItemDisplays = i == 10; // Preserve a pending request through an invisible tick.
                update.invoke(mirror, frame, null);

                ChargeView now = new ChargeView(hero);
                List<Object> actual = now.scalars();
                check(capture.state.equals(actual), "charge step " + i + " copied incorrect state: "
                        + capture.state + " != " + actual);
                check(Dungeon.hero == hero && hero.sprite == sprite && hero.flying
                        && hero.invisible == (i >= 6 && i <= 8 ? 1 : 0), "lost sprite/derived state at charge step " + i);
                check(now.staff == before.staff && now.imbued == before.imbued && now.wand == before.wand
                        && now.holster == before.holster && now.holster.items.contains(now.wand), "replaced stable gear at step " + i);
                check(now.horn == before.horn && now.rose == before.rose && previousGhostWeapon != null
                        && ghostWeapon.get(now.rose) == previousGhostWeapon, "replaced artifact or ghost gear at step " + i);
                if (i == 12) check(ghostId.getInt(now.rose) == Integer.MAX_VALUE, "charge repaint resolved the ghost link");
                check(Dungeon.quickslot.getItem(0) == now.staff && Dungeon.quickslot.getItem(2) == now.cloak
                        && Dungeon.quickslot.getItem(i < 8 ? 1 : 3) == now.wand, "lost prior quickslot targets at step " + i);
                boolean cloakTopology = i == 6 || i == 9;
                if (!cloakTopology) {
                    check(now.cloak == before.cloak && hero.buffs().equals(attached) && moved.getBoolean(now.momentum),
                            "tick replaced equipment or a buff or reset a local flag at step " + i);
                    check(charger.get(now.imbued) == previousCharger && previousCharger != null
                            && previousCharger.target == hero && attached.contains(previousCharger), "replaced staff charger at step " + i);
                    check(passive.get(now.cloak) == previousPassive && active.get(now.cloak) == previousActive,
                            "replaced a cloak passive/active link at step " + i);
                    if (i < 6 || i == 7 || i == 8) check(previousPassive != null && attached.contains(previousPassive),
                            "missing equipped or active pack cloak passive at step " + i);
                    if (i == 7 || i == 8) check(previousActive == hero.buff(CloakOfShadows.cloakStealth.class)
                            && attached.contains(previousActive), "missing active pack cloak link");
                } else {
                    check(now.cloak != before.cloak && now.momentum != before.momentum,
                            "active cloak topology did not go through full restore");
                }
                check((Dungeon.quickslot == slots) == (!cloakTopology && i != 8), "unnecessary/missing slot rebind at step " + i);
                if (i >= 8) check(Dungeon.quickslot.getItem(1) == null, "lost simultaneous slot move");
                check(ActionIndicator.action == (i < 5 ? now.momentum : null), "stale Momentum action at step " + i);
                check(dirty.getBoolean(indicator) == (i == 4 || i == 5 || cloakTopology), "incorrect buff HUD refresh at step " + i);
                check(GameScene.updateItemDisplays == (i == 3 || i == 8 || i >= 10 || cloakTopology),
                        "incorrect item repaint at charge step " + i);
                expectStates(additions, removals, i == 6 ? Set.of(State.INVISIBLE) : Set.of(),
                        i == 9 ? Set.of(State.INVISIBLE) : Set.of(), i);
                before = now;
            }
        } finally {
            indicator.destroy();
        }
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
        Object frame = apply.invoke(null, null, captures.get(0).delta(null, 1, 0).packet());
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
            Wire.Mirror delta = captures.get(i).delta(captures.get(i - 1), i + 1, i).packet();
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
