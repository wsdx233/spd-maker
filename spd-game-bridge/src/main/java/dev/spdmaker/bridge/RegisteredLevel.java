package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.ChampionEnemy;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.MobSpawner;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.*;
import com.shatteredpixel.shatteredpixeldungeon.levels.builders.BranchesBuilder;
import com.shatteredpixel.shatteredpixeldungeon.levels.builders.Builder;
import com.shatteredpixel.shatteredpixeldungeon.levels.builders.LineBuilder;
import com.shatteredpixel.shatteredpixeldungeon.levels.builders.LoopBuilder;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition.Type;
import com.shatteredpixel.shatteredpixeldungeon.levels.painters.*;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.secret.SecretGardenRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.GardenRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.EmptyRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.StandardRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.entrance.EntranceRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.exit.ExitRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.ShopRoom;
import com.shatteredpixel.shatteredpixeldungeon.ui.BossHealthBar;
import com.watabou.noosa.audio.Music;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.Vfs;
import dev.spdmaker.api.level.FloorSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.HeroHandle;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.ToIntFunction;

/** Fixed, bundled proxy for all registered floors. Saves retain the map even when its mod is absent. */
public final class RegisteredLevel extends RegularLevel implements ContentBundles.Content {
    private static final String THEME = "spd_floor_theme", BOSS = "spd_floor_boss";
    private String id;
    private FloorSpec.Theme savedTheme = FloorSpec.Theme.SEWER;
    private int bossId = -1;
    private boolean flagsDirty = true, geometry;
    private ArrayList<Class<? extends Mob>> rotation;
    private String roomTiles, roomWater;
    private boolean roomMirror;

    public RegisteredLevel() { }

    public RegisteredLevel(String id) {
        this.id = id;
        savedTheme = spec().baseTheme;
    }

    public static RegisteredLevel mirror(FloorSpec.Theme theme, String tiles, String water) {
        RegisteredLevel level = new RegisteredLevel();
        level.roomMirror = true;
        level.savedTheme = theme;
        level.roomTiles = tiles;
        level.roomWater = water;
        return level;
    }

    public FloorSpec.Theme roomTheme() { return theme(); }
    public String roomTiles() {
        FloorSpec floor = spec();
        return floor == null ? null : MirrorMapArt.reference(id, floor.tilesTexture);
    }
    public String roomWater() {
        FloorSpec floor = spec();
        return floor == null ? null : MirrorMapArt.reference(id, floor.waterTexture);
    }

    @Override public String contentId() { return id; }
    private FloorSpec spec() { return ModRuntime.floor(id); }
    private String modId() { return id.substring(0, id.indexOf(':')); }
    private FloorSpec.Theme theme() { FloorSpec floor = spec(); return floor == null ? savedTheme : floor.baseTheme; }
    private boolean bossFloor() { FloorSpec floor = spec(); return floor != null && FloorRoutes.isBoss(floor, Dungeon.depth); }
    public boolean registeredBossFloor() { return bossFloor() || bossId != -1; }

    @Override protected boolean build() {
        FloorSpec floor = spec();
        int plainVision = Dungeon.isChallenged(com.shatteredpixel.shatteredpixeldungeon.Challenges.DARKNESS) ? 2 : 8;
        if (!floor.feelings.isEmpty()) {
            var selected = choose(new ArrayList<>(floor.feelings.entrySet()), e -> e.getValue());
            feeling = Feeling.valueOf(selected.getKey().name());
            viewDistance = feeling == Feeling.DARK ? Math.round(5 * plainVision / 8f) : plainVision;
        }
        if (floor.onBuildMap != null) {
            try (GameWorld.Generation scope = GameWorld.generation(modId(), this)) {
                ActionContext context = scope.context();
                try (FloorEditor editor = new FloorEditor(this, context.world(), modId(), true)) {
                    boolean custom = floor.onBuildMap.test(context, editor);
                    if (custom && !geometry) throw new IllegalStateException("onBuildMap accepted an uninitialized floor");
                    if (!custom && geometry && roomEntrance == null && floor.builder != FloorSpec.Layout.ARENA)
                        discardGeometry();
                }
            } catch (RuntimeException error) {
                report("onBuildMap", error);
                discardGeometry();
            }
        }
        ensureGeometry();
        try {
            ensureStairs();
            if (!connectedStairs()) throw new IllegalArgumentException("Floor stairs must be accessible from the entrance");
        } catch (IllegalArgumentException error) {
            report("onBuildMap", error);
            discardGeometry();
            ensureGeometry();
            ensureStairs();
        }
        syncFlags();
        FloorRoutes.normalize(this, floor);
        FloorRoutes.decorate(this);
        return true;
    }

