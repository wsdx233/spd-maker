package dev.spdmaker.loader;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.VersionParsingException;

/** The official desktop:release JAR is both the game and its native/runtime libraries. */
final class DesktopGameJar {
    static final String ENTRYPOINT = "com.shatteredpixel.shatteredpixeldungeon.desktop.DesktopLauncher";
    static final String LAUNCHER_CLASS = ENTRYPOINT.replace('.', '/') + ".class";
    private static final String PACKAGE = "com.shatteredpixel.shatteredpixeldungeon";

    final Path path;
    final String version;
    final String normalizedVersion;
    private final Attributes attributes;

    private DesktopGameJar(Path path, Attributes attributes) throws IOException {
        this.path = path;
        this.attributes = attributes;
        if (!ENTRYPOINT.equals(required(Attributes.Name.MAIN_CLASS))) {
            throw new IOException("expected Main-Class: " + ENTRYPOINT);
        }
        required(Attributes.Name.SPECIFICATION_TITLE);
        if (!PACKAGE.equals(required(Attributes.Name.IMPLEMENTATION_TITLE))) {
            throw new IOException("expected Implementation-Title: " + PACKAGE);
        }
        version = required(Attributes.Name.SPECIFICATION_VERSION);
        try {
            normalizedVersion = SemanticVersion.parse(version).getFriendlyString();
        } catch (VersionParsingException e) {
            throw new IOException("invalid Specification-Version '" + version + "' (expected e.g. 4.0.2)", e);
        }
        String code = required(Attributes.Name.IMPLEMENTATION_VERSION);
        try {
            if (Integer.parseInt(code) <= 0) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            throw new IOException("invalid Implementation-Version '" + code + "' (expected a positive integer version code)", e);
        }
    }

    static DesktopGameJar locate() throws IOException {
        String override = System.getProperty("spd.gameJar");
        Path selected;
        if (override != null) {
            if (override.isBlank()) throw new IOException("-Dspd.gameJar must name the desktop fat JAR");
            selected = Path.of(override);
        } else {
            Path cwd = Path.of("").toAbsolutePath(); // deliberately not spd.gamedir
            List<Path> candidates = new ArrayList<>();
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(cwd, "spd-*.jar")) {
                for (Path entry : entries) {
                    if (Files.isRegularFile(entry)) candidates.add(entry);
                }
            }
            if (candidates.size() != 1) {
                throw new IOException("Expected exactly one spd-*.jar in " + cwd + ", found " + candidates
                        + ". Set -Dspd.gameJar=<path to the desktop fat JAR>.");
            }
            selected = candidates.get(0);
        }
        if (!Files.isRegularFile(selected)) throw new IOException("Not a desktop JAR file: " + selected.toAbsolutePath());
        Path path = selected.toRealPath();
        try (JarFile jar = new JarFile(path.toFile())) {
            Manifest manifest = jar.getManifest();
            if (manifest == null) throw new IOException("missing META-INF/MANIFEST.MF");
            DesktopGameJar game = new DesktopGameJar(path, manifest.getMainAttributes());
            for (String entry : List.of(LAUNCHER_CLASS, "com/shatteredpixel/shatteredpixeldungeon/ShatteredPixelDungeon.class",
                    "com/badlogic/gdx/backends/lwjgl3/Lwjgl3Application.class", "org/lwjgl/glfw/GLFW.class")) {
                if (jar.getJarEntry(entry) == null) throw new IOException("missing " + entry);
            }
            return game;
        } catch (IOException e) {
            throw new IOException("Invalid desktop JAR " + path + " (" + e.getMessage() + "); use the upstream desktop:release fat JAR.", e);
        }
    }

    private String required(Attributes.Name name) throws IOException {
        String value = attributes.getValue(name);
        if (value == null || value.isBlank()) throw new IOException("missing manifest attribute " + name);
        return value;
    }

    void setLauncherProperties() {
        // Knot defines packages without the JAR's manifest. DesktopLauncher reads these exact fallbacks.
        for (Attributes.Name name : List.of(Attributes.Name.SPECIFICATION_TITLE, Attributes.Name.SPECIFICATION_VERSION,
                Attributes.Name.IMPLEMENTATION_TITLE, Attributes.Name.IMPLEMENTATION_VERSION)) {
            System.setProperty(name.toString(), attributes.getValue(name));
        }
    }
}
