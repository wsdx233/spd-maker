package dev.spdmaker.mp.server;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.backends.headless.HeadlessPreferences;
import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.AscensionChallenge;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Combo;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Cripple;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Light;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicalSleep;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Poison;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Preparation;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Stamina;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.GuidingLight;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.HolyIntuition;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.CrystalGuardian;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.CrystalSpire;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.EbonyMimic;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.GnollGeomancer;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mimic;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Pylon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Blacksmith;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Ghost;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Imp;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Wandmaker;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.quest.vault.VaultBossElemental;
import com.shatteredpixel.shatteredpixeldungeon.items.Amulet;
import com.shatteredpixel.shatteredpixeldungeon.items.Ankh;
import com.shatteredpixel.shatteredpixeldungeon.items.BrokenSeal;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Gold;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KingsCrown;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.LeatherArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Flow;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Swiftness;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Viscosity;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.CloakOfShadows;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.ScrollHolder;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.WornKey;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHaste;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.ExoticPotion;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfMastery;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfShielding;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.Embers;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.EscapeCrystal;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.ImpStatue;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.Pickaxe;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfIdentify;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfEnchantment;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfPassage;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfSirensSong;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.MagicalInfusion;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfAugmentation;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfFrost;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfMagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Shortsword;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingStone;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.CavesBossLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.LastLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.MiningLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.PrisonBossLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.VaultLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.quest.vault.VaultFinalRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.PitfallTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition.Type;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.plants.Sungrass;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CrystalGuardianSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CrystalSpireSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.BossHealthBar;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGameInProgress;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.MovieClip;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Bundle;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import com.watabou.utils.Point;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.MirrorBundles;
import dev.spdmaker.bridge.LevelFeatures;
import dev.spdmaker.bridge.MirrorMapArt;
import dev.spdmaker.bridge.ModDataComponent;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RegisteredBuff;
import dev.spdmaker.bridge.RegisteredBlob;
import dev.spdmaker.bridge.RegisteredLevel;
import dev.spdmaker.bridge.RegisteredMob;
import dev.spdmaker.bridge.RegisteredWeapon;
import dev.spdmaker.bridge.RoomAlchemy;
import dev.spdmaker.bridge.RoomAudio;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomMusic;
import dev.spdmaker.lua.LuaMods;
import dev.spdmaker.lua.LuaRoomPacks;
import dev.spdmaker.mp.RoomRules;
import dev.spdmaker.mp.client.HostFrameProbe;
import dev.spdmaker.mp.protocol.MirrorGrid;
import dev.spdmaker.mp.protocol.MirrorSections;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.NettyTransport;
import net.fabricmc.api.ModInitializer;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Controlled fixture, not a dungeon playthrough. Loaded as a temporary mod by the server launcher. */
public final class LateFloorProbe implements ModInitializer {
    private static final int HERO = 1;
    private static final long SEED = 1;
    private static final String PROBE_SAMPLE = "room_probe:sounds/probe.mp3";