    /** Lazy geometry lets a custom callback resize and replace the map without running native generation. */
    void ensureGeometry() {
        if (geometry) return;
        FloorSpec floor = spec();
        if (floor.builder == FloorSpec.Layout.ARENA) {
            arena();
        } else {
            while (!super.build()) discardGeometry();
            geometry = true;
            flagsDirty = true;
        }
    }

    private void arena() {
        resizeGeometry(23, 19);
        for (int y = 1; y < height() - 1; y++) {
            Arrays.fill(map, y * width() + 1, (y + 1) * width() - 1, Terrain.EMPTY);
        }
    }

    void resizeGeometry(int w, int h) {
        discardGeometry();
        setSize(w, h);
        Arrays.fill(map, Terrain.WALL);
        geometry = true;
    }

    private void discardGeometry() {
        geometry = false;
        flagsDirty = true;
        rooms = new ArrayList<>();
        roomEntrance = roomExit = null;
        transitions.clear();
        mobs.clear();
        for (int cell : heaps.keyArray()) heaps.remove(cell);
        for (int cell : traps.keyArray()) traps.remove(cell);
        for (int cell : plants.keyArray()) plants.remove(cell);
        blobs.clear();
        customTiles.clear();
        customTerrain.clear();
        customWalls.clear();
    }

    void flagsDirty() { flagsDirty = true; }
    void syncFlags() { if (flagsDirty) buildFlagMaps(); }

    @Override public void buildFlagMaps() {
        super.buildFlagMaps();
        flagsDirty = false;
    }

    private void ensureStairs() {
        if (getTransition(null) == null || !isEntrance(getTransition(null).type)) {
            int cell = extremeCell(false);
            if (cell < 0) throw new IllegalArgumentException("Custom map is entirely impassable");
            Type type = Dungeon.depth == 1 && Dungeon.branch == 0 ? Type.SURFACE : Type.REGULAR_ENTRANCE;
            transitions.add(new LevelTransition(this, cell, type));
            map[cell] = Terrain.ENTRANCE;
            flagsDirty();
        }
        boolean hasExit = false;
        for (LevelTransition t : transitions) if (t.type == Type.REGULAR_EXIT) hasExit = true;
        if (!hasExit && FloorRoutes.adjacent(Dungeon.depth, Dungeon.branch, 1) != -1) {
            int cell = extremeCell(true);
            if (cell < 0) throw new IllegalArgumentException("Custom map has no space for an exit");
            transitions.add(new LevelTransition(this, cell, Type.REGULAR_EXIT));
            map[cell] = Terrain.EXIT;
            flagsDirty();
        }
    }

    private static boolean isEntrance(Type type) {
        return type == Type.SURFACE || type == Type.REGULAR_ENTRANCE || type == Type.BRANCH_ENTRANCE;
    }

    private int extremeCell(boolean last) {
        for (int i = 0; i < length(); ++i) {
            int cell = last ? length() - 1 - i : i;
            if (FloorEditor.passable(this, cell) && FloorEditor.vacant(this, cell)) return cell;
        }
        return -1;
    }

    private boolean connectedStairs() {
        boolean[] seen = FloorRoutes.reachable(this, entrance(), true);
        for (LevelTransition transition : transitions) {
            if (!FloorEditor.passable(this, transition.cell()) || !seen[transition.cell()]) return false;
        }
        return true;
    }

