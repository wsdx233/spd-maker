package dev.spdmaker.api.world;

import dev.spdmaker.api.ModData;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

/** The authoritative dungeon view for the current callback. Do not retain it across callbacks. */
public interface World {
    int STOP_TARGET = 1, STOP_CHARS = 2, STOP_SOLID = 4, IGNORE_SOFT_SOLID = 8;
    int PROJECTILE = STOP_TARGET | STOP_CHARS | STOP_SOLID, MAGIC_BOLT = STOP_CHARS | STOP_SOLID;

    int depth();
    int branch();
    String levelId();
    int width();
    int height();
    /** Returns -1 if the coordinates are outside the map. */
    int cell(int x, int y);
    int x(int cell);
    int y(int cell);
    int distance(int a, int b);
    List<Integer> neighbors(int cell);
    String terrain(int cell);
    void setTerrain(int cell, String terrainId);
    boolean isPassable(int cell);
    boolean inFov(int cell);
    Ballistics ballistica(int from, int to, int flags);
    /** The contextual hero, not necessarily the actor executing the callback. */
    HeroHandle hero();
    ActorHandle actorAt(int cell);
    List<ActorHandle> mobs();
    List<ActorHandle> mobsInRadius(int cell, int radius);
    ActorHandle findActor(int actorId);
    ActorHandle spawnMob(String mobId, int cell, MobOptions options);
    ItemHandle dropItem(String itemId, int cell, ItemOptions options);
    default ActorHandle spawnMob(String mobId, int cell) { return spawnMob(mobId, cell, MobOptions.DEFAULT); }
    default ItemHandle dropItem(String itemId, int cell) { return dropItem(itemId, cell, ItemOptions.DEFAULT); }
    boolean placeTrap(String trapId, int cell, boolean visible);
    boolean placePlant(String plantId, int cell);
    boolean seedBlob(String blobId, int cell, int amount);
    /** Requests travel to a main-dungeon floor; use -1 for its entrance. Returns false if refused. */
    boolean transitTo(int depth, int branch, int targetCell);
    enum LogStyle { INFO, POSITIVE, NEGATIVE, WARNING, HIGHLIGHT }
    void log(String text, LogStyle style);
    default void log(String text) { log(text, LogStyle.INFO); }
    /** In a room this uses the synchronized status-text effect, which requires an actor at the cell. */
    void floatingText(int cell, String text, int rgb);
    boolean sound(String soundId, float pitch, float volume);
    /** Plays a built-in effect. Effects with fixed native palettes ignore rgb. */
    boolean vfx(String vfxId, int fromCell, int toCell, int rgb);
    void shake(float intensity, float duration);
    ModData dungeonData();
    ModData levelData();
    boolean isChallengeActive(String id);
    boolean unlockBadge(String id);
    void showMessage(String title, String body);
    /** Cancellation does not invoke the callback. */
    void showOptions(String title, String body, List<String> choices, IntConsumer callback);
    void chooseCell(String prompt, IntConsumer callback);
    void chooseItem(String prompt, Predicate<ItemHandle> filter, Consumer<ItemHandle> callback);
    void openShop(List<ShopEntry> entries);

    final class Ballistics {
        private final List<Integer> path;
        private final int collisionCell, distance;
        public Ballistics(List<Integer> path, int collisionCell, int distance) {
            this.path = List.copyOf(path);
            this.collisionCell = collisionCell;
            this.distance = distance;
        }
        public List<Integer> path() { return path; }
        public int collisionCell() { return collisionCell; }
        public int distance() { return distance; }
    }
}
