package dev.spdmaker.api.world;

/** A callback-scoped brush bound to the floor being generated, not the mounted dungeon. */
public interface LevelEditor {
    enum Transition { SURFACE, REGULAR_ENTRANCE, REGULAR_EXIT, BRANCH_ENTRANCE, BRANCH_EXIT }

    int width();
    int height();
    int length();
    int cell(int x, int y);

    /** Starts a standalone map during onBuildMap. Return true to keep this map. */
    void resize(int width, int height);
    void fill(String terrainId);
    void rect(int x, int y, int width, int height, String terrainId);
    void border(int x, int y, int width, int height, String terrainId);
    void circle(int x, int y, int radius, String terrainId);
    void line(int x1, int y1, int x2, int y2, String terrainId);
    void setTerrain(int cell, String terrainId);
    String terrain(int cell);
    /** Selects a cell using the floor RNG; returns -1 when there is none. */
    int randomPassableCell();
    /** In addition to being passable, excludes stairs, mobs, items, traps and plants. */
    int randomEmptyCell();
    void setEntrance(int cell);
    void setExit(int cell);
    void addTransition(int cell, int targetDepth, int targetBranch, String type);
    default void addTransition(int cell, int targetDepth, int targetBranch, Transition type) {
        addTransition(cell, targetDepth, targetBranch, type.name());
    }

    ActorHandle spawnMob(String mobId, int cell, MobOptions options);
    default ActorHandle spawnMob(String mobId, int cell) { return spawnMob(mobId, cell, MobOptions.DEFAULT); }
    ItemHandle dropItem(String itemId, int cell, ItemOptions options);
    default ItemHandle dropItem(String itemId, int cell) { return dropItem(itemId, cell, ItemOptions.DEFAULT); }
    ItemHandle placeChest(int cell, String itemId, boolean locked);
    boolean placeTrap(String trapId, int cell, boolean visible);
    boolean placePlant(String plantId, int cell);
    boolean seedBlob(String blobId, int cell, int amount);
    ActorHandle placeNpc(String npcId, int cell);
}