    @Override protected ArrayList<Room> initRooms() {
        FloorSpec floor = spec();
        ArrayList<Room> result = new ArrayList<>();
        result.add(roomEntrance = new EntranceRoom());
        result.add(roomExit = new ExitRoom());
        int standards = count(floor.standardRooms) + (feeling == Feeling.LARGE ? 3 : 0);
        for (int i = 0; i < standards; i++) {
            StandardRoom room = RoomGeneration.standard(EmptyRoom::new);
            room.setSizeCat(1);
            result.add(room);
        }
        if (Dungeon.branch == 0 && Dungeon.shopOnLevel()) result.add(new ShopRoom());
        int specials = count(floor.specialRooms) + (feeling == Feeling.LARGE ? 1 : 0);
        for (int i = 0; i < specials; ++i) result.add(RoomGeneration.special(GardenRoom::new));
        int secrets = count(floor.secretRooms) + (feeling == Feeling.SECRETS ? 1 : 0);
        for (int i = 0; i < secrets; ++i) result.add(RoomGeneration.secret(SecretGardenRoom::new));
        return result;
    }

    private static int count(FloorSpec.Range range) { return range == null ? 0 : Random.IntRange(range.min, range.max); }

    @Override protected Builder builder() {
        switch (spec().builder) {
            case LOOP: return new LoopBuilder();
            case LINE: return new LineBuilder();
            case BRANCHES: return new BranchesBuilder();
            default: return super.builder();
        }
    }

    @Override protected Painter painter() {
        RegularPainter painter;
        switch (theme()) {
            case PRISON: painter = new PrisonPainter(); break;
            case CAVES: case MINING: painter = new CavesPainter(); break;
            case CITY: case VAULT: painter = new CityPainter(); break;
            case HALLS: painter = new HallsPainter(); break;
            default: painter = new SewerPainter(); break;
        }
        painter.setWater(feeling == Feeling.WATER ? .80f : .25f, 5)
                .setGrass(feeling == Feeling.GRASS ? .75f : .18f, 4);
        if (spec().traps.isEmpty()) painter.setTraps(nTraps(), trapClasses(), trapChances());
        return painter;
    }

    @Override public int mobLimit() {
        if (bossFloor()) return 0;
        FloorSpec floor = spec();
        return floor != null && floor.mobLimit >= 0 ? floor.mobLimit : super.mobLimit();
    }
    @Override public float respawnCooldown() {
        FloorSpec floor = spec();
        return floor != null && floor.respawnCooldown > 0 ? floor.respawnCooldown : super.respawnCooldown();
    }
    @Override public Actor addRespawner() { return bossFloor() ? null : super.addRespawner(); }

    @Override public Mob createMob() {
        FloorSpec floor = spec();
        if (floor != null && !floor.mobs.isEmpty()) {
            Mob mob = newMob(choose(floor.mobs, entry -> entry.weight).id);
            if (mob != null) return mob;
        }
        if (rotation == null || rotation.isEmpty()) rotation = MobSpawner.getMobRotation(themeDepth());
        Mob mob = Reflection.newInstance(rotation.remove(0));
        if (mob == null) mob = new Rat();
        ChampionEnemy.rollForChampion(mob);
        return mob;
    }

    private static Mob newMob(String id) {
        var spec = ModRuntime.mob(id);
        if (spec != null) return new RegisteredMob(spec);
        Class<? extends Mob> type = VanillaIds.type(id, Mob.class);
        return type == null ? null : Reflection.newInstance(type);
    }

    private int themeDepth() {
        switch (theme()) {
            case PRISON: return 7;
            case CAVES: case MINING: return 12;
            case CITY: case VAULT: return 17;
            case HALLS: return 22;
            default: return 3;
        }
    }

    @Override protected void createMobs() {
        FloorSpec floor = spec();
        if (floor == null || bossFloor()) return;
        int count = floor.mobLimit >= 0 ? floor.mobLimit : Dungeon.depth == 1 ? 8 : mobLimit();
        for (int i = 0; i < count; i++) {
            Mob mob = createMob();
            int cell = spawnCell(mob, true, false);
            if (cell < 0) break;
            mob.pos = cell;
            mobs.add(mob);
        }
    }

