package dev.spdmaker.api.world;

/** Deterministic random stream of the authoritative dungeon. */
public interface GameRandom {
    /** Uniform integer with both endpoints included. */
    int nextInt(int min, int max);
    int normalInt(int min, int max);
    float nextFloat();
    boolean chance(float probability);
}
