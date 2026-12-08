package dev.spdmaker.smoke;

import com.badlogic.gdx.Gdx;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.HealingDart;
import com.shatteredpixel.shatteredpixeldungeon.messages.Languages;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.gltextures.SmartTexture;
import com.watabou.noosa.BitmapText;
import com.watabou.noosa.Game;
import com.watabou.utils.Bundle;
import com.watabou.utils.FileUtils;
import dev.spdmaker.api.Vfs;
import dev.spdmaker.bridge.AssetTextures;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.ModDataComponent;
import dev.spdmaker.bridge.RegisteredWeapon;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Acceptance-only mod; never installed by the PC distribution. */
@Mixin(value = TitleScene.class, remap = false)
abstract class TitleProbe {
    @Unique private static boolean spdSmoke$started;

    @Inject(method = "create()V", at = @At("TAIL"))
    private void spdSmoke$check(CallbackInfo ci) throws Exception {
        // GLFW resize can recreate TitleScene before the render-thread refresh completes.
        if (spdSmoke$started) return;
        spdSmoke$started = true;

        boolean demo = Boolean.getBoolean("spd.smoke.demo");
        Path instance = Path.of(System.getProperty("spd.gamedir"));
        Field label = TitleScene.class.getDeclaredField("version");
        if (Modifier.isPublic(label.getModifiers()) != demo) throw new AssertionError("Access Widener not isolated");
        if (!demo) label.setAccessible(true);
        String text = ((BitmapText) label.get(this)).text();
        if (!("v4.0.3" + (demo ? " [spd_demo]" : "")).equals(text) || !"4.0.3".equals(Game.version)) {
            throw new AssertionError("Unexpected version label: " + text + " / " + Game.version);
        }
        Hero hero = new Hero();
        if (hero.STR() != hero.STR + (demo ? 1 : 0)) throw new AssertionError("Unexpected effective strength: " + hero.STR());

        String name = instance.getFileName().toString();
        SPDSettings.put("spd_smoke_instance", name);
        Gdx.app.getPreferences("probe.xml").putString("instance", name).flush();
        Bundle save = new Bundle();
        save.put("instance", name);
        FileUtils.bundleToFile("game1/probe.dat", save);
        if (!name.equals(FileUtils.bundleFromFile("game1/probe.dat").getString("instance"))) throw new AssertionError("Save round-trip failed");
        if (!Files.isSameFile(instance.resolve("saves/game1/probe.dat"), FileUtils.getFileHandle("game1/probe.dat").file().toPath())) {
            throw new AssertionError("Save escaped instance");
        }
        if (Boolean.getBoolean("spd.smoke.weapon")) spdSmoke$checkWeapon();
        if (demo) spdSmoke$checkExamples();
        Runnable done = () -> {
            System.out.println("SPD smoke passed: " + name + ", " + text + ", STR=" + hero.STR());
            String content = System.getProperty("spd.smoke.content", "");
            if (content.isEmpty()) {
                Gdx.app.exit();
            } else {
                GamesInProgress.curSlot = 1;
                GamesInProgress.selectedClass = HeroClass.MAGE;
                Dungeon.hero = null;
                Dungeon.level = null;
                InterlevelScene.mode = content.equals("start")
                        ? InterlevelScene.Mode.DESCEND : InterlevelScene.Mode.CONTINUE;
                ShatteredPixelDungeon.switchScene(InterlevelScene.class);
            }
        };
        Path revision = instance.resolve("api-demo-revision.jar");
        if (Files.isRegularFile(revision)) spdSmoke$checkRefresh(revision, instance.resolve("mods/api-demo.jar"), done);
        else done.run();
    }

    @Unique
    private void spdSmoke$checkExamples() {
        HeroClass custom = HeroArchetypes.roomClass(6);
        if (custom == null) throw new AssertionError("Legacy hero archetype not registered");
        GamesInProgress.selectedClass = custom;
        GamesInProgress.curSlot = 1;
        Dungeon.init();
        Hero hero = Dungeon.hero;
        if (ModDataComponent.dungeon().getInt("m1_smoke:seen", 0) != 7) {
            throw new AssertionError("Lua dungeon_ready priority or mod data failed");
        }
        Rat victim = new Rat();
        int hp = victim.HP;
        victim.damage(2, hero);
        if (victim.HP != hp || ModDataComponent.dungeon().getBool("m1_smoke:damage_propagated", false)) {
            throw new AssertionError("Lua damage cancellation did not stop the damage and subsequent listener");
        }
        Item granted = Dungeon.quickslot.getItem(3);
        if (!(granted instanceof HealingDart) || granted.quantity() != 2 || !hero.belongings.contains(granted)) {
            throw new AssertionError("Lua qualified item grant or its options failed");
        }
        if (!(hero.belongings.weapon instanceof RegisteredWeapon)
                || !"hero_demo:wayfarer_spear".equals(((RegisteredWeapon) hero.belongings.weapon).contentId())) {
            throw new AssertionError("Legacy hero starter kit not equipped");
        }
        for (Item item : hero.belongings.backpack) {
            if (item instanceof RegisteredWeapon && "lua_demo:spark_blade".equals(((RegisteredWeapon) item).contentId())) {
                RegisteredWeapon spark = (RegisteredWeapon) item;
                Rat rat = new Rat();
                if (spark.proc(hero, rat, 10) != 12 || spark.state().getInt("hits", 0) != 1) {
                    throw new AssertionError("Legacy Lua callback not invoked");
                }
                System.out.println("SPD legacy hero and Lua examples passed");
                return;
            }
        }
        throw new AssertionError("Legacy Lua grant missing");
    }

