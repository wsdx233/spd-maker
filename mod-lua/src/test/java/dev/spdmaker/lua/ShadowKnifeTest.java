package dev.spdmaker.lua;

import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Files;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Blindness;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.noosa.Game;
import com.watabou.utils.Bundle;
import com.watabou.utils.FileUtils;
import com.watabou.utils.Random;
import com.watabou.utils.SparseArray;
import dev.spdmaker.api.runtime.DebugConfig;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.StartingInventory;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.Assert.*;

public final class ShadowKnifeTest {
    private static final String ACTION = "SHADOW_SHOT";
    private static final String ITEM_ID = "shadow_knife:knife";
    private static final Path EXAMPLES = Path.of(System.getProperty("spd.testExamples", "../example-mods"));

    @Rule public final TemporaryFolder files = new TemporaryFolder();

    /** Capture the real Lua cell listener without creating a libGDX scene or spawning the actor thread. */
    public static CellSelector.Listener selector;

    @Test public void usesVanillaInventoryUpgradeAndCombatThenReloadsTheSameItem() throws Exception {
        Path mods = files.newFolder("mods").getCanonicalFile().toPath();
        Path mod = mods.resolve("shadow-knife");
        ImmediateRender render = new ImmediateRender();
        boolean reflection = LuaMods.reflectionEnabled(), development = LuaMods.development();
        QuickSlot oldSlots = Dungeon.quickslot;
        int oldSneaks = Statistics.sneakAttacks, oldThrows = Statistics.thrownAttacks, oldUpgrades = Statistics.upgradesUsed;
        HashSet<Class> oldDiscovered = Statistics.itemTypesDiscovered;
        String gameVersion = Game.version;
        com.badlogic.gdx.Files gameFiles = Gdx.files;
        FileType fileType = (FileType) defaultFileProperty("defaultFileType");
        String filePath = (String) defaultFileProperty("defaultPath");
        String customSeed = Dungeon.customSeedText;
        String charType = "L" + Char.class.getName().replace('.', '/') + ";";
        String heroType = "L" + Hero.class.getName().replace('.', '/') + ";";
        int surprise = LuaUniversalHooks.methodId(Mob.class.getName(), "surprisedBy", "(" + charType + "Z)Z");
        int upgrade = LuaUniversalHooks.methodId(Item.class.getName(), "isUpgradable", null);
        ScriptRuntime.Program headless = null;
        try {
            LuaMods.setReflection(DebugConfig.from(null, false).reflection);
            headless = LuaBytecodeTest.compile("headless_knife", String.join("\n",
                    "local fixture = spd.java.import('" + getClass().getName() + "')",
                    "spd.hook_method('" + GameScene.class.getName() + "', 'selectCell', {before=function(_, ctx, sel)",
                    "    fixture.selector = sel; ctx:cancel() end})",
                    // Skip only the scroll's particle emission, not upgradeItem or its selector.
                    "spd.hook_method('" + ScrollOfUpgrade.class.getName() + "', 'upgrade', '(" + heroType + ")V',",
                    "    {before=function(_, ctx) ctx:cancel() end})"));
            LuaMods.load(mods.toFile(), false, false, id -> false, Map.of("spd_lua", "1.0.0"), List.of(), Map.of());
            LuaTestRegistry.freeze();
            LuaMods.connect(render);
            Files.createDirectory(mod);
            Path source = mod.resolve("main.lua");
            Path manifest = mod.resolve("spd.mod.json");
            Files.copy(EXAMPLES.resolve("shadow-knife/main.lua"), source);
            Files.copy(EXAMPLES.resolve("shadow-knife/spd.mod.json"), manifest);
            assertTrue(LuaMods.rescan(mods.toFile(), id -> false));
            assertTrue(LuaUniversalHooks.ACTIVE[surprise]);
            try (LuaMods.ClientRoom room = LuaMods.beginClientRoom()) {
                assertEquals(java.util.Set.of("shadow_knife"), room.requiredMods().keySet());
                assertFalse("matching freezes active revisions", LuaMods.reload("shadow_knife"));
            }
            headless.publish();
            render.idle = false;

            Game.version = "4.0.3"; // Document's catalog defaults are selected at class initialization.
            // ItemSpriteSheet.Icons decodes a PNG, but does not need an OpenGL context.
            GdxNativesLoader.load();
            Gdx.files = new Lwjgl3Files();
            FileUtils.setDefaultFileProperties(FileType.Absolute, files.newFolder("game-saves").getPath() + '/');
            Dungeon.customSeedText = "headless-fixture"; // No unlock dialogs while verifying the upgrade.
            Badges.loadGlobal();
            Statistics.sneakAttacks = Statistics.thrownAttacks = Statistics.upgradesUsed = 0;
            Statistics.itemTypesDiscovered = new HashSet<>();
            Dungeon.quickslot = new QuickSlot();
            Hero hero = enterFloor();
            Rat target = new SeenRat();
            target.pos = 10;
            target.HP = target.HT = 80;
            Dungeon.level.mobs.add(target);
            Actor.add(target);
            assertFalse(target.surprisedBy(hero));

            StartingInventory.grantTo(hero);
            Item knife = Dungeon.quickslot.getItem(0);
            assertNotNull(knife);
            assertEquals(ITEM_ID, ContentBundles.id(knife));
            assertSame(knife, hero.belongings.backpack.items.get(0));
            assertEquals(ItemSpriteSheet.THROWING_KNIFE, knife.image());
            assertEquals("2 charges", knife.status());
            assertEquals(List.of("DROP", "THROW", ACTION), knife.actions(hero));
            assertEquals(ACTION, knife.defaultAction());

            ScrollOfUpgrade scroll = new ScrollOfUpgrade();
            scroll.setCurrent(hero);
            assertTrue(scroll.getSelector(true).itemSelectable(knife));
            assertSame(knife, scroll.upgradeItem(knife));
            assertEquals(1, knife.level());
            assertEquals(1, Statistics.upgradesUsed);
            assertEquals("3 charges", knife.status());

            knife.execute(hero, ACTION);
            assertNotNull(selector);
            assertEquals("Choose a target for Shadow Knife", selector.prompt());
            selector.onSelect(null);
            assertEquals("3 charges", knife.status());
            fire(knife, hero, target, false);
            assertEquals("2 charges", knife.status());
            assertEquals(0, Statistics.sneakAttacks);
            assertNull(target.buff(Blindness.class));

            int before = target.HP, throwsBefore = Statistics.thrownAttacks;
            fire(knife, hero, target, true);
            assertEquals("1 charges", knife.status());
            assertEquals(1, Statistics.sneakAttacks);
            assertEquals("vanilla defenseProc saw an injected missile", throwsBefore + 1, Statistics.thrownAttacks);
            assertTrue(target.HP < before);
            assertNotNull(target.buff(Blindness.class));
            assertFalse("chance is scoped to this attack", target.surprisedBy(hero));
            assertNull(hero.belongings.attackingWeapon());
            assertSame(knife, Dungeon.quickslot.getItem(0));
            assertEquals(1, hero.belongings.backpack.items.size());
            assertEquals(0, Dungeon.level.heaps.size);

            Bundle bundle = new Bundle();
            bundle.put("item", knife);
            Item saved = (Item) LuaBytecodeTest.roundTrip(bundle).get("item");
            assertEquals(1, saved.level());
            assertEquals("1 charges", saved.status());

            // Same named class and registry, entirely different method body and hook target.
            Files.writeString(source, String.join("\n",
                    "local knife = spd.class('knife', 'Item', {status=function(self)",
                    "    return 'spent: ' .. spd.class_state(self):get('spent') end})",
                    "spd.grant(knife.id, {quickslot=0, identified=true})",
                    "spd.hook_method('" + Item.class.getName() + "', 'isUpgradable', {after=function() return false end})"));
            assertTrue("must apply in-game, not wait for the title", LuaMods.reload("shadow_knife"));
            assertFalse(LuaUniversalHooks.ACTIVE[surprise]);
            assertTrue(LuaUniversalHooks.ACTIVE[upgrade]);
            assertEquals("spent: 2", knife.status());
            assertEquals("spent: 2", saved.status());
            assertFalse(saved.isUpgradable());
            assertSame(knife, Dungeon.quickslot.getItem(0));
            assertNull("listener from a retired revision is inert", selector.prompt());

            render.idle = true;
            Files.delete(manifest);
            assertTrue(LuaMods.rescan(mods.toFile(), id -> false));
            assertFalse(LuaUniversalHooks.ACTIVE[upgrade]);
            assertTrue(knife.isUpgradable());
            assertNull(knife.status());
            assertNull(ContentBundles.newItem(ITEM_ID));
        } finally {
            if (headless != null) headless.retire();
            selector = null;
            Actor.clear();
            Dungeon.hero = null;
            Dungeon.level = null;
            Dungeon.depth = Dungeon.branch = 0;
            Dungeon.quickslot = oldSlots;
            Statistics.sneakAttacks = oldSneaks;
            Statistics.thrownAttacks = oldThrows;
            Statistics.upgradesUsed = oldUpgrades;
            Statistics.itemTypesDiscovered = oldDiscovered;
            Game.version = gameVersion;
            Dungeon.customSeedText = customSeed;
            FileUtils.setDefaultFileProperties(fileType, filePath);
            Gdx.files = gameFiles;
            LuaMods.setReflection(reflection);
            LuaMods.setDevelopment(development);
            render.idle = true;
            Files.deleteIfExists(mod.resolve("spd.mod.json"));
            if (LuaMods.activeCount() != 0) LuaMods.rescan(mods.toFile(), id -> false);
        }
    }

