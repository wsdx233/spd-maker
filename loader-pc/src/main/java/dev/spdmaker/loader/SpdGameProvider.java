package dev.spdmaker.loader;

import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.impl.FabricLoaderImpl;
import net.fabricmc.loader.impl.FormattedException;
import net.fabricmc.loader.impl.game.GameProvider;
import net.fabricmc.loader.impl.game.LibClassifier;
import net.fabricmc.loader.impl.game.patch.GameTransformer;
import net.fabricmc.loader.impl.launch.FabricLauncher;
import net.fabricmc.loader.impl.metadata.BuiltinModMetadata;
import net.fabricmc.loader.impl.util.Arguments;
import net.fabricmc.loader.impl.util.log.Log;
import net.fabricmc.loader.impl.util.log.LogCategory;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.Config;

/** Fabric Loader SPI. No SPD or graphics classes may be linked by the parent loader. */
public final class SpdGameProvider implements GameProvider {
    private static final Set<BuiltinTransform> GAME_TRANSFORMS = Set.of(BuiltinTransform.CLASS_TWEAKS);
    private static final Set<BuiltinTransform> MOD_TRANSFORMS = Set.of(BuiltinTransform.STRIP_ENVIRONMENT);
    private final HeroClassPatch heroPatch = new HeroClassPatch();
    private final Arguments arguments = new Arguments();
    private final Path launchDirectory = Path.of(System.getProperty("spd.gamedir", ".")).toAbsolutePath().normalize();
    private final boolean auditOnly = Boolean.getBoolean("spd.audit");
    private final boolean headless = Boolean.getBoolean("spd.server");
    private GameTransformer transformer;
    private UniversalClassPatch universalPatch;
    private Set<Config> auditConfigs;
    private DesktopGameJar game;
    private Collection<Path> parentLibraries;

    @Override public String getGameId() { return "spd"; }
    @Override public String getGameName() { return "Shattered Pixel Dungeon"; }
    @Override public String getRawGameVersion() { return game.version; }
    @Override public String getNormalizedGameVersion() { return game.normalizedVersion; }
    @Override public String getEntrypoint() {
        return headless && !auditOnly ? "dev.spdmaker.mp.server.HeadlessRoom" : DesktopGameJar.ENTRYPOINT;
    }
    @Override public boolean isEnabled() { return true; }
    @Override public boolean requiresUrlClassLoader() { return false; }
    @Override public Path getLaunchDirectory() { return launchDirectory; }
    @Override public Arguments getArguments() { return arguments; }
    @Override public String[] getLaunchArguments(boolean sanitize) { return arguments.toArray(); }
    @Override public GameTransformer getEntrypointTransformer() { return transformer; }

    @Override
    public Collection<BuiltinMod> getBuiltinMods() {
        var metadata = new BuiltinModMetadata.Builder(getGameId(), getNormalizedGameVersion())
                .setName(getGameName()).build();
        return List.of(new BuiltinMod(List.of(game.path), metadata));
    }

    @Override
    public Set<BuiltinTransform> getBuiltinTransforms(String name) {
        return name.startsWith("com.shatteredpixel.") || name.startsWith("com.watabou.") ? GAME_TRANSFORMS : MOD_TRANSFORMS;
    }

    private enum ParentLibrary implements LibClassifier.LibraryType {
        SPD;
        @Override public boolean isApplicable(EnvType env) { return env == EnvType.CLIENT; }
        @Override public String[] getPaths() { return new String[]{DesktopGameJar.LAUNCHER_CLASS}; }
    }

    @Override
    public boolean locateGame(FabricLauncher launcher, String[] args) {
        if (launcher.getEnvironmentType() != EnvType.CLIENT) {
            throw new FormattedException("Cannot start SPD", "The desktop game requires Fabric KnotClient, not a server launcher.");
        }
        arguments.parse(args);
        try {
            game = DesktopGameJar.locate();
            universalPatch = new UniversalClassPatch(game.path);
            transformer = auditOnly
                    ? new GameTransformer(universalPatch, heroPatch)
                    : new GameTransformer(universalPatch, heroPatch, new LuaHookPatch(launchDirectory.resolve("mods")));
            LibClassifier<ParentLibrary> classifier = new LibClassifier<>(ParentLibrary.class, EnvType.CLIENT, this);
            classifier.process(launcher.getClassPath());
            if (classifier.has(ParentLibrary.SPD)) {
                throw new IOException("Remove " + classifier.getOrigin(ParentLibrary.SPD)
                        + " from the JVM class path; pass the game only via -Dspd.gameJar instead.");
            }
            parentLibraries = classifier.getSystemLibraries();
        } catch (IOException e) {
            throw new FormattedException("Cannot locate SPD", e.getMessage(), e);
        }
        // Knot calls finishBuiltinConfig immediately after locateGame, before initialize.
        Log.configureBuiltin(true, true);
        return true;
    }

