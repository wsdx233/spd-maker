package dev.spdmaker.api;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

/** Opens a mod-local asset. The caller closes the returned stream. */
public interface ResourceSource {
    InputStream open(String relativePath) throws IOException;

    default byte[] readBytes(String path) throws IOException {
        if (!Names.isResourcePath(path)) throw new IOException("Invalid mod resource: " + path);
        try (InputStream in = open(path)) {
            if (in == null) throw new IOException("Missing mod resource: " + path);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (count > 128 * 1024 * 1024 - bytes.size()) throw new IOException("Mod resource exceeds 128 MiB: " + path);
                bytes.write(buffer, 0, count);
            }
            return bytes.toByteArray();
        }
    }

    default String readText(String path) throws IOException {
        return new String(readBytes(path), StandardCharsets.UTF_8);
    }

    /** Returns full mod-relative names under a directory, recursively. An empty directory lists all resources. */
    default List<String> list(String dir) {
        if (dir.isEmpty()) return paths();
        if (!Names.isResourcePath(dir)) throw new IllegalArgumentException("Invalid mod directory: " + dir);
        String prefix = dir + '/';
        List<String> result = new java.util.ArrayList<>();
        for (String path : paths()) if (path.startsWith(prefix)) result.add(path);
        return result;
    }

    default boolean exists(String relativePath) {
        try (InputStream stream = open(relativePath)) { return stream != null; }
        catch (IOException e) { return false; }
    }

    default List<String> paths() { return Collections.emptyList(); }
}
