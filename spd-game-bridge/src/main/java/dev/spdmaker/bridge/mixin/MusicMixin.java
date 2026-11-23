package dev.spdmaker.bridge.mixin;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.Gdx;
import com.watabou.noosa.Game;
import com.watabou.noosa.audio.Music;
import dev.spdmaker.bridge.AssetAudio;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomMusic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@Mixin(value = Music.class, remap = false)
abstract class MusicMixin implements AssetAudio.LiveAudio {
    @Shadow private HashMap<String, com.badlogic.gdx.audio.Music> trackPlayers;
    @Shadow private com.badlogic.gdx.audio.Music player;
    @Shadow private com.badlogic.gdx.audio.Music.OnCompletionListener trackLooper;
    @Shadow String[] trackList;
    @Shadow private boolean looping;
    @Shadow private float volumeWithFade() { throw new AssertionError(); }

    @Override
    public synchronized void spdBridge$refreshAudio() {
        for (Map.Entry<String, com.badlogic.gdx.audio.Music> entry : trackPlayers.entrySet()) {
            String path = entry.getKey();
            com.badlogic.gdx.audio.Music next = null;
            try {
                FileHandle file = AssetAudio.overlay(Gdx.files, path);
                if (file == null) continue;
                com.badlogic.gdx.audio.Music old = entry.getValue();
                next = Gdx.audio.newMusic(file);
                if (old == player) {
                    next.setLooping(looping);
                    next.setVolume(volumeWithFade());
                    next.setOnCompletionListener(trackList == null ? null : trackLooper);
                    // The replacement can have a different duration. Start it from the beginning.
                    if (old.isPlaying()) next.play();
                    player = next;
                }
                entry.setValue(next);
                next = null;
                old.dispose();
            } catch (IOException | RuntimeException e) {
                if (next != null) next.dispose();
                Game.reportException(new IllegalStateException("Cannot refresh music " + path, e));
            }
        }
    }

    @Inject(method = "play(Ljava/lang/String;Z)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$authorityTrack(String track, boolean loop, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomMusic.recordTrack(track);
        ci.cancel();
    }

    @Inject(method = "playTracks", at = @At("HEAD"), cancellable = true)
    private void spdBridge$authorityPlaylist(String[] tracks, float[] chances, boolean shuffle, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomMusic.recordPlaylist(tracks);
        ci.cancel();
    }

    @Inject(method = "end", at = @At("HEAD"), cancellable = true)
    private void spdBridge$authoritySilence(CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomMusic.recordTrack(null);
        ci.cancel();
    }

    @Redirect(method = "createPlayer(Ljava/lang/String;)Lcom/badlogic/gdx/audio/Music;", at = @At(value = "INVOKE",
            target = "Lcom/badlogic/gdx/Files;internal(Ljava/lang/String;)Lcom/badlogic/gdx/files/FileHandle;"))
    private FileHandle spdBridge$music(Files files, String asset) throws IOException {
        return AssetAudio.file(files, asset);
    }
}
