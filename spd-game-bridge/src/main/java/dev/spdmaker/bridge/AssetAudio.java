package dev.spdmaker.bridge;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.StreamUtils;
import com.watabou.noosa.audio.Music;
import com.watabou.noosa.audio.Sample;
import dev.spdmaker.api.Vfs;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Provides real files for backends that require file descriptors rather than asset streams. */
public final class AssetAudio {
    private static final Map<String, FileHandle> materialized = new HashMap<>();
    private static File cacheDirectory;

    private AssetAudio() { }

    /** Called by the Android host before audio loading, with an app-private cache directory. */
    public static synchronized void setCacheDirectory(File directory) {
        if (cacheDirectory != null || !materialized.isEmpty()) throw new IllegalStateException("Audio cache already in use");
        cacheDirectory = Objects.requireNonNull(directory);
    }

    public static FileHandle file(Files files, String path) throws IOException {
        if (path.endsWith(".ogg") || path.endsWith(".mp3") || path.endsWith(".wav")) {
            FileHandle overlay = overlay(files, path);
            if (overlay != null) return overlay;
        } else if (path.indexOf(':') >= 0) {
            throw new IOException("Unsupported mod audio format: " + path);
        }
        return files.internal(path);
    }

    public static FileHandle overlay(Files files, String path) throws IOException {
        Vfs.Resource resource = Vfs.resolve(path);
        return resource == null ? null : materialize(files, resource, path.substring(path.lastIndexOf('.')));
    }

    /** Reopen overridden samples and music on the render thread; leave vanilla audio untouched. */
    public static void refresh() {
        Application app = Gdx.app;
        if (app == null) throw new IllegalStateException("No GDX application");
        app.postRunnable(() -> {
            synchronized (AssetAudio.class) {
                materialized.clear();
            }
            ((LiveAudio) (Object) Sample.INSTANCE).spdBridge$refreshAudio();
            ((LiveAudio) (Object) Music.INSTANCE).spdBridge$refreshAudio();
        });
    }

    public interface LiveAudio {
        void spdBridge$refreshAudio();
    }

    private static synchronized FileHandle materialize(Files files, Vfs.Resource resource, String suffix) throws IOException {
        String id = resource.id();
        FileHandle cached = materialized.get(id);
        if (cached != null && cached.exists()) return cached;

        File directory = cacheDirectory;
        // Android local storage is private even if no host supplied getCacheDir().
        if (directory == null && Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android) {
            directory = files.local("spd-audio-cache").file();
        }
        if (directory != null && !directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Cannot create audio cache: " + directory);
        }
        File temporary = File.createTempFile("spd-audio-", suffix, directory);
        boolean keep = false;
        try {
            try (InputStream in = resource.open(); FileOutputStream out = new FileOutputStream(temporary)) {
                StreamUtils.copyStream(in, out);
            }
            File real = temporary;
            if (directory == null) {
                real.deleteOnExit();
            } else {
                // Replace any previous session's entry only after the complete copy. Existing open FDs stay valid.
                real = new File(directory, digest(id) + suffix);
                if (!temporary.renameTo(real)) throw new IOException("Cannot publish audio cache file: " + real);
            }
            FileHandle result = files.absolute(real.getAbsolutePath());
            materialized.put(id, result);
            keep = real.equals(temporary);
            return result;
        } finally {
            if (!keep) temporary.delete();
        }
    }

    private static String digest(String value) {
        byte[] bytes;
        try {
            bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
        char[] hex = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            hex[i * 2] = Character.forDigit((bytes[i] & 0xff) >>> 4, 16);
            hex[i * 2 + 1] = Character.forDigit(bytes[i] & 0x0f, 16);
        }
        return new String(hex);
    }
}