    @Test public void existingLuaExamplesStillValidateOnBothPlatforms() throws Exception {
        List<Path> manifests;
        try (Stream<Path> paths = Files.find(EXAMPLES, 4, (path, attrs) ->
                attrs.isRegularFile() && path.getFileName().toString().equals("spd.mod.json"))) {
            manifests = paths.sorted().collect(Collectors.toList());
        }
        for (Path manifest : manifests) {
            for (String platform : List.of("pc", "android")) {
                LuaPack pack = LuaPack.directory(manifest.getParent().toFile(), platform);
                if (pack.manifest == null || pack.manifest.id.equals("shadow_knife")) continue;
                ScriptRuntime.Program program = ScriptRuntime.compile(pack);
                try { pack.validate(program.requiredResources()); }
                finally { program.retire(); }
            }
        }
    }

    private static Object defaultFileProperty(String name) throws ReflectiveOperationException {
        Field field = FileUtils.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static void fire(Item knife, Hero hero, Rat target, boolean surprise) {
        knife.execute(hero, ACTION);
        assertNotNull(selector);
        Random.pushGenerator(seed(surprise));
        try { selector.onSelect(target.pos); }
        finally { Random.popGenerator(); }
    }

    private static long seed(boolean surprise) {
        for (long seed = 0; seed < 64; seed++) {
            Random.pushGenerator(seed);
            try { if ((Random.Int(4) == 0) == surprise) return seed; }
            finally { Random.popGenerator(); }
        }
        throw new AssertionError("No seed for the required shot branch");
    }

    private static Hero enterFloor() {
        Actor.clear();
        Dungeon.depth = 1;
        Dungeon.branch = 0;
        Dungeon.hero = new Hero();
        Dungeon.hero.HP = Dungeon.hero.HT = 20;
        Dungeon.hero.pos = 8;
        Dungeon.level = new TestLevel();
        Dungeon.level.blobs = new HashMap<>();
        Dungeon.level.mobs = new HashSet<>();
        Dungeon.level.traps = new SparseArray<>();
        Dungeon.level.heaps = new SparseArray<>();
        Dungeon.level.setSize(7, 5);
        for (int y = 1; y < 4; y++) for (int x = 1; x < 6; x++) Dungeon.level.map[y * 7 + x] = Terrain.EMPTY;
        Dungeon.level.buildFlagMaps();
        Actor.add(Dungeon.hero);
        return Dungeon.hero;
    }

    private static final class SeenRat extends Rat {
        SeenRat() { enemySeen = true; }
    }

    private static final class TestLevel extends Level {
        @Override protected boolean build() { return true; }
        @Override protected void createMobs() { }
        @Override protected void createItems() { }
    }

    private static final class ImmediateRender implements LuaMods.RenderThread {
        boolean idle = true;
        @Override public void post(Runnable task) { task.run(); }
        @Override public void validatePng(byte[] png) throws IOException { throw new IOException("unexpected PNG in test mod"); }
        @Override public void assetsChanged(boolean textures, boolean audio) { }
        @Override public boolean idleMenu() { return idle; }
    }
}
