package dev.spdmaker.smoke;

import com.badlogic.gdx.Gdx;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.messages.Languages;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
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
        if (!("v4.0.2" + (demo ? " [spd_demo]" : "")).equals(text) || !"4.0.2".equals(Game.version)) {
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
        Runnable done = () -> {
            System.out.println("SPD smoke passed: " + name + ", " + text + ", STR=" + hero.STR());
            Gdx.app.exit();
        };
        Path revision = instance.resolve("api-demo-revision.jar");
        if (Files.isRegularFile(revision)) spdSmoke$checkRefresh(revision, instance.resolve("mods/api-demo.jar"), done);
        else done.run();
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
            Bundle save = new Bundle();
            save.put("weapon", blade);
            FileUtils.bundleToFile(path, save);
        }
        RegisteredWeapon blade = (RegisteredWeapon) FileUtils.bundleFromFile(path).get("weapon");
        if (!id.equals(blade.contentId()) || blade.level() != 3 || !blade.cursed) throw new AssertionError("Weapon state lost");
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
