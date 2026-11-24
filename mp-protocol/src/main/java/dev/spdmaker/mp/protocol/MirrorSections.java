package dev.spdmaker.mp.protocol;

/** Required JSON segments in a native mirror baseline. IDs 4 and 5 are effects and the binary grid. */
public final class MirrorSections {
    public static final int MAP = 1, ENTITIES = 2, HERO = 3;
    public static final int INVENTORY = 6, JOURNAL = 7, HEAPS = 8, FEATURES = 9;

    private MirrorSections() { }
}
