package dev.spdmaker.instance.mixin;

import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.desktop.DesktopLauncher;
import com.watabou.utils.FileUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.nio.file.Path;

@Mixin(value = DesktopLauncher.class, remap = false)
abstract class DesktopLauncherMixin {
    @Unique
    private static final Path spdInstance$root = Path.of(System.getProperty("spd.gamedir"))
            .toAbsolutePath().normalize();

    @Unique
    private static final String spdInstance$config = spdInstance$root.resolve("config") + "/";

    @Redirect(method = "main([Ljava/lang/String;)V", remap = false, require = 1, allow = 1,
            at = @At(value = "INVOKE", target = "Lcom/badlogic/gdx/backends/lwjgl3/Lwjgl3ApplicationConfiguration;setPreferencesConfig(Ljava/lang/String;Lcom/badlogic/gdx/Files$FileType;)V"))
    private static void spdInstance$configurePreferences(Lwjgl3ApplicationConfiguration config,
                                                        String vanillaPath, FileType vanillaType) {
        config.setPreferencesConfig(spdInstance$config, FileType.Absolute);
    }

    // SPDSettings is loaded before the Lwjgl application exists; it constructs its own handle.
    @Redirect(method = "main([Ljava/lang/String;)V", remap = false, require = 1, allow = 1,
            at = @At(value = "NEW", target = "(Ljava/lang/String;Lcom/badlogic/gdx/Files$FileType;)Lcom/badlogic/gdx/backends/lwjgl3/Lwjgl3FileHandle;"))
    private static Lwjgl3FileHandle spdInstance$settingsHandle(String vanillaPath, FileType vanillaType) {
        return new Lwjgl3FileHandle(spdInstance$config + SPDSettings.DEFAULT_PREFS_FILE, FileType.Absolute);
    }

    @Redirect(method = "main([Ljava/lang/String;)V", remap = false, require = 1, allow = 1,
            at = @At(value = "INVOKE", target = "Lcom/watabou/utils/FileUtils;setDefaultFileProperties(Lcom/badlogic/gdx/Files$FileType;Ljava/lang/String;)V"))
    private static void spdInstance$configureSaves(FileType vanillaType, String vanillaPath) {
        // FileUtils concatenates the filename directly onto this prefix.
        FileUtils.setDefaultFileProperties(FileType.Absolute, spdInstance$root.resolve("saves") + "/");
    }
}