    @Override protected void createItems() {
        FloorSpec floor = spec();
        if (floor == null) return;
        boolean boss = bossFloor();
        if (!boss && roomEntrance != null) super.createItems();
        else {
            for (Item item : itemsToSpawn) {
                drop(item, randomDropCell());
            }
        }
        try (GameWorld.Generation scope = GameWorld.generation(modId(), this);
             FloorEditor editor = new FloorEditor(this, scope.context().world(), modId(), false)) {
            for (int i = 0, n = floor.traps.isEmpty() ? 0 : nTraps(); i < n; i++) {
                int cell = editor.randomEmptyCell();
                if (cell == -1) break;
                editor.placeTrap(choose(floor.traps, entry -> entry.weight).id, cell, false);
            }
            if (!floor.plants.isEmpty()) {
                int cell = editor.randomEmptyCell();
                if (cell != -1) editor.placePlant(choose(floor.plants, entry -> entry.weight).id, cell);
            }
            for (FloorSpec.Loot entry : floor.guaranteedLoot) {
                for (int i = 0; i < entry.count; i++) {
                    int cell = editor.randomEmptyCell();
                    if (cell == -1) cell = entrance();
                    editor.dropItem(entry.id, cell);
                }
            }
            if (floor.onPopulate != null) {
                try { floor.onPopulate.accept(scope.context(), editor); }
                catch (RuntimeException error) { report("onPopulate", error); }
            }
        }
        syncFlags();
        if (boss && bossId == -1) {
            Mob mob = newMob(floor.boss.mob);
            if (mob == null) {
                report("boss", new IllegalArgumentException("Unknown mob " + floor.boss.mob));
                return;
            }
            int cell = spawnCell(mob, true, false);
            if (cell != -1) {
                mob.pos = cell;
                mob.alignment = Char.Alignment.ENEMY;
                mobs.add(mob);
                bossId = mob.id();
            }
        }
    }

    private int spawnCell(Char mob, boolean far, boolean respectFov) {
        int chosen = -1, count = 0, distance = -1;
        boolean large = Char.hasProp(mob, Char.Property.LARGE);
        boolean[] reachable = far ? FloorRoutes.reachable(this, entrance(), false) : null;
        for (int cell = 0; cell < length(); cell++) {
            if (!insideMap(cell) || reachable != null && !reachable[cell] || !passable[cell] || solid[cell] || large && !openSpace[cell]
                    || respectFov && heroFOV[cell] || !FloorEditor.vacant(this, cell)
                    || respectFov && Actor.findChar(cell) != null) continue;
            int delta = far ? distance(entrance(), cell) : 0;
            if (delta < distance) continue;
            if (delta > distance) { distance = delta; count = 0; }
            if (Random.Int(++count) == 0) chosen = cell;
        }
        return chosen;
    }

    @Override public int randomRespawnCell(Char ch) { return spawnCell(ch, false, Dungeon.level == this && ch != Dungeon.hero); }
    @Override public int randomDestination(Char ch) {
        int cell = spawnCell(ch, false, false);
        return cell == -1 ? entrance() : cell;
    }
    @Override protected int randomDropCell() {
        int cell = roomEntrance == null ? -1 : super.randomDropCell();
        if (cell >= 0) return cell;
        cell = FloorEditor.select(this, true);
        return cell == -1 ? entrance() : cell;
    }

    private static <T> T choose(List<T> entries, ToIntFunction<T> weight) {
        long total = 0;
        for (T entry : entries) total += weight.applyAsInt(entry);
        long roll = Long.remainderUnsigned(Random.Long(), total);
        for (T entry : entries) if ((roll -= weight.applyAsInt(entry)) < 0) return entry;
        return entries.get(entries.size() - 1);
    }

    public void entered(Hero hero) {
        FloorSpec floor = spec();
        if (hero == null) return;
        if (floor == null) {
            if (locked && bossId != -1) unseal();
            return;
        }
        if (bossId != -1 && FloorRoutes.isBoss(floor, Dungeon.depth)) {
            for (Mob mob : mobs) {
                if (mob.id() != bossId || !mob.isAlive()) continue;
                if (floor.boss.sealOnEnter) seal();
                BossHealthBar.assignBoss(mob);
                break;
            }
        }
        lifeCallback("onEnter", floor.onEnter, hero);
    }
    public void exited(Hero hero) {
        FloorSpec floor = spec();
        if (floor != null && hero != null) lifeCallback("onExit", floor.onExit, hero);
    }

