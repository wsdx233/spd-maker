package dev.spdmaker.mp.server;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.backends.headless.HeadlessPreferences;
import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.SacrificialFire;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.NPC;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.quest.vault.VaultBossElemental;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Honeypot;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Stylus;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.PlateArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.curses.Bulk;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.journal.DocumentPage;
import com.shatteredpixel.shatteredpixeldungeon.items.journal.Guidebook;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.Key;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfStrength;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfForce;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfEnchantment;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfIntuition;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.TrinketCatalyst;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfMagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blooming;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.BattleAxe;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MeleeWeapon;
import com.shatteredpixel.shatteredpixeldungeon.journal.Document;
import com.shatteredpixel.shatteredpixeldungeon.levels.*;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.secret.SecretRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.*;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.noosa.Game;
import com.watabou.utils.Bundle;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import com.watabou.utils.Random;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.PartyBalance;
import dev.spdmaker.mp.protocol.Wire;
import net.fabricmc.api.ModInitializer;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Fixed-seed generation plus controlled combat fixtures, not a graphical playthrough. */
public final class PartyBalanceProbe implements ModInitializer {
    private static final int SEEDS = 48;
    private static final Class<?>[] SUPPLY = {PotionOfStrength.class, ScrollOfUpgrade.class, Stylus.class,
            StoneOfIntuition.class, TrinketCatalyst.class, Food.class, StoneOfEnchantment.class};
    private static final Object DAMAGE = new Object();