    @Override public void onInitialize() {
        try {
            Path root = Path.of(System.getProperty("spd.gamedir"));
            Path saves = Files.createDirectories(root.resolve("saves"));
            Game.version = System.getProperty("Specification-Version");
            Game.versionCode = Integer.parseInt(System.getProperty("Implementation-Version"));
            GameSettings.set(new HeadlessPreferences(new FileHandle(root.resolve("probe-prefs").toFile())));
            FileUtils.setDefaultFileProperties(FileType.Absolute, saves + "/");
            SPDSettings.supportNagged(true);
            // Fabric extensions register through their own entrypoint; the probe exits before ServerMain.
            ModRuntime.load("room_probe", context -> {
                context.meleeWeapon("blade", 2, "blade.png");
                context.mob("rat", 20, 7, 2, 3, 4);
                context.buff("ward", 4, 3);
                context.floor("side", floor -> floor.branch(119).depths(35).entry(1, 0, "portal")
                        .builder("arena").baseTheme("prison").mobLimit(0).tilesTexture("blade.png"));
                context.trap("snare", trap -> trap.name("Probe snare").color(3).shape(2).texture("blade.png"));
                context.plant("sprout", plant -> plant.name("Probe sprout").image(5).plantTexture("blade.png"));
                context.blob("mist", blob -> blob.description("Violet mist").color(0xAA44AA));
                context.blob("spark", blob -> blob.description("Blue sparks").color(0x4488FF).particleStyle("spark"));
            }, path -> {
                if (path.equals("blade.png")) return new ByteArrayInputStream(probePng());
                if (path.equals("sounds/probe.mp3")) return Gdx.files.internal(Assets.Sounds.ZAP).read();
                throw new IOException("Missing probe resource: " + path);
            });
            RoomItemArtProbe.installLuaFixture(root);
            ModRuntime.freeze();

            CompletableFuture<Void> result = new CompletableFuture<>();
            new HeadlessApplication(new ApplicationAdapter() {
                @Override public void create() {
                    try {
                        check(Gdx.gl == null, "probe unexpectedly has a GL context");
                        System.out.println("Late floors: SPD " + Game.version + " (" + Game.versionCode + "), seed " + SEED
                                + "; CONTROLLED FIXTURE (position, HP, boss phases, quest acceptance)");
                        Hero soloHero = Dungeon.hero = new Hero();
                        QuickSlot soloSlots = Dungeon.quickslot = new QuickSlot();
                        ThrowingStone soloStone = new ThrowingStone();
                        soloSlots.setSlot(5, soloStone);
                        Dungeon.depth = 73;
                        Dungeon.gold = 251;
                        Notes.reset();
                        Notes.add(new WornKey(Dungeon.depth));
                        Runnable soloIntact = () -> check(Dungeon.hero == soloHero && Dungeon.quickslot == soloSlots
                                && soloSlots.getItem(5) == soloStone && Dungeon.depth == 73 && Dungeon.gold == 251
                                && Notes.keyCount(new WornKey(73)) == 1, "authority changed foreground hero, quickslot, or run state");
                        if (Boolean.getBoolean("spd.probe.motionOnly")) {
                            new Expedition(Wire.Mode.SPLIT, soloIntact).runHostCadence();
                            dev.spdmaker.mp.client.HostClickProbe.run();
                            RoomMotionProbe.run();
                            dev.spdmaker.mp.client.DeathVisualProbe.run();
                            RoomItemArtProbe.run();
                            HeroBuffVisualProbe.run();
                            checkMirrorBag();
                            result.complete(null);
                            return;
                        }
                        checkAuthorityOwnership(soloIntact);
                        if (!Boolean.getBoolean("spd.probe.meleeOnly")) {
                            new Expedition(Wire.Mode.SPLIT, soloIntact).runRevival();
                            new Expedition(Wire.Mode.GROUP, soloIntact).runDefeatLifecycle(false);
                            new Expedition(Wire.Mode.GROUP, soloIntact).runDefeatLifecycle(true);
                            if (Boolean.getBoolean("spd.probe.revivalOnly")) {
                                result.complete(null);
                                return;
                            }
                        }
                        new Expedition(Wire.Mode.SPLIT, soloIntact).runCombatTargets();
                        if (Boolean.getBoolean("spd.probe.meleeOnly")) {
                            result.complete(null);
                            return;
                        }
                        checkMirrorBag();
                        new Expedition(Wire.Mode.SPLIT, soloIntact).runHostCadence();
                        checkRoomTextures();
                        RoomVisualProbe.run();
                        RoomMotionProbe.run();
                        dev.spdmaker.mp.client.HostClickProbe.run();
                        dev.spdmaker.mp.client.DeathVisualProbe.run();
                        HeroBuffVisualProbe.run();
                        RoomItemArtProbe.run();
                        RoomSentryProbe.run();
                        new Expedition(Wire.Mode.SPLIT, soloIntact).runRoomAudio();
                        new Expedition(Wire.Mode.SPLIT, soloIntact).runRegisteredContent();
                        new Expedition(Wire.Mode.SPLIT, soloIntact).runRegisteredFloor();
                        new Expedition(Wire.Mode.SPLIT, soloIntact).runAssassin();
                        new Expedition(Wire.Mode.SPLIT, soloIntact).runCrystalPresentation();
                        new Expedition(Wire.Mode.SPLIT, soloIntact).runPartyTravel();
                        new Expedition(Wire.Mode.SPLIT, soloIntact).runAutomaticTurns();
                        new Expedition(Wire.Mode.GROUP, soloIntact).runCombatRoutes();
                        new Expedition(Wire.Mode.SPLIT, soloIntact).runIncapacitatedTurns(false);
                        new Expedition(Wire.Mode.GROUP, soloIntact).runIncapacitatedTurns(true);
                        new Expedition(Wire.Mode.GROUP, soloIntact).runProgression();
                        new Expedition(Wire.Mode.GROUP, soloIntact).runEnchantment();
                        new Expedition(Wire.Mode.GROUP, soloIntact).runMasteryPotion();
                        new Expedition(Wire.Mode.GROUP, soloIntact).runArtifacts();
                        new Expedition(Wire.Mode.SPLIT, soloIntact).runGifts();
                        new Expedition(Wire.Mode.GROUP, soloIntact).runAmuletEnding();
                        new Expedition(Wire.Mode.GROUP, soloIntact).run();
                        new Expedition(Wire.Mode.SPLIT, soloIntact).run();
                        System.out.println("PASS foreground state: hero, quickslots, run counters and journal survive both expeditions");
                        result.complete(null);
                    } catch (Throwable failure) {
                        result.completeExceptionally(failure);
                    } finally {
                        Gdx.app.exit();
                    }
                }
            }, new HeadlessApplicationConfiguration());
            result.get(60, TimeUnit.SECONDS);
            if (!Boolean.getBoolean("spd.probe.motionOnly") && !Boolean.getBoolean("spd.probe.meleeOnly")
                    && !Boolean.getBoolean("spd.probe.revivalOnly")) {
                System.out.println("PASS late floors: all five boss gates, mine round trip, native Amulet END and surface ascension");
            }
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    /** Plain, visible corridor and constant 1.5x speed for the real local transport and tweener probe. */
    public static int[] prepareFastStride(RoomServer server, int seat) throws Exception {
        DungeonWorld world = (DungeonWorld) field(RoomServer.class, "world").get(server);
        Authority authority = (Authority) field(DungeonWorld.class, "authority").get(world);
        LevelWorldContext floor = world.currentFloor(seat);
        DungeonWorld.Player player = floor.members.get(0);
        try (Authority.Scope entered = authority.enter();
             Authority.Scope mounted = floor.mount(authority, (Authority.ActorAccess) player.hero, true);
             Authority.Scope routed = authority.route(player)) {
            Level level = floor.level;
            for (Mob mob : List.copyOf(level.mobs)) Actor.remove(mob);
            level.mobs.clear();
            level.heaps.clear();
            level.plants.clear();
            level.traps.clear();
            for (Blob blob : level.blobs.values()) Actor.remove(blob);
            level.blobs.clear();
            Actor spawner = (Actor) field(Level.class, "respawner").get(level);
            if (spawner != null) Actor.remove(spawner);
            check(level.width() >= 12 && level.height() >= 7, "fast stride fixture does not fit");
            int start = 2 + 4 * level.width(), end = start + 7;
            for (int cell = start - 1; cell <= end + 1; cell++) {
                Level.set(cell - level.width(), Terrain.WALL);
                Level.set(cell, Terrain.EMPTY);
                Level.set(cell + level.width(), Terrain.WALL);
            }
            level.buildFlagMaps();
            player.hero.pos = start;
            player.hero.viewDistance = level.viewDistance = 8;
            Buff.affect(player.hero, Stamina.class, 100f);
            world.refreshVision(floor);
            check(player.fov()[end], "fast stride fixture destination is not visible");
            return new int[]{start, end};
        }
    }

    private static void checkAuthorityOwnership(Runnable foregroundIntact) throws Exception {
        // A live solo loader is unsafe even when the foreground is not an InterlevelScene.
        Field loadingThread = field(com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene.class, "thread");
        Object saved = loadingThread.get(null);
        CountDownLatch finished = new CountDownLatch(1);
        Thread loader = new Thread(() -> {
            try { finished.await(); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        }, "probe-solo-loader");
        loader.setDaemon(true);
        loader.start();
        try {
            loadingThread.set(null, loader);
            try {
                Authority.acquire(List.of()).release();
                throw new AssertionError("authority entered while the solo loader was alive");
            } catch (IllegalStateException expected) {
                check(expected.getMessage().contains("loading a floor"), "wrong loader rejection");
            }
            foregroundIntact.run();
        } finally {
            finished.countDown();
            loader.join();
            loadingThread.set(null, saved);
        }

        Authority authority = Authority.acquire(List.of());
        try {
            try (Authority.Scope mounted = authority.enter()) {
                Dungeon.hero = new Hero();
                Dungeon.depth = 2;
                Dungeon.gold = 303;
                CompletableFuture<?>[] calls = new CompletableFuture<?>[3];
                for (int i = 0; i < calls.length; i++) calls[i] = CompletableFuture.runAsync(() -> {
                    for (int j = 0; j < 128; j++) {
                        try (Authority.Scope ignored = authority.enter()) {
                            throw new AssertionError("non-owner mounted the live dungeon");
                        } catch (IllegalStateException expected) {
                            check(expected.getMessage().contains("Wrong dungeon thread"), "wrong non-owner rejection");
                        }
                    }
                });
                CompletableFuture.allOf(calls).get(5, TimeUnit.SECONDS);
                check(Dungeon.depth == 2 && Dungeon.gold == 303, "non-owner changed the mounted dungeon");
                throw new IOException("fixture failure");
            } catch (IOException expected) {
                foregroundIntact.run();
            }
        } finally {
            authority.release();
        }
        System.out.println("PASS authority: live solo loader and non-owner rejected; foreground restored after failure");
    }

    private static void checkMirrorBag() throws Exception {
        Bag source = new Bag();
        Item weapon = new Shortsword();
        weapon.levelKnown = weapon.cursedKnown = true;
        source.items.addAll(List.of(weapon, new ThrowingStone().quantity(2), new ThrowingStone().quantity(3)));
        Bundle serialized = new Bundle();
        source.storeInBundle(serialized);
        JSONObject snapshot = MirrorBundles.payload(serialized);
        JSONArray records = snapshot.getJSONArray("inventory");
        IdentityHashMap<JSONObject, Class<?>> types = new IdentityHashMap<>();
        for (int i = 0; i < source.items.size(); i++) types.put(records.getJSONObject(i), source.items.get(i).getClass());
        JSONObject first = records.getJSONObject(0), second = records.getJSONObject(1);
        String name = Shortsword.class.getName();
        first.put("ref", name);
        second.put("ref", name);
        IdentityHashMap<JSONObject, Map<String, Class<?>>> references = new IdentityHashMap<>();
        references.put(first, Map.of(name, Shortsword.class));

        // Android can enter through the launcher without loading the single-player profile.
        Field badges = field(Badges.class, "global");
        Object oldBadges = badges.get(null);
        badges.set(null, null);
        Bag mirror = new Bag();
        Bundle retained;
        try (MirrorBundles scope = new MirrorBundles(types, references)) {
            Bundle view = MirrorBundles.wrap(snapshot);
            Bundle[] slots = view.getBundleArray("inventory");
            retained = slots[0];
            Field data = field(Bundle.class, "data");
            check(data.get(view) == snapshot && data.get(retained) == first, "mirror copied an unmodified record");
            check(retained.getClass("ref") == Shortsword.class, "validated reference rejected");
            slots[1].put("test", 7);
            check(!second.has("test") && view.getBundleArray("inventory")[1].getInt("test") == 7,
                    "child write mutated the snapshot or was lost to its parent");
            check(retained.getClass("ref") == Shortsword.class, "detaching lost validation identity");
            try {
                slots[1].getClass("ref");
                throw new AssertionError("a sibling borrowed the first item's class approval");
            } catch (IllegalArgumentException expected) { /* exact record required */ }
            JSONObject mutable = MirrorBundles.payload(view);
            check(mutable != snapshot && mutable.getJSONArray("inventory") != records
                    && mutable.getJSONArray("inventory").getJSONObject(0) != first, "mutable payload leaked cached JSON");
            mutable.put("copy", new JSONObject(first.toString()));
            try {
                view.get("copy");
                throw new AssertionError("an identical but unvalidated nested object was instantiated");
            } catch (IllegalArgumentException expected) { /* equal fields are not identity */ }
            Bundle writableParent = new Bundle();
            writableParent.put("slot", MirrorBundles.wrap(second));
            writableParent.getBundle("slot").remove("ref");
            check(second.has("ref"), "put(String, Bundle) leaked a cached record to a writable parent");
            mirror.restoreFromBundle(view);
            check(MirrorBundles.restore(first) == mirror.items.get(0) && scope.object(first) == mirror.items.get(0),
                    "direct and nested restores lost item identity");
            check(mirror.items.size() == 3 && mirror.items.get(0) instanceof Shortsword
                    && mirror.items.get(0).isIdentified() && mirror.items.get(1).quantity() == 2
                    && mirror.items.get(2).quantity() == 3, "mirror pickup logic changed inventory order or stacks");
            check(badges.get(null) == null, "mirror restored the solo profile");
        } finally {
            badges.set(null, oldBadges);
        }
        try {
            retained.getClass("ref");
            throw new AssertionError("a retained mirror bundle used unrestricted class resolution");
        } catch (IllegalStateException expected) { /* closed scope */ }
        System.out.println("PASS mirror bag: guarded zero-copy restore, isolated writes and exact item identity/order");
    }

    private static byte[] probePng() {
        return Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+ip1sAAAAASUVORK5CYII=");
    }

    private static void checkRoomTextures() throws Exception {
        try (LuaMods.RoomShare share = LuaMods.shareForRoom()) {
            LuaRoomPacks.Archive archive = share.archives().stream()
                    .filter(pack -> pack.id.equals(LuaRoomPacks.WEAPON_TEXTURES)).findFirst().orElseThrow();
            check(Arrays.equals(probePng(), LuaRoomPacks.receive(archive.id, archive.bytes).get("room_probe:blade")),
                    "API weapon texture did not survive the transfer");
            expectWireRejection(() -> LuaRoomPacks.receive(archive.id, Arrays.copyOf(archive.bytes, archive.bytes.length - 1)));
        }
    }

    private static final class Expedition {
        final Wire.Mode mode;
        final Runnable foregroundIntact;
        DungeonWorld world;
        Authority authority;
        int round;
        String step = "construct room";
        boolean mined;
        boolean brewed;
        boolean vaulted;

        Expedition(Wire.Mode mode, Runnable foregroundIntact) {
            this.mode = mode;
            this.foregroundIntact = foregroundIntact;
        }

        void runRoomAudio() throws Exception {
            for (String asset : Assets.Sounds.all) check(RoomAudio.valid(asset, 1, 1, 1, 0), "missing vanilla sound " + asset);
            check(RoomAudio.valid(PROBE_SAMPLE, 0.35f, 0.8f, 1.25f, 0.5f), "registered sample was rejected");
            check(!RoomAudio.valid("sounds/not-in-vanilla.mp3", 1, 1, 1, 0)
                    && !RoomAudio.valid("room_probe:sounds/missing.mp3", 1, 1, 1, 0)
                    && !RoomAudio.valid("room_probe:sounds/../sounds/probe.mp3", 1, 1, 1, 0)
                    && !RoomAudio.valid(PROBE_SAMPLE, Float.NaN, 1, 1, 0), "accepted unsafe sample input");

            try (DungeonWorld room = new DungeonWorld(List.of(new DungeonWorld.Seat(HERO, "Listener", 0),
                    new DungeonWorld.Seat(2, "Partner", 1)), SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                DungeonWorld.Player lead = player();
                DungeonWorld.Player partner = floor().members.stream().filter(member -> member != lead).findFirst().orElseThrow();
                mounted(() -> {
                    RoomEffects effects = Authority.effects();
                    int source = lead.hero.pos;
                    int cells = Dungeon.level.length();
                    effects.drain(lead);
                    effects.drain(partner);
                    partner.fov()[source] = true;
                    check(Sample.INSTANCE.play(Assets.Sounds.GOLD, 0.2f, 0.9f, 1.5f) == -1, "authority used the local sound backend");
                    Sample.INSTANCE.playDelayed(PROBE_SAMPLE, 0.5f, 0.35f, 0.8f, 1.25f);
                    Sample.INSTANCE.playDelayed(Assets.Sounds.EAT, -1f, 0.5f, 0.7f);
                    Sample.INSTANCE.play(Assets.Sounds.SECRET);
                    Sample.INSTANCE.play("room_probe:sounds/missing.mp3");
                    Sample.INSTANCE.play(Assets.Sounds.DRINK, Float.POSITIVE_INFINITY);
                    List<RoomEffects.Event> own = audio(effects, lead, cells);
                    byte[] partnerWire = effects.drain(partner);
                    List<RoomEffects.Event> shared = audio(partnerWire, cells);
                    check(own.size() == 4 && shared.size() == 3, "wrong private or shared SFX audience");
                    checkSample(own.get(0), Assets.Sounds.GOLD, 0.2f, 0.9f, 1.5f, 0f);
                    checkSample(shared.get(1), PROBE_SAMPLE, 0.35f, 0.8f, 1.25f, 0.5f);
                    checkSample(shared.get(2), Assets.Sounds.EAT, 0.5f, 0.5f, 0.7f, 0f);
                    byte[] missing = partnerWire.clone();
                    int assetOffset = new String(missing, StandardCharsets.ISO_8859_1).indexOf(PROBE_SAMPLE);
                    check(assetOffset >= 0, "sample missing from wire fixture");
                    byte[] absent = "room_probe:sounds/ghost.mp3".getBytes(StandardCharsets.US_ASCII);
                    System.arraycopy(absent, 0, missing, assetOffset, absent.length);
                    List<RoomEffects.Event> peersWithoutMod = audio(missing, cells);
                    check(peersWithoutMod.size() == 2 && peersWithoutMod.get(1).text.equals(Assets.Sounds.EAT),
                            "unavailable mod audio invalidated surrounding native cues");
                    missing[assetOffset + "room_probe:sounds".length()] = '\\';
                    expectWireRejection(() -> audio(missing, cells));
                    checkSample(own.get(3), Assets.Sounds.SECRET, 1f, 1f, 1f, 0f);

                    Sample.INSTANCE.play(Assets.Sounds.DRINK);
                    partner.fov()[source] = false;
                    check(audio(effects, partner, cells).isEmpty(), "draining exposed a newly obscured sound");
                    check(audio(effects, lead, cells).size() == 1, "owner lost their own sound outside FOV");

                    Rat hidden = new Rat();
                    hidden.pos = source;
                    hidden.invisible = 1;
                    Dungeon.level.mobs.add(hidden);
                    Authority.ActorAccess turn = (Authority.ActorAccess) hidden;
                    turn.authorityBegin();
                    try {
                        hidden.next();
                        Sample.INSTANCE.play(Assets.Sounds.HIT);
                    } finally {
                        turn.authorityEnd();
                        Dungeon.level.mobs.remove(hidden);
                    }
                    check(audio(effects, lead, cells).isEmpty(), "hidden actor was mistaken for the routed hero");

                    partner.fov()[partner.hero.pos] = false;
                    RoomAudio.captureAt(partner.hero.pos, Assets.Sounds.BLAST, 1f, 1f, 1f, 0f);
                    check(audio(effects, partner, cells).size() == 1, "nearby listener could not hear centered blast");
                    effects.drain(lead);
                    Sample.INSTANCE.playDelayed(Assets.Sounds.DRINK, 0.25f);
                    Dungeon.branch++;
                    try {
                        check(audio(effects, lead, cells).isEmpty(), "delayed sound crossed branch scope");
                    } finally {
                        Dungeon.branch--;
                    }
                    return null;
                });
            }
            foregroundIntact.run();
            System.out.println("PASS room audio: allowlist, stereo/pitch/delay roundtrip, private/hidden/hearing/floor filtering");
        }

        private List<RoomEffects.Event> audio(RoomEffects effects, DungeonWorld.Player listener, int cells) throws IOException {
            return audio(effects.drain(listener), cells);
        }

        private List<RoomEffects.Event> audio(byte[] payload, int cells) throws IOException {
            List<RoomEffects.Event> sounds = new java.util.ArrayList<>();
            for (RoomEffects.Event cue : RoomEffects.decode(payload, cells)) {
                if (cue.kind == RoomEffects.Kind.SOUND) sounds.add(cue);
            }
            return sounds;
        }

        private void checkSample(RoomEffects.Event cue, String path, float left, float right, float pitch, float delay) {
            check(cue.text.equals(path) && cue.first == left && cue.second == right
                            && Float.intBitsToFloat(cue.value) == pitch && cue.delay == delay
                            && cue.actor == 0 && cue.from == -1 && cue.to == -1,
                    "wrong or unredacted sound payload for " + path);
        }

        void runGifts() throws Exception {
            boolean[] connected = {false, true, true};
            try (DungeonWorld room = new DungeonWorld(List.of(new DungeonWorld.Seat(HERO, "Donor", 0),
                    new DungeonWorld.Seat(2, "Receiver", 1)), SEED, mode, id -> connected[id])) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                position(requireStairs(Type.SURFACE).cell());
                DungeonWorld.Player donor = player();
                DungeonWorld.Player receiver = floor().members.stream().filter(member -> member.seat.id == 2).findFirst().orElseThrow();
                Item stack = new PotionOfHealing().quantity(2);
                Item ownedStack = new PotionOfHealing();
                Amulet amulet = new Amulet();
                mounted(() -> {
                    check(stack.collect() && amulet.collect(), "failed to seed donor");
                    donor.quickslot.setSlot(5, stack);
                    try (Authority.Scope member = authority.route(receiver)) {
                        check(ownedStack.collect(), "failed to seed recipient");
                        receiver.quickslot.setSlot(5, ownedStack);
                    }
                    return null;
                });
                Wire.Action offer = (Wire.Action) Wire.decode(Wire.encode(action(Wire.Command.OFFER_GIFT, 2, null)));
                expectWireRejection(() -> Wire.encode(action(Wire.Command.OFFER_GIFT, 0, null)));
                connected[2] = false;
                check(world.validate(HERO, offer) != null, "accepted an offline recipient");
                connected[2] = true;
                snapshot();
                send(offer);
                Wire.Prompt bag = world.prompt(HERO);
                int id = donor.ids.get(stack);
                check(bag.kind == Wire.PromptKind.ITEM && bag.itemIds.contains(id)
                        && !bag.itemIds.contains(donor.ids.get(amulet))
                        && !bag.itemIds.contains(donor.ids.get(donor.hero.belongings.weapon)), "eligible gift IDs incorrect");
                send(response(bag, id));
                Wire.Prompt gift = world.prompt(2);
                check(gift.body.contains("2 ×") && donor.hero.belongings.contains(stack), "offer moved the stack before acceptance");
                Wire.Action accept = option(gift, "Accept");
                check(world.validate(HERO, accept) != null, "donor answered the recipient's prompt");
                send(2, option(gift, "Decline"));
                check(donor.hero.belongings.contains(stack) && ownedStack.quantity() == 1, "declined gift changed inventory");

                send(offer);
                send(response(world.prompt(HERO), id));
                accept = option(world.prompt(2), "Accept");
                world.forgetGiftOffers(HERO); // RoomServer calls this before a seat can resume.
                check("That prompt has expired".equals(world.validate(2, accept)), "sender reconnect revived a gift");

                Item armor = mounted(() -> {
                    Item value = new LeatherArmor();
                    check(value.collect(), "failed to seed space check");
                    try (Authority.Scope member = authority.route(receiver)) {
                        Bag pack = receiver.hero.belongings.backpack;
                        while (pack.items.size() < pack.capacity()) pack.items.add(new LeatherArmor());
                    }
                    return value;
                });
                send(offer);
                send(response(world.prompt(HERO), donor.ids.get(armor)));
                world.resolve(floor(), Map.of(2, option(world.prompt(2), "Accept")), false);
                check("Your backpack has no room for this gift".equals(world.takeActionError(2))
                        && donor.hero.belongings.contains(armor), "full pack lost an item");

                send(offer);
                send(response(world.prompt(HERO), id));
                accept = option(world.prompt(2), "Accept");
                send(2, accept);
                check(!donor.hero.belongings.contains(stack) && ownedStack.quantity() == 3
                        && donor.quickslot.getItem(5) == null && receiver.quickslot.getItem(5) == ownedStack,
                        "gift did not merge into the recipient's stack and clear the donor binding");
                check("That prompt has expired".equals(world.validate(2, accept)), "accepted gift could be replayed");
            }
            System.out.println("PASS party gift: private offer, decline, expiry, full backpack, merge and quickslot isolation");
        }

        void runRegisteredContent() throws Exception {
            try (DungeonWorld room = new DungeonWorld(List.of(new DungeonWorld.Seat(HERO, "Probe", 0)), SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                Hero hero = player().hero;
                RegisteredMob rat = new RegisteredMob(ModRuntime.mob("room_probe:rat"));
                RegisteredWeapon blade = new RegisteredWeapon("room_probe:blade");
                Heap chest = new Heap();
                chest.type = Heap.Type.CRYSTAL_CHEST;
                chest.haunted = true;
                chest.items.add(new WandOfMagicMissile().upgrade(2));
                chest.items.add(new ScrollOfUpgrade());
                mounted(() -> {
                    check(blade.collect(hero.belongings.backpack), "could not grant API weapon");
                    Dungeon.level.viewDistance = 2;
                    Buff.affect(hero, Light.class, Light.DURATION);
                    check(RegisteredBuff.apply(hero, "room_probe:ward"), "could not grant API buff");
                    ((ModDataComponent.Holder) hero).spdBridge$modData().put("room_probe:private", "server-only");
                    rat.pos = java.util.stream.IntStream.range(0, Dungeon.level.length())
                            .filter(i -> player().fov()[i] && Dungeon.level.passable[i] && Actor.findChar(i) == null)
                            .findFirst().orElseThrow();
                    Dungeon.level.mobs.add(rat);
                    Actor.add(rat);
                    // A mirror must preserve the server's mask even if the client can compute a wider radius.
                    int cropped = java.util.stream.IntStream.range(0, Dungeon.level.length())
                            .filter(i -> i != hero.pos && i != rat.pos && player().fov()[i] && Dungeon.level.passable[i])
                            .findFirst().orElseThrow();
                    player().fov()[cropped] = player().visited()[cropped] = player().mapped()[cropped] = false;
                    chest.pos = rat.pos;
                    Dungeon.level.heaps.put(chest.pos, chest);
                    return null;
                });
                Wire.Mirror snapshot = world.mirror(HERO).delta(null, 1, 0).packet();
                JSONObject self = mirrorSection(snapshot, MirrorSections.HERO);
                byte[] grid = mirrorBytes(snapshot, MirrorGrid.SEGMENT);
                MirrorGrid.validate(grid);
                check(!self.getJSONObject("hero").has("spd_bridge.mod_data"), "private state leaked to room client");
                JSONArray heaps = mirrorSection(snapshot, MirrorSections.HEAPS).getJSONArray("heaps");
                JSONObject chestRecord = null;
                for (int i = 0; i < heaps.length(); i++) {
                    JSONObject entry = heaps.getJSONObject(i);
                    if (entry.getInt("pos") == chest.pos) chestRecord = entry;
                }
                check(chestRecord != null && !chestRecord.getBoolean("haunted"), "closed chest reveals its curse");
                JSONArray chestItems = chestRecord.getJSONArray("items");
                JSONObject category = chestItems.getJSONObject(0);
                check(chestItems.length() == 1 && category.getString("__className").equals(Wand.PlaceHolder.class.getName())
                        && category.getInt("level") == 0, "crystal chest reveals more than its vanilla category");
                check(chest.size() == 2 && chest.peek().level() == 2 && chest.haunted, "mirror mutated the authority's chest");
                Class<?> frameType = Class.forName("dev.spdmaker.mp.client.MirrorState");
                var apply = frameType.getDeclaredMethod("apply", frameType, Wire.Mirror.class);
                apply.setAccessible(true);
                Object frame = apply.invoke(null, null, snapshot);
                Class<?> mirrorType = Class.forName("dev.spdmaker.mp.client.NativeMirror");
                var constructor = mirrorType.getDeclaredConstructor();
                constructor.setAccessible(true);
                var install = mirrorType.getDeclaredMethod("install", frameType);
                install.setAccessible(true);
                try (Authority.Scope isolated = authority.enter()) {
                    Object projection = constructor.newInstance();
                    install.invoke(projection, frame);
                    // A syntactically valid grid-only replacement must not hide a retained mob,
                    // and neither dimension mismatch nor invalid terrain may mutate the scene.
                    Method prepare = mirrorType.getDeclaredMethod("frame", frameType);
                    prepare.setAccessible(true);
                    byte[] hidden = grid.clone(), outOfRange = grid.clone(), unknownVisible = grid.clone();
                    MirrorGrid.put(hidden, rat.pos, MirrorGrid.terrain(grid, rat.pos), true, false, false);
                    MirrorGrid.put(outOfRange, rat.pos, 254, true, false, true);
                    MirrorGrid.put(unknownVisible, rat.pos, 255, true, false, true);
                    for (byte[] bad : List.of(hidden, outOfRange, unknownVisible, MirrorGrid.create(3, 3))) {
                        java.io.ByteArrayOutputStream zipped = new java.io.ByteArrayOutputStream();
                        try (java.util.zip.GZIPOutputStream gzip = new java.util.zip.GZIPOutputStream(zipped)) { gzip.write(bad); }
                        Wire.Mirror delta = new Wire.Mirror(2, 1, snapshot.depth, snapshot.branch, List.of(
                                new Wire.MirrorSegment(MirrorGrid.SEGMENT, bad.length, zipped.toByteArray())));
                        Object candidate = apply.invoke(null, frame, delta);
                        try {
                            prepare.invoke(projection, candidate);
                            throw new AssertionError("invalid grid-only delta accepted");
                        } catch (java.lang.reflect.InvocationTargetException expected) {
                            if (!(expected.getCause() instanceof IOException)) throw expected;
                        }
                        check(Dungeon.level.heroFOV[rat.pos], "rejected grid modified the displayed FOV");
                    }
                    check(Dungeon.hero.buff(Light.class) != null && Dungeon.hero.viewDistance == Light.DISTANCE,
                            "native mirror lost the torch buff or radius");
                    for (int i = 0; i < Dungeon.level.length(); i++) {
                        check(Dungeon.level.heroFOV[i] == ((MirrorGrid.flags(grid, i) & MirrorGrid.FOV) != 0), "Light restore rewrote the server's FOV");
                    }
                    RegisteredWeapon mirror = Dungeon.hero.belongings.getItem(RegisteredWeapon.class);
                    check(mirror != null && !mirror.available() && mirror.tier == 2 && mirror.name().equals("room_probe:blade.name"),
                            "registered weapon did not restore as presentation-only");
                    check(Dungeon.level.mobs.stream().anyMatch(mob -> mob instanceof RegisteredMob && mob.HT == 20
                            && mob.name().equals("room_probe:rat.name")), "registered mob did not restore");
                    RegisteredBuff ward = Dungeon.hero.buff(RegisteredBuff.class);
                    check(ward != null && ward.icon() == com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator.ARMOR
                            && ward.name().equals("room_probe:ward.name"), "registered buff did not restore");
                }
                foregroundIntact.run();
                check(ContentBundles.id(blade).equals("room_probe:blade"), "authority lost registered weapon identity");
                System.out.println("PASS registered room content: API PNG, native weapon/mob/buff proxies and private data isolation");
            }
        }

        void runRegisteredFloor() throws Exception {
            try (DungeonWorld room = new DungeonWorld(List.of(new DungeonWorld.Seat(HERO, "Probe", 0)), SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                travel(Type.BRANCH_EXIT, 35, 119);
                int[] features = mounted(() -> {
                    int center = player().hero.pos;
                    int[] neighbors = java.util.stream.IntStream.range(0, Dungeon.level.length())
                            .filter(cell -> Dungeon.level.adjacent(center, cell) && Dungeon.level.passable[cell])
                            .limit(2).toArray();
                    check(neighbors.length == 2, "floor needs two adjacent feature cells");
                    check(LevelFeatures.placeTrap(Dungeon.level, "room_probe:snare", neighbors[0], true) != null, "place trap");
                    check(LevelFeatures.placePlant(Dungeon.level, "room_probe:sprout", neighbors[1]) != null, "place plant");
                    check(LevelFeatures.seedBlob(Dungeon.level, "room_probe:mist", neighbors[0], 3) != null, "seed mist");
                    check(LevelFeatures.seedBlob(Dungeon.level, "room_probe:spark", neighbors[1], 4) != null, "seed sparks");
                    world.refreshVision(floor());
                    return neighbors;
                });
                Wire.Mirror snapshot = world.mirror(HERO).delta(null, 1, 0).packet();
                JSONObject map = mirrorSection(snapshot, MirrorSections.MAP);
                check("room_probe:blade.png".equals(map.getString(MirrorMapArt.TILES)), "tiles reference lost");
                var frameType = Class.forName("dev.spdmaker.mp.client.MirrorState");
                var apply = frameType.getDeclaredMethod("apply", frameType, Wire.Mirror.class);
                apply.setAccessible(true);
                Object frame = apply.invoke(null, null, snapshot);
                var mirrorType = Class.forName("dev.spdmaker.mp.client.NativeMirror");
                var constructor = mirrorType.getDeclaredConstructor();
                constructor.setAccessible(true);
                var install = mirrorType.getDeclaredMethod("install", frameType);
                install.setAccessible(true);
                try (Authority.Scope isolated = authority.enter()) {
                    install.invoke(constructor.newInstance(), frame);
                    check(Dungeon.level instanceof RegisteredLevel && Dungeon.depth == 35 && Dungeon.branch == 119
                            && Dungeon.level.tilesTex().equals(Assets.Environment.TILES_PRISON), "passive floor or vanilla fallback lost");
                    var trap = Dungeon.level.traps.get(features[0]);
                    var plant = Dungeon.level.plants.get(features[1]);
                    check(trap != null && trap.name().equals("Probe snare") && trap.color == 3 && trap.shape == 2,
                            "registered trap presentation lost");
                    check(plant != null && plant.name().equals("Probe sprout") && plant.image == 5,
                            "registered plant presentation lost");
                    var blobs = Dungeon.level.blobs.values();
                    check(blobs.size() == 2 && blobs.stream().allMatch(blob -> blob instanceof RegisteredBlob
                            && ((RegisteredBlob) blob).spec() == null) && blobs.stream().anyMatch(blob -> blob.tileDesc().equals("Blue sparks")),
                            "room gas dropped a content ID, lost text, or bound a local spec");
                }
                travel(Type.BRANCH_ENTRANCE, 1, 0);
                System.out.println("PASS registered room floor: reciprocal portal, detached features and two gas IDs");
            }
        }

        void runAssassin() throws Exception {
            Wire.Mirror stealthed, refreshed, strike;
            try (DungeonWorld room = new DungeonWorld(List.of(new DungeonWorld.Seat(HERO, "Assassin", 2)), SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                Hero hero = player().hero;
                hero.subClass = HeroSubClass.ASSASSIN;
                CloakOfShadows cloak = hero.belongings.getItem(CloakOfShadows.class);
                check(cloak != null && cloak.isEquipped(hero), "Rogue fixture needs the equipped cloak");
                snapshot();
                send(action(Wire.Command.ITEM_ACTION, player().ids.get(cloak), CloakOfShadows.AC_STEALTH));
                WorldMirror stealthState = world.mirror(HERO);
                stealthed = stealthState.delta(null, 1, 0).packet();
                int preparation = mirrorSection(stealthed, MirrorSections.HERO).getInt("actionBuff");
                check(hero.invisible == 1 && preparation > 0 && hero.buff(Preparation.class) != null,
                        "cloak failed to activate Preparation on the authority");

                hero.HP--; // A hero-only update reuses an identical cloak record.
                WorldMirror refreshedState = world.mirror(HERO);
                refreshed = refreshedState.delta(stealthState, 2, 1).packet();
                Rat target = new Rat();
                target.pos = -1;
                target.HP = target.HT = 100;
                target.defenseSkill = 0;
                target.state = target.PASSIVE;
                mounted(() -> {
                    // Choose a visible enemy two cells away and a passable intervening tile.
                    for (int cell = 0; cell < Dungeon.level.length() && target.pos == -1; cell++) {
                        if (!hero.fieldOfView[cell] || Dungeon.level.distance(hero.pos, cell) != 2
                                || !Dungeon.level.passable[cell] || Actor.findChar(cell) != null) continue;
                        for (int landing = 0; landing < Dungeon.level.length(); landing++) {
                            if (Dungeon.level.adjacent(hero.pos, landing) && Dungeon.level.adjacent(cell, landing)
                                    && Dungeon.level.passable[landing] && Dungeon.level.traps.get(landing) == null
                                    && Actor.findChar(landing) == null) {
                                target.pos = cell;
                                break;
                            }
                        }
                    }
                    check(target.pos >= 0, "missing blink target near the entrance");
                    Dungeon.level.mobs.add(target);
                    Authority.bind(target);
                    Actor.add(target);
                    return null;
                });
                int origin = hero.pos;
                send(action(Wire.Command.ACTIVATE_SKILL, preparation, null));
                Wire.Prompt prompt = world.prompt(HERO);
                check(prompt != null && prompt.kind == Wire.PromptKind.CELL, "missing prepared strike target prompt");
                send(response(prompt, target.pos + 1));
                check(hero.pos != origin && target.HP < target.HT && hero.invisible == 0 && hero.buff(Preparation.class) == null,
                        "prepared strike failed to blink, attack, or consume stealth");
                strike = world.mirror(HERO).delta(refreshedState, 3, 2).packet();
                boolean wound = false;
                for (Wire.MirrorSegment section : strike.segments) {
                    if (section.id != RoomEffects.SEGMENT) continue;
                    for (RoomEffects.Event event : RoomEffects.decode(section.inflate(), floor().level.length())) {
                        wound |= event.kind == RoomEffects.Kind.WOUND && event.actor == target.id();
                    }
                }
                check(wound, "the native Assassin ambush did not publish a Wound cue");
            }

            Class<?> frameType = Class.forName("dev.spdmaker.mp.client.MirrorState");
            var apply = frameType.getDeclaredMethod("apply", frameType, Wire.Mirror.class);
            apply.setAccessible(true);
            Class<?> mirrorType = Class.forName("dev.spdmaker.mp.client.NativeMirror");
            var constructor = mirrorType.getDeclaredConstructor();
            constructor.setAccessible(true);
            var install = mirrorType.getDeclaredMethod("install", frameType);
            install.setAccessible(true);
            var refresh = mirrorType.getDeclaredMethod("updateAlchemyInventory", frameType);
            refresh.setAccessible(true);
            Authority isolated = Authority.acquire(List.of());
            try (Authority.Scope scope = isolated.enter()) {
                Object mirror = constructor.newInstance();
                Object first = apply.invoke(null, null, stealthed);
                install.invoke(mirror, first);
                check(Dungeon.hero.invisible == 1 && ActionIndicator.action == Dungeon.hero.buff(Preparation.class)
                                && ActionIndicator.action != null && Dungeon.hero.buff(CloakOfShadows.cloakStealth.class) != null,
                        "active cloak or offered Preparation did not restore on the mirror");

                Object second = apply.invoke(null, first, refreshed);
                refresh.invoke(mirror, second);
                check(Dungeon.hero.invisible == 1 && Dungeon.hero.buff(CloakOfShadows.cloakStealth.class) != null,
                        "hero refresh lost or stacked cloak invisibility");

                Object third = apply.invoke(null, second, strike);
                refresh.invoke(mirror, third);
                check(Dungeon.hero.invisible == 0 && ActionIndicator.action == null
                                && Dungeon.hero.buff(CloakOfShadows.cloakStealth.class) == null,
                        "mirror kept stale stealth or Preparation after the strike");
            } finally {
                isolated.release();
            }
            foregroundIntact.run();
            System.out.println("PASS Assassin: cloak start, native prepared strike blink, and mirror refresh/removal");
        }

        void runCrystalPresentation() throws Exception {
            WorldMirror intact, changed, healed, walked, departed;
            CrystalSpire spire = new CrystalSpire();
            CrystalGuardian guardian = new CrystalGuardian();
            spire.spriteClass = CrystalSpireSprite.Blue.class;
            guardian.spriteClass = CrystalGuardianSprite.Green.class;
            int[] ids = new int[2];
            try (DungeonWorld room = new DungeonWorld(List.of(new DungeonWorld.Seat(HERO, "Probe", 0)), SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                mounted(() -> {
                    Dungeon.level.heaps.clear(); // The fixture has no heap sprites or heap updates.
                    List<Mob> fixtures = List.of(spire, guardian);
                    for (int i = 0; i < fixtures.size(); i++) {
                        Mob mob = fixtures.get(i);
                        int cell = 2 * Dungeon.level.width();
                        while (cell < Dungeon.level.length() && (!player().fov()[cell]
                                || !Dungeon.level.passable[cell] || Actor.findChar(cell) != null)) cell++;
                        check(cell < Dungeon.level.length(), "no visible cell for crystal fixture");
                        mob.pos = cell;
                        Dungeon.level.mobs.add(mob);
                        Authority.bind(mob);
                        Actor.add(mob);
                        ids[i] = mob.id();
                    }
                    return null;
                });
                intact = room.mirror(HERO);
                spire.HP = spire.HT / 2;
                guardian.HP = 1;
                field(CrystalGuardian.class, "recovering").setBoolean(guardian, true);
                changed = room.mirror(HERO);
                guardian.HP = guardian.HT;
                field(CrystalGuardian.class, "recovering").setBoolean(guardian, false);
                healed = room.mirror(HERO);
                field(Char.class, "previousPos").setInt(guardian, guardian.pos);
                guardian.pos = spire.pos; // Two visible actors can share a cell during playback.
                field(Actor.class, "time").setFloat(guardian, 19.5f);
                walked = room.mirror(HERO);
                mounted(() -> Dungeon.level.mobs.remove(guardian));
                departed = room.mirror(HERO);
            }

            Class<?> frameType = Class.forName("dev.spdmaker.mp.client.MirrorState");
            Class<?> mirrorType = Class.forName("dev.spdmaker.mp.client.NativeMirror");
            var constructor = mirrorType.getDeclaredConstructor();
            var apply = frameType.getDeclaredMethod("apply", frameType, Wire.Mirror.class);
            var install = mirrorType.getDeclaredMethod("install", frameType);
            var update = mirrorType.getDeclaredMethod("update", frameType, NativePlay.SceneAccess.class);
            var actor = mirrorType.getDeclaredMethod("actor", int.class);
            constructor.setAccessible(true);
            for (Method method : List.of(apply, install, update, actor)) method.setAccessible(true);
            NativePlay.SceneAccess scene = (NativePlay.SceneAccess) Proxy.newProxyInstance(
                    NativePlay.SceneAccess.class.getClassLoader(), new Class<?>[]{NativePlay.SceneAccess.class},
                    (proxy, method, args) -> { throw new AssertionError("Unexpected scene rebuild: " + method.getName()); });
            NativePlay.Controller controller = (NativePlay.Controller) Proxy.newProxyInstance(
                    NativePlay.Controller.class.getClassLoader(), new Class<?>[]{NativePlay.Controller.class},
                    (proxy, method, args) -> {
                        if (method.getName().equals("releaseAssets")) return null;
                        throw new AssertionError("Unexpected room callback: " + method.getName());
                    });
            NativePlay.begin(controller);
            Game previous = Game.instance;
            Camera previousCamera = Camera.main;
            try {
                new Game(null, null); // Install lookup context without starting a backend or creating any scene UI.
                field(Game.class, "scene").set(Game.instance, new GameScene());
                field(Game.class, "requestedReset").setBoolean(Game.instance, false);
                Camera.main = new Camera(0, 0, 320, 240, 1f);
                Object mirror = constructor.newInstance();
                Object first = apply.invoke(null, null, intact.delta(null, 1, 0).packet());
                install.invoke(mirror, first);
                Char oldSpire = (Char) actor.invoke(mirror, ids[0]);
                NativePlay.ActorProjection view = NativePlay.actorProjection();
                check(view != null && Actor.findById(ids[0]) == oldSpire, "missing initial actor projection");
                try (MirrorBundles ignored = new MirrorBundles(new IdentityHashMap<>(), new IdentityHashMap<>())) {
                    check(NativePlay.actorProjection() == null && Actor.findById(ids[0]) != oldSpire,
                            "mirror projection leaked into Bundle restoration");
                }
                CrystalSpireSprite spireArt = new CrystalSpireSprite.Blue();
                spireArt.link(oldSpire);
                CrystalGuardianSprite guardianArt = new CrystalGuardianSprite.Green();
                guardianArt.link((Char) actor.invoke(mirror, ids[1]));
                Field animation = field(MovieClip.class, "curAnim");
                float fullFrame = ((MovieClip.Animation) animation.get(spireArt)).frames[0].left;
                oldSpire.HP = spire.HP; // HP playback can precede installation of the delta.
                Object second = apply.invoke(null, first, changed.delta(intact, 2, 1).packet());
                update.invoke(mirror, second, scene);
                check(oldSpire.sprite == null && ((Char) actor.invoke(mirror, ids[0])).sprite == spireArt
                                && ((MovieClip.Animation) animation.get(spireArt)).frames[0].left > fullFrame,
                        "spire health delta replaced the sprite or left it showing the undamaged frame");
                check(((Char) actor.invoke(mirror, ids[1])).sprite == guardianArt && !guardianArt.looping(),
                        "recovering guardian did not crumple on its existing sprite");
                Object third = apply.invoke(null, second, healed.delta(changed, 3, 2).packet());
                update.invoke(mirror, third, scene);
                check(((Char) actor.invoke(mirror, ids[1])).sprite == guardianArt && guardianArt.looping(),
                        "healed guardian failed to stand up on its existing sprite");
                Char moving = (Char) actor.invoke(mirror, ids[1]);
                int from = moving.pos;
                Object fourth = apply.invoke(null, third, walked.delta(healed, 4, 3).packet());
                update.invoke(mirror, fourth, scene);
                check(NativePlay.actorProjection() == view && Actor.findById(ids[1]) == moving
                                && moving.sprite == guardianArt && moving.pos == spire.pos
                                && field(Char.class, "previousPos").getInt(moving) == from
                                && field(Actor.class, "time").getFloat(moving) == 19.5f,
                        "motion-only delta rebuilt or incompletely updated the mob");
                check(Actor.findChar(from) == null && Actor.findChar(spire.pos) == Actor.findById(Math.min(ids[0], ids[1]))
                                && NativePlay.projectedActorId(oldSpire) == 0,
                        "reused projection kept a stale cell or pre-restore actor identity");
                Object fifth = apply.invoke(null, fourth, departed.delta(walked, 5, 4).packet());
                update.invoke(mirror, fifth, scene);
                check(NativePlay.actorProjection() == view && Actor.findById(ids[1]) == null
                                && NativePlay.projectedActorId(moving) == 0 && !Actor.chars().contains(moving)
                                && Actor.findChar(spire.pos) == Actor.findById(ids[0]),
                        "departed actor survived in a projection index");
                Char survivor = view.byId(ids[0]);
                com.badlogic.gdx.utils.IntMap<Char> reassigned = new com.badlogic.gdx.utils.IntMap<>();
                reassigned.put(ids[1], survivor);
                NativePlay.projectActors(reassigned);
                check(NativePlay.actorProjection() == view && Actor.findById(ids[0]) == null
                                && Actor.findById(ids[1]) == survivor && NativePlay.projectedActorId(survivor) == ids[1]
                                && Actor.findChar(spire.pos) == survivor, "changed server ID left an old lookup");
            } finally {
                NativePlay.beforeSceneCreate(new com.watabou.noosa.Scene());
                Camera.main = previousCamera;
                Game.instance = previous;
            }
            foregroundIntact.run();
            System.out.println("PASS crystal mirror: reused native sprites, damaged spire frame, guardian crumple and recovery");
        }

        void runProgression() throws Exception {
            List<DungeonWorld.Seat> seats = List.of(new DungeonWorld.Seat(HERO, "Probe", 0),
                    new DungeonWorld.Seat(2, "Partner", 5));
            try (DungeonWorld room = new DungeonWorld(seats, SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                Hero hero = player().hero;
                TengusMask mask = new TengusMask();
                KingsCrown crown = new KingsCrown();
                mounted(() -> {
                    check(mask.collect(hero.belongings.backpack) && crown.collect(hero.belongings.backpack),
                            "could not grant progression items");
                    Statistics.qualifiedForRandomVictoryBadge = true;
                    return null;
                });
                snapshot();
                int maskId = player().ids.get(mask), crownId = player().ids.get(crown);
                Wire.Action wearMask = action(Wire.Command.ITEM_ACTION, maskId, "WEAR");
                int subclassCount = hero.heroClass.subClasses().length;
                send(wearMask);
                Wire.Prompt subclass = progressionPrompt(Wire.PromptKind.SUBCLASS, maskId);
                check(world.validate(2, response(subclass, 1)) != null, "partner could answer subclass prompt");
                check(world.validate(HERO, response(subclass, subclassCount + 2)) != null, "out-of-range subclass accepted");
                send(response(subclass, 0));
                check(hero.subClass == HeroSubClass.NONE && hero.belongings.contains(mask) && world.promptId(HERO) == 0,
                        "cancelling changed subclass or used mask");
                expectExpired(response(subclass, 1));
                send(wearMask);
                subclass = progressionPrompt(Wire.PromptKind.SUBCLASS, maskId);
                send(response(subclass, subclassCount + 1));
                check(Arrays.asList(hero.heroClass.subClasses()).contains(hero.subClass) && !hero.belongings.contains(mask)
                                && mounted(() -> Statistics.qualifiedForRandomVictoryBadge),
                        "random subclass was not applied by the authority");

                int abilityCount = hero.heroClass.armorAbilities().length;
                Wire.Action wearCrown = action(Wire.Command.ITEM_ACTION, crownId, "WEAR");
                send(wearCrown);
                Wire.Prompt ability = progressionPrompt(Wire.PromptKind.ABILITY, crownId);
                world.clearPrompt(HERO);
                expectExpired(response(ability, abilityCount + 1));
                check(hero.armorAbility == null && hero.belongings.contains(crown), "expiring used the crown");
                send(wearCrown);
                ability = progressionPrompt(Wire.PromptKind.ABILITY, crownId);
                send(response(ability, abilityCount + 1));
                check(hero.belongings.armor() instanceof ClassArmor && hero.armorAbility != null
                                && !hero.belongings.contains(crown) && mounted(() -> Statistics.qualifiedForRandomVictoryBadge),
                        "random crown choice was not applied by the authority");

                // Equip the no-crown starting state (class armor without an ability) for the second entry point.
                hero.armorAbility = null;
                Armor armor = hero.belongings.armor();
                snapshot();
                int armorId = player().ids.get(armor);
                send(action(Wire.Command.ITEM_ACTION, armorId, "ABILITY"));
                Wire.Prompt fromArmor = progressionPrompt(Wire.PromptKind.ABILITY, armorId);
                check(world.validate(HERO, response(fromArmor, abilityCount + 1)) != null, "class armor offered shuffle");
                send(response(fromArmor, 1));
                check(hero.belongings.armor() == armor && hero.armorAbility != null
                                && hero.armorAbility.getClass() == hero.heroClass.armorAbilities()[0].getClass()
                                && mounted(() -> !Statistics.qualifiedForRandomVictoryBadge),
                        "manual class armor choice did not use the requested index");
                expectExpired(response(fromArmor, 1));
                System.out.println("PASS progression: typed source IDs, cancellation, expiry, server shuffle and manual ability");
                armorTransfer(hero, (ClassArmor) armor, armorId);
                upgradePrompts(hero);
                skillPrompts(hero);
                questRewardPrompts(hero);
            }
        }

        private void armorTransfer(Hero hero, ClassArmor armor, int armorId) throws Exception {
            step = "native class armor transfer";
            LeatherArmor donor = new LeatherArmor();
            Flow glyph = new Flow();
            mounted(() -> {
                donor.level(3);
                donor.inscribe(glyph);
                donor.identify();
                check(donor.collect(hero.belongings.backpack), "could not grant donor armor");
                return null;
            });
            snapshot();
            int donorId = player().ids.get(donor);
            Wire.Action transfer = action(Wire.Command.ITEM_ACTION, armorId, "TRANSFER");
            send(transfer);
            // The localized description can span multiple prompt pages.
            Wire.Prompt prompt = world.prompt(HERO);
            while (prompt.kind == Wire.PromptKind.OPTIONS && prompt.options.size() == 1) {
                send(response(prompt, 1));
                prompt = world.prompt(HERO);
            }
            check(prompt.kind == Wire.PromptKind.OPTIONS && prompt.options.size() == 2, "missing armor transfer decision");
            send(response(prompt, 1));
            Wire.Prompt selector = world.prompt(HERO);
            check(selector.kind == Wire.PromptKind.ITEM && selector.itemIds.contains(donorId)
                    && !selector.itemIds.contains(armorId), "wrong armor transfer candidates");
            check(world.validate(2, response(selector, donorId)) != null, "partner could select the donor armor");
            send(response(selector, donorId));
            check(hero.belongings.armor() == armor && !hero.belongings.contains(donor)
                    && armor.tier == donor.tier && armor.trueLevel() == 3 && armor.glyph == glyph,
                    "armor transfer did not apply the native donor stats");
            expectExpired(response(selector, donorId));
            System.out.println("PASS native class armor transfer: confirmation, donor selection, isolation and application");
        }

        private void questRewardPrompts(Hero hero) throws Exception {
            step = "native Ghost reward";
            Ghost ghost = new Ghost();
            Shortsword weapon = new Shortsword();
            LeatherArmor armor = new LeatherArmor();
            Flow glyph = new Flow();
            position(floor().level.entrance());
            mounted(() -> {
                placeQuestNpc(ghost, hero);
                field(Ghost.Quest.class, "type").setInt(null, 1);
                field(Ghost.Quest.class, "spawned").setBoolean(null, true);
                field(Ghost.Quest.class, "given").setBoolean(null, true);
                field(Ghost.Quest.class, "processed").setBoolean(null, true);
                Ghost.Quest.weapon = weapon;
                Ghost.Quest.armor = armor;
                Ghost.Quest.enchant = null;
                Ghost.Quest.glyph = glyph;
                return null;
            });
            Wire.Action openGhost = action(Wire.Command.NATIVE_CELL, ghost.pos, null);
            send(openGhost);
            Wire.Prompt ghostOffer = rewardOffer(weapon, armor);
            check(ghostOffer.body.contains("\n\n"), "Ghost reward lost the full dialogue");
            check(world.prompt(2).kind == Wire.PromptKind.NONE && world.validate(2, response(ghostOffer, 2)) != null,
                    "Ghost reward leaked across seats");
            check("Invalid reward choice".equals(world.validate(HERO, response(ghostOffer, 3))), "invalid reward slot accepted");
            send(response(ghostOffer, 0));
            expectExpired(response(ghostOffer, 2));
            check(mounted(() -> Ghost.Quest.armor == armor && Dungeon.level.mobs.contains(ghost))
                            && armor.glyph == null && !armor.isIdentified() && !hero.belongings.contains(armor),
                    "cancelling applied the Ghost reward");

            send(openGhost);
            Wire.Action hiddenGhost = response(rewardOffer(weapon, armor), 2);
            hero.fieldOfView[ghost.pos] = false;
            expectExpired(hiddenGhost);
            check(world.prompt(HERO).kind == Wire.PromptKind.NONE, "hidden NPC reward stayed open");
            hero.fieldOfView[ghost.pos] = true;
            send(openGhost);
            Wire.Action claimArmor = response(rewardOffer(weapon, armor), 2);
            expectExpired(hiddenGhost);
            send(claimArmor);
            expectExpired(claimArmor);
            check(mounted(() -> Ghost.Quest.completed() && !Dungeon.level.mobs.contains(ghost))
                            && hero.belongings.contains(armor) && armor.isIdentified() && armor.glyph == glyph
                            && !hero.belongings.contains(weapon), "Ghost did not award exactly the selected armor");

            step = "native Wandmaker reward";
            Wandmaker wandmaker = new Wandmaker();
            Wand wand1 = new WandOfMagicMissile(), wand2 = new WandOfFrost();
            Embers embers = new Embers();
            mounted(() -> {
                placeQuestNpc(wandmaker, hero);
                field(Wandmaker.Quest.class, "type").setInt(null, 2);
                field(Wandmaker.Quest.class, "given").setBoolean(null, true);
                Wandmaker.Quest.wand1 = wand1;
                Wandmaker.Quest.wand2 = wand2;
                check(embers.collect(hero.belongings.backpack), "could not grant fixture embers");
                return null;
            });
            Wire.Action openWandmaker = action(Wire.Command.NATIVE_CELL, wandmaker.pos, null);
            send(openWandmaker);
            Wire.Action staleWand = response(rewardOffer(wand1, wand2), 1);
            mounted(() -> {
                check(embers.detach(hero.belongings.backpack) == embers, "could not remove fixture embers");
                return null;
            });
            expectExpired(staleWand);
            check(mounted(() -> Wandmaker.Quest.wand1 == wand1 && Dungeon.level.mobs.contains(wandmaker))
                            && !hero.belongings.contains(wand1), "stale Wandmaker reward was applied");
            mounted(() -> {
                check(embers.collect(hero.belongings.backpack), "could not restore fixture embers");
                return null;
            });
            send(openWandmaker);
            Wire.Action claimWand = response(rewardOffer(wand1, wand2), 2);
            send(claimWand);
            expectExpired(claimWand);
            check(mounted(() -> Wandmaker.Quest.wand1 == null && Wandmaker.Quest.wand2 == null
                            && !Dungeon.level.mobs.contains(wandmaker)) && !hero.belongings.contains(embers)
                            && hero.belongings.contains(wand2) && wand2.isIdentified() && !hero.belongings.contains(wand1),
                    "Wandmaker did not consume the quest item and award only the selected wand");
            foregroundIntact.run();
            System.out.println("PASS native quest rewards: Ghost and Wandmaker previews, seat isolation, cancellation, stale offers and exact claims");
        }

        private void placeQuestNpc(Mob npc, Hero hero) {
            Level level = Dungeon.level;
            for (int cell = 0; cell < level.length(); cell++) {
                if (!level.adjacent(hero.pos, cell) || !level.passable[cell] || level.pit[cell]
                        || !hero.fieldOfView[cell] || Actor.findChar(cell) != null) continue;
                npc.pos = cell;
                level.mobs.add(npc);
                Authority.bind(npc);
                Actor.add(npc);
                return;
            }
            throw new AssertionError("no visible fixture cell next to hero");
        }

        private Wire.Prompt rewardOffer(Item first, Item second) throws Exception {
            Wire.Prompt offer = world.prompt(HERO);
            byte[] encoded = Wire.encode(offer);
            Wire.Prompt decoded = (Wire.Prompt) Wire.decode(encoded);
            check(decoded.id == offer.id && decoded.kind == Wire.PromptKind.REWARD && decoded.rewards.size() == 2
                            && decoded.sourceId == 0 && decoded.itemIds.isEmpty() && !decoded.title.isBlank(),
                    "missing typed reward preview");
            mounted(() -> {
                Item[] expected = {first, second};
                for (int i = 0; i < expected.length; i++) {
                    Wire.RewardItem preview = decoded.rewards.get(i);
                    Item item = expected[i];
                    check(preview.image == item.image() && preview.title.equals(item.title())
                            && preview.info.equals(item.info()) && !player().hero.belongings.contains(item), "wrong reward preview");
                }
                return null;
            });
            expectWireRejection(() -> Wire.decode(Arrays.copyOf(encoded, encoded.length - 1)));
            expectWireRejection(() -> Wire.encode(new Wire.Prompt(decoded.id, decoded.title, decoded.body,
                    decoded.rewards.subList(0, 1))));
            return decoded;
        }

        private void skillPrompts(Hero first) throws Exception {
            DungeonWorld.Player second = floor().members.stream().filter(member -> member.hero != first)
                    .findFirst().orElseThrow();
            int[] ids = mounted(() -> {
                Combo a = readyCombo(first);
                Combo b;
                try (Authority.Scope routed = authority.route(second)) { b = readyCombo(second.hero); }
                return new int[]{a.id(), b.id()};
            });
            Wire.Action activateA = action(Wire.Command.ACTIVATE_SKILL, ids[0], null);
            Wire.Action activateB = action(Wire.Command.ACTIVATE_SKILL, ids[1], null);
            check(world.validate(2, activateA) != null && world.validate(HERO, activateB) != null,
                    "a skill ID from another seat was accepted");
            send((Wire.Action) Wire.decode(Wire.encode(activateA)));
            send(2, activateB);
            Wire.Prompt menuA = world.prompt(HERO), menuB = world.prompt(2);
            check(menuA.kind == Wire.PromptKind.OPTIONS && menuB.kind == menuA.kind && menuA.id != menuB.id,
                    "the native skill menus were not independently captured");
            String clobber = Messages.titleCase(Combo.ComboMove.CLOBBER.title());
            check(menuA.options.contains(clobber) && menuB.options.contains(clobber), "vanilla move missing from skill menu");
            send(response(menuA, menuA.options.indexOf(clobber) + 1));
            send(2, response(menuB, menuB.options.indexOf(clobber) + 1));
            Wire.Prompt cellA = world.prompt(HERO), cellB = world.prompt(2);
            check(cellA.kind == Wire.PromptKind.CELL && cellB.kind == cellA.kind && cellA.id != cellB.id,
                    "interleaved Combo moves did not open distinct native cell selectors");
            check(world.validate(HERO, response(cellB, 0)) != null, "seat could cancel another seat's Combo");
            send(2, response(cellB, 0));
            check(world.promptId(HERO) == cellA.id, "cancelling one Combo cleared another seat's selector");
            send(response(cellA, 0));
            expectExpired(response(cellA, 1));
            System.out.println("PASS native skill: independently banked Combo actions, menu, cell selector, cancellation and replay rejection");
        }

        private Combo readyCombo(Hero hero) {
            Combo combo = Buff.affect(hero, Combo.class);
            combo.hit(hero);
            combo.hit(hero);
            return combo;
        }

        void runArtifacts() throws Exception {
            List<DungeonWorld.Seat> seats = List.of(new DungeonWorld.Seat(HERO, "Probe", 0),
                    new DungeonWorld.Seat(2, "Partner", 5));
            try (DungeonWorld room = new DungeonWorld(seats, SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                Hero hero = player().hero;
                DriedRose rose = new DriedRose();
                Shortsword blade = new Shortsword();
                LeatherArmor armor = new LeatherArmor();
                mounted(() -> {
                    field(Ghost.Quest.class, "spawned").setBoolean(null, true);
                    field(Ghost.Quest.class, "processed").setBoolean(null, true);
                    Ghost.Quest.complete();
                    check(rose.identify().collect(hero.belongings.backpack) && blade.identify().collect(hero.belongings.backpack),
                            "could not grant outfit fixture items");
                    armor.identify();
                    hero.belongings.armor = armor;
                    return null;
                });
                snapshot();
                Wire.Mirror mirror = world.mirror(HERO).delta(null, 1, 0).packet();
                check(mirrorSection(mirror, MirrorSections.JOURNAL).getBoolean("ghostQuestCompleted"),
                        "own mirror did not unlock the rose");
                int roseId = player().ids.get(rose), bladeId = player().ids.get(blade), armorId = player().ids.get(armor);
                send(action(Wire.Command.ITEM_ACTION, roseId, DriedRose.AC_OUTFIT));
                Wire.Prompt outfit = (Wire.Prompt) Wire.decode(Wire.encode(world.prompt(HERO)));
                check(outfit.kind == Wire.PromptKind.GHOST_OUTFIT && outfit.sourceId == roseId,
                        "native outfit window was not bound to the rose");
                check(world.validate(2, response(outfit, 1)) != null && world.validate(HERO, response(outfit, 3)) != null,
                        "accepted foreign outfit prompt or invalid slot");
                send(response(outfit, 1));
                Wire.Prompt pick = world.prompt(HERO);
                check(pick.kind == Wire.PromptKind.ITEM && pick.itemIds.contains(bladeId) && !pick.itemIds.contains(armorId),
                        "weapon slot opened the wrong selector");
                send(response(pick, 0));
                check(rose.ghostWeapon() == null && hero.belongings.contains(blade), "cancellation transferred gear");
                expectExpired(response(pick, bladeId));
                send(response(world.prompt(HERO), 1));
                send(response(world.prompt(HERO), bladeId));
                check(rose.ghostWeapon() == blade && !hero.belongings.contains(blade), "weapon was not moved into the rose");
                send(response(world.prompt(HERO), 2));
                send(response(world.prompt(HERO), armorId));
                check(rose.ghostArmor() == armor && !hero.belongings.contains(armor), "worn armor was not moved into the rose");
                send(response(world.prompt(HERO), 1));
                check(rose.ghostWeapon() == null && hero.belongings.contains(blade), "clicking the occupied slot did not return the weapon");
                send(response(world.prompt(HERO), 0));
                System.out.println("PASS native Dried Rose: slot and selector bindings, cancel, replay rejection, outfit and return");

                UnstableSpellbook book = new UnstableSpellbook();
                ScrollOfIdentify stock = new ScrollOfIdentify();
                Shortsword unIDed = new Shortsword();
                Field charge = field(Artifact.class, "charge");
                mounted(() -> {
                    hero.belongings.artifact = book;
                    check(stock.collect(hero.belongings.backpack) && unIDed.collect(hero.belongings.backpack), "could not grant scroll fixtures");
                    ((List<?>) field(UnstableSpellbook.class, "scrolls").get(book)).remove(ScrollOfIdentify.class);
                    charge.setInt(book, 2);
                    com.watabou.utils.Random.pushGenerator(4);
                    return null;
                });
                snapshot();
                int bookId = player().ids.get(book), target = player().ids.get(unIDed);
                send(action(Wire.Command.ITEM_ACTION, bookId, UnstableSpellbook.AC_READ));
                Wire.Prompt read = world.prompt(HERO);
                check(read.kind == Wire.PromptKind.OPTIONS && read.options.get(0).equals(stock.trueName())
                                && charge.getInt(book) == 1 && hero.buff(UnstableSpellbook.ExploitHandler.class) == null,
                        "regular spellbook choice was missing, rerolled, or not charged");
                send(response(read, 1));
                Wire.Prompt select = world.prompt(HERO);
                check(select.kind == Wire.PromptKind.ITEM && select.itemIds.contains(target)
                                && world.validate(2, response(select, target)) != null,
                        "generated Identify selector not scoped to the reader");
                send(response(select, target));
                check(unIDed.isIdentified() && hero.belongings.contains(stock) && charge.getInt(book) == 1,
                        "regular scroll did not identify exactly once without consuming a carried scroll");
                expectExpired(response(select, target));
                mounted(() -> {
                    com.watabou.utils.Random.popGenerator();
                    charge.setInt(book, 2);
                    com.watabou.utils.Random.pushGenerator(4);
                    return null;
                });
                send(action(Wire.Command.ITEM_ACTION, bookId, UnstableSpellbook.AC_READ));
                read = world.prompt(HERO);
                world.clearPrompt(HERO);
                expectExpired(response(read, 2));
                check(charge.getInt(book) == 1 && hero.buff(UnstableSpellbook.ExploitHandler.class) == null,
                        "expired read refunded the first charge or left an actor");
                mounted(() -> {
                    com.watabou.utils.Random.popGenerator();
                    charge.setInt(book, 2);
                    com.watabou.utils.Random.pushGenerator(4);
                    return null;
                });
                send(action(Wire.Command.ITEM_ACTION, bookId, UnstableSpellbook.AC_READ));
                send(response(world.prompt(HERO), 2));
                Wire.Prompt result = (Wire.Prompt) Wire.decode(Wire.encode(world.prompt(HERO)));
                check(result.kind == Wire.PromptKind.DIVINATION && result.divination.items.size() == 4
                                && charge.getInt(book) == 0 && hero.belongings.contains(stock),
                        "empowered scroll did not deliver private discoveries and spend both charges");
                check(world.validate(2, response(result, 0)) != null && world.validate(HERO, response(result, 1)) != null,
                        "Divination results allowed an invalid response");
                send(response(result, 0));
                expectExpired(response(result, 0));
                mounted(() -> {
                    com.watabou.utils.Random.popGenerator();
                    charge.setInt(book, 1);
                    com.watabou.utils.Random.pushGenerator(4);
                    return null;
                });
                send(action(Wire.Command.ITEM_ACTION, bookId, UnstableSpellbook.AC_READ));
                check(world.prompt(HERO).kind == Wire.PromptKind.ITEM && charge.getInt(book) == 0,
                        "last charge did not open the regular-only selector");
                send(response(world.prompt(HERO), 0));
                System.out.println("PASS native Spellbook: retained roll, Identify, empowered Divination, last charge, expiry and replay rejection");
            }
        }

        void runEnchantment() throws Exception {
            List<DungeonWorld.Seat> seats = List.of(new DungeonWorld.Seat(HERO, "Probe", 0), new DungeonWorld.Seat(2, "Partner", 5));
            try (DungeonWorld room = new DungeonWorld(seats, SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                enchantmentPrompts(player().hero);
                augmentAndSirenPrompts(player().hero);
            }
        }

        void runMasteryPotion() throws Exception {
            List<DungeonWorld.Seat> seats = List.of(new DungeonWorld.Seat(HERO, "Probe", 0), new DungeonWorld.Seat(2, "Partner", 5));
            try (DungeonWorld room = new DungeonWorld(seats, SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                Hero hero = player().hero;
                DungeonWorld.Player partner = floor().members.get(1);
                PotionOfMastery first = new PotionOfMastery(), second = new PotionOfMastery();
                Shortsword blade = new Shortsword();
                mounted(() -> {
                    check(!first.isKnown() && first.collect(hero.belongings.backpack)
                            && blade.collect(hero.belongings.backpack), "could not prepare unknown potion and weapon");
                    try (Authority.Scope routed = authority.route(partner)) {
                        check(second.collect(partner.hero.belongings.backpack), "could not prepare partner's potion");
                    }
                    return null;
                });
                snapshot();
                int bladeId = player().ids.get(blade);
                send(action(Wire.Command.ITEM_ACTION, player().ids.get(first), "DRINK"));
                Wire.Prompt bag = world.prompt(HERO);
                check(bag.kind == Wire.PromptKind.ITEM && bag.itemIds.contains(bladeId)
                        && !hero.belongings.contains(first), "unknown Mastery did not detach and open the selector");
                send(response(bag, 0));
                Wire.Prompt warning = world.prompt(HERO);
                Wire.Action resume = option(warning, Messages.get(ExoticPotion.class, "no"));
                check(world.validate(2, resume) != null && partner.hero.belongings.contains(second),
                        "partner could answer the detached potion warning");
                send(resume);
                expectExpired(resume);
                bag = world.prompt(HERO);
                check(bag.kind == Wire.PromptKind.ITEM && bag.itemIds.contains(bladeId) && !blade.masteryPotionBonus,
                        "declining the warning did not restore the original selector");
                send(response(bag, bladeId));
                check(blade.masteryPotionBonus && world.promptId(HERO) == 0 && partner.hero.belongings.contains(second),
                        "detached potion did not apply to the original seat's weapon");
                world.snapshot(2, round, round, false, 0, Map.of(), Map.of(), Map.of());
                send(2, action(Wire.Command.ITEM_ACTION, partner.ids.get(second), "DRINK"));
                bag = world.prompt(2);
                check(bag.kind == Wire.PromptKind.ITEM, "known Mastery did not open the selector");
                send(2, response(bag, 0));
                check(world.promptId(2) == 0 && partner.hero.belongings.contains(second), "cancelling known Mastery spent it");
                System.out.println("PASS native Mastery: detached warning, reopen, exact effect, known cancellation and seat isolation");
            }
        }

        private void augmentAndSirenPrompts(Hero hero) throws Exception {
            step = "native augmentation and detached Siren's Song";
            StoneOfAugmentation stone = new StoneOfAugmentation();
            Shortsword blade = new Shortsword();
            DungeonWorld.Player other = floor().members.stream().filter(member -> member.hero != hero)
                    .findFirst().orElseThrow();
            ScrollOfSirensSong first = new ScrollOfSirensSong(), second = new ScrollOfSirensSong();
            mounted(() -> {
                check(stone.collect(hero.belongings.backpack) && blade.collect(hero.belongings.backpack)
                                && first.collect(hero.belongings.backpack), "could not grant lead's prompt items");
                try (Authority.Scope partner = authority.route(other)) {
                    check(second.collect(other.hero.belongings.backpack), "could not grant partner's scroll");
                }
                return null;
            });
            snapshot();
            int stoneId = player().ids.get(stone), bladeId = player().ids.get(blade);
            send(action(Wire.Command.ITEM_ACTION, stoneId, StoneOfAugmentation.AC_USE));
            send(response(world.prompt(HERO), bladeId));
            Wire.Prompt augment = (Wire.Prompt) Wire.decode(Wire.encode(world.prompt(HERO)));
            check(augment.kind == Wire.PromptKind.AUGMENT && augment.sourceId == bladeId,
                    "missing original augmentation target");
            check(world.validate(HERO, response(augment, Weapon.Augment.NONE.ordinal() + 1)) != null
                            && world.validate(other.seat.id, response(augment, Weapon.Augment.SPEED.ordinal() + 1)) != null,
                    "augmentation accepted its current value or foreign seat");
            send(response(augment, 0));
            check(world.prompt(HERO).kind == Wire.PromptKind.ITEM && stone.quantity() == 1,
                    "leaving the augmentation window did not return to the original item selector");
            send(response(world.prompt(HERO), bladeId));
            send(response(world.prompt(HERO), Weapon.Augment.SPEED.ordinal() + 1));
            check(blade.augment == Weapon.Augment.SPEED && !hero.belongings.contains(stone),
                    "native augmentation did not change the item and spend the stone");

            world.snapshot(other.seat.id, round, round, false, 0, Map.of(), Map.of(), Map.of());
            send(action(Wire.Command.ITEM_ACTION, player().ids.get(first), Scroll.AC_READ));
            Wire.Prompt detached = world.prompt(HERO);
            check(detached.kind == Wire.PromptKind.CELL && !hero.belongings.contains(first),
                    "unknown Siren's Song did not detach and open its cell selector");
            send(other.seat.id, action(Wire.Command.ITEM_ACTION, other.ids.get(second), Scroll.AC_READ));
            check(world.prompt(other.seat.id).kind == Wire.PromptKind.CELL && other.hero.belongings.contains(second),
                    "partner's known scroll should not detach before a target is selected");
            send(response(detached, hero.pos + 1));
            check(world.promptId(HERO) == 0 && other.hero.belongings.contains(second),
                    "later known scroll invalidated or consumed another seat's prompt");
            send(other.seat.id, response(world.prompt(other.seat.id), 0));
            System.out.println("PASS native augmentation and detached Siren's Song: vanilla callback, cancel and seat isolation");
        }

        private void enchantmentPrompts(Hero hero) throws Exception {
            step = "native enchantment";
            Shortsword weapon = new Shortsword();
            LeatherArmor armor = new LeatherArmor();
            ScrollOfEnchantment scroll = new ScrollOfEnchantment();
            mounted(() -> {
                check(!scroll.isKnown(), "fixture needs an unknown enchantment scroll");
                armor.inscribe(new Flow());
                check(weapon.collect(hero.belongings.backpack) && armor.collect(hero.belongings.backpack)
                                && scroll.quantity(3).collect(hero.belongings.backpack), "could not grant enchantment items");
                return null;
            });
            snapshot();
            int scrollId = player().ids.get(scroll), armorId = player().ids.get(armor), weaponId = player().ids.get(weapon);
            Wire.Action read = action(Wire.Command.ITEM_ACTION, scrollId, Scroll.AC_READ);
            send(read);
            check(scroll.quantity() == 2 && world.prompt(HERO).itemIds.contains(armorId), "unknown scroll did not detach once and open the selector");
            send(response(world.prompt(HERO), 0));
            Wire.Prompt discard = world.prompt(HERO);
            check(discard.kind == Wire.PromptKind.OPTIONS, "unknown scroll dismissal did not warn about consumption");
            send(response(discard, 2));
            send(response(world.prompt(HERO), armorId));
            Wire.Prompt offer = world.prompt(HERO);
            byte[] encoded = Wire.encode(offer);
            offer = (Wire.Prompt) Wire.decode(encoded);
            check(offer.kind == Wire.PromptKind.ENCHANTMENT && offer.enchantmentInfo.stream().allMatch(text -> !text.isEmpty()),
                    "enchantment offer did not include inspectable choices");
            expectWireRejection(() -> Wire.decode(Arrays.copyOf(encoded, encoded.length - 1)));
            check(world.validate(2, response(offer, 1)) != null && world.validate(HERO, response(offer, 5)) != null,
                    "foreign seat or out-of-range enchantment choice accepted");
            send(response(offer, 4));
            expectExpired(response(offer, 1));
            send(response(world.prompt(HERO), 2));
            Wire.Prompt returned = world.prompt(HERO);
            check(returned.kind == Wire.PromptKind.ENCHANTMENT && returned.options.equals(offer.options)
                    && returned.enchantmentInfo.equals(offer.enchantmentInfo) && scroll.quantity() == 2,
                    "returning from the warning rerolled or consumed another scroll");
            send(response(returned, 2));
            check(armor.glyph != null && !(armor.glyph instanceof Flow)
                    && mounted(() -> armor.glyph.name().equals(returned.options.get(1))), "wrong armor glyph applied");
            expectExpired(response(returned, 2));

            send(read);
            send(response(world.prompt(HERO), 0));
            check(scroll.quantity() == 2 && world.promptId(HERO) == 0, "dismissing a known scroll before selecting spent it");
            send(read);
            send(response(world.prompt(HERO), weaponId));
            offer = world.prompt(HERO);
            String chosen = offer.options.get(0);
            send(response(offer, 1));
            check(scroll.quantity() == 1 && weapon.enchantment != null && mounted(() -> weapon.enchantment.name().equals(chosen)),
                    "weapon enchantment or consumption did not match the offered choice");
            System.out.println("PASS native enchantment: unknown and known consumption, inspectable armor/weapon offers, Back, and rejected stale/foreign choices");
        }

        private void upgradePrompts(Hero hero) throws Exception {
            Shortsword blade = new Shortsword();
            ScrollOfUpgrade scroll = new ScrollOfUpgrade();
            MagicalInfusion infusion = new MagicalInfusion();
            int before = mounted(() -> {
                check(!scroll.isKnown(), "fixture needs an unknown scroll for the detached upgrade path");
                blade.identify(false);
                check(blade.collect(hero.belongings.backpack) && scroll.quantity(2).collect(hero.belongings.backpack)
                        && infusion.collect(hero.belongings.backpack), "could not grant native upgrade items");
                return blade.level();
            });
            snapshot();
            int bladeId = player().ids.get(blade), scrollId = player().ids.get(scroll), infusionId = player().ids.get(infusion);
            send(action(Wire.Command.ITEM_ACTION, scrollId, Scroll.AC_READ));
            Wire.Prompt detached = selectUpgradeTarget(bladeId, 0);
            check(scroll.quantity() == 1 && blade.level() == before, "identifying used a scroll without opening the upgrade choice");
            check(detached.upgrade.detachedSprite > 0, "the detached scroll lost its sprite on the wire");
            check(world.validate(2, response(detached, 1)) != null, "partner answered a private upgrade prompt");
            check(world.validate(HERO, response(detached, 3)) != null, "invalid upgrade choice accepted");
            send(response(detached, 2));
            expectExpired(response(detached, 1));
            detached = selectUpgradeTarget(bladeId, 0);
            send(response(detached, 1));
            check(blade.level() == before + 1 && scroll.quantity() == 1,
                    "detached upgrade failed to upgrade once without consuming the remaining scroll");
            Wire.Prompt next = upgradePrompt(bladeId, scrollId);
            send(response(next, 0));
            send(response(world.prompt(HERO), 0));
            check(blade.level() == before + 1 && scroll.quantity() == 1 && world.promptId(HERO) == 0,
                    "dismissing the next upgrade consumed a known scroll");

            send(action(Wire.Command.ITEM_ACTION, infusionId, "CAST"));
            Wire.Prompt spell = selectUpgradeTarget(bladeId, infusionId);
            send(response(spell, 1));
            expectExpired(response(spell, 1));
            check(blade.level() == before + 2 && !hero.belongings.contains(infusion), "infusion did not upgrade exactly once");
            System.out.println("PASS native upgrade: detached scroll, Back, chained preview, infusion, per-seat validation and replay rejection");
        }

        private Wire.Prompt selectUpgradeTarget(int blade, int source) throws IOException {
            Wire.Prompt bag = world.prompt(HERO);
            check(bag.kind == Wire.PromptKind.ITEM && bag.itemIds.contains(blade), "missing authority upgrade item selector");
            send(response(bag, blade));
            return upgradePrompt(blade, source);
        }

        private Wire.Prompt upgradePrompt(int blade, int source) throws IOException {
            Wire.Prompt prompt = world.prompt(HERO);
            check(prompt != null && prompt.kind == Wire.PromptKind.UPGRADE, "expected the native upgrade window");
            Wire.Prompt decoded = (Wire.Prompt) Wire.decode(Wire.encode(prompt));
            check(decoded.id == prompt.id && decoded.kind == Wire.PromptKind.UPGRADE
                            && decoded.upgrade.targetId == blade && decoded.upgrade.sourceId == source,
                    "upgrade prompt did not preserve the viewer-local item identities");
            return decoded;
        }

        private Wire.Prompt progressionPrompt(Wire.PromptKind kind, int sourceId) throws IOException {
            Wire.Prompt prompt = world.prompt(HERO);
            check(prompt.kind == kind && prompt.sourceId == sourceId && prompt.options.isEmpty(), "wrong native progression prompt");
            Wire.Prompt decoded = (Wire.Prompt) Wire.decode(Wire.encode(prompt));
            check(decoded.id == prompt.id && decoded.kind == kind && decoded.sourceId == sourceId, "progression prompt did not round trip");
            byte[] zeroSource = Wire.encode(new Wire.Prompt(prompt.id, kind, 1));
            zeroSource[zeroSource.length - 1] = 0;
            expectWireRejection(() -> Wire.decode(zeroSource));
            expectWireRejection(() -> Wire.decode(Arrays.copyOf(zeroSource, zeroSource.length - 1)));
            expectWireRejection(() -> Wire.encode(new Wire.Prompt(prompt.id, kind, 0)));
            return prompt;
        }

        void runPartyTravel() throws Exception {
            var seats = List.of(new DungeonWorld.Seat(HERO, "Lead", 0), new DungeonWorld.Seat(2, "Ally", 0));
            try (DungeonWorld room = new DungeonWorld(seats, SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                LevelWorldContext source = floor();
                DungeonWorld.Player lead = player(), ally = source.members.get(1);
                position(source.level.entrance());
                int pit = mounted(() -> {
                    for (int cell = 0; cell < Dungeon.level.length(); cell++) {
                        if (Dungeon.level.adjacent(lead.hero.pos, cell) && Dungeon.level.passable[cell]
                                && Actor.findChar(cell) == null) {
                            Level.set(cell, Terrain.CHASM);
                            Dungeon.observe();
                            lead.visited()[cell] = true;
                            return cell;
                        }
                    }
                    throw new AssertionError("Bad travel fixture: no adjacent pit tile");
                });
                Wire.Action step = action(Wire.Command.NATIVE_CELL, pit, null);
                send(step);
                Wire.Prompt jump = world.prompt(HERO);
                check(jump != null && jump.kind == Wire.PromptKind.OPTIONS, "jump did not request confirmation");
                send(response(jump, 2));
                check(world.currentFloor(HERO) == source && world.currentFloor(2) == source, "declining jump moved the party");
                send(step);
                send(response(world.prompt(HERO), 1));
                checkFloor(2, 0);
                check(world.currentFloor(2) == floor() && lead.hero.pos != ally.hero.pos
                        && lead.hero.buff(Cripple.class) != null && ally.hero.buff(Cripple.class) != null,
                        "voluntary fall did not land both heroes independently");

                position(floor().level.entrance());
                ScrollOfPassage scroll = new ScrollOfPassage();
                mounted(() -> { check(scroll.collect(), "cannot collect Passage"); return null; });
                snapshot();
                Wire.Action read = action(Wire.Command.ITEM_ACTION, lead.ids.get(scroll), Scroll.AC_READ);
                send(read);
                checkFloor(1, 0);
                check(world.currentFloor(2) == floor() && lead.hero.pos != ally.hero.pos
                        && !lead.hero.belongings.contains(scroll), "Passage did not carry the party and consume the scroll");

                position(floor().level.entrance());
                mounted(() -> {
                    PitfallTrap.DelayedPit pitfall = Buff.affect(lead.hero, PitfallTrap.DelayedPit.class);
                    pitfall.positions = new int[]{ally.hero.pos};
                    pitfall.depth = Dungeon.depth;
                    pitfall.branch = Dungeon.branch;
                    field(Actor.class, "time").setFloat(pitfall, Actor.now() - 1);
                    return null;
                });
                send(action(Wire.Command.WAIT, 0, null));
                checkFloor(2, 0);
                check(world.currentFloor(2) == floor() && lead.hero.pos != ally.hero.pos,
                        "a pitfall under the non-routed hero did not carry the party");
                System.out.println("PASS party travel: jump confirmation, landing effects, Passage and non-routed pitfall");
            }
        }

        void runAmuletEnding() throws Exception {
            try (DungeonWorld room = new DungeonWorld(List.of(new DungeonWorld.Seat(HERO, "Probe", 0),
                    new DungeonWorld.Seat(2, "Partner", 5)), SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                Amulet amulet = new Amulet();
                mounted(() -> {
                    check(amulet.collect(player().hero.belongings.backpack), "could not grant fixture Amulet");
                    return null;
                });
                snapshot();
                send(action(Wire.Command.ITEM_ACTION, player().ids.get(amulet), "END"));
                ending(false);
                System.out.println("PASS room Amulet ending without starting its curse");
            }
        }

        void run() {
            DungeonWorld.Seat lead = new DungeonWorld.Seat(HERO, "Probe", 0);
            List<DungeonWorld.Seat> seats = List.of(lead, new DungeonWorld.Seat(2, "Partner", 5));
            try (DungeonWorld room = new DungeonWorld(seats, SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                if (mode == Wire.Mode.GROUP) {
                    throwPrompts();
                    missileWarning();
                    wandPrompts();
                    clericPrompts();
                    sealPrompts();
                }
                for (int depth = 1; depth <= 25; depth++) {
                    checkFloor(depth, 0);
                    if (mode == Wire.Mode.GROUP) {
                        if (!brewed && (depth == 3 || depth == 4)) brewAtPot();
                        if (depth == 5) check(brewed, "missing native sewer laboratory pot");
                        if (depth == 6) shopPrompts();
                    }
                    if (depth % 5 == 0) clearBoss();
                    if (!mined && stairs(Type.BRANCH_EXIT) != null && depth >= 12 && depth <= 14) mine();
                    if (!vaulted && depth >= 17 && depth <= 19 && stairs(Type.BRANCH_EXIT) != null) vault();
                    travel(Type.REGULAR_EXIT, depth + 1, 0);
                }
                check(mined, "blacksmith room not generated");
                check(vaulted, "Imp vault room not generated");
                check(floor().level instanceof LastLevel, "missing native Amulet level");
                step = "pick up generated Amulet on 26";
                position(LastLevel.AMULET_POS);
                send(action(Wire.Command.NATIVE_CELL, LastLevel.AMULET_POS, null));
                snapshot(); // Populate the same per-seat inventory IDs used for wire actions.
                int amulet = mounted(() -> {
                    check(Statistics.amuletObtained, "vanilla pickup did not record the Amulet");
                    Integer id = player().ids.get(player().hero.belongings.getItem(Amulet.class));
                    check(id != null, "native pickup did not publish the Amulet");
                    return id;
                });
                travel(Type.REGULAR_ENTRANCE, 25, 0);
                LevelWorldContext source = floor();
                LevelTransition up = requireStairs(Type.REGULAR_ENTRANCE);
                position(up.cell());
                step = "confirm native Ascension at 25";
                if (mode == Wire.Mode.GROUP) {
                    mounted(() -> {
                        DungeonWorld.Player partner = source.members.stream().filter(member -> member.seat.id == 2)
                                .findFirst().orElseThrow();
                        // Let the non-bearer stand on the actual stair and request travel.
                        player().hero.pos = partner.hero.pos;
                        partner.hero.pos = up.cell();
                        world.refreshVision(source);
                        return null;
                    });
                }
                int initiator = mode == Wire.Mode.GROUP ? 2 : HERO;
                String accept = Messages.get(Amulet.class, "ascent_yes");
                send(initiator, action(Wire.Command.NATIVE_CELL, up.cell(), null));
                Wire.Prompt ascent = decisionPage(accept);
                check(world.currentFloor(HERO) == source && world.promptId(2) == 0, "wrong Ascension prompt owner");
                check(world.validate(2, option(ascent, accept)) != null, "partner answered Ascension for the bearer");
                send(response(ascent, 0));
                check(world.currentFloor(HERO) == source && world.promptId(HERO) == 0
                        && player().hero.buff(AscensionChallenge.class) == null, "cancelled Ascension cursed the bearer");
                expectExpired(option(ascent, accept));
                send(initiator, action(Wire.Command.NATIVE_CELL, up.cell(), null));
                send(option(decisionPage(accept), accept));
                checkFloor(24, 0);
                mounted(() -> {
                    check(floor().ascentPrepared, "shared floor was not prepared for Ascension");
                    for (DungeonWorld.Player participant : floor().members) {
                        AscensionChallenge curse = participant.hero.buff(AscensionChallenge.class);
                        check(curse != null && participant.highestAscent == 24, "participant's curse did not advance");
                        Bundle data = new Bundle();
                        curse.storeInBundle(data);
                        check(data.getFloat(AscensionChallenge.STACKS) == 2f, "participant received incorrect native curse stacks");
                    }
                    return null;
                });
                check(world.validate(HERO, action(Wire.Command.ITEM_ACTION, amulet, "END")) != null,
                        "native END still offered during Ascension");
                for (int depth = 23; depth >= 1; depth--) travel(Type.REGULAR_ENTRANCE, depth, 0);
                if (mode == Wire.Mode.SPLIT) {
                    DungeonWorld.Player partner = floor().members.stream().filter(member -> member.seat.id == 2)
                            .findFirst().orElseThrow();
                    check(partner.highestAscent == 0 && partner.hero.buff(AscensionChallenge.class) == null,
                            "Split cursed the non-travelling partner");
                }
                step = "surface exit";
                int surface = requireStairs(Type.SURFACE).cell();
                position(surface);
                // Drops on the stairs take precedence over travel in Hero.handle.
                for (int i = 0; i < 16 && floor().level.heaps.get(surface) != null; i++) {
                    send(action(Wire.Command.NATIVE_CELL, surface, null));
                }
                check(floor().level.heaps.get(surface) == null, "surface stair still covered by loot");
                send(action(Wire.Command.NATIVE_CELL, surface, null));
                ending(true);
                System.out.println("PASS " + mode + ": depth 1→26, all boss gates, mine→main, confirmed Ascension 25→surface");
            } catch (Exception | AssertionError failure) {
                throw new AssertionError(mode + " at " + step + ": " + failure.getMessage(), failure);
            }
            foregroundIntact.run();
        }

        void runCombatTargets() throws Exception {
            try (DungeonWorld room = new DungeonWorld(List.of(new DungeonWorld.Seat(HERO, "Probe", 0)), SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                int start = requireStairs(Type.SURFACE).cell();
                position(start);
                Hero hero = player().hero;
                int targetCell = mounted(() -> {
                    Level level = Dungeon.level;
                    for (Mob mob : List.copyOf(level.mobs)) Actor.remove(mob);
                    level.mobs.clear();
                    hero.belongings.weapon.upgrade(10);
                    for (int cell = 0; cell < level.length(); cell++) {
                        if (level.adjacent(start, cell) && level.map[cell] == Terrain.EMPTY && level.heaps.get(cell) == null) {
                            return cell;
                        }
                    }
                    throw new AssertionError("no adjacent empty mimic tile");
                });
                for (Mimic mimic : List.of(new Mimic(), new EbonyMimic())) {
                    int id = mounted(() -> {
                        mimic.setLevel(1);
                        mimic.defenseSkill = 0;
                        mimic.pos = targetCell;
                        Dungeon.level.mobs.add(mimic);
                        Authority.bind(mimic);
                        Actor.add(mimic);
                        return mimic.id();
                    });
                    check(mirroredMob(id) != mimic.stealthy(), "disguised mimic visibility is incorrect");
                    float before = actorTime(hero);
                    send(action(Wire.Command.NATIVE_CELL, targetCell, null));
                    check(mimic.alignment == Char.Alignment.ENEMY && actorTime(hero) > before && hero.pos == start,
                            "opening the mimic did not reveal it and finish the ambush turn");
                    check(mirroredMob(id), "revealed mimic is missing from the native client mirror");
                    mimic.HP = 1;
                    Wire.Action attack = action(Wire.Command.ATTACK, id, null);
                    send(attack);
                    check(!mimic.isAlive() && hero.pos == start, "adjacent melee did not kill the revealed mimic in place");

                    before = actorTime(hero);
                    // A valid attack can become stale between acceptance and resolution (another hero kills the actor).
                    world.resolve(floor(), Map.of(HERO, attack), false);
                    check(world.takeActionError(HERO) != null && hero.pos == start && actorTime(hero) == before
                                    && !automaticStep(), "stale attack became movement or spent another turn");
                }
                send(action(Wire.Command.NATIVE_CELL, targetCell, null));
                check(hero.pos == targetCell, "an intentional click no longer moves to the cleared tile");
                System.out.println("PASS melee: normal and ebony mimic ambush, mirror and kill; stale attack neither moves nor spends a turn");
            }
        }

        private boolean mirroredMob(int id) throws Exception {
            Wire.Mirror mirror = world.mirror(HERO).delta(null, 1, 0).packet();
            JSONArray mobs = mirrorSection(mirror, MirrorSections.ENTITIES).getJSONArray("mobs");
            for (int i = 0; i < mobs.length(); i++) {
                if (mobs.getJSONObject(i).getInt("id") == id) return true;
            }
            return false;
        }

        void runAutomaticTurns() throws Exception {
            try (DungeonWorld room = new DungeonWorld(List.of(new DungeonWorld.Seat(HERO, "Probe", 0)), SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                int start = requireStairs(Type.SURFACE).cell();
                position(start);
                int pickup = mounted(() -> {
                    for (int cell = 0; cell < Dungeon.level.length(); cell++) {
                        if (Dungeon.level.distance(start, cell) != 2 || !player().fov()[cell]
                                || Dungeon.level.map[cell] != Terrain.EMPTY || Dungeon.level.heaps.get(cell) != null) continue;
                        for (int mid = 0; mid < Dungeon.level.length(); mid++) {
                            if (Dungeon.level.adjacent(start, mid) && Dungeon.level.adjacent(mid, cell)
                                    && Dungeon.level.passable[mid] && Actor.findChar(mid) == null) return cell;
                        }
                    }
                    throw new AssertionError("no empty visible pickup cell two steps from spawn");
                });
                int gold = mounted(() -> {
                    Dungeon.level.drop(new Gold(7), pickup);
                    return Dungeon.gold;
                });
                check(!world.combat(floor()), "automatic pickup fixture started in combat");
                send(action(Wire.Command.NATIVE_CELL, pickup, null));
                check(player().hero.pos != start && player().hero.pos != pickup, "initial pickup click did not take one step");
                check(mounted(() -> Dungeon.gold) == gold, "picked up gold before reaching its tile");
                check(automaticStep() && automaticStep(), "the native pickup did not retain its approach and interaction");
                check(player().hero.pos == pickup && mounted(() -> Dungeon.gold) == gold + 7 && !automaticStep(),
                        "automatic pickup failed or repeated the original interaction");

                Hero hero = player().hero;
                hero.HP = hero.HT - 1;
                send(action(Wire.Command.REST, 0, null));
                check(!automaticStep() && !hero.resting, "single rest left a continuation");
                hero.HP = hero.HT - 1;
                send(action(Wire.Command.REST, 1, null));
                int ticks = 0;
                while (ticks < 20 && automaticStep()) ticks++;
                check(ticks > 0 && ticks < 20 && hero.HP == hero.HT && !hero.resting,
                        "full rest did not stop at native regeneration cap");
                hero.HP = hero.HT - 2;
                send(action(Wire.Command.REST, 1, null));
                send(action(Wire.Command.SEARCH, 0, null));
                check(!automaticStep() && !hero.resting, "manual search did not cancel full rest");
                System.out.println("PASS native automatic turns: distant pickup, single wait, full rest, manual interruption");
            }
        }

        void runRevival() throws Exception {
            try (DungeonWorld room = new DungeonWorld(List.of(new DungeonWorld.Seat(HERO, "Rescuer", 0),
                    new DungeonWorld.Seat(2, "Fallen", 1)), SEED, mode)) {
                world = room;
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                DungeonWorld.Player ally = floor().members.get(1);
                Hero lead = player().hero;
                int start = 2 + 4 * floor().level.width();
                int grave = start + 4;
                Ankh unblessed = new Ankh();
                mounted(() -> {
                    Level level = Dungeon.level;
                    for (Mob mob : List.copyOf(level.mobs)) Actor.remove(mob);
                    level.mobs.clear();
                    for (int y = 2; y <= 6; y++) {
                        for (int x = 2; x <= 8; x++) Level.set(x + y * level.width(), Terrain.EMPTY);
                    }
                    level.buildFlagMaps();
                    lead.pos = start;
                    ally.hero.pos = grave;
                    try (Authority.Scope member = authority.route(ally)) {
                        check(unblessed.collect(ally.hero.belongings.backpack), "could not equip the Ankh fixture");
                        ally.hero.die(null);
                    }
                    check(Actor.findById(ally.hero.id()) == null, "fallen teammate still occupies an actor slot");
                    return null;
                });
                send(action(Wire.Command.WAIT, 0, null));
                check(snapshot().entities.stream().anyMatch(e -> e.kind == Wire.Kind.TOMB && e.cell == grave
                        && e.id == 2 && e.name.equals("Fallen")), "visible tomb is missing from the snapshot");
                check("Move next to the tombstone to revive your teammate".equals(
                        world.validate(HERO, action(Wire.Command.REVIVE, 2, null))), "accepted remote REVIVE");
                send(action(Wire.Command.NATIVE_CELL, grave, null));
                check(lead.pos != start && world.promptId(HERO) == 0, "remote click opened a prompt instead of walking");
                Wire.Intent route = snapshot().members.get(0).intent;
                check(route != null && route.kind == Wire.IntentKind.MOVE && route.route.size() == 2,
                        "approach did not retain its remaining movement route");
                lead.HP--;
                check(!automaticStep() && world.promptId(HERO) == 0, "damage did not stop the approach");
                send(action(Wire.Command.NATIVE_CELL, grave, null));
                check(world.promptId(HERO) == 0 && automaticStep(), "click did not continue to a neighboring tile");
                check(floor().level.adjacent(lead.pos, grave), "confirmation opened outside an adjacent tile");
                float before = actorTime(lead);
                Wire.Prompt prompt = world.prompt(HERO);
                check(prompt.kind == Wire.PromptKind.OPTIONS, "arriving did not open the revival prompt");
                send(action(Wire.Command.PROMPT_RESPONSE, 2, Integer.toString(prompt.id)));
                check(!automaticStep() && actorTime(lead) == before && !ally.alive(), "cancelling revival spent turns");

                int approachCell = lead.pos;
                send(action(Wire.Command.REVIVE, 2, null));
                send(action(Wire.Command.PROMPT_RESPONSE, 1, Integer.toString(world.prompt(HERO).id)));
                lead.pos = start;
                check(!automaticStep() && !ally.alive() && actorTime(lead) == before + Actor.TICK,
                        "being moved away did not stop the ritual or incorrectly refunded a turn");
                lead.pos = approachCell;
                before = actorTime(lead);

                send(action(Wire.Command.REVIVE, 2, null));
                send(action(Wire.Command.PROMPT_RESPONSE, 1, Integer.toString(world.prompt(HERO).id)));
                check(!ally.alive() && actorTime(lead) == before + Actor.TICK, "confirmation did not spend exactly one turn");
                for (int i = 2; i < 10; i++) {
                    check(automaticStep() && !ally.alive(), "revived early or ritual stopped on turn " + i);
                }
                check(automaticStep() && ally.alive() && actorTime(lead) == before + 10 * Actor.TICK,
                        "revival did not complete on the tenth turn");
                check(!automaticStep() && snapshot().entities.stream().noneMatch(e -> e.kind == Wire.Kind.TOMB),
                        "revival left a continuation or stale tomb");
                mounted(() -> {
                    check(Actor.findById(ally.hero.id()) == ally.hero && ally.hero.HP == ally.hero.HT
                            && ally.hero.belongings.contains(unblessed), "revival lost the actor, health, or inventory");
                    return null;
                });
            }
            System.out.println("PASS party revival: no remote REVIVE, native approach, damage/knockback interruption, ten turns");
        }

        void runDefeatLifecycle(boolean fixedSeed) throws Exception {
            InetSocketAddress bind = new InetSocketAddress("127.0.0.1", 0);
            try (RoomServer server = fixedSeed ? RoomServer.listen(bind, false, Game.version, SEED, mode)
                    : RoomServer.listen(bind, false, Game.version, mode)) {
                CadencePeer host = new CadencePeer(server, "Host");
                CadencePeer guest = new CadencePeer(server, "Guest");
                admitCadencePeers(server, host, guest);
                host.submit(new Wire.Start());
                cadenceTick(server);
                long initialSeed = currentRunSeed(server);
                check(!fixedSeed || initialSeed == SEED, "the first run ignored the configured seed");
                wipe(server, host);
                int run = host.state.run;
                check(guest.state.phase == Wire.Phase.DEFEATED && host.snapshot.round == 0,
                        "defeat did not stop the run for both players");
                guest.allowError = true;
                guest.submit(new Wire.DefeatChoice(run, Wire.DefeatAction.RETURN_TO_LOBBY));
                cadenceTick(server);
                check(guest.error != null && host.state.phase == Wire.Phase.DEFEATED, "a guest reset the expedition");

                host.submit(new Wire.DefeatChoice(run, Wire.DefeatAction.RESTART));
                cadenceTick(server);
                check(host.state.phase == Wire.Phase.PLAYING && guest.state.phase == Wire.Phase.PLAYING
                        && host.state.run == run + 1 && host.snapshot.depth == 1 && host.snapshot.round > 0
                        && host.snapshot.members.stream().allMatch(member -> member.hp > 0), "restart kept stale run state");
                long restartSeed = currentRunSeed(server);
                check((restartSeed == initialSeed) == fixedSeed, "restart did not honor the room's seed policy");
                wipe(server, host);
                host.submit(new Wire.DefeatChoice(run, Wire.DefeatAction.RETURN_TO_LOBBY));
                cadenceTick(server);
                check(host.state.phase == Wire.Phase.DEFEATED, "an earlier run's decision reset the current run");
                host.submit(new Wire.DefeatChoice(run + 1, Wire.DefeatAction.RETURN_TO_LOBBY));
                cadenceTick(server);
                check(host.state.phase == Wire.Phase.LOBBY && guest.state.phase == Wire.Phase.LOBBY
                        && guest.snapshot.members.size() == 2 && host.snapshot.depth == 0, "return lost the room roster");

                host.submit(new Wire.Start());
                cadenceTick(server);
                check(host.state.phase == Wire.Phase.PLAYING && guest.state.phase == Wire.Phase.PLAYING
                        && host.state.run == run + 2, "lobby did not start another expedition");
                check((currentRunSeed(server) == restartSeed) == fixedSeed, "start from lobby did not honor the room's seed policy");
            }
            foregroundIntact.run();
            System.out.println("PASS party defeat: guest rejected, stale choice ignored, same lobby; "
                    + (fixedSeed ? "explicit seed preserved" : "new seed on restart and start from lobby"));
        }

        private static long currentRunSeed(RoomServer server) throws Exception {
            DungeonWorld active = (DungeonWorld) field(RoomServer.class, "world").get(server);
            Authority room = (Authority) field(DungeonWorld.class, "authority").get(active);
            try (Authority.Scope entered = room.enter()) {
                return Dungeon.seed;
            }
        }

        private void wipe(RoomServer server, CadencePeer host) throws Exception {
            world = (DungeonWorld) field(RoomServer.class, "world").get(server);
            authority = (Authority) field(DungeonWorld.class, "authority").get(world);
            mounted(() -> {
                DungeonWorld.Player ally = floor().members.get(1);
                try (Authority.Scope member = authority.route(ally)) { ally.hero.die(null); }
                Hero lead = player().hero;
                lead.HP = 1;
                Poison poison = Buff.affect(lead, Poison.class);
                poison.set(10);
                return null;
            });
            for (int i = 0; i < 5 && host.state.phase == Wire.Phase.PLAYING; i++) {
                host.act(Wire.Command.WAIT, 0);
                cadenceTick(server);
            }
            check(host.state.phase == Wire.Phase.DEFEATED, "poison killed the last survivor without defeat");
        }

        // This headless fixture waits for remote delivery, so elapsed time includes the publication lane.
        void runHostCadence() throws Exception {
            long ms = TimeUnit.MILLISECONDS.toNanos(1), dueAt = 1000 * ms;
            check(DungeonWorld.nextStepDeadline(dueAt + 8 * ms, dueAt, true, 1f) == dueAt + 100 * ms,
                    "minor render jitter drifted the next walking beat");
            check(DungeonWorld.nextStepDeadline(dueAt + 500 * ms, dueAt, true, 1f) == dueAt + 600 * ms
                            && DungeonWorld.nextStepDeadline(dueAt + 8 * ms, dueAt, false, 2f) == dueAt + 108 * ms,
                    "suspension or non-walking action accumulated catch-up debt");
            check(DungeonWorld.nextStepDeadline(dueAt, 0, true, 2f) == dueAt + 50 * ms,
                    "wall-clock walking did not scale with motion speed");
            try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false, Game.version, SEED, mode)) {
                CadencePeer host = new CadencePeer(server, "Walker");
                admitCadencePeers(server, host);
                host.submit(new Wire.Start());
                cadenceTick(server);
                world = (DungeonWorld) field(RoomServer.class, "world").get(server);
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                Level level = floor().level;
                int width = level.width(), start = 5 + 6 * width, grass = start + 2, pickup = start + 3;
                int stable = 2 + 3 * width, changed = 4 + 6 * width;
                // Replace the starting map's knowledge along with its geometry: all discovery below
                // comes from this fixture, not from the entrance of the generated floor.
                Field fog = field(DungeonWorld.Player.class, "fog");
                var fogConstructor = fog.getType().getDeclaredConstructor(Level.class);
                fogConstructor.setAccessible(true);
                fog.set(player(), fogConstructor.newInstance(level));
                LeatherArmor loot = new LeatherArmor();
                mounted(() -> {
                    check(width >= 17 && level.height() >= 16, "loaded fixture does not fit this seed");
                    level.heaps.clear();
                    level.traps.clear();
                    level.plants.clear();
                    Actor spawner = (Actor) field(Level.class, "respawner").get(level);
                    if (spawner != null) Actor.remove(spawner);
                    for (Mob mob : List.copyOf(level.mobs)) Actor.remove(mob);
                    level.mobs.clear();
                    for (int y = 1; y <= 14; y++) for (int x = 1; x <= 16; x++) {
                        Level.set(x + y * width, x == 1 || x == 7 || x == 16 || y == 1 || y == 14
                                ? Terrain.WALL : Terrain.EMPTY);
                    }
                    Level.set(grass, Terrain.HIGH_GRASS);
                    Hero hero = player().hero;
                    hero.pos = start;
                    hero.viewDistance = level.viewDistance = 8;
                    Arrays.fill(player().mapped(), false);
                    // Known traps and piles in the west chamber; the high-grass choke point hides the east.
                    for (int y = 2; y <= 8; y++) for (int x = 2; x <= 6; x++) {
                        int cell = x + y * width;
                        if (y == 6 && cell != changed) continue;
                        Level.set(cell, Terrain.INACTIVE_TRAP);
                        PitfallTrap trap = new PitfallTrap();
                        trap.active = false;
                        trap.visible = true;
                        level.setTrap(trap, cell);
                        level.drop(new Gold(1), cell);
                    }
                    Sungrass plant = new Sungrass();
                    plant.pos = 2 + 6 * width;
                    level.plants.put(plant.pos, plant);
                    level.drop(loot, pickup);
                    ScrollHolder holder = new ScrollHolder();
                    check(holder.collect(hero.belongings.backpack), "could not add the loaded fixture's scroll bag");
                    for (Item item : List.of(new ScrollOfIdentify(), new ScrollOfUpgrade(), new ScrollOfPassage(), new ScrollOfEnchantment())) {
                        check(item.collect(holder), "could not stock the loaded fixture's scroll bag");
                    }
                    while (hero.belongings.backpack.items.size() < 19) {
                        check(new LeatherArmor().collect(hero.belongings.backpack), "could not stock the loaded fixture's backpack");
                    }
                    for (int depth = 1; depth <= 15; depth++) Notes.add(new WornKey(depth));
                    level.buildFlagMaps();
                    world.refreshVision(floor());
                    return null;
                });
                host.act(Wire.Command.NATIVE_CELL, start + 1);
                cadenceTick(server);
                check(host.snapshot.inventory.size() >= 20 && host.snapshot.visible[pickup] == 0,
                        "expected a loaded backpack and a blocked view");
                System.out.printf("Loaded fixture: %d carried entries, %d stationary traps/piles%n",
                        host.snapshot.inventory.size(), level.traps.size);
                Field stepDeadline = field(field(DungeonWorld.Player.class, "automatic").getType(), "nextStepAt");
                Method publish = RoomServer.class.getDeclaredMethod("publish", long.class, long.class);
                publish.setAccessible(true);
                long[] finalStride = new long[1];
                HostFrameProbe.run(world.mirror(HERO).delta(null, host.mirror.revision, 0).packet(), step -> {
                    if (step < 0) {
                        if (player().automatic == null) cadenceTick(server); // Continuations below use an explicit clock.
                        return null;
                    }
                    Wire.Mirror prior = host.mirror;
                    if (step == HostFrameProbe.ARRIVE || step == HostFrameProbe.PICKUP) {
                        check(player().automatic != null, "distant pickup lost its continuation");
                        long deadline = stepDeadline.getLong(player().automatic);
                        if (step == HostFrameProbe.PICKUP) {
                            check(deadline - finalStride[0] == 100 * ms,
                                    "pickup was not due one interval from the final stride's start");
                            advanceCadence(server, deadline - 1);
                            check(level.heaps.get(pickup) != null, "pickup advanced before the final stride beat");
                        }
                        finalStride[0] = deadline;
                        advanceCadence(server, deadline);
                        check(player().hero.pos == pickup && (level.heaps.get(pickup) == null) == (step == HostFrameProbe.PICKUP),
                                "pickup and approach did not occur on consecutive beats");
                        publish.invoke(server, deadline, 0L);
                        awaitCadenceOutbox(server);
                    } else {
                        if (step == HostFrameProbe.FEATURE) {
                            mounted(() -> { level.traps.get(changed).hide(); return null; });
                            host.act(Wire.Command.WAIT, 0);
                        } else {
                            int to = step == HostFrameProbe.GRASS ? grass
                                    : step == HostFrameProbe.BACK ? start + 1
                                    : step == HostFrameProbe.APPROACH ? pickup : start + (step & 1);
                            host.act(Wire.Command.NATIVE_CELL, to);
                        }
                        cadenceTick(server);
                        int pos = step == HostFrameProbe.FEATURE ? pickup : step == HostFrameProbe.GRASS || step == HostFrameProbe.APPROACH
                                ? grass : step == HostFrameProbe.BACK ? start + 1 : start + (step & 1);
                        check(player().hero.pos == pos && !host.snapshot.combat, "benchmark did not take its intended peaceful action");
                    }
                    check(host.mirror != prior, "benchmark missed a native delta");
                    return host.mirror;
                }, grass, pickup, stable, changed);
                Wire.Snapshot last = host.snapshot;
                int idlePublications = 0;
                Field due = field(RoomServer.class, "nextSnapshot");
                for (int second = 0; second < 3; second++) {
                    due.setLong(server, System.nanoTime()); // Simulate a due one-second heartbeat without sleeping.
                    cadenceTick(server);
                    if (last != host.snapshot) idlePublications++;
                    last = host.snapshot;
                }
                System.out.println("Solo idle snapshots=" + idlePublications + "/3s");
                check(idlePublications == 0, "peaceful idle ticks republished a snapshot");

                // A countdown changes only the Snapshot. A subsequent presentation-only cue must
                // still reach the client, based on its last *sent* mirror rather than the timer revision.
                Wire.Mirror baseline = host.mirror;
                host.submit(new Wire.WaitMe(last.round, last.depth, last.branch, false));
                cadenceTick(server);
                last = host.snapshot;
                due.setLong(server, System.nanoTime());
                cadenceTick(server);
                check(host.snapshot != last && host.snapshot.remainingMillis > 0 && host.mirror == baseline,
                        "countdown stopped updating or changed the wire baseline");
                mounted(() -> { RoomEffects.health(player().hero); return null; });
                cadenceTick(server);
                check(host.mirror != baseline && host.mirror.baseRevision == baseline.revision
                        && host.mirror.segments.stream().anyMatch(s -> s.id == RoomEffects.SEGMENT),
                        "unchanged world version swallowed pending effects or broke the delta chain");
            }
            foregroundIntact.run();
        }

        void runCombatRoutes() throws Exception {
            try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false, Game.version, SEED, mode)) {
                CadencePeer lead = new CadencePeer(server, "Route-A");
                CadencePeer ally = new CadencePeer(server, "Route-B");
                admitCadencePeers(server, lead, ally);
                lead.submit(new Wire.Start());
                cadenceTick(server);
                world = (DungeonWorld) field(RoomServer.class, "world").get(server);
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                Hero hero = player().hero;
                Rat known = new Rat();
                int destination = mounted(() -> {
                    Level level = Dungeon.level;
                    for (Mob mob : List.copyOf(level.mobs)) Actor.remove(mob);
                    level.mobs.clear();
                    for (int y = 2; y <= 6; y++) {
                        for (int x = 2; x <= 9; x++) Level.set(x + y * level.width(), Terrain.EMPTY);
                    }
                    level.buildFlagMaps();
                    hero.pos = 2 + 4 * level.width();
                    floor().members.get(1).hero.pos = 2 + 6 * level.width();
                    addRouteEnemy(known, 4 + 2 * level.width());
                    world.refreshVision(floor());
                    return 8 + 4 * level.width();
                });
                floor().rosterChanged = true;
                cadenceTick(server);
                check(lead.snapshot.combat, "route fixture did not start in combat");

                int spawn = hero.pos;
                lead.act(Wire.Command.NATIVE_CELL, destination);
                ally.act(Wire.Command.WAIT, 0);
                cadenceTick(server);
                int first = hero.pos;
                check(first != spawn && first != destination, "initial route did not move one tile");
                Wire.Intent remaining = ally.snapshot.members.get(0).intent;
                check(remaining != null && remaining.route.size() > 1
                                && remaining.route.get(remaining.route.size() - 1) == destination
                                && floor().level.adjacent(first, remaining.route.get(0)),
                        "ally preview did not retain the native route after the first step");
                mounted(() -> { hero.damage(1, new Viscosity.DeferedDamage()); return null; });

                advanceCadence(server, System.nanoTime() + TimeUnit.SECONDS.toNanos(1));
                check(hero.pos == first, "auto movement bypassed the teammate's combat decision");
                ally.act(Wire.Command.WAIT, 0);
                cadenceTick(server);
                int second = hero.pos;
                check(second != first && second != destination && lead.snapshot.combat,
                        "a known enemy or non-interrupting damage cancelled the route");
                check(second == remaining.route.get(0), "native continuation disagreed with the published route");

                // Reveal a second foe after the route step was already queued for this window.
                advanceCadence(server, System.nanoTime() + TimeUnit.SECONDS.toNanos(1));
                mounted(() -> {
                    addRouteEnemy(new Rat(), destination + Dungeon.level.width());
                    world.refreshVision(floor());
                    return null;
                });
                ally.act(Wire.Command.WAIT, 0);
                cadenceTick(server);
                check(hero.pos == second && player().automatic == null, "new enemy did not stop the queued route");

                lead.act(Wire.Command.NATIVE_CELL, destination);
                ally.act(Wire.Command.WAIT, 0);
                cadenceTick(server);
                int third = hero.pos;
                check(third != second && player().automatic != null, "click did not restart the route after discovery");
                int hp = hero.HP;
                mounted(() -> { hero.damage(0, known); return null; });
                check(hero.HP == hp, "zero damage changed HP");
                advanceCadence(server, System.nanoTime() + TimeUnit.SECONDS.toNanos(1));
                check(hero.pos == third && player().automatic == null,
                        "native damage interrupt did not stop the route without HP loss");
                check(server.failure() == null, "combat route server failed");
            }
            foregroundIntact.run();
            System.out.println("PASS combat routes: continue past known foes, respect teammate decisions, stop on discovery or native damage interrupt");
        }

        private static void addRouteEnemy(Rat enemy, int cell) {
            enemy.pos = cell;
            Dungeon.level.mobs.add(enemy);
            Authority.bind(enemy);
            Actor.add(enemy);
            Actor.delayChar(enemy, 1000f);
        }

        void runIncapacitatedTurns(boolean combat) throws Exception {
            try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false, Game.version, SEED, mode)) {
                CadencePeer first = new CadencePeer(server, "Cadence-A");
                if (combat) admitCadencePeers(server, first, new CadencePeer(server, "Cadence-B"));
                else admitCadencePeers(server, first);
                first.submit(new Wire.Start());
                cadenceTick(server);
                check(server.failure() == null && first.snapshot != null && first.snapshot.depth == 1, "cadence room did not start");
                world = (DungeonWorld) field(RoomServer.class, "world").get(server);
                authority = (Authority) field(DungeonWorld.class, "authority").get(world);
                Hero lead = player().hero;
                Hero ally = combat ? floor().members.get(1).hero : null;
                if (combat) {
                    mounted(() -> {
                        Rat enemy = new Rat();
                        enemy.state = enemy.SLEEPING;
                        for (int cell = 0; cell < Dungeon.level.length(); cell++) {
                            if (player().fov()[cell] && Dungeon.level.passable[cell] && Actor.findChar(cell) == null
                                    && Dungeon.level.distance(lead.pos, cell) > 2 && Dungeon.level.distance(ally.pos, cell) > 2) {
                                enemy.pos = cell;
                                Dungeon.level.mobs.add(enemy);
                                Authority.bind(enemy);
                                Actor.add(enemy);
                                break;
                            }
                        }
                        world.refreshVision(floor());
                        try (Authority.Scope member = authority.route(floor().members.get(1))) {
                            Buff.prolong(ally, Paralysis.class, 4f);
                        }
                        return null;
                    });
                    floor().rosterChanged = true;
                    cadenceTick(server);
                    check(first.snapshot.combat && world.incapacitated(2), "mixed combat fixture not active");
                    float idle = actorTime(ally);
                    advanceCadence(server, System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(180));
                    check(actorTime(ally) == idle, "incapacitation advanced past a capable teammate’s decision");
                    Wire.Snapshot snapshot = first.snapshot;
                    first.submit(new Wire.Action(snapshot.round, snapshot.depth, snapshot.branch, Wire.Command.SEARCH, 0));
                    float leadBefore = actorTime(lead);
                    cadenceTick(server);
                    check(actorTime(lead) > leadBefore && actorTime(ally) > idle,
                            "a paralysed combat teammate delayed a capable hero or did not take its forced turn");
                    mounted(() -> {
                        try (Authority.Scope member = authority.route(floor().members.get(1))) {
                            Buff.detach(ally, Paralysis.class);
                            Buff.prolong(ally, Paralysis.class, 3f);
                        }
                        Buff.prolong(lead, Paralysis.class, 3f);
                        return null;
                    });
                    check(world.incapacitated(2), "mixed turn unexpectedly cleared the test paralysis");
                } else {
                    check(!first.snapshot.combat, "solo sleep fixture started in combat");
                    mounted(() -> {
                        lead.HP = lead.HT - 5;
                        Buff.affect(lead, MagicalSleep.class);
                        return null;
                    });
                }
                check(world.incapacitated(HERO), "lead did not become incapacitated");
                float initial = actorTime(lead);
                int asleepHP = lead.HP;
                long now = System.nanoTime();
                advanceCadence(server, now);
                Field dueAt = field(LevelWorldContext.class, "nextForcedTurnAt");
                long due = dueAt.getLong(floor());
                long interval = TimeUnit.NANOSECONDS.toMillis(due - now);
                check(interval >= 120 && interval <= 150, "unexpected forced turn cadence: " + interval);
                advanceCadence(server, due - 1);
                check(actorTime(lead) == initial, "forced turn advanced before the cadence");
                float allyBefore = combat ? actorTime(ally) : 0;
                for (int i = 0; i < 12 && (world.incapacitated(HERO) || combat && world.incapacitated(2)); i++) {
                    // Drive the real room timer without sleeping or submitting any player packets.
                    // If one hero wakes first, it is that hero’s decision rather than another forced round.
                    if (combat && world.incapacitated(HERO) != world.incapacitated(2)) break;
                    advanceCadence(server, dueAt.getLong(floor()));
                }
                check(actorTime(lead) > initial && (!combat || actorTime(ally) > allyBefore),
                        "not all incapacitated heroes took native forced turns");
                check(!world.incapacitated(HERO) || combat && !world.incapacitated(2),
                        "native forced turns did not return control to the party");
                if (!combat) check(lead.HP > asleepHP && lead.buff(MagicalSleep.class) == null,
                        "solo sleep did not progress through the native healing buff");
                System.out.println("PASS incapacitation cadence: " + (combat ? "mixed and all-paralysed combat" : "solo magical sleep in peace"));
            }
            foregroundIntact.run();
        }

        private static float actorTime(Hero hero) {
            return ((Authority.ActorAccess) hero).authorityTime();
        }

        private static void admitCadencePeers(RoomServer server, CadencePeer... peers) throws Exception {
            for (int i = 0; i < 128; i++) {
                cadenceTick(server);
                boolean admitted = true;
                for (CadencePeer peer : peers) {
                    admitted &= peer.state != null && peer.snapshot != null && peer.snapshot.members.size() == peers.length;
                }
                if (admitted) return;
            }
            throw new AssertionError("cadence peers did not complete the lobby handshake");
        }

        private static void cadenceTick(RoomServer server) throws Exception {
            server.tick();
            awaitCadenceOutbox(server);
        }

        private static void awaitCadenceOutbox(RoomServer server) throws Exception {
            Object outbox = field(RoomServer.class, "outbox").get(server);
            Field jobs = field(outbox.getClass(), "jobs"), accepting = field(outbox.getClass(), "accepting");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            do {
                synchronized (outbox) {
                    check(accepting.getBoolean(outbox), "the cadence fixture's remote sender stopped");
                    if (jobs.getInt(outbox) == 0) return; // Acquire the worker's writes to the test peer.
                }
                Thread.sleep(1);
            } while (System.nanoTime() < deadline);
            throw new AssertionError("cadence fixture timed out waiting for remote delivery");
        }

        private static void advanceCadence(RoomServer server, long now) throws Exception {
            Method method = RoomServer.class.getDeclaredMethod("advanceWindows", long.class, int.class, long.class);
            method.setAccessible(true);
            method.invoke(server, now, -1, 0L);
        }

        private static final class CadencePeer implements NettyTransport.Peer {
            final RoomServer server;
            Wire.Snapshot snapshot;
            Wire.Mirror mirror;
            Wire.RoomState state;
            boolean allowError;
            String error;

            CadencePeer(RoomServer server, String name) throws IOException {
                this.server = server;
                server.opened(this);
                try (LuaMods.ClientRoom room = LuaMods.beginClientRoom()) {
                    submit(new Wire.Hello(Wire.VERSION, RoomRules.gameVersion(Game.version), name, "", 0, "", room.requiredMods()));
                }
            }

            void submit(Wire.Packet packet) throws IOException { server.received(this, Wire.encode(packet)); }

            void act(Wire.Command command, int target) throws IOException {
                submit(new Wire.Action(snapshot.round, snapshot.depth, snapshot.branch, command, target));
            }

            @Override public void send(byte[] payload) {
                try {
                    Wire.Packet packet = Wire.decode(payload);
                    if (packet instanceof Wire.Snapshot) snapshot = (Wire.Snapshot) packet;
                    else if (packet instanceof Wire.Mirror) mirror = (Wire.Mirror) packet;
                    else if (packet instanceof Wire.RoomState) state = (Wire.RoomState) packet;
                    else if (packet instanceof Wire.PackData) {
                        Wire.PackData chunk = (Wire.PackData) packet;
                        submit(new Wire.PackAck(chunk.offset + chunk.data.length));
                    } else if (packet instanceof Wire.PacksDone) submit(new Wire.Ready());
                    else if (packet instanceof Wire.Error) {
                        error = ((Wire.Error) packet).reason;
                        if (!allowError) throw new AssertionError(error);
                    }
                } catch (IOException failure) {
                    throw new AssertionError(failure);
                }
            }

            @Override public void close() { }
        }

        private boolean automaticStep() {
            Wire.Action step = world.nextAutomaticStep(HERO, ++round, floor().depth, floor().branch,
                    System.nanoTime() + TimeUnit.SECONDS.toNanos(1), DungeonWorld.WalkPace.CLOCK);
            if (step == null) return false;
            send(step);
            return true;
        }

        private void throwPrompts() throws Exception {
            step = "simultaneous native throw prompts";
            position(requireStairs(Type.SURFACE).cell());
            DungeonWorld.Player first = player();
            DungeonWorld.Player second = floor().members.stream().filter(p -> p != first).findFirst().orElseThrow();
            int ground = mounted(() -> {
                for (int cell = 0; cell < Dungeon.level.length(); cell++) {
                    if (Dungeon.level.adjacent(first.hero.pos, cell) && Dungeon.level.map[cell] == Terrain.EMPTY
                            && Actor.findChar(cell) == null && Dungeon.level.heaps.get(cell) == null) return cell;
                }
                throw new AssertionError("no empty landing cell");
            });
            ThrowingStone a = stones(first), b = stones(second);
            int firstBefore = a.quantity(), secondBefore = b.quantity();
            snapshot();
            WorldMirror beforeA = world.mirror(HERO);
            world.snapshot(2, round, round, false, 0, Map.of(), Map.of(), Map.of());
            Wire.Action openA = action(Wire.Command.ITEM_ACTION, first.ids.get(a), Item.AC_THROW);
            Wire.Action openB = action(Wire.Command.ITEM_ACTION, second.ids.get(b), Item.AC_THROW);
            send(openA);
            send(2, openB);
            Wire.Prompt promptA = world.prompt(HERO), promptB = world.prompt(2);
            check(promptA.kind == Wire.PromptKind.CELL && promptB.kind == Wire.PromptKind.CELL
                    && promptA.id != promptB.id, "throw prompts not scoped to a seat");
            Wire.Action impactA = action(Wire.Command.PROMPT_RESPONSE, ground + 1, Integer.toString(promptA.id));
            check("That prompt has expired".equals(world.validate(2, impactA)), "partner could answer another seat's prompt");
            send(impactA);
            check(a.quantity() == firstBefore - 1 && b.quantity() == secondBefore, "wrong throw stack consumed");
            check(world.validate(HERO, impactA) != null, "throw prompt was reusable");
            expectFlight(HERO, beforeA, RoomEffects.Kind.PROJECTILE, first.hero.id(), first.hero.pos, ground, a.image());
            mounted(() -> {
                Heap heap = Dungeon.level.heaps.get(ground);
                check(heap != null && heap.peek() instanceof ThrowingStone, "throw did not put the stone on the map");
                return null;
            });
            send(2, action(Wire.Command.PROMPT_RESPONSE, 0, Integer.toString(promptB.id)));
            check(b.quantity() == secondBefore && world.promptId(2) == 0, "cancelling spent the partner's item");
            WorldMirror beforeB = world.mirror(2); // Drain the first throw's cue before testing the second.
            send(2, openB);
            check(world.prompt(2).kind == Wire.PromptKind.CELL, "throw could not be reopened");
            send(2, action(Wire.Command.PROMPT_RESPONSE, first.hero.pos + 1, Integer.toString(world.promptId(2))));
            check(a.quantity() == firstBefore - 1 && b.quantity() == secondBefore - 1, "occupied-cell throw spent wrong stack");
            expectFlight(2, beforeB, RoomEffects.Kind.PROJECTILE, second.hero.id(), second.hero.pos, first.hero.pos, b.image());
            System.out.println("PASS native throw: independent prompts, cancellation, empty and occupied impact cells, projectile cues");
        }

        private void missileWarning() throws Exception {
            Hero hero = player().hero;
            ThrowingStone stone = stones(player());
            Field durability = field(MissileWeapon.class, "durability");
            mounted(() -> {
                // Use the native upgrade path to clear the outstanding-extra-throw flag
                // left by throwPrompts, then prepare the final item in the upgraded stack.
                stone.upgrade().quantity(1).identify();
                durability.setFloat(stone, 1f);
                return null;
            });
            snapshot();
            Wire.Action open = action(Wire.Command.ITEM_ACTION, player().ids.get(stone), Item.AC_THROW);
            send(open);
            Wire.Prompt warning = world.prompt(HERO);
            while (warning.kind == Wire.PromptKind.OPTIONS && warning.options.size() == 1) {
                send(response(warning, 1));
                warning = world.prompt(HERO);
            }
            check(warning.kind == Wire.PromptKind.OPTIONS && warning.options.size() == 2,
                    "last use of an upgraded missile skipped the stock warning");
            send(response(warning, 2));
            expectExpired(response(warning, 1));
            check(hero.belongings.contains(stone) && stone.durabilityLeft() == 1f, "declining spent the missile");

            send(open);
            warning = world.prompt(HERO);
            while (warning.kind == Wire.PromptKind.OPTIONS && warning.options.size() == 1) {
                send(response(warning, 1));
                warning = world.prompt(HERO);
            }
            send(response(warning, 1));
            Wire.Prompt target = world.prompt(HERO);
            check(target.kind == Wire.PromptKind.CELL && hero.belongings.contains(stone),
                    "confirmation did not resume vanilla cell selection before spending the missile");
            send(response(target, 0));
            check(hero.belongings.contains(stone) && stone.durabilityLeft() == 1f, "cancelling targeting spent the missile");
            mounted(() -> {
                stone.detachAll(hero.belongings.backpack);
                return null;
            });
            System.out.println("PASS last-use missile: native break warning, decline, confirmation and target cancellation");
        }

        private void expectFlight(int seat, WorldMirror before, RoomEffects.Kind kind, int actor, int from, int to, int style) throws Exception {
            before.delta(null, 1, 0);
            WorldMirror.Delta delta = world.mirror(seat).delta(before, 2, 1);
            check(delta != null, "cast did not publish a native mirror delta");
            for (Wire.MirrorSegment section : delta.packet().segments) {
                if (section.id != RoomEffects.SEGMENT) continue;
                List<RoomEffects.Event> flights = new java.util.ArrayList<>();
                int flight = -1, impact = -1, index = 0;
                for (RoomEffects.Event event : RoomEffects.decode(section.inflate(), floor().level.length())) {
                    if (event.kind == kind) flights.add(event);
                    if (event.kind == kind) flight = index;
                    if (kind == RoomEffects.Kind.WAND_MISSILE && event.kind == RoomEffects.Kind.HEALTH
                            && event.from == to && event.actor != actor && impact == -1) impact = index;
                    index++;
                }
                check(flights.size() == 1, "expected one " + kind + " cue for seat " + seat + ", got " + flights.size());
                RoomEffects.Event event = flights.get(0);
                check(event.actor == actor && event.from == from && event.to == to && event.value == style,
                        "flight cue does not match the native cast");
                if (kind == RoomEffects.Kind.WAND_MISSILE) {
                    check(impact > flight, "missing impact health or impact preceded the flight cue");
                }
                return;
            }
            throw new AssertionError("missing projectile effect section");
        }

        private ThrowingStone stones(DungeonWorld.Player seat) throws Exception {
            return mounted(() -> {
                try (Authority.Scope routed = authority.route(seat)) {
                    ThrowingStone item = seat.hero.belongings.getItem(ThrowingStone.class);
                    if (item != null) return item;
                    item = new ThrowingStone();
                    item.quantity(3);
                    check(item.collect(seat.hero.belongings.backpack), "could not add fixture stones");
                    return item;
                }
            });
        }

        private void wandPrompts() throws Exception {
            step = "simultaneous native wand prompts";
            DungeonWorld.Player first = player();
            DungeonWorld.Player second = floor().members.stream().filter(p -> p != first).findFirst().orElseThrow();
            Wand a = wand(first), b = wand(second);
            int chargesA = a.curCharges, chargesB = b.curCharges;
            snapshot();
            world.snapshot(2, round, round, false, 0, Map.of(), Map.of(), Map.of());
            Wire.Action openA = new Wire.Action(++round, floor().depth, floor().branch, Wire.Command.ITEM_ACTION,
                    first.ids.get(a), Wand.AC_ZAP, 73);
            Wire.Action openB = action(Wire.Command.ITEM_ACTION, second.ids.get(b), Wand.AC_ZAP);
            send(openA);
            send(2, openB);
            Wire.Prompt promptA = world.prompt(HERO), promptB = world.prompt(2);
            check(promptA.kind == Wire.PromptKind.CELL && promptB.kind == Wire.PromptKind.CELL
                    && promptA.id != promptB.id, "wand prompts did not isolate seats");
            check(((Wire.Prompt) Wire.decode(Wire.encode(promptA))).openerId == 73 && promptB.openerId == 0,
                    "ordinary and quickslot wand prompts were not distinguished");
            Wire.Action zap = action(Wire.Command.PROMPT_RESPONSE, second.hero.pos + 1, Integer.toString(promptA.id));
            check(world.validate(2, zap) != null, "partner could answer a wand prompt");
            int hp = second.hero.HP;
            WorldMirror beforeA = world.mirror(HERO), beforeB = world.mirror(2);
            int from = first.hero.pos, to = second.hero.pos;
            send(zap);
            check(second.hero.HP < hp, "vanilla bolt did not hit the target");
            check(a.curCharges == chargesA - 1 && b.curCharges == chargesB, "wand charge spent on wrong seat or more than once");
            expectFlight(HERO, beforeA, RoomEffects.Kind.WAND_MISSILE, first.hero.id(), from, to, MagicMissile.MAGIC_MISSILE);
            expectFlight(2, beforeB, RoomEffects.Kind.WAND_MISSILE, first.hero.id(), from, to, MagicMissile.MAGIC_MISSILE);
            check(world.validate(HERO, zap) != null, "wand prompt was reusable");
            send(2, action(Wire.Command.PROMPT_RESPONSE, 0, Integer.toString(promptB.id)));
            check(b.curCharges == chargesB && world.promptId(2) == 0, "cancelled wand used a charge");
            System.out.println("PASS native wand: per-seat targeting, single impact and charge, cancellation, missile cue for both seats");
        }

        private Wand wand(DungeonWorld.Player seat) throws Exception {
            return mounted(() -> {
                try (Authority.Scope routed = authority.route(seat)) {
                    Wand item = new WandOfMagicMissile();
                    check(item.collect(seat.hero.belongings.backpack), "could not add fixture wand");
                    return item;
                }
            });
        }

        private void sealPrompts() throws Exception {
            step = "warrior seal transfer and glyph choice";
            DungeonWorld.Player warrior = player();
            Armor old = warrior.hero.belongings.armor;
            BrokenSeal seal = old.checkSeal();
            check(seal != null, "missing starting warrior seal");
            Armor replacement = mounted(() -> {
                warrior.hero.lvl = 11;
                warrior.hero.upgradeTalent(Talent.RUNIC_TRANSFERENCE);
                warrior.hero.upgradeTalent(Talent.RUNIC_TRANSFERENCE);
                old.inscribe(new Flow());
                Armor item = new LeatherArmor();
                item.inscribe(new Swiftness());
                check(item.collect(warrior.hero.belongings.backpack), "could not add fixture armor");
                return item;
            });
            snapshot();
            send(action(Wire.Command.ITEM_ACTION, warrior.ids.get(replacement), EquipableItem.AC_EQUIP));
            Wire.Prompt transfer = world.prompt(HERO);
            check(transfer.kind == Wire.PromptKind.OPTIONS && transfer.options.size() == 2
                    && warrior.hero.belongings.armor == replacement && old.checkSeal() == seal,
                    "armor was not equipped before offering the seal transfer");
            send(action(Wire.Command.PROMPT_RESPONSE, 1, Integer.toString(transfer.id)));
            Wire.Prompt glyph = world.prompt(HERO);
            check(glyph.kind == Wire.PromptKind.OPTIONS && glyph.id != transfer.id
                    && glyph.options.equals(List.of(replacement.glyph.name(), seal.getGlyph().name())),
                    "missing native glyph choices");
            check(world.validate(HERO, action(Wire.Command.PROMPT_RESPONSE, 1, Integer.toString(transfer.id))) != null,
                    "transfer prompt could be answered again");
            send(action(Wire.Command.PROMPT_RESPONSE, 2, Integer.toString(glyph.id)));
            check(old.checkSeal() == null && replacement.checkSeal() == seal && replacement.glyph instanceof Flow
                    && world.promptId(HERO) == 0, "chosen seal glyph was not transferred exactly once");
            // A second equip followed by window cancellation keeps the seal on the old armor.
            send(action(Wire.Command.ITEM_ACTION, warrior.ids.get(old), EquipableItem.AC_EQUIP));
            Wire.Prompt cancelled = world.prompt(HERO);
            check(cancelled.kind == Wire.PromptKind.OPTIONS, "missing second seal transfer prompt");
            send(action(Wire.Command.PROMPT_RESPONSE, 0, Integer.toString(cancelled.id)));
            check(warrior.hero.belongings.armor == old && replacement.checkSeal() == seal
                    && old.checkSeal() == null && world.promptId(HERO) == 0, "cancelled transfer changed the seal or armor");
            System.out.println("PASS warrior armor: native equip, remote transfer and glyph choice, replay rejection, cancellation");
        }

        private void clericPrompts() throws Exception {
            step = "Cleric spell prompts";
            DungeonWorld.Player lead = player();
            DungeonWorld.Player cleric = floor().members.stream().filter(p -> p != lead).findFirst().orElseThrow();
            int seat = cleric.seat.id;
            HolyTome tome = cleric.hero.belongings.getItem(HolyTome.class);
            Wand unknown = wand(cleric);
            Field charge = field(Artifact.class, "charge");
            mounted(() -> {
                try (Authority.Scope routed = authority.route(cleric)) {
                    cleric.hero.upgradeTalent(Talent.HOLY_INTUITION);
                }
                return null;
            });
            world.snapshot(seat, round, round, false, 0, Map.of(), Map.of(), Map.of());
            int tomeId = cleric.ids.get(tome), wandId = cleric.ids.get(unknown);
            int initial = charge.getInt(tome);
            chooseSpell(seat, tomeId, GuidingLight.INSTANCE.name());
            Wire.Prompt target = world.prompt(seat);
            check(target.kind == Wire.PromptKind.CELL, "Guiding Light did not ask for a target");
            Wire.Action hit = action(Wire.Command.PROMPT_RESPONSE, lead.hero.pos + 1, Integer.toString(target.id));
            check(world.validate(HERO, hit) != null, "the other seat could target a Cleric spell");
            send(seat, action(Wire.Command.PROMPT_RESPONSE, 0, Integer.toString(target.id)));
            check(initial == charge.getInt(tome), "cancelled Cleric spell consumed a charge");

            chooseSpell(seat, tomeId, HolyIntuition.INSTANCE.name());
            Wire.Prompt item = world.prompt(seat);
            check(item.kind == Wire.PromptKind.ITEM && item.itemIds.contains(wandId), "Holy Intuition did not offer the unidentified wand");
            send(seat, action(Wire.Command.PROMPT_RESPONSE, wandId, Integer.toString(item.id)));
            check(unknown.cursedKnown && initial - 3 == charge.getInt(tome), "Holy Intuition did not identify the curse or spent the wrong charge");

            charge.setInt(tome, initial);
            chooseSpell(seat, tomeId, GuidingLight.INSTANCE.name());
            int hp = lead.hero.HP;
            int from = cleric.hero.pos, to = lead.hero.pos;
            WorldMirror before = world.mirror(seat);
            send(seat, action(Wire.Command.PROMPT_RESPONSE, to + 1, Integer.toString(world.promptId(seat))));
            check(lead.hero.HP < hp && charge.getInt(tome) == initial - 1, "Guiding Light did not apply exactly one cast");
            expectFlight(seat, before, RoomEffects.Kind.WAND_MISSILE, cleric.hero.id(), from, to, MagicMissile.LIGHT_MISSILE);
            System.out.println("PASS native Cleric: option, target and inventory prompts; cancellation, charge and missile playback");
        }

        private void chooseSpell(int seat, int tome, String spellName) {
            send(seat, action(Wire.Command.ITEM_ACTION, tome, HolyTome.AC_CAST));
            Wire.Prompt menu = world.prompt(seat);
            int choice = menu.options.indexOf(Messages.titleCase(spellName));
            check(menu.kind == Wire.PromptKind.OPTIONS && choice >= 0, "missing castable spell: " + spellName);
            send(seat, action(Wire.Command.PROMPT_RESPONSE, choice + 1, Integer.toString(menu.id)));
        }

        private void shopPrompts() throws Exception {
            step = "native shopkeeper dialogue and purchase";
            Shopkeeper shop = floor().level.mobs.stream().filter(Shopkeeper.class::isInstance)
                    .map(Shopkeeper.class::cast).findFirst().orElseThrow(() -> new AssertionError("missing shopkeeper"));
            Heap shelf = floor().level.heaps.valueList().stream()
                    .filter(heap -> heap.type == Heap.Type.FOR_SALE && heap.size() == 1 && heap.peek() instanceof Ankh)
                    .findFirst().orElseThrow(() -> new AssertionError("missing shop Ankh"));
            Item stock = shelf.peek();
            int cell = shelf.pos;
            int price = mounted(() -> Shopkeeper.sellPrice(stock));
            check(price > 0, "native shop price is not positive");
            int gold = price + 17;
            String balance = Messages.titleCase(Messages.get(Gold.class, "name")) + ": ";
            int inventory = mounted(() -> {
                Dungeon.gold = gold;
                return quantity(Ankh.class);
            });

            position(adjacentFixtureCell(shop.pos));
            send(action(Wire.Command.NATIVE_CELL, shop.pos, null));
            Wire.Prompt menu = world.prompt(HERO);
            String shopTitle = Messages.titleCase(shop.name());
            check(menu.title.equals(shopTitle) && menu.body.equals(balance + gold), "wrong shop title or balance");
            Wire.Action talk = option(menu, Messages.get(shop, "talk"));
            send(talk);
            expectExpired(talk);
            String expected = mounted(shop::chatText).replaceAll("\\s+", "");
            StringBuilder dialogue = new StringBuilder();
            String more = Messages.get(WndGameInProgress.class, "continue");
            while (true) {
                Wire.Prompt page = world.prompt(HERO);
                check(page.kind == Wire.PromptKind.OPTIONS && page.title.equals(shopTitle) && !page.body.isBlank(),
                        "missing shop dialogue page");
                dialogue.append(page.body.replaceAll("\\s+", ""));
                check(expected.startsWith(dialogue.toString()), "dialogue did not match the native shopkeeper text");
                if (!page.options.contains(more)) {
                    check(expected.contentEquals(dialogue), "shop dialogue was truncated");
                    send(response(page, 0));
                    break;
                }
                check(dialogue.length() < expected.length(), "shop dialogue offered an extra page");
                send(option(page, more));
            }
            check(world.promptId(HERO) == 0, "dialogue did not close");
            checkShopState(shelf, stock, gold, inventory, false);

            position(cell); // FOR_SALE heaps underfoot use the native HeroAction.Buy even in combat.
            send(action(Wire.Command.NATIVE_CELL, cell, null));
            Wire.Prompt offer = shopOffer(Wire.PromptKind.BUY, cell + 1);
            check(world.validate(HERO, response(offer, 2)) != null, "steal offered without a thievery buff");
            Wire.Action cancelledBuy = response(offer, 1);
            send(response(offer, 0));
            check(world.promptId(HERO) == 0, "purchase cancellation left an open prompt");
            checkShopState(shelf, stock, gold, inventory, false);

            send(action(Wire.Command.NATIVE_CELL, cell, null));
            expectExpired(cancelledBuy); // Must not answer even a new offer for the same stock.
            Wire.Action buy = response(shopOffer(Wire.PromptKind.BUY, cell + 1), 1);
            send(buy);
            check(world.promptId(HERO) == 0, "purchase did not close its offer");
            expectExpired(buy);
            checkShopState(shelf, stock, gold - price, inventory + 1, true);
            position(adjacentFixtureCell(shop.pos));
            PotionOfHaste potions = new PotionOfHaste();
            int stockPrice = mounted(() -> {
                potions.quantity(3).identify(false);
                check(potions.collect(player().hero.belongings.backpack), "could not prepare sale stack");
                return potions.value();
            });
            snapshot();
            int itemId = player().ids.get(potions);
            int beforeSale = mounted(() -> Dungeon.gold);
            send(action(Wire.Command.NATIVE_CELL, shop.pos, null));
            send(option(world.prompt(HERO), Messages.get(shop, "sell")));
            Wire.Prompt bag = world.prompt(HERO);
            check(bag.kind == Wire.PromptKind.ITEM && bag.itemIds.contains(itemId), "sale bag did not offer the stack");
            send(response(bag, itemId));
            Wire.Prompt sale = shopOffer(Wire.PromptKind.SELL, itemId);
            send(response(sale, 0));
            check(potions.quantity() == 3 && mounted(() -> Dungeon.gold) == beforeSale, "cancelled sale changed inventory or gold");
            send(response(world.prompt(HERO), itemId));
            sale = shopOffer(Wire.PromptKind.SELL, itemId);
            send(response(sale, 1));
            expectExpired(response(sale, 1));
            check(potions.quantity() == 2 && mounted(() -> Dungeon.gold) == beforeSale + stockPrice / 3,
                    "single-item sale changed the wrong quantity or total");
            send(response(world.prompt(HERO), itemId));
            send(response(shopOffer(Wire.PromptKind.SELL, itemId), 2));
            check(mounted(() -> !player().hero.belongings.contains(potions) && Dungeon.gold == beforeSale + stockPrice),
                    "remaining-stack sale changed the wrong quantity or total");
            send(response(world.prompt(HERO), 0));
            System.out.println("PASS native shop: buy and sell windows, cancel, stale offers, stock, gold and stack quantities");
        }

        private Wire.Prompt shopOffer(Wire.PromptKind kind, int source) throws IOException {
            Wire.Prompt prompt = (Wire.Prompt) Wire.decode(Wire.encode(world.prompt(HERO)));
            check(prompt.kind == kind && prompt.sourceId == source, "trade targets the wrong stock or item");
            return prompt;
        }

        private void checkShopState(Heap shelf, Item stock, int gold, int ankhs, boolean bought) throws Exception {
            mounted(() -> {
                Heap current = Dungeon.level.heaps.get(shelf.pos);
                check(bought ? current == null : current == shelf && shelf.type == Heap.Type.FOR_SALE
                        && shelf.size() == 1 && shelf.peek() == stock, "wrong stock after shop prompt");
                check(Dungeon.gold == gold && quantity(Ankh.class) == ankhs
                        && player().hero.belongings.contains(stock) == bought, "wrong gold or inventory after shop prompt");
                return null;
            });
        }

        private void brewAtPot() throws Exception {
            int pot = -1;
            for (int cell = 0; cell < floor().level.length(); cell++) {
                if (floor().level.map[cell] == Terrain.ALCHEMY) {
                    pot = cell;
                    break;
                }
            }
            if (pot < 0) return; // The fixed-seed sewer laboratory is on floor 3 or 4.
            step = "native PotionToExotic recipe at the laboratory pot";
            position(adjacentFixtureCell(pot));
            int energy = 11, cost = 4;
            PotionOfHealing ingredient = mounted(() -> {
                Dungeon.energy = energy;
                check(new PotionOfHealing().quantity(2).collect(player().hero.belongings.backpack),
                        "could not add fixture potion stack");
                return player().hero.belongings.getItem(PotionOfHealing.class);
            });
            int healing = mounted(() -> quantity(PotionOfHealing.class));
            int shielding = mounted(() -> quantity(PotionOfShielding.class));
            int crafted = mounted(() -> Statistics.itemsCrafted);
            String outputTitle = mounted(() -> new PotionOfShielding().title());
            snapshot();
            Integer ingredientId = player().ids.get(ingredient);
            check(ingredientId != null, "fixture potion was not published");

            Wire.Action open = action(Wire.Command.NATIVE_CELL, pot, null);
            send(open);
            Wire.Prompt opening = alchemyOffer();
            check(opening.alchemy.energy == energy && opening.alchemy.toolkitEnergy == -1, "wrong opening pot balance");
            check(world.validate(HERO, response(opening, RoomAlchemy.CRAFT)) != null, "empty pot accepted a forged brew");
            Wire.Action cancelledBrew = reservePotion(ingredientId, cost, outputTitle);
            checkBrewState(energy, healing, shielding, crafted); // Selecting an ingredient only reserves it.
            send(response(world.prompt(HERO), 0));
            check(world.promptId(HERO) == 0, "cancelling brew did not close the pot");
            checkBrewState(energy, healing, shielding, crafted);

            send(open);
            Wire.Prompt refill = alchemyOffer();
            int index = refill.alchemy.eligible.indexOf(ingredientId) + 1;
            check(index > 0, "the guide's eligible inventory did not include the potion");
            send(response(refill, RoomAlchemy.populateTarget(java.util.List.of(index))));
            Wire.Action brew = potionBrew(cost, outputTitle);
            expectExpired(cancelledBrew); // A cancelled workbench cannot commit against the reopened one.
            send(brew);
            expectExpired(brew);
            Wire.Prompt after = alchemyOffer();
            check(after.alchemy.energy == energy - cost && after.alchemy.inputs.isEmpty()
                    && after.alchemy.outputs.isEmpty() && after.alchemy.canRepeat,
                    "brew did not clear the slots, update the balance, or offer repeat");
            checkBrewState(energy - cost, healing - 1, shielding + 1, crafted + 1);
            send(response(after, RoomAlchemy.REPEAT));
            potionBrew(cost, outputTitle);
            checkBrewState(energy - cost, healing - 1, shielding + 1, crafted + 1);
            send(response(alchemyOffer(), RoomAlchemy.CLEAR));
            check(alchemyOffer().alchemy.inputs.isEmpty(), "clear did not release the reserved potion");
            send(response(alchemyOffer(), 0));
            check(world.promptId(HERO) == 0, "pot did not close after brewing");
            brewed = true;
            System.out.println("PASS native pot: typed offers, select/guide/repeat/clear, cancellation, exact deltas and stale recipes");
        }

        private Wire.Prompt alchemyOffer() throws IOException {
            Wire.Prompt prompt = (Wire.Prompt) Wire.decode(Wire.encode(world.prompt(HERO)));
            check(prompt.kind == Wire.PromptKind.ALCHEMY && prompt.alchemy != null, "missing typed pot offer");
            return prompt;
        }

        private Wire.Action reservePotion(int ingredientId, int cost, String outputTitle) throws IOException {
            Wire.Prompt menu = alchemyOffer();
            check(menu.alchemy.inputs.isEmpty() && menu.alchemy.outputs.isEmpty(), "pot did not start with empty slots");
            send(response(menu, RoomAlchemy.PICK));
            Wire.Prompt pick = (Wire.Prompt) Wire.decode(Wire.encode(world.prompt(HERO)));
            check(pick.kind == Wire.PromptKind.ALCHEMY_ITEM && pick.itemIds.contains(ingredientId), "pot did not offer the potion");
            send(response(pick, ingredientId));
            return potionBrew(cost, outputTitle);
        }

        private Wire.Action potionBrew(int cost, String outputTitle) throws IOException {
            Wire.Prompt menu = alchemyOffer();
            check(menu.alchemy.inputs.size() == 1 && menu.alchemy.inputs.get(0).quantity == 1,
                    "pot did not reserve exactly one ingredient");
            for (int i = 0; i < menu.alchemy.outputs.size(); i++) {
                Wire.AlchemyOutput output = menu.alchemy.outputs.get(i);
                if (output.cost == cost && output.item.title.equals(outputTitle)) return response(menu, RoomAlchemy.CRAFT + i);
            }
            throw new AssertionError("pot did not offer the native recipe at its expected cost");
        }

        private void checkBrewState(int energy, int healing, int shielding, int crafted) throws Exception {
            mounted(() -> {
                check(Dungeon.energy == energy && quantity(PotionOfHealing.class) == healing
                        && quantity(PotionOfShielding.class) == shielding && Statistics.itemsCrafted == crafted,
                        "wrong energy, ingredients, output or craft count after pot prompt");
                return null;
            });
        }

        private int quantity(Class<? extends Item> type) {
            int total = 0;
            for (Item item : player().hero.belongings) if (item.getClass() == type) total += item.quantity();
            return total;
        }

        private int adjacentFixtureCell(int target) throws Exception {
            return mounted(() -> {
                for (int cell = 0; cell < Dungeon.level.length(); cell++) {
                    if (cell != target && Dungeon.level.adjacent(cell, target) && Dungeon.level.passable[cell]
                            && !Dungeon.level.pit[cell] && (Actor.findChar(cell) == null || Actor.findChar(cell) == player().hero)) {
                        return cell;
                    }
                }
                throw new AssertionError("no standing cell next to " + target);
            });
        }

        private Wire.Action option(Wire.Prompt prompt, String label) {
            int index = prompt.options.indexOf(label);
            check(prompt.kind == Wire.PromptKind.OPTIONS && index >= 0, "missing prompt choice: " + label);
            return response(prompt, index + 1);
        }

        private Wire.Action response(Wire.Prompt prompt, int target) {
            return action(Wire.Command.PROMPT_RESPONSE, target, Integer.toString(prompt.id));
        }

        private void expectExpired(Wire.Action response) {
            check("That prompt has expired".equals(world.validate(HERO, response)), "stale prompt response was not rejected");
        }

        private void clearBoss() throws Exception {
            int depth = floor().depth;
            step = "boss " + depth + " before and after clear";
            // The exit in Caves/City is beyond a separate barrier, but its center is already passable.
            if (depth == 15 || depth == 20) {
                position(requireStairs(Type.REGULAR_EXIT).cell());
                rejects(Wire.Command.DESCEND, "stairs are locked");
            }
            position(requireStairs(Type.REGULAR_ENTRANCE).cell());
            mounted(() -> {
                if (Dungeon.level instanceof PrisonBossLevel) {
                    ((PrisonBossLevel) Dungeon.level).progress();
                } else {
                    Dungeon.level.seal();
                }
                check(Dungeon.level.locked, "boss did not seal floor " + depth);
                return null;
            });
            // Split validators require actually standing inside the stair rectangle.
            position(requireStairs(Type.REGULAR_ENTRANCE).cell());
            rejects(Wire.Command.ASCEND, "stairs are locked");
            if (depth == 15) checkBossPresentation();
            mounted(() -> {
                if (Dungeon.level instanceof PrisonBossLevel) {
                    PrisonBossLevel prison = (PrisonBossLevel) Dungeon.level;
                    // Advance the vanilla layout/encounter state machine without playing Tengu's fight.
                    prison.progress();
                    prison.progress();
                    prison.progress();
                    check(prison.state() == PrisonBossLevel.State.WON, "Tengu exit layout did not open");
                } else {
                    if (Dungeon.level instanceof CavesBossLevel) {
                        ((CavesBossLevel) Dungeon.level).activatePylon();
                        check(Dungeon.level.mobs.stream().anyMatch(mob -> mob instanceof Pylon
                                && mob.alignment == com.shatteredpixel.shatteredpixeldungeon.actors.Char.Alignment.ENEMY)
                                && Dungeon.level.blobs.containsKey(CavesBossLevel.PylonEnergy.class),
                                "DM-300 activation did not arm a pylon and electrify the arena");
                    }
                    String expected = Map.of(5, "Goo", 15, "DM300", 20, "DwarfKing", 25, "YogDzewa").get(depth);
                    Mob boss = Dungeon.level.mobs.stream().filter(mob -> mob.getClass().getSimpleName().equals(expected))
                            .findFirst().orElseThrow(() -> new AssertionError("missing " + expected));
                    boss.die(player().hero); // bypass combat; run vanilla death/reward/exit hooks
                }
                check(!Dungeon.level.locked, "boss clear left floor sealed");
                return null;
            });
            if (depth == 5) {
                int key = mounted(() -> Dungeon.level.heaps.valueList().stream()
                        .filter(heap -> heap.peek() instanceof WornKey).findFirst().orElseThrow().pos);
                position(key);
                send(action(Wire.Command.NATIVE_CELL, key, null));
                int exit = requireStairs(Type.REGULAR_EXIT).cell();
                int adjacent = mounted(() -> {
                    for (int cell = 0; cell < Dungeon.level.length(); cell++) {
                        if (Dungeon.level.adjacent(cell, exit) && Dungeon.level.passable[cell]) return cell;
                    }
                    throw new AssertionError("no access to Goo's locked exit");
                });
                position(adjacent);
                send(action(Wire.Command.NATIVE_CELL, exit, null));
                check(floor().level.map[exit] == Terrain.UNLOCKED_EXIT, "Goo's key did not open exit");
            }
        }

        private void checkBossPresentation() throws Exception {
            Mob boss = mounted(() -> Dungeon.level.mobs.stream()
                    .filter(mob -> mob.getClass().getSimpleName().equals("DM300")).findFirst().orElseThrow());
            mounted(() -> { BossHealthBar.assignBoss(boss); return null; });
            boolean[] fov = player().fov();
            boolean prior = fov[boss.pos];
            try {
                fov[boss.pos] = false;
                Wire.Mirror hidden = world.mirror(HERO).delta(null, 1, 0).packet();
                check(mirrorSection(hidden, MirrorSections.ENTITIES).getInt("bossId") == 0,
                        "boss bar disclosed an unseen actor");
                check(mirrorSection(hidden, MirrorSections.MAP).getString("music").equals(RoomMusic.CAVES_BOSS.name()),
                        "sealed caves did not choose boss music");
                mounted(() -> { BossHealthBar.bleed(true); return null; });
                fov[boss.pos] = true;
                Wire.Mirror revealed = world.mirror(HERO).delta(null, 1, 0).packet();
                JSONObject visible = mirrorSection(revealed, MirrorSections.ENTITIES);
                check(visible.getInt("bossId") == mounted(boss::id) && visible.getBoolean("bossBleeding"),
                        "boss state missing on a full mirror");
                check(mirrorSection(revealed, MirrorSections.MAP).getString("music").equals(RoomMusic.CAVES_BOSS_FINALE.name()),
                        "boss phase did not choose finale music");
            } finally {
                fov[boss.pos] = prior;
            }
            foregroundIntact.run();
            System.out.println("PASS boss presentation: visibility-cropped bar, persistent phase and native soundtrack");
        }

        private static JSONObject mirrorSection(Wire.Mirror mirror, int key) throws Exception {
            return new JSONObject(new String(mirrorBytes(mirror, key), StandardCharsets.UTF_8));
        }

        private static byte[] mirrorBytes(Wire.Mirror mirror, int key) throws Exception {
            for (Wire.MirrorSegment section : mirror.segments) {
                if (section.id == key) return section.inflate();
            }
            throw new AssertionError("Missing mirror section " + key);
        }

        private void mine() throws Exception {
            step = "blacksmith mine at " + floor().depth;
            LevelWorldContext caves = floor();
            LevelTransition entrance = requireStairs(Type.BRANCH_EXIT);
            position(entrance.cell());
            rejects(Wire.Command.DESCEND, "blacksmith has not opened");
            mounted(() -> {
                // Fixture bypasses the NPC conversation, not quest generation, start or completion.
                check(Blacksmith.Quest.Type() != 0, "missing generated blacksmith quest");
                field(Blacksmith.Quest.class, "type").setInt(null,
                        mode == Wire.Mode.GROUP ? Blacksmith.Quest.CRYSTAL : Blacksmith.Quest.GNOLL);
                field(Blacksmith.Quest.class, "given").setBoolean(null, true);
                return null;
            });
            rejects(Wire.Command.DESCEND, "quest pickaxe");
            mounted(() -> {
                check(Blacksmith.Quest.pickaxe.collect(player().hero.belongings.backpack), "cannot grant fixture pickaxe");
                return null;
            });
            travel(Type.BRANCH_EXIT, caves.depth, 1);
            check(floor().level instanceof MiningLevel, "branch did not generate vanilla MiningLevel");
            mounted(() -> {
                check(Blacksmith.Quest.started() && !Blacksmith.Quest.completed(), "mine quest did not start");
                return null;
            });
            mineBoss();
            travel(Type.BRANCH_ENTRANCE, caves.depth, 0);
            check(floor() == caves, "return did not reuse resident caves");
            check(player().hero.pos == entrance.cell(), "wrong mine return landing");
            mounted(() -> {
                check(Blacksmith.Quest.completed() && player().hero.belongings.getItem(Pickaxe.class) == null,
                        "mine return did not complete quest and take the pickaxe");
                return null;
            });
            rejects(Wire.Command.DESCEND, "blacksmith has not opened");
            mined = true;
        }

        private void mineBoss() throws Exception {
            Mob boss = mounted(() -> Dungeon.level.mobs.stream()
                    .filter(mob -> mob instanceof CrystalSpire || mob instanceof GnollGeomancer)
                    .findFirst().orElseThrow());
            step = "native mine interaction: " + boss.getClass().getSimpleName();
            int adjacent = mounted(() -> {
                if (boss instanceof CrystalSpire) boss.HP = boss.HT;
                for (int next = 0; next < Dungeon.level.length(); next++) {
                    if (Dungeon.level.adjacent(boss.pos, next) && Dungeon.level.passable[next]
                            && !Dungeon.level.pit[next] && Actor.findChar(next) == null) return next;
                }
                // The generated gnoll room can start with boulders on every adjacent tile.
                // Clear one as fixture setup, then send the real pickaxe interaction.
                for (int next : new int[]{boss.pos - 1, boss.pos + 1}) {
                    if (Dungeon.level.insideMap(next) && Dungeon.level.adjacent(boss.pos, next)
                            && Dungeon.level.map[next] == Terrain.MINE_BOULDER && Actor.findChar(next) == null) {
                        Level.set(next, Terrain.EMPTY_DECO);
                        return next;
                    }
                }
                throw new AssertionError("no free cell adjacent to mine boss");
            });
            position(adjacent);
            int before = mounted(() -> boss instanceof CrystalSpire ? boss.HP : boss.shielding());
            send(action(Wire.Command.NATIVE_CELL, boss.pos, null));
            mounted(() -> {
                check(boss.isAlive() && (boss instanceof CrystalSpire ? boss.HP : boss.shielding()) < before,
                        "native pickaxe interaction did not damage mine boss");
                if (boss instanceof CrystalSpire) boss.HP = 1;
                return null;
            });
            if (boss instanceof CrystalSpire) {
                send(action(Wire.Command.NATIVE_CELL, boss.pos, null));
                check(mounted(() -> !boss.isAlive() && Blacksmith.Quest.bossBeaten()), "spire defeat did not credit the quest");
            } else {
                // Use the real actor volley against an open, visible corridor; avoid relying on AI timing.
                mounted(() -> {
                    Hero hero = player().hero;
                    int width = Dungeon.level.width();
                    int[] rocks = {hero.pos - 2, hero.pos + 2};
                    check(hero.pos % width >= 3 && hero.pos % width < width - 3, "mine volley fixture too near edge");
                    for (int delta = -2; delta <= 2; delta++) {
                        if (delta != 0) Level.set(hero.pos + delta, Math.abs(delta) == 2 ? Terrain.MINE_BOULDER : Terrain.EMPTY);
                    }
                    field(GnollGeomancer.class, "throwingRocksFromPos").set(boss, rocks);
                    field(GnollGeomancer.class, "throwingRockToPos").setInt(boss, hero.pos);
                    int hp = hero.HP;
                    Authority.ActorAccess turn = (Authority.ActorAccess) boss;
                    turn.authorityBegin();
                    try { turn.authorityAct(); }
                    finally { turn.authorityEnd(); }
                    check(hero.HP < hp, "gnoll volley did not hit the hero");
                    check(field(GnollGeomancer.class, "rocksInFlight").getInt(null) == 0
                            && ((List<?>) field(GnollGeomancer.class, "knockedChars").get(null)).isEmpty(),
                            "gnoll volley did not finish and clear launch state");
                    check(hero.buff(Paralysis.class) != null, "gnoll volley did not apply native paralysis");
                    // The branch-return fixture immediately teleports to the stairs instead of waiting out the buff.
                    Buff.detach(hero, Paralysis.class);
                    return null;
                });
            }
            System.out.println("PASS native mine: " + boss.getClass().getSimpleName() + " pickaxe interaction and impact");
            step = "blacksmith mine return";
        }

        private void ending(boolean ascended) throws Exception {
            check(world.finished(), "room did not finish");
            mounted(() -> {
                check(Statistics.gameWon && Statistics.ascended == ascended, "wrong native ending flags");
                if (ascended) check(Statistics.highestAscent == 1, "wrong highest ascent");
                return null;
            });
        }

        private void vault() throws Exception {
            step = "Imp vault at " + floor().depth;
            LevelWorldContext city = floor();
            LevelTransition entrance = requireStairs(Type.BRANCH_EXIT);
            position(entrance.cell());
            rejects(Wire.Command.DESCEND, "vault is not available");
            Imp imp = mounted(() -> Dungeon.level.mobs.stream().filter(Imp.class::isInstance)
                    .map(Imp.class::cast).findFirst().orElseThrow());
            int besideImp = mounted(() -> {
                for (int cell = 0; cell < Dungeon.level.length(); cell++) {
                    if (Dungeon.level.adjacent(cell, imp.pos) && Dungeon.level.passable[cell]
                            && !Dungeon.level.pit[cell] && Actor.findChar(cell) == null) return cell;
                }
                throw new AssertionError("no free position by the Imp");
            });
            position(besideImp);
            send(action(Wire.Command.NATIVE_CELL, imp.pos, null));
            for (int page = 0; world.promptId(HERO) != 0 && page < 20; page++) {
                Wire.Prompt prompt = world.prompt(HERO);
                check(prompt.kind == Wire.PromptKind.OPTIONS && prompt.options.size() == 1, "wrong Imp dialogue");
                send(response(prompt, 1));
            }
            check(world.promptId(HERO) == 0 && mounted(Imp.Quest::given), "Imp dialogue did not open the vault");
            position(entrance.cell());
            List<DungeonWorld.Player> explorers = List.copyOf(city.members);
            Map<Integer, Class<?>> weapons = new LinkedHashMap<>();
            Map<Integer, Integer> healingBefore = new LinkedHashMap<>();
            mounted(() -> {
                Dungeon.gold = 137;
                Dungeon.energy = 23;
                for (DungeonWorld.Player explorer : explorers) {
                    try (Authority.Scope member = authority.route(explorer)) {
                        weapons.put(explorer.seat.id, explorer.hero.belongings.weapon.getClass());
                        PotionOfHealing healing = explorer.hero.belongings.getItem(PotionOfHealing.class);
                        healingBefore.put(explorer.seat.id, healing == null ? 0 : healing.quantity());
                        check(new PotionOfHaste().quantity(explorer.seat.id + 1).collect(), "cannot stash fixture potion");
                        Dungeon.quickslot.setSlot(5, explorer.hero.belongings.getItem(PotionOfHaste.class));
                    }
                }
                return null;
            });
            Wire.Action enter = action(Wire.Command.NATIVE_CELL, entrance.cell(), null);
            send(enter);
            Wire.Prompt entry = decisionPage(Messages.get(Imp.class, "enter_no"));
            send(option(entry, Messages.get(Imp.class, "enter_no")));
            check(floor() == city && player().hero.belongings.getItem(PotionOfHaste.class) != null,
                    "declining the vault touched the stash or floor");
            send(enter);
            entry = decisionPage(Messages.get(Imp.class, "enter_yes"));
            Wire.Action accept = option(entry, Messages.get(Imp.class, "enter_yes"));
            if (mode == Wire.Mode.GROUP) check(world.validate(2, accept) != null, "partner could answer vault entry");
            send(accept);
            expectExpired(action(accept.command, accept.target, accept.token));
            checkFloor(city.depth, 1);
            check(floor().level instanceof VaultLevel && floor().members.containsAll(explorers), "wrong vault arrival");
            EscapeCrystal crystal = mounted(() -> {
                check(Dungeon.gold == 0 && Dungeon.energy == 0, "city currency leaked into the vault");
                if (mode == Wire.Mode.GROUP) Dungeon.gold = 17;
                for (DungeonWorld.Player explorer : explorers) {
                    try (Authority.Scope member = authority.route(explorer)) {
                        EscapeCrystal own = explorer.hero.belongings.getItem(EscapeCrystal.class);
                        check(own != null && own.storedItems.contains(EscapeCrystal.BELONGINGS)
                                && explorer.hero.belongings.weapon == null
                                && explorer.hero.belongings.getItem(PotionOfHaste.class) == null
                                && Dungeon.quickslot.getItem(5) == null, "vault entry did not stash a seat's equipment");
                    }
                }
                return player().hero.belongings.getItem(EscapeCrystal.class);
            });
            for (DungeonWorld.Player explorer : explorers) {
                Wire.Mirror mirror = world.mirror(explorer.seat.id).delta(null, 1, 0).packet();
                String mirrored = mirrorSection(mirror, MirrorSections.INVENTORY).toString();
                check(mirrored.contains(EscapeCrystal.class.getName()) && !mirrored.contains("\"stored_items\""),
                        "mirror omitted the crystal or disclosed its stash");
            }
            rejects(Wire.Command.ASCEND, "escape crystal");
            Wire.Action use = action(Wire.Command.ITEM_ACTION, player().ids.get(crystal), EscapeCrystal.AC_USE);
            if (mode == Wire.Mode.GROUP) {
                vaultBoss();
                int statue = mounted(() -> Dungeon.level.heaps.valueList().stream()
                        .filter(heap -> heap.peek() instanceof ImpStatue).findFirst().orElseThrow().pos);
                position(statue);
                send(action(Wire.Command.NATIVE_CELL, statue, null));
                check(player().hero.belongings.getItem(ImpStatue.class) != null, "native vault statue was not picked up");
                Item reward = mounted(() -> {
                    // Supply a stack to prove that the escape only preserves one unit.
                    Item stack = new PotionOfHealing().quantity(3);
                    check(stack.collect(), "cannot grant fixture reward");
                    return stack;
                });
                snapshot();
                send(use);
                send(option(decisionPage(Messages.get(EscapeCrystal.class, "leaving_yes")),
                        Messages.get(EscapeCrystal.class, "leaving_yes")));
                Wire.Prompt pick = world.prompt(HERO);
                int rewardId = player().ids.get(reward);
                check(pick.kind == Wire.PromptKind.ITEM && pick.itemIds.contains(rewardId)
                        && !pick.itemIds.contains(player().ids.get(crystal)), "wrong vault reward selector");
                send(response(pick, rewardId));
                send(option(decisionPage(Messages.get(EscapeCrystal.class, "leaving_no")),
                        Messages.get(EscapeCrystal.class, "leaving_no")));
                check(floor().level instanceof VaultLevel && reward.quantity() == 3, "declining reward changed the vault");
                send(use);
                send(option(decisionPage(Messages.get(EscapeCrystal.class, "leaving_yes")),
                        Messages.get(EscapeCrystal.class, "leaving_yes")));
                send(response(world.prompt(HERO), rewardId));
            } else {
                // Fixture partial exploration (neither a completed statue run nor a reward-bearing score).
                mounted(() -> {
                    int revealed = 0;
                    for (boolean discoverable : Dungeon.level.discoverable) if (discoverable) revealed++;
                    revealed /= 10;
                    for (int i = 0; i < Dungeon.level.length(); i++) {
                        Dungeon.level.visited[i] = Dungeon.level.discoverable[i] && revealed-- > 0;
                    }
                    return null;
                });
                send(use);
            }
            Wire.Action escape = option(decisionPage(Messages.get(EscapeCrystal.class, "leaving_yes")),
                    Messages.get(EscapeCrystal.class, "leaving_yes"));
            if (mode == Wire.Mode.GROUP) check(world.validate(2, escape) != null, "partner could commit the lead's escape");
            send(escape);
            expectExpired(action(escape.command, escape.target, escape.token));
            check(floor() == city && city.members.containsAll(explorers), "vault escape did not return to resident city");
            mounted(() -> {
                check(Imp.Quest.isCompleted() && Imp.Quest.earnedShop() == (mode == Wire.Mode.GROUP)
                        && Dungeon.gold == 137 && Dungeon.energy == 23, "vault score or city currency was not preserved");
                for (DungeonWorld.Player explorer : explorers) {
                    try (Authority.Scope member = authority.route(explorer)) {
                        Hero hero = explorer.hero;
                        PotionOfHaste potion = hero.belongings.getItem(PotionOfHaste.class);
                        check(potion != null && potion.quantity() == explorer.seat.id + 1
                                && Dungeon.quickslot.getItem(5) == potion
                                && hero.belongings.weapon.getClass() == weapons.get(explorer.seat.id)
                                && hero.belongings.getItem(EscapeCrystal.class) == null, "wrong seat stash restored");
                        PotionOfHealing reward = hero.belongings.getItem(PotionOfHealing.class);
                        int expected = healingBefore.get(explorer.seat.id) + (mode == Wire.Mode.GROUP && explorer == player() ? 1 : 0);
                        check((reward == null ? 0 : reward.quantity()) == expected,
                                "vault reward was duplicated, lost, or assigned to the wrong seat");
                    }
                }
                return null;
            });
            rejects(Wire.Command.DESCEND, "vault is not available");
            vaulted = true;
            System.out.println("PASS " + mode + " Imp vault: private dialogue, sealed stash, native escape and seat-local restoration");
        }

        private void vaultBoss() throws Exception {
            VaultFinalRoom room = mounted(() -> (VaultFinalRoom) ((VaultLevel) Dungeon.level).room(VaultFinalRoom.class));
            Point door = (Point) field(VaultFinalRoom.class, "lockedDoor").get(room);
            int arena = mounted(() -> {
                int center = Dungeon.level.pointToCell(room.center());
                for (Point point : room.getPoints()) {
                    if (Math.max(Math.abs(point.x - door.x), Math.abs(point.y - door.y)) > 3) continue;
                    int cell = Dungeon.level.pointToCell(point);
                    if (cell != center && Dungeon.level.passable[cell] && Actor.findChar(cell) == null) return cell;
                }
                throw new AssertionError("no free vault arena cell");
            });
            position(arena);
            mounted(() -> {
                Hero hero = player().hero;
                room.processHeroStep(hero);
                VaultBossElemental boss = Dungeon.level.mobs.stream().filter(VaultBossElemental.class::isInstance)
                        .map(VaultBossElemental.class::cast).findFirst().orElseThrow();
                check(room.elementalWasSummoned() && Dungeon.level.locked && boss.curForm() != null,
                        "vault did not summon and initialize the Elemental");
                boss.setElementalForm(VaultBossElemental.ElementalForm.SHOCK);
                int hp = hero.HP;
                boss.defenseProc(hero, 1);
                check(hero.HP < hp, "shock retaliation did not deal damage");
                // Aim down a clear adjacent tile; the summon position can be across a wall from the entry cell.
                int target = -1;
                for (int cell : com.watabou.utils.PathFinder.NEIGHBOURS8) {
                    int next = boss.pos + cell;
                    if (Dungeon.level.insideMap(next) && Dungeon.level.passable[next] && !Dungeon.level.solid[next]
                            && (Actor.findChar(next) == null || Actor.findChar(next) == hero)) {
                        target = next;
                        break;
                    }
                }
                check(target >= 0, "no open adjacent elemental lightning target");
                hero.pos = target;
                hp = hero.HP;
                boss.setupLightningBolt(hero);
                boss.doLightningBolt(target);
                check(hero.HP < hp && hero.buff(Paralysis.class) != null, "elemental lightning lost its damage or paralysis");
                Buff.detach(hero, Paralysis.class);
                boss.setElementalForm(VaultBossElemental.ElementalForm.FROST);
                boss.damage(boss.HT * 2, hero);
                int gate = Dungeon.level.pointToCell(door);
                check(!boss.isAlive() && !Dungeon.level.locked && Dungeon.level.map[gate] == Terrain.DOOR,
                        "defeating the Elemental did not open the treasure gate");
                return null;
            });
            System.out.println("PASS vault Elemental: native summon, forms, shock damage, paralysis and treasure gate");
        }

        private Wire.Prompt decisionPage(String label) throws IOException {
            for (int page = 0; page < 20; page++) {
                Wire.Prompt prompt = (Wire.Prompt) Wire.decode(Wire.encode(world.prompt(HERO)));
                check(prompt.kind == Wire.PromptKind.OPTIONS && !prompt.body.isBlank(), "missing decision page");
                if (prompt.options.contains(label)) return prompt;
                check(prompt.options.equals(List.of(Messages.get(WndGameInProgress.class, "continue"))), "wrong page options");
                send(response(prompt, 1));
            }
            throw new AssertionError("decision did not reach " + label);
        }

        private void travel(Type type, int depth, int branch) throws Exception {
            LevelWorldContext old = floor();
            step = old.depth + ":" + old.branch + " " + type + " -> " + depth + ":" + branch;
            LevelTransition stairs = requireStairs(type);
            position(stairs.cell());
            send(action(Wire.Command.NATIVE_CELL, stairs.cell(), null));
            checkFloor(depth, branch);
            LevelTransition landing = requireStairs(stairs.destType);
            check(landing.destDepth == old.depth && landing.destBranch == old.branch && landing.destType == type,
                    "landing is not reciprocal");
            int leadCell = player().hero.pos;
            check(floor().level.distance(leadCell, landing.cell()) <= 1, "lead did not land by the reciprocal stair");
            List<DungeonWorld.Player> passengers = mode == Wire.Mode.GROUP ? floor().members : List.of(player());
            check(passengers.size() == (mode == Wire.Mode.GROUP ? 2 : 1), "party not transferred");
            for (DungeonWorld.Player passenger : passengers) {
                int id = passenger.hero.id();
                check(old.actors.ids.get(id) == null && floor().actors.ids.get(id) == passenger.hero,
                        "hero missing from destination registry or left in source");
                check(passenger.floor == floor() && passenger.hero.isAlive(), "invalid passenger after transfer");
            }
            if (mode == Wire.Mode.GROUP) {
                check(world.currentFloor(2) == floor() && floor().members.get(1).hero.pos != leadCell,
                        "partner not placed separately");
            }
        }

        private void checkFloor(int depth, int branch) {
            Wire.Snapshot snapshot = snapshot();
            check(snapshot.depth == depth && snapshot.branch == branch,
                    "expected " + depth + ":" + branch + ", got " + snapshot.depth + ":" + snapshot.branch);
            WorldMirror mirror = world.mirror(HERO);
            check(mirror.depth == depth && mirror.branch == branch, "native mirror has wrong floor");
            foregroundIntact.run();
        }

        private Wire.Snapshot snapshot() {
            return world.snapshot(HERO, round, round, false, 0, Map.of(), Map.of(), Map.of());
        }

        private void send(Wire.Action command) { send(HERO, command); }

        private void send(int seatId, Wire.Action command) {
            String error = world.validate(seatId, command);
            check(error == null, "validate " + command.command + ": " + error);
            LevelWorldContext source = floor();
            boolean combat = world.combat(source);
            Map<Integer, Wire.Action> votes = new LinkedHashMap<>();
            votes.put(seatId, command);
            if (combat && mode == Wire.Mode.GROUP && command.command == Wire.Command.NATIVE_CELL) votes.put(2, command);
            world.resolve(source, votes, combat);
            for (int seat : votes.keySet()) {
                error = world.takeActionError(seat);
                check(error == null, "resolve " + command.command + ": " + error);
            }
            world.finishTransitions();
            error = world.takeTransitionError(seatId);
            check(error == null, "transition: " + error);
            String notice;
            while ((notice = world.takeNotice()) != null) {
                if (notice.startsWith("The destination") || notice.startsWith("There is no free space")) {
                    throw new AssertionError(notice);
                }
            }
            foregroundIntact.run();
        }

        private void rejects(Wire.Command command, String reason) {
            String error = world.validate(HERO, action(command, 0, null));
            check(error != null && error.contains(reason), "expected rejection containing '" + reason + "', got " + error);
        }

        private Wire.Action action(Wire.Command command, int target, String token) {
            return new Wire.Action(++round, floor().depth, floor().branch, command, target, token);
        }

        private LevelWorldContext floor() { return world.currentFloor(HERO); }

        private DungeonWorld.Player player() {
            return floor().members.stream().filter(member -> member.seat.id == HERO).findFirst().orElseThrow();
        }

        private LevelTransition stairs(Type type) {
            return floor().level.transitions.stream().filter(stair -> stair.type == type).findFirst().orElse(null);
        }

        private LevelTransition requireStairs(Type type) {
            LevelTransition transition = stairs(type);
            check(transition != null, "missing " + type + " on " + floor().depth + ":" + floor().branch);
            return transition;
        }

        private void position(int cell) throws Exception {
            mounted(() -> {
                DungeonWorld.Player lead = player();
                lead.hero.HP = lead.hero.HT = 2000;
                lead.hero.pos = cell;
                for (DungeonWorld.Player member : floor().members) {
                    if (member != lead) {
                        member.hero.HP = member.hero.HT = 2000;
                        int neighbor = -1;
                        for (int next = 0; next < Dungeon.level.length(); next++) {
                            if (next == cell || !Dungeon.level.adjacent(cell, next)) continue;
                            if (Dungeon.level.passable[next] && !Dungeon.level.pit[next]
                                    && (Actor.findChar(next) == null || Actor.findChar(next) == member.hero)) {
                                neighbor = next;
                                break;
                            }
                        }
                        // While sealed, the entry cell may be surrounded by walls after the boss moves it.
                        member.hero.pos = neighbor >= 0 ? neighbor : cell + 1;
                    }
                }
                world.refreshVision(floor());
                return null;
            });
        }

        private <T> T mounted(Fixture<T> fixture) throws Exception {
            LevelWorldContext floor = floor();
            DungeonWorld.Player player = player();
            try (Authority.Scope entered = authority.enter();
                 Authority.Scope mounted = floor.mount(authority, (Authority.ActorAccess) player.hero, mode == Wire.Mode.SPLIT);
                 Authority.Scope routed = authority.route(player)) {
                return fixture.run();
            }
        }
    }

    @FunctionalInterface
    private interface Fixture<T> { T run() throws Exception; }

    private static void expectWireRejection(Fixture<?> decode) {
        try {
            decode.run();
        } catch (IOException expected) {
            return;
        } catch (Exception unexpected) {
            throw new AssertionError("unexpected wire failure", unexpected);
        }
        throw new AssertionError("invalid room packet was accepted");
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
