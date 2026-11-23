package dev.spdmaker.bridge.mixin;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Sound;
import com.watabou.noosa.Game;
import com.watabou.noosa.audio.Sample;
import dev.spdmaker.bridge.AssetAudio;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@Mixin(value = Sample.class, remap = false)
abstract class SampleMixin implements AssetAudio.LiveAudio {
    @Shadow protected HashMap<Object, Sound> ids;

    @Override
    public synchronized void spdBridge$refreshAudio() {
        for (Map.Entry<Object, Sound> entry : ids.entrySet()) {
            if (!(entry.getKey() instanceof String)) continue;
            String path = (String) entry.getKey();
            try {
                FileHandle file = AssetAudio.overlay(Gdx.files, path);
                if (file == null) continue;
                Sound replacement = Gdx.audio.newSound(file);
                entry.setValue(replacement).dispose();
            } catch (IOException | RuntimeException e) {
                Game.reportException(new IllegalStateException("Cannot refresh sample " + path, e));
            }
        }
    }

    @Redirect(method = "load(Ljava/lang/String;)V", at = @At(value = "INVOKE",
            target = "Lcom/badlogic/gdx/Files;internal(Ljava/lang/String;)Lcom/badlogic/gdx/files/FileHandle;"))
    private FileHandle spdBridge$sample(Files files, String asset) throws IOException {
        return AssetAudio.file(files, asset);
    }
}