    @Override public void onInitialize() {
        try {
            Path root = Path.of(System.getProperty("spd.gamedir"));
            Path saves = Files.createDirectories(root.resolve("saves"));
            Game.version = System.getProperty("Specification-Version");
            Game.versionCode = Integer.parseInt(System.getProperty("Implementation-Version"));
            GameSettings.set(new HeadlessPreferences(new FileHandle(root.resolve("balance-prefs").toFile())));
            FileUtils.setDefaultFileProperties(FileType.Absolute, saves + "/");
            SPDSettings.supportNagged(true);
            SPDSettings.intro(false); // Compare the ordinary first floor, not tutorial-only scripted generation.
            Document.ADVENTURERS_GUIDE.readPage(Document.GUIDE_INTRO);
            Document.ADVENTURERS_GUIDE.readPage(Document.GUIDE_SEARCHING);
            ModRuntime.freeze();
            CompletableFuture<Void> result = new CompletableFuture<>();
            new HeadlessApplication(new ApplicationAdapter() {
                @Override public void create() {
                    try {
                        checkIndependentRewards();
                        checkArtifactRewards();
                        sweep();
                        for (int n : new int[]{1, 3}) {
                            checkRespawnAndReturn(n);
                            checkBosses(n);
                        }
                        result.complete(null);
                    } catch (Throwable failure) {
                        result.completeExceptionally(failure);
                    }
                }
            }, new HeadlessApplicationConfiguration());
            result.get(90, TimeUnit.SECONDS);
            System.out.println("PASS party balance: solo, n=1 and n=3, reward quality, RNG isolation, artifact uniqueness,"
                    + " supply, puzzles, loot, respawn, re-entry, bundles and boss phases");
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void sweep() throws Exception {
        int[] exactQuotas = {2, 3, 1};
        Set<Class<?>> rewarded = new HashSet<>();
        Set<Class<?>> required = Set.of(SentryRoom.class, PoolRoom.class, TrapsRoom.class, TreasuryRoom.class,
                StorageRoom.class, ToxicGasRoom.class, SecretRoom.class);
        for (long seed = 1; seed <= SEEDS; seed++) {
            int depths = seed <= 4 ? 14 : 5;
            List<FloorLoot> vanilla = vanilla(seed, depths);
            try (Fixture one = new Fixture(seed, 1)) {
                compareOne(one, vanilla, seed);
            }
            try (Fixture three = new Fixture(seed, 3)) {
                int[] total = new int[SUPPLY.length];
                for (int depth = 1; depth <= depths; depth++) {
                    FloorLoot solo = vanilla.get(depth - 1);
                    FloorLoot coop = three.read(three.floor(depth, 0), () -> snapshot(3));
                    for (int i = 0; i < total.length; i++) {
                        int want = solo.supply[i] * 3;
                        check(coop.supply[i] == want, "seed " + seed + " floor " + depth + " " + SUPPLY[i].getSimpleName()
                                + ": expected " + want + ", got " + coop.supply[i] + "; trio supply " + coop.supplySources);
                        if (depth <= 5) total[i] += coop.supply[i];
                    }
                    check(solo.keys.equals(coop.keys), "seed " + seed + " floor " + depth + " cloned or lost an access key");
                    for (Map.Entry<String, Map<String, Integer>> entry : solo.prizes.entrySet()) {
                        Map<String, Integer> desired = new HashMap<>();
                        entry.getValue().forEach((type, count) -> desired.put(type, count * 3));
                        check(desired.equals(coop.prizes.get(entry.getKey())), "puzzle reward quantity or quality: " + entry.getKey()
                                + " seed " + seed + " floor " + depth + ", expected " + desired + ", got " + coop.prizes.get(entry.getKey()));
                        rewarded.add(solo.roomTypes.get(entry.getKey()));
                    }
                    check(solo.mobs.equals(coop.mobs), "initial hostile health: seed " + seed + " floor " + depth
                            + ", vanilla " + solo.mobs + ", normalized trio " + coop.mobs);
                    // Singles used to solve rooms can also lie in ordinary rooms. Look for the native
                    // 3+ random rolls at their original cells instead of counting every floor item.
                    if (depth == 1 && seed == 1) check(solo.groundSlots.entrySet().stream()
                            .filter(e -> coop.groundSlots.getOrDefault(e.getKey(), 0) == 3 * e.getValue()).count() >= 3,
                            "the first floor's ordinary loot rolls were not tripled");
                    if (depth == 1 && seed == 1) three.read(three.floor(depth, 0), () -> { checkLoot(3); return null; });
                }
                for (int i = 0; i < exactQuotas.length; i++) {
                    check(total[i] == 3 * exactQuotas[i], "wrong first-biome quota on seed " + seed + ": " + SUPPLY[i].getSimpleName());
                }
                // Intuition can also appear in a random runestone reward; the floor-by-floor comparison includes it.
                check(total[3] >= 3 && total[4] == 3, "missing guaranteed intuition stones or catalysts on seed " + seed);
                check(total[5] >= 12, "not enough guaranteed rations");
            }
        }
        check(rewarded.containsAll(required), "seed sweep did not cover required room types: " + rewarded);
        System.out.println("PASS " + SEEDS + " first-biome seeds: native quotas, n=1 identity, n=3 per-floor supply and room rewards");
    }

    private static List<FloorLoot> vanilla(long seed, int depths) throws Exception {
        check(!Authority.active(), "vanilla baseline is mounted");
        Game previous = Game.instance;
        var platform = Game.platform;
        new Game(null, platform); // Native scene queries require an instance, not a live scene or GL context.
        try {
            Dungeon.seed = seed;
            Dungeon.quickslot = new QuickSlot();
            GamesInProgress.selectedClass = HeroClass.WARRIOR;
            Dungeon.init();
            List<FloorLoot> result = new ArrayList<>();
            for (int depth = 1; depth <= depths; depth++) {
                Dungeon.depth = depth;
                Dungeon.level = Dungeon.newLevel();
                result.add(snapshot(1));
            }
            if (seed == 1) checkLoot(1);
            return result;
        } finally {
            Actor.clear();
            Dungeon.level = null;
            Dungeon.hero = null;
            Game.instance = previous;
            Game.platform = platform;
        }
    }

    private static void compareOne(Fixture one, List<FloorLoot> vanilla, long seed) throws Exception {
        for (int i = 0; i < vanilla.size(); i++) {
            FloorLoot expected = vanilla.get(i);
            FloorLoot actual = one.read(one.floor(i + 1, 0), () -> snapshot(1));
            check(Arrays.equals(expected.supply, actual.supply) && expected.keys.equals(actual.keys)
                    && expected.exactItems.equals(actual.exactItems),
                    "n=1 changed vanilla floor rewards: seed " + seed + " floor " + (i + 1));
            check(expected.mobs.equals(actual.mobs), "n=1 changed vanilla initial monsters: seed " + seed + " floor " + (i + 1));
        }
        if (seed == 1) one.read(one.floor(1, 0), () -> { checkLoot(1); return null; });
    }

    private static FloorLoot snapshot(int n) throws Exception {
        FloorLoot snapshot = new FloorLoot();
        Level level = Dungeon.level;
        List<Room> rooms = level instanceof RegularLevel ? ((RegularLevel) level).rooms() : List.of();
        for (Heap heap : level.heaps.valueList()) {
            if (heap.type == Heap.Type.FOR_SALE) continue; // Shop inventories are not floor supply.
            for (Item item : heap.items) snapshot.add(rooms, item, heap.pos);
        }
        for (Mob mob : level.mobs) {
            int scale = !(mob instanceof NPC) && (mob.alignment == Char.Alignment.ENEMY || mob instanceof Mimic || mob instanceof Pylon) ? n : 1;
            check(mob.HP % scale == 0 && mob.HT % scale == 0, "unscaled initial health for " + mob.getClass().getSimpleName());
            snapshot.mobs.add(mob.getClass().getSimpleName() + ":" + mob.HP / scale + ":" + mob.HT / scale);
            if (mob instanceof Mimic && ((Mimic) mob).items != null) {
                for (Item item : ((Mimic) mob).items) snapshot.add(rooms, item, mob.pos);
            }
        }
        Collections.sort(snapshot.mobs);
        // The native fire caches one allocation until it is triggered; its payout is tested independently.
        SacrificialFire fire = (SacrificialFire) level.blobs.get(SacrificialFire.class);
        if (fire != null) {
            Item reserve = (Item) field(SacrificialFire.class, "prize").get(fire);
            if (reserve != null) snapshot.supply(reserve, n);
        }
        return snapshot;
    }

    private static final class FloorLoot {
        final int[] supply = new int[SUPPLY.length];
        final Map<Class<?>, Integer> keys = new HashMap<>();
        final Map<String, Map<String, Integer>> prizes = new HashMap<>();
        final Map<String, Class<?>> roomTypes = new HashMap<>();
        final List<String> mobs = new ArrayList<>();
        final Map<String, Integer> exactItems = new HashMap<>();
        final Map<String, Integer> groundSlots = new HashMap<>();
        final List<String> supplySources = new ArrayList<>();

        void supply(Item item, int factor) {
            for (int i = 0; i < SUPPLY.length; i++) if (SUPPLY[i].isInstance(item)) supply[i] += item.quantity() * factor;
        }

        void add(List<Room> rooms, Item item, int cell) {
            supply(item, 1);
            if (Arrays.stream(SUPPLY).anyMatch(type -> type.isInstance(item))) {
                String room = Dungeon.level instanceof RegularLevel ? ((RegularLevel) Dungeon.level).room(cell).getClass().getSimpleName() : "boss";
                supplySources.add(item.getClass().getSimpleName() + " x" + item.quantity() + " in " + room);
            }
            if (item instanceof Key) keys.merge(item.getClass(), item.quantity(), Integer::sum);
            exactItems.merge(rewardSignature(item) + "@" + cell, item.quantity(), Integer::sum);
            if ((item.unique && !(item instanceof Artifact)) || item instanceof Key || item instanceof Guidebook
                    || item instanceof DocumentPage || item instanceof Honeypot.ShatteredPot) return;
            for (Room room : rooms) {
                if (!(room instanceof SpecialRoom) || room instanceof ShopRoom || !room.inside(Dungeon.level.cellToPoint(cell))) continue;
                if (!(room instanceof SentryRoom || room instanceof PoolRoom || room instanceof TrapsRoom || room instanceof TreasuryRoom
                        || room instanceof StorageRoom || room instanceof ToxicGasRoom || room instanceof SecretRoom)) return;
                String id = room.getClass().getSimpleName() + "@" + room.left + "," + room.top;
                prizes.computeIfAbsent(id, ignored -> new HashMap<>()).merge(quality(item), item.quantity(), Integer::sum);
                roomTypes.put(id, room instanceof SecretRoom ? SecretRoom.class : room.getClass());
                return;
            }
            if (Arrays.stream(SUPPLY).noneMatch(type -> type.isInstance(item))) {
                groundSlots.merge(quality(item) + "@" + cell, item.quantity(), Integer::sum);
            }
        }
    }

    private static String quality(Item item) {
        Object affix = rewardAffix(item);
        boolean cursedAffix = affix instanceof Weapon.Enchantment ? ((Weapon.Enchantment) affix).curse()
                : affix instanceof Armor.Glyph && ((Armor.Glyph) affix).curse();
        String grade = affix == null ? "plain" : cursedAffix ? "curse" : "beneficial";
        String category;
        if (item instanceof MeleeWeapon) category = "weapon:" + ((MeleeWeapon) item).tier;
        else if (item instanceof Armor) category = "armor:" + ((Armor) item).tier;
        else if (item instanceof Wand) category = "wand";
        else if (item instanceof Ring || item instanceof Artifact) category = "accessory";
        else category = item.getClass().getSimpleName();
        return category + ":" + item.trueLevel() + ":" + item.cursed + ":" + grade;
    }

    private static Object rewardAffix(Item item) {
        if (item instanceof Weapon) return ((Weapon) item).enchantment;
        return item instanceof Armor ? ((Armor) item).glyph : null;
    }

    private static String rewardSignature(Item item) {
        Object affix = rewardAffix(item);
        return item.getClass().getName() + ":" + quality(item) + ":" + (affix == null ? "" : affix.getClass().getName());
    }

    private static void checkIndependentRewards() throws Exception {
        check(rewardSequence(false).equals(rewardSequence(true)),
                "ambient RNG or a payout at another cell perturbed the reward substreams");
    }

    private static List<String> rewardSequence(boolean reverseNoise) throws Exception {
        try (Fixture fixture = new Fixture(0xC0FFEE, 3)) {
            LevelWorldContext floor = fixture.floor(1, 0);
            int cell = fixture.read(floor, () -> vacant(Dungeon.level));
            int other = fixture.read(floor, () -> vacant(Dungeon.level, cell));
            List<String> sequence = new ArrayList<>();
            Set<Class<?>> weapons = new HashSet<>();
            for (int batch = 0; batch < 8; batch++) {
                final int ordinal = batch;
                // Mount again each time: repeat rewards at this cell must not replay the first substream.
                fixture.read(floor, () -> {
                    Level level = Dungeon.level;
                    long seed = 1024L + ordinal;
                    Random.pushGenerator(seed);
                    long expectedFirst;
                    long expectedSecond;
                    try {
                        if (reverseNoise) Random.Long();
                        expectedFirst = Random.Long();
                        expectedSecond = Random.Long();
                    } finally { Random.popGenerator(); }
                    Random.pushGenerator(seed);
                    try {
                        if (reverseNoise) Random.Long();
                        String deck = generatorState(false);
                        if (reverseNoise) PartyBalance.dropReward(level, qualityWeapon(), other);
                        Item base = qualityWeapon();
                        Heap heap;
                        if (ordinal == 0) {
                            try (Authority.Scope balance = fixture.authority.generateFloorBalance()) {
                                heap = level.drop(PartyBalance.allot(base), cell);
                            }
                        } else {
                            heap = PartyBalance.dropReward(level, base, cell);
                        }
                        check(heap.items.size() == 3 * (ordinal + 1) && heap.peek() == base, "wrong weapon batch size/order");
                        expectQuality(base, heap.items.subList(0, 3));
                        for (Item reward : heap.items.subList(1, 3)) {
                            weapons.add(reward.getClass());
                            sequence.add(rewardSignature(reward));
                        }
                        if (!reverseNoise) PartyBalance.dropReward(level, qualityWeapon(), other);
                        check(Random.Long() == expectedFirst && Random.Long() == expectedSecond, "reward roll advanced the native RNG");
                        check(deck.equals(generatorState(false)), "reward roll changed a native item deck");
                    } finally { Random.popGenerator(); }
                    return null;
                });
            }
            check(weapons.size() > 1 && sequence.stream().distinct().count() > 2,
                    "same-tier weapon rewards did not vary across copy ordinals");
            fixture.read(floor, () -> {
                Level level = Dungeon.level;
                Item armor = new PlateArmor().inscribe(new Bulk()).level(2);
                armor.cursed = armor.cursedKnown = true;
                expectQuality(armor, PartyBalance.dropReward(level, armor, vacant(level)).items);
                Item wand = new WandOfMagicMissile().level(2).identify(false);
                expectQuality(wand, PartyBalance.dropReward(level, wand, vacant(level)).items);
                Item ring = new RingOfForce().level(1);
                expectQuality(ring, PartyBalance.dropReward(level, ring, vacant(level)).items);
                try (Authority.Scope balance = fixture.authority.generateFloorBalance()) {
                    Item stack = new PotionOfStrength().quantity(2);
                    Heap heap = level.drop(PartyBalance.allot(stack), vacant(level));
                    check(heap.items.size() == 1 && heap.peek() == stack && stack.quantity() == 6, "stack was rerolled or miscounted");
                    Item base = qualityWeapon();
                    Mimic mimic = Mimic.spawnAt(vacant(level), PartyBalance.allot(base));
                    check(mimic.items.size() == 4 && mimic.items.get(0) == base, "mimic lost its native bonus or party payout");
                    expectQuality(base, List.of(base, mimic.items.get(2), mimic.items.get(3)));
                }
                return null;
            });
            return sequence;
        }
    }

    private static Item qualityWeapon() {
        Item weapon = new BattleAxe().enchant(new Blooming()).level(3);
        weapon.levelKnown = weapon.cursedKnown = true;
        return weapon;
    }

    private static void expectQuality(Item base, List<Item> rewards) {
        check(rewards.size() == 3 && new HashSet<>(rewards).size() == 3, "expected three separate rewards for " + base);
        for (Item item : rewards) {
            check(quality(base).equals(quality(item)) && base.quantity() == item.quantity()
                            && base.cursedKnown == item.cursedKnown && base.levelKnown == item.levelKnown,
                    "reward quality differs: " + rewardSignature(base) + " vs " + rewardSignature(item));
            if (base instanceof Wand) {
                check(item instanceof Wand && ((Wand) item).curChargeKnown == ((Wand) base).curChargeKnown,
                        "wand roll lost charge knowledge");
            } else if (base instanceof Ring) {
                check(item instanceof Ring, "ring reward changed categories");
            }
        }
    }

    private static String generatorState(boolean ignoreArtifactAvailability) {
        Bundle deck = new Bundle();
        Generator.storeInBundle(deck);
        if (ignoreArtifactAvailability) deck.remove("artifact_probs");
        return deck.toString();
    }

    private static void checkArtifactRewards() throws Exception {
        try (Fixture fixture = new Fixture(0xA471FAC7L, 3)) {
            LevelWorldContext first = fixture.floor(1, 0);
            LevelWorldContext second = fixture.floor(2, 0);
            Artifact later = fixture.read(first, () -> {
                Artifact base = Generator.randomArtifact();
                Artifact deferred = Generator.randomArtifact();
                check(base != null && deferred != null && base.getClass() != deferred.getClass(), "fixture needs two native artifacts");
                Generator.Category artifacts = Generator.Category.ARTIFACT;
                Class<?> last = null;
                for (int i = 0; i < artifacts.probs.length; i++) {
                    if (artifacts.probs[i] > 0) last = artifacts.classes[i];
                }
                check(last != null, "fixture needs a supplemental artifact");
                for (Class<?> type : artifacts.classes) {
                    if (type != last) Generator.removeArtifact(type.asSubclass(Artifact.class));
                }
                String decks = generatorState(true);
                Random.pushGenerator(57L);
                long expected;
                try { expected = Random.Long(); } finally { Random.popGenerator(); }
                Random.pushGenerator(57L);
                try {
                    Heap heap = PartyBalance.dropReward(Dungeon.level, base, vacant(Dungeon.level));
                    expectQuality(base, heap.items);
                    check(heap.items.get(1).getClass() == last && heap.items.get(2) instanceof Ring,
                            "unused artifact was not awarded before the ring fallback");
                    check(Random.Long() == expected && decks.equals(generatorState(true)),
                            "artifact roll changed more than run-wide artifact availability");
                } finally { Random.popGenerator(); }
                return deferred;
            });
            fixture.read(second, () -> {
                Heap heap = PartyBalance.dropReward(Dungeon.level, later, vacant(Dungeon.level));
                expectQuality(later, heap.items);
                check(heap.items.get(1) instanceof Ring && heap.items.get(2) instanceof Ring && Generator.randomArtifact() == null,
                        "artifact reservation did not survive a floor switch or was invisible to vanilla");
                return null;
            });
        }
    }

    private static int vacant(Level level, int excluded) {
        for (int pos = 0; pos < level.length(); pos++) {
            if (pos != excluded && level.passable[pos] && !level.pit[pos]
                    && Actor.findChar(pos) == null && level.heaps.get(pos) == null) return pos;
        }
        throw new AssertionError("no cell for test fixture");
    }

    private static final class LootMob extends Mob {
        final float chance;
        int successes;
        LootMob(float chance) { this.chance = chance; maxLvl = 10; }
        @Override public float lootChance() { return chance; }
        @Override public Item createLoot() { successes++; return null; }
    }

    private static void checkLoot(int n) {
        Hero hero = Dungeon.hero;
        int level = hero.lvl;
        try {
            for (float chance : new float[]{0, .125f, .45f, 1f}) {
                LootMob mob = new LootMob(chance);
                int successes = 0;
                Random.pushGenerator(8128L);
                try {
                    for (int i = 0; i < 512; i++) if (Random.Float() < Math.min(1, chance * n)) successes++;
                } finally { Random.popGenerator(); }
                Random.pushGenerator(8128L);
                try {
                    for (int i = 0; i < 512; i++) mob.rollToDropLoot();
                } finally { Random.popGenerator(); }
                check(mob.successes == successes, "native loot roll: n=" + n + ", chance=" + chance
                        + ", expected " + successes + ", got " + mob.successes);
            }
            hero.lvl = 30;
            LootMob gated = new LootMob(1);
            gated.rollToDropLoot();
            check(gated.successes == 0, "party loot bypassed vanilla overlevel gate");
            int count = Dungeon.LimitedDrops.SWARM_HP.count;
            try {
                Dungeon.LimitedDrops.SWARM_HP.count = 5;
                check(new Swarm().lootChance() == 0, "native cap no longer blocks swarm consumable");
            } finally { Dungeon.LimitedDrops.SWARM_HP.count = count; }
        } finally { hero.lvl = level; }
    }

    private static void checkRespawnAndReturn(int n) throws Exception {
        try (Fixture fixture = new Fixture(17, n)) {
            LevelWorldContext first = fixture.floor(1, 0);
            Rat rat = fixture.read(first, () -> {
                Rat fresh = new Rat();
                int base = fresh.HT;
                fresh.pos = vacant(Dungeon.level);
                GameScene.add(fresh, 1000f);
                expectHealth(fresh, base, n);
                fresh.HP -= 2;
                Actor.remove(fresh);
                Actor.add(fresh);
                check(fresh.HT == base * n && fresh.HP == base * n - 2, "re-registration scaled an injured rat again");
                Bundle bundle = new Bundle();
                fresh.storeInBundle(bundle);
                Rat restored = new Rat();
                restored.restoreFromBundle(bundle);
                Actor.remove(fresh);
                Actor.add(restored);
                check(restored.HT == fresh.HT && restored.HP == fresh.HP, "bundle restore multiplied existing health");
                Actor.remove(restored);
                Actor.add(fresh);
                Actor.delayChar(fresh, 1000f);
                Shopkeeper observer = new Shopkeeper();
                Actor.add(observer);
                expectHealth(observer, new Shopkeeper().HT, 1);
                Actor.remove(observer);
                var guard = new SentryRoom.Sentry();
                Actor.add(guard);
                expectHealth(guard, new SentryRoom.Sentry().HT, 1);
                Actor.remove(guard);
                Rat ally = new Rat();
                ally.alignment = Char.Alignment.ALLY;
                Actor.add(ally);
                expectHealth(ally, base, 1);
                Actor.remove(ally);
                return fresh;
            });
            int hp = rat.HP, ht = rat.HT;
            fixture.travel(first, LevelTransition.Type.REGULAR_EXIT, Wire.Command.DESCEND);
            LevelWorldContext second = fixture.world.currentFloor(1);
            check(second.depth == 2, "probe could not descend: " + fixture.world.takeTransitionError(1));
            fixture.read(second, () -> {
                Set<Mob> residents = new HashSet<>(Dungeon.level.mobs);
                for (int attempt = 0; attempt < 50 && residents.equals(Dungeon.level.mobs); attempt++) Dungeon.level.spawnMob(0);
                Mob spawn = Dungeon.level.mobs.stream().filter(m -> !residents.contains(m)).findFirst().orElseThrow();
                check(((dev.spdmaker.bridge.PartyBalance.Health) spawn).partyHealthScale() == n, "native respawn bypassed health scale");
                check(Authority.partySize() == n && second.members.size() == 1, "split floor lost the initial party multiplier");
                return null;
            });
            fixture.travel(second, LevelTransition.Type.REGULAR_ENTRANCE, Wire.Command.ASCEND);
            check(fixture.world.currentFloor(1) == first, "did not return to the resident floor");
            fixture.read(first, () -> {
                fixture.world.refreshVision(first);
                check(Dungeon.level.mobs.contains(rat) && rat.HP == hp && rat.HT == ht, "floor re-entry scaled or replaced a resident");
                return null;
            });
        }
    }

    private static void checkBosses(int n) throws Exception {
        try (Fixture fixture = new Fixture(1, n)) {
            fixture.arena(5, () -> {
                Goo goo = mob(Goo.class);
                expectHealth(goo, 100, n);
                Dungeon.level.water[goo.pos] = true;
                goo.HP = goo.HT / 2;
                goo.act();
                check(goo.HP == 50 * n + n, "Goo did not heal proportionally in water");
            });
            fixture.arena(10, () -> {
                PrisonBossLevel prison = (PrisonBossLevel) Dungeon.level;
                prison.progress();
                Tengu tengu = mob(Tengu.class);
                expectHealth(tengu, 200, n);
                tengu.HP = tengu.HT / 2 + 1;
                tengu.damage(1, DAMAGE);
                check(prison.state() == PrisonBossLevel.State.FIGHT_PAUSE && tengu.HP == 100 * n,
                        "Tengu did not phase at half health");
                prison.progress();
                check(prison.state() == PrisonBossLevel.State.FIGHT_ARENA && mob(Tengu.class) == tengu
                        && tengu.HT == 200 * n && tengu.HP == 100 * n, "Tengu was scaled again in the arena");
            });
            fixture.arena(15, () -> {
                Dungeon.level.seal();
                DM300 boss = mob(DM300.class);
                expectHealth(boss, 300, n);
                for (Mob m : Dungeon.level.mobs) if (m instanceof Pylon) expectHealth(m, 50, n);
                boss.HP = boss.HT * 9 / 10;
                int plate = vacant(Dungeon.level);
                Dungeon.level.map[plate] = Terrain.INACTIVE_TRAP;
                boss.state = boss.HUNTING;
                boss.move(plate, false);
                check(boss.shielding() == 33 * n, "DM-300 damage-scaled energy shield was not proportional");
                boss.damage(boss.HT, DAMAGE);
                check(boss.HP == 200 * n && boss.isSupercharged(), "DM-300 did not clamp at the first pylon threshold");
                Pylon active = Dungeon.level.mobs.stream().filter(m -> m instanceof Pylon && m.alignment == Char.Alignment.ENEMY)
                        .map(Pylon.class::cast).findFirst().orElseThrow();
                active.die(DAMAGE);
                check(!boss.isSupercharged(), "DM-300 did not exit first pylon phase");
                boss.damage(boss.HT, DAMAGE);
                check(boss.HP == 100 * n && boss.isSupercharged(), "DM-300 did not clamp at second pylon threshold");
            });
            fixture.arena(20, () -> {
                Dungeon.level.seal();
                DwarfKing king = mob(DwarfKing.class);
                expectHealth(king, 300, n);
                king.damage(king.HT - 50 * n - 1, DAMAGE);
                check(king.HP == 50 * n + 1 && king.shielding() == 0, "Dwarf King phased too early");
                king.damage(1, DAMAGE);
                check(king.HP == 50 * n && king.shielding() == 300 * n && king.isInvulnerable(Object.class),
                        "Dwarf King did not enter the proportional shield phase");
                for (int i = 0; i < 12; i++) king.damage(king.HT / 12, new DwarfKing.KingDamager());
                check(king.HP == 50 * n && king.shielding() == 0 && !king.isInvulnerable(Object.class),
                        "Dwarf King did not enter the last phase");
            });
            fixture.arena(25, () -> {
                Dungeon.level.seal();
                YogDzewa yog = mob(YogDzewa.class);
                expectHealth(yog, 1000, n);
                yog.notice();
                for (int threshold : new int[]{700, 400, 100}) {
                    yog.damage(yog.HP - threshold * n - 1, DAMAGE);
                    check(yog.HP == threshold * n + 1 && !yog.isInvulnerable(Object.class), "Yog phased too early");
                    yog.damage(1, DAMAGE);
                    YogFist fist = mob(YogFist.class);
                    check(yog.HP == threshold * n && yog.isInvulnerable(Object.class), "Yog did not enter a proportional fist phase");
                    int base = ((Mob) fist.getClass().getDeclaredConstructor().newInstance()).HT;
                    expectHealth(fist, base, n);
                    yog.damage(99, DAMAGE);
                    check(yog.HP == threshold * n, "Yog took damage while a fist was alive");
                    fist.die(DAMAGE);
                    check(!yog.isInvulnerable(Object.class), "Yog remained invulnerable after fist defeat");
                }
            });
            fixture.arena(4, () -> {
                for (Mob boss : List.of(new GnollGeomancer(), new CrystalGuardian(), new VaultBossElemental())) {
                    int base = boss.HT;
                    boss.pos = vacant(Dungeon.level);
                    GameScene.add(boss);
                    expectHealth(boss, base, n);
                    if (boss instanceof CrystalGuardian) {
                        CrystalGuardian guardian = (CrystalGuardian) boss;
                        guardian.damage(guardian.HT, DAMAGE);
                        check(guardian.recovering() && guardian.HP == 1, "mining guardian did not enter recovery");
                        ((Authority.ActorAccess) guardian).authorityAct();
                        check(guardian.HP == 1 + 5 * n, "mining guardian did not recover proportionally");
                    }
                }
                int cell = vacant(Dungeon.level);
                SacrificialFire fire = Blob.seed(cell, 1, SacrificialFire.class);
                Item prize = new BattleAxe();
                fire.setPrize(prize);
                Rat victim = new Rat();
                victim.pos = cell;
                fire.sacrifice(victim);
                Heap reward = Dungeon.level.heaps.get(cell);
                check(reward != null && reward.peek() == prize && reward.items.size() == n
                        && reward.items.stream().allMatch(i -> quality(i).equals(quality(prize)))
                        && new HashSet<>(reward.items).size() == n, "scripted prize was not paid out once per seat");
            });
        }
    }

    private static int vacant(Level level) {
        return vacant(level, -1);
    }

    private static <T extends Mob> T mob(Class<T> type) {
        return Dungeon.level.mobs.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    private static void expectHealth(Mob mob, int base, int n) {
        check(mob.HP == base * n && mob.HT == base * n, mob.getClass().getSimpleName()
                + ": expected " + base * n + " HP/HT, got " + mob.HP + "/" + mob.HT);
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Method method(Class<?> owner, String name, Class<?>... parameters) throws Exception {
        Method method = owner.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private static final class Fixture implements AutoCloseable {
        final DungeonWorld world;
        final Authority authority;
        final DungeonWorld.Player player;

        Fixture(long seed, int n) throws Exception {
            List<DungeonWorld.Seat> seats = new ArrayList<>();
            for (int i = 1; i <= n; i++) seats.add(new DungeonWorld.Seat(i, "Seat " + i, HeroClass.WARRIOR.ordinal()));
            world = new DungeonWorld(seats, seed, Wire.Mode.SPLIT);
            authority = (Authority) field(DungeonWorld.class, "authority").get(world);
            player = world.currentFloor(1).members.get(0);
        }

        LevelWorldContext floor(int depth, int branch) throws Exception {
            try (Authority.Scope entered = authority.enter()) {
                LevelWorldContext floor = (LevelWorldContext) method(DungeonWorld.class, "floor", int.class, int.class).invoke(world, depth, branch);
                method(DungeonWorld.class, "generateFloor", LevelWorldContext.class, DungeonWorld.Player.class).invoke(world, floor, player);
                return floor;
            }
        }

        <T> T read(LevelWorldContext floor, Read<T> inspect) throws Exception {
            try (Authority.Scope entered = authority.enter();
                 Authority.Scope mounted = floor.mount(authority, (Authority.ActorAccess) player.hero, true);
                 Authority.Scope routed = authority.route(player)) {
                return inspect.run();
            }
        }

        void arena(int depth, Scenario check) throws Exception {
            LevelWorldContext floor = floor(depth, 0);
            read(floor, () -> {
                int before = player.hero.pos;
                player.hero.pos = Dungeon.level.entrance();
                player.hero.HP = player.hero.HT = 1000;
                try {
                    check.run();
                } finally {
                    player.hero.pos = before;
                }
                return null;
            });
        }

        void travel(LevelWorldContext floor, LevelTransition.Type type, Wire.Command command) throws Exception {
            int cell = read(floor, () -> {
                LevelTransition stairs = Dungeon.level.getTransition(type);
                player.hero.pos = stairs.cell();
                world.refreshVision(floor);
                return player.hero.pos;
            });
            Wire.Action action = new Wire.Action(1, floor.depth, floor.branch, Wire.Command.NATIVE_CELL, cell);
            String error = world.validate(1, action);
            check(error == null, command + " rejected before resolving: " + error);
            world.resolve(floor, Map.of(1, action), world.combat(floor));
            error = world.takeActionError(1);
            check(error == null, command + " rejected after resolving: " + error);
            world.finishTransitions();
        }

        @Override public void close() { world.close(); }
    }

    private interface Read<T> { T run() throws Exception; }
    private interface Scenario { void run() throws Exception; }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