    public boolean isBoss(Mob mob) { return bossId != -1 && mob.id() == bossId; }

    public void bossDied(Mob mob) {
        if (!isBoss(mob)) return;
        bossId = -1;
        FloorSpec floor = spec();
        if (floor == null || floor.boss == null || floor.boss.unsealOnBossDeath) unseal();
    }

    private void lifeCallback(String name, BiConsumer<ActionContext, HeroHandle> callback, Hero hero) {
        if (callback == null) return;
        try {
            ActionContext context = GameWorld.context(modId(), hero, null);
            callback.accept(context, context.hero());
        } catch (RuntimeException error) { report(name, error); }
    }

    @Override public boolean activateTransition(Hero hero, LevelTransition transition) {
        if (transition.type == Type.SURFACE) {
            if (locked) return false;
            boolean left = new SewerLevel().activateTransition(hero, transition);
            if (left) exited(hero);
            return left;
        }
        return super.activateTransition(hero, transition);
    }

    @Override public String tilesTex() {
        if (roomMirror) return MirrorMapArt.textureKey(roomTiles, themeTiles(), true);
        FloorSpec floor = spec();
        String asset = resource(floor == null ? null : floor.tilesTexture);
        return asset != null ? asset : themeTiles();
    }
    private String themeTiles() {
        switch (theme()) {
            case PRISON: return Assets.Environment.TILES_PRISON;
            case CAVES: case MINING: return Assets.Environment.TILES_CAVES;
            case CITY: case VAULT: return Assets.Environment.TILES_CITY;
            case HALLS: return Assets.Environment.TILES_HALLS;
            default: return Assets.Environment.TILES_SEWERS;
        }
    }
    @Override public String waterTex() {
        if (roomMirror) return MirrorMapArt.textureKey(roomWater, themeWater(), false);
        FloorSpec floor = spec();
        String asset = resource(floor == null ? null : floor.waterTexture);
        return asset != null ? asset : themeWater();
    }
    private String themeWater() {
        switch (theme()) {
            case PRISON: return Assets.Environment.WATER_PRISON;
            case CAVES: case MINING: return Assets.Environment.WATER_CAVES;
            case CITY: case VAULT: return Assets.Environment.WATER_CITY;
            case HALLS: return Assets.Environment.WATER_HALLS;
            default: return Assets.Environment.WATER_SEWERS;
        }
    }
    @Override public void playLevelMusic() {
        FloorSpec floor = spec();
        String asset = resource(floor == null ? null : floor.music);
        if (!Authority.active() && asset != null) { Music.INSTANCE.play(asset, true); return; }
        switch (theme()) {
            case PRISON: new PrisonLevel().playLevelMusic(); break;
            case CAVES: new CavesLevel().playLevelMusic(); break;
            case CITY: new CityLevel().playLevelMusic(); break;
            case HALLS: new HallsLevel().playLevelMusic(); break;
            case MINING: Music.INSTANCE.play(Assets.Music.CAVES_TENSE, true); break;
            case VAULT: Music.INSTANCE.play(Assets.Music.CITY_TENSE, true); break;
            default: new SewerLevel().playLevelMusic(); break;
        }
    }

    private String resource(String path) {
        if (path == null) return null;
        String qualified = modId() + ":" + path;
        try { return Vfs.resolve(qualified) != null ? qualified : null; }
        catch (IOException error) { report("resource " + qualified, error); return null; }
    }

    private void report(String action, Exception error) {
        ShatteredPixelDungeon.reportException(new IllegalStateException(id + " " + action, error));
    }

    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        ContentBundles.store(bundle, "floor", id, null);
        bundle.put(THEME, theme());
        bundle.put(BOSS, bossId);
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        id = ContentBundles.readId(bundle);
        if (bundle.contains(THEME)) savedTheme = bundle.getEnum(THEME, FloorSpec.Theme.class);
        bossId = bundle.contains(BOSS) ? bundle.getInt(BOSS) : -1;
        super.restoreFromBundle(bundle);
        geometry = true;
    }
}
