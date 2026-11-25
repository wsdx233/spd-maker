package dev.spdmaker.launcher;

import java.io.File;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import net.fabricmc.loader.impl.launch.knot.KnotClient;

/** Sets instance paths before Fabric snapshots system properties or discovers mods. */
public final class PcBootstrap {
    private PcBootstrap() { }

    public static void main(String[] args) throws Exception {
        Path instance = Path.of(System.getProperty("spd.gamedir", ".spd-maker/instances/default")).toAbsolutePath().normalize();
        Files.createDirectories(instance.resolve("mods"));
        Files.createDirectories(instance.resolve("logs"));
        System.setProperty("spd.gamedir", instance.toString());
        System.setProperty("fabric.log.file", instance.resolve("logs/fabricloader.log").toString());

        String override = System.getProperty("spd.builtinDir");
        Path builtin = override != null ? Path.of(override) : Path.of(PcBootstrap.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI()).resolveSibling("../builtin").normalize();
        System.setProperty("spd.builtinDir", builtin.toAbsolutePath().normalize().toString());
        Set<String> paths = new LinkedHashSet<>();
        try (DirectoryStream<Path> jars = Files.newDirectoryStream(builtin, "*.jar")) {
            for (Path jar : jars) if (Files.isRegularFile(jar)) paths.add(jar.toAbsolutePath().toString());
        }
        if (paths.isEmpty()) throw new IllegalStateException("No built-in mods in " + builtin);
        String additional = System.getProperty("fabric.addMods", "");
        if (!additional.isEmpty()) paths.add(additional);
        System.setProperty("fabric.addMods", String.join(File.pathSeparator, paths));
        KnotClient.main(args);
    }
}
