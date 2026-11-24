package dev.spdmaker.bridge;

import dev.spdmaker.api.Names;

/** Identification of registered item kinds is indexed by content ID, never proxy class. */
public final class ModIdentification {
    private ModIdentification() { }

    public static boolean known(String id, boolean byDefault) {
        if (byDefault) return true;
        if (!authoritative() || !Names.isQualifiedId(id)) return false;
        ModDataComponent data = ModDataComponent.dungeon();
        return data != null && data.identified(id);
    }

    public static void identify(String id) {
        if (!authoritative() || !Names.isQualifiedId(id)) return;
        ModDataComponent data = ModDataComponent.dungeon();
        if (data != null) data.identify(id);
    }

    private static boolean authoritative() {
        return MirrorBundles.active() == null && (Authority.active() || !NativePlay.active());
    }
}
