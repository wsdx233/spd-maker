package dev.spdmaker.android.compiler;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.platform.container.ContainerHandleVirtual;
import org.spongepowered.asm.launch.platform.container.IContainerHandle;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.IMixinTransformerFactory;
import org.spongepowered.asm.logging.Level;
import org.spongepowered.asm.service.*;

/** Mixin only reads class files from the compiler inputs. It never defines mod classes. */
public final class OfflineService extends MixinServiceAbstract implements IClassProvider, IClassBytecodeProvider {
    static Map<String, byte[]> classes;
    static Map<String, byte[]> resources;

    IMixinTransformer transformer() { return getInternal(IMixinTransformerFactory.class).createTransformer(); }
    static ZipFile classpath;
    static ZipFile platform;

    final Set<String> appliedMixins = new HashSet<>();
    private final IMixinAuditTrail audit = new IMixinAuditTrail() {
        @Override public void onApply(String className, String mixinName) { appliedMixins.add(mixinName); }
        @Override public void onPostProcess(String className) { }
        @Override public void onGenerate(String className, String generatorName) { }
    };

    public static void diagnostic(String kind, CharSequence message) {
        Level level;
        switch (kind) {
            case "ERROR": level = Level.ERROR; break;
            case "WARNING":
            case "MANDATORY_WARNING": level = Level.WARN; break;
            case "NOTE": level = Level.INFO; break;
            default: level = Level.DEBUG;
        }
        MixinService.getService().getLogger("mixin").log(level, message.toString());
    }

    @Override public String getName() { return "SPD Android AOT"; }
    @Override public boolean isValid() { return classes != null; }
    @Override public MixinEnvironment.Phase getInitialPhase() { return MixinEnvironment.Phase.DEFAULT; }
    @Override public MixinEnvironment.CompatibilityLevel getMaxCompatibilityLevel() { return MixinEnvironment.CompatibilityLevel.JAVA_17; }
    @Override public IClassProvider getClassProvider() { return this; }
    @Override public IClassBytecodeProvider getBytecodeProvider() { return this; }
    @Override public ITransformerProvider getTransformerProvider() { return null; }
    @Override public IClassTracker getClassTracker() { return null; }
    @Override public IMixinAuditTrail getAuditTrail() { return audit; }
    @Override public Collection<String> getPlatformAgents() { return Collections.emptyList(); }
    @Override public IContainerHandle getPrimaryContainer() { return new ContainerHandleVirtual("spd-android"); }
    @Override public InputStream getResourceAsStream(String name) {
        byte[] bytes = resources.get(name);
        return bytes == null ? getClass().getClassLoader().getResourceAsStream(name) : new ByteArrayInputStream(bytes);
    }
    @Override public URL[] getClassPath() { return new URL[0]; }
    @Override public Class<?> findClass(String name) throws ClassNotFoundException { return findClass(name, false); }
    @Override public Class<?> findClass(String name, boolean initialize) throws ClassNotFoundException {
        if (classes.containsKey(name.replace('.', '/'))) throw new ClassNotFoundException(name);
        return Class.forName(name, initialize, getClass().getClassLoader());
    }
    @Override public Class<?> findAgentClass(String name, boolean initialize) throws ClassNotFoundException { return findClass(name, initialize); }
    @Override public ClassNode getClassNode(String name) throws ClassNotFoundException, IOException { return getClassNode(name, true); }
    @Override public ClassNode getClassNode(String name, boolean transform) throws ClassNotFoundException, IOException { return getClassNode(name, transform, 0); }
    @Override public ClassNode getClassNode(String name, boolean transform, int flags) throws ClassNotFoundException, IOException {
        String path = name.replace('.', '/');
        ClassNode node = new ClassNode();
        byte[] bytes = classes.get(path);
        if (bytes != null) new ClassReader(bytes).accept(node, flags);
        else {
            String entry = path + ".class";
            ZipEntry candidate = classpath.getEntry(entry);
            ZipFile source = classpath;
            if (candidate == null) {
                source = platform;
                candidate = platform.getEntry(entry);
            }
            try (InputStream in = candidate == null ? getClass().getClassLoader().getResourceAsStream(entry) : source.getInputStream(candidate)) {
                if (in == null) throw new ClassNotFoundException(name);
                new ClassReader(in).accept(node, flags);
            }
        }
        return node;
    }
}