    private void spdSmoke$checkWeapon() throws Exception {
        String id = "lantern_demo:lantern_blade";
        boolean installed = Boolean.getBoolean("spd.smoke.demo");
        String path = "game1/weapon.dat";
        if (!FileUtils.fileExists(path)) {
            GamesInProgress.selectedClass = HeroClass.WARRIOR;
            GamesInProgress.curSlot = 1;
            Dungeon.init();
            RegisteredWeapon blade = null;
            for (Item item : Dungeon.hero.belongings.backpack) {
                if (item instanceof RegisteredWeapon && id.equals(((RegisteredWeapon) item).contentId())) {
                    blade = (RegisteredWeapon) item;
                    break;
                }
            }
            if (blade == null) throw new AssertionError("Hero start did not grant the mod weapon");
            blade.level(3);
            blade.cursed = true;
            for (int i = 0; i < 64; i++) blade.state().putInt("mark" + i, i);
            Bundle save = new Bundle();
            save.put("weapon", blade);
            save.getBundle("weapon").put("future_spec_field", "retain me");
            FileUtils.bundleToFile(path, save);
        }
        Bundle saved = FileUtils.bundleFromFile(path);
        if (!"retain me".equals(saved.getBundle("weapon").getString("future_spec_field"))) {
            throw new AssertionError("Unknown mod field was not retained");
        }
        RegisteredWeapon blade = (RegisteredWeapon) saved.get("weapon");
        if (!id.equals(blade.contentId()) || blade.level() != 3 || !blade.cursed) throw new AssertionError("Weapon state lost");
        if (blade.state().keys().size() != 64 || blade.state().getInt("mark63", -1) != 63) {
            throw new AssertionError("Registered instance state lost");
        }
        if (installed) {
            Messages.setup(Languages.ENGLISH);
            if (!"lantern blade".equals(blade.name()) || blade.tier != 2) throw new AssertionError("Weapon binding lost");
            Messages.setup(Languages.CHI_SMPL);
            if (!"提灯刃".equals(blade.name())) throw new AssertionError("Translation did not load");
            Messages.setup(Languages.ENGLISH);
            ItemSprite sprite = new ItemSprite(blade);
            SmartTexture mod = sprite.texture;
            if (sprite.width() != 16 || sprite.height() != 16 || mod.bitmap == null
                    || mod.bitmap.getPixel(14, 2) != 0xbeffd0ff) throw new AssertionError("Mod texture not loaded");
            sprite.frame(ItemSpriteSheet.SOMETHING);
            if (sprite.texture == mod) throw new AssertionError("Reused sprite retained mod texture");
            sprite.frame(blade.image());
            if (sprite.texture != mod) throw new AssertionError("Reused sprite did not restore mod texture");
        } else {
            if (blade.image() != ItemSpriteSheet.SOMETHING || blade.doEquip(new Hero()) || !id.equals(blade.name())) {
                throw new AssertionError("Missing mod placeholder not safe");
            }
            Bundle save = new Bundle();
            save.put("weapon", blade);
            FileUtils.bundleToFile(path, save);
        }
        System.out.println("SPD weapon round-trip passed: " + (installed ? blade.name() : "missing mod"));
    }

    private void spdSmoke$checkRefresh(Path revision, Path archive, Runnable done) throws Exception {
        RegisteredWeapon blade = new RegisteredWeapon("lantern_demo:lantern_blade");
        ItemSprite sprite = new ItemSprite(blade);
        SmartTexture texture = sprite.texture;
        texture.bind();
        int glId = texture.id;
        Files.move(revision, archive, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        Vfs.refreshProperties();
        if (!"refreshed blade".equals(blade.name())) throw new AssertionError("Live translation not updated");

        AssetTextures.refresh();
        Gdx.app.postRunnable(() -> {
            if (sprite.texture != texture || sprite.texture.id != glId || sprite.width() != 16 || sprite.height() != 16
                    || texture.bitmap.getPixel(14, 2) != 0xb15e46ff) {
                throw new AssertionError("An existing sprite did not pick up the revised pixels in place");
            }
            System.out.println("SPD live sprite and text refresh passed");
            done.run();
        });
    }
}