    @Override
    public void initialize(FabricLauncher launcher) {
        launcher.setValidParentClassPath(parentLibraries);
        if (auditOnly) System.setProperty("mixin.debug.strict.targets", "true");
        game.setLauncherProperties();
        transformer.locateEntrypoints(launcher, List.of(game.path));
    }

    @Override
    public void unlockClassPath(FabricLauncher launcher) {
        launcher.addToClassPath(game.path);
        // Mixin consumes this set on its first transformation (possibly during preLaunch).
        if (auditOnly) auditConfigs = Set.copyOf(Mixins.getConfigs());
    }

    @Override
    public boolean canOpenErrorGui() {
        return !auditOnly && !headless;
    }

    @Override
    public void launch(ClassLoader loader) {
        FabricLoaderImpl fabric = FabricLoaderImpl.INSTANCE;
        if (!fabric.isModLoaded("spd_instance")) {
            throw new FormattedException("Cannot start SPD", "Required isolation mod spd_instance is missing. Use the SPD PC bootstrap and its bundled instance mod.");
        }
        if (auditOnly) {
            // Select pending mixin configs via a real transformation without running <clinit>,
            // game main, or arbitrary (potentially graphical) main/client mod initializers.
            loadEntrypoint(loader);
            auditMixins();
            String exportPath = System.getProperty("spd.gamePatchExport");
            if (exportPath != null) {
                try {
                    universalPatch.export(Path.of(exportPath), transformer, heroPatch.targets());
                } catch (IOException e) {
                    throw new FormattedException("Cannot export SPD game patches", e);
                }
            }
            return;
        }

        fabric.prepareModInit(launchDirectory, null);
        fabric.invokeEntrypoints("main", ModInitializer.class, ModInitializer::onInitialize);
        if (!headless) fabric.invokeEntrypoints("client", ClientModInitializer.class, ClientModInitializer::onInitializeClient);
        Class<?> entrypoint = loadEntrypoint(loader);
        try {
            MethodHandle main = MethodHandles.publicLookup().findStatic(entrypoint, "main", MethodType.methodType(void.class, String[].class));
            main.invokeExact(getLaunchArguments(false));
        } catch (Throwable e) {
            throw new FormattedException("Error launching " + getEntrypoint() + " from " + game.path, e);
        }
    }

    private void auditMixins() {
        MixinEnvironment env = MixinEnvironment.getCurrentEnvironment();
        if (env != MixinEnvironment.getDefaultEnvironment() || env.getSide() != MixinEnvironment.Side.CLIENT
                || env.getActiveTransformer() == null || auditConfigs.isEmpty()) {
            throw new IllegalStateException("Expected active client mixin configs in Knot's default environment");
        }
        env.audit();
        // Mixin 0.8.7 reports unhandled targets to its audit logger rather than
        // throwing. The audit runner treats those diagnostics as failures.
        for (Config handle : auditConfigs) {
            if (Mixins.getConfigs().contains(handle)) {
                throw new IllegalStateException("Mixin config not selected: " + handle.getConfig().getName());
            }
        }
        Log.info(LogCategory.GAME_PROVIDER, "SPD Mixin audit passed");
    }

    private Class<?> loadEntrypoint(ClassLoader loader) {
        try {
            Class<?> entrypoint = Class.forName(getEntrypoint(), false, loader);
            if (entrypoint.getClassLoader() != loader) throw new IllegalStateException("SPD entrypoint must be loaded by Knot");
            return entrypoint;
        } catch (ClassNotFoundException e) {
            throw new FormattedException("Cannot load " + getEntrypoint() + " from " + game.path, e);
        }
    }
}
