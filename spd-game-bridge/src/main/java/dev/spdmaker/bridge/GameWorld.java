package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.effects.CellEmitter;
import com.shatteredpixel.shatteredpixeldungeon.effects.FloatingText;
import com.shatteredpixel.shatteredpixeldungeon.effects.Lightning;
import com.shatteredpixel.shatteredpixeldungeon.effects.Speck;
import com.shatteredpixel.shatteredpixeldungeon.effects.Flare;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTitledMessage;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.PointF;
import com.watabou.utils.Random;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModData;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.world.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

/** Binds the portable API to the mounted authoritative hero and floor. */
public final class GameWorld implements World {
    private static final ThreadLocal<GameWorld> PRESENTING = new ThreadLocal<>();
    private final String modId;
    private final Thread owner = Thread.currentThread();
    private final Level mountedLevel = Dungeon.level;
    private final Hero mountedHero = Dungeon.hero;
    final Level level;
    final Hero hero;
    private final Generation generation;
    private final boolean room = Authority.active();
    private final Authority.Member member = Authority.currentMember();
    private final int depth = Dungeon.depth, branch = Dungeon.branch;
    private final GameRandom rng = new NativeRandom();

    private GameWorld(String modId) {
        this(modId, Dungeon.level, null);
    }

    private GameWorld(String modId, Level level, Generation generation) {
        if (modId != null && !Names.isModId(modId)) throw new IllegalArgumentException("Invalid mod namespace: " + modId);
        this.modId = modId;
        this.level = level;
        this.generation = generation;
        this.hero = generation == null ? mountedHero : null;
        check();
    }

    public static GameWorld world() { return world(null); }
    public static GameWorld world(String modId) { return new GameWorld(modId); }
    public static ActorHandle actor(Char ch) { return ch == null ? null : world().view(ch); }
    public static HeroHandle hero(Hero hero) { return hero == null ? null : world().viewHero(hero); }
    public static ItemHandle item(Item item) { return item == null ? null : world().viewItem(item); }
    public static BuffHandle buff(Buff buff) { return buff == null ? null : world().viewBuff(buff); }

    public static ActionContext context(String modId, Char ch, ModState state) {
        GameWorld world = world(Objects.requireNonNull(modId, "modId"));
        return world.actionContext(ch == null ? world.hero : ch, state);
    }

    static Generation generation(String modId, Level level) {
        return new Generation(Objects.requireNonNull(modId, "modId"), Objects.requireNonNull(level, "level"));
    }

    static final class Generation implements AutoCloseable {
        private final GameWorld world;
        private boolean open = true;

        private Generation(String modId, Level level) { world = new GameWorld(modId, level, this); }
        ActionContext context() { return world.actionContext(null, null); }
        @Override public void close() { open = false; }
    }

    private ActionContext actionContext(Char ch, ModState state) {
        GameWorld world = this;
        ActorHandle actor = view(ch);
        return new ActionContext() {
            @Override public String modId() { return modId; }
            @Override public World world() { world.check(); return world; }
            @Override public ActorHandle actor() { world.check(); return actor; }
            @Override public GameRandom rng() { world.check(); return world.rng; }
            @Override public ModState state() { return world.guard(state); }
        };
    }

    private boolean mounted() {
        return (generation == null || generation.open && Thread.currentThread() == owner)
                && MirrorBundles.active() == null && (room || !NativePlay.active()) && Authority.active() == room
                && Dungeon.level == mountedLevel && Dungeon.hero == mountedHero && Dungeon.depth == depth && Dungeon.branch == branch
                && (!room || Authority.currentMember() == member);
    }

    void check() {
        if ((Thread.currentThread() != owner && PRESENTING.get() != this) || !mounted()) {
            throw new IllegalStateException("The authoritative dungeon context is no longer current");
        }
    }

    Level floor() {
        check();
        if (level == null) throw new IllegalStateException("No dungeon floor is loaded");
        return level;
    }

    void validateCell(int cell) {
        if (cell < 0 || cell >= floor().length()) throw new IllegalArgumentException("Cell outside the map: " + cell);
    }

    static int nonnegative(int value, String name) {
        if (value < 0) throw new IllegalArgumentException(name + " must not be negative");
        return value;
    }

    static float nonnegative(float value, String name) {
        if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException(name + " must be finite and nonnegative");
        return value;
    }

    boolean graphical() { return generation == null && !room && Game.instance != null && Game.scene() instanceof GameScene; }
    ActorHandle view(Char ch) { return ch == null ? null : ch instanceof Hero ? viewHero((Hero) ch) : new GameActor(this, ch); }
    HeroHandle viewHero(Hero h) { return h == null ? null : new GameHero(this, h); }
    ItemHandle viewItem(Item item) { return item == null ? null : new GameItem(this, item); }
    BuffHandle viewBuff(Buff buff) { return buff == null ? null : new GameBuff(this, buff); }

    static String id(Object obj) {
        if (obj == null) return null;
        String registered = ContentBundles.id(obj);
        return registered == null ? VanillaIds.id(obj) : registered;
    }

    String resolve(String id) {
        if (Names.isQualifiedId(id)) return id;
        if (modId != null && id != null && Names.isQualifiedId(modId + ":" + id)) return modId + ":" + id;
        throw new IllegalArgumentException("Expected a qualified content ID: " + id);
    }

    ModState guard(ModState data) {
        check();
        if (data == null) return null;
        return new ModState() {
            @Override public String get(String key) { check(); return data.get(key); }
            @Override public void put(String key, String value) { check(); data.put(key, value); }
            @Override public boolean remove(String key) { check(); return data.remove(key); }
            @Override public Set<String> keys() { check(); return data.keys(); }
        };
    }

    ModState state(Object obj) {
        return guard(obj instanceof ContentBundles.Content ? ((ContentBundles.Content) obj).state() : null);
    }

    ModData scoped(ModData data) {
        check();
        if (modId == null) throw new IllegalStateException("Persistent data requires a mod-scoped action context");
        if (data == null) throw new IllegalStateException("Persistent data is not available");
        ModData local = data.scoped(modId);
        return new ModData() {
            @Override public String get(String key) { check(); return local.get(key); }
            @Override public void put(String key, String value) { check(); local.put(key, value); }
            @Override public boolean remove(String key) { check(); return local.remove(key); }
            @Override public Set<String> keys() { check(); return local.keys(); }
            @Override public ModData scoped(String namespace) {
                check();
                if (!modId.equals(namespace)) throw new IllegalArgumentException("Data already scoped to " + modId);
                return this;
            }
        };
    }

    @Override public int depth() { check(); return depth; }
    @Override public int branch() { check(); return branch; }
    @Override public String levelId() { check(); return id(level); }
    @Override public int width() { check(); return level == null ? 0 : level.width(); }
    @Override public int height() { check(); return level == null ? 0 : level.height(); }
    @Override public int cell(int x, int y) {
        int width = width();
        return x < 0 || x >= width || y < 0 || y >= height() ? -1 : y * width + x;
    }
    @Override public int x(int cell) { validateCell(cell); return cell % level.width(); }
    @Override public int y(int cell) { validateCell(cell); return cell / level.width(); }
    @Override public int distance(int a, int b) { validateCell(a); validateCell(b); return level.distance(a, b); }
    @Override public List<Integer> neighbors(int cell) {
        int x = x(cell), y = y(cell);
        List<Integer> result = new ArrayList<>(8);
        for (int row = Math.max(0, y - 1); row <= Math.min(y + 1, level.height() - 1); row++) {
            for (int col = Math.max(0, x - 1); col <= Math.min(x + 1, level.width() - 1); col++) {
                if (col != x || row != y) result.add(row * level.width() + col);
            }
        }
        return List.copyOf(result);
    }
    @Override public String terrain(int cell) { validateCell(cell); return VanillaIds.terrainId(level.map[cell]); }
    @Override public void setTerrain(int cell, String terrainId) {
        validateCell(cell);
        String id = resolve(terrainId);
        Integer terrain = VanillaIds.terrain(id);
        if (terrain == null && id.startsWith("vanilla:") && !id.startsWith("vanilla:terrain_"))
            terrain = VanillaIds.terrain("vanilla:terrain_" + id.substring("vanilla:".length()));
        if (!level.insideMap(cell) || terrain == null) throw new IllegalArgumentException("Invalid terrain or border cell");
        if ((terrain == Terrain.TRAP || terrain == Terrain.SECRET_TRAP || terrain == Terrain.INACTIVE_TRAP)
                && level.traps.get(cell) == null) throw new IllegalArgumentException("Use placeTrap to create a trap");
        Level.set(cell, terrain, level);
        if (generation == null) {
            GameScene.updateMap(cell);
            observe();
        }
    }
    @Override public boolean isPassable(int cell) { validateCell(cell); return level.passable[cell]; }
    @Override public boolean inFov(int cell) {
        validateCell(cell);
        return level.heroFOV != null && level.heroFOV[cell];
    }
    @Override public Ballistics ballistica(int from, int to, int flags) {
        validateCell(from);
        validateCell(to);
        if ((flags & ~(PROJECTILE | IGNORE_SOFT_SOLID)) != 0) throw new IllegalArgumentException("Unknown ballistics flags");
        if (generation != null) return null;
        if (from == to) return new Ballistics(List.of(from), from, 0);
        Ballistica result = new Ballistica(from, to, flags);
        return new Ballistics(result.path, result.collisionPos, result.dist);
    }

    @Override public HeroHandle hero() { check(); return viewHero(hero); }
    private Char at(int cell) {
        if (generation == null) return Actor.findChar(cell);
        for (Mob mob : level.mobs) if (mob.pos == cell && mob.isAlive()) return mob;
        return null;
    }
    @Override public ActorHandle actorAt(int cell) { validateCell(cell); return view(at(cell)); }
    @Override public ActorHandle findActor(int actorId) {
        check();
        if (level == null) return null;
        if (generation != null) {
            for (Mob mob : level.mobs) if (mob.id() == actorId) return view(mob);
            return null;
        }
        Actor actor = Actor.findById(actorId);
        return actor instanceof Char ? view((Char) actor) : null;
    }
    @Override public List<ActorHandle> mobs() { return mobsInRange(-1, 0); }
    @Override public List<ActorHandle> mobsInRadius(int cell, int radius) {
        validateCell(cell);
        return mobsInRange(cell, nonnegative(radius, "radius"));
    }
    private List<ActorHandle> mobsInRange(int cell, int radius) {
        check();
        if (level == null) return List.of();
        List<Mob> matches = new ArrayList<>();
        for (Mob mob : level.mobs) if (mob.isAlive() && (cell == -1 || level.distance(cell, mob.pos) <= radius)) matches.add(mob);
        matches.sort(Comparator.comparingInt(Actor::id));
        List<ActorHandle> result = new ArrayList<>(matches.size());
        for (Mob mob : matches) result.add(view(mob));
        return List.copyOf(result);
    }

    @Override public ActorHandle spawnMob(String mobId, int cell, MobOptions options) {
        validateCell(cell);
        Objects.requireNonNull(options, "options");
        String id = resolve(mobId);
        if (!level.insideMap(cell) || at(cell) != null || level.solid[cell]) return null;
        Class<? extends Mob> type = VanillaIds.type(id, Mob.class);
        Mob mob;
        if (type != null) mob = Reflection.newInstance(type);
        else if (ModRuntime.npc(id) != null) mob = new RegisteredNpc(id);
        else {
            var spec = ModRuntime.mob(id);
            mob = spec == null ? null : new RegisteredMob(spec);
        }
        if (mob == null || (!level.passable[cell] && !(mob.flying && level.avoid[cell]))
                || (Char.hasProp(mob, Char.Property.LARGE) && !level.openSpace[cell])) return null;
        if (options.hp != null) mob.HP = mob.HT = options.hp;
        if (options.alignment != null && !(mob instanceof RegisteredNpc)) mob.alignment = Char.Alignment.valueOf(options.alignment.name());
        mob.pos = cell;
        if (generation != null) level.mobs.add(mob);
        else {
            GameScene.add(mob);
            if (Actor.findById(mob.id()) != mob) Actor.addDelayed(mob, (float) Math.ceil(Actor.now()) - Actor.now());
        }
        return view(mob);
    }

    @Override public ItemHandle dropItem(String itemId, int cell, ItemOptions options) {
        validateCell(cell);
        if (!level.insideMap(cell) || level.solid[cell]) return null;
        Item item = GameItem.create(this, itemId, options);
        if (item == null) return null;
        Heap heap = level.drop(item, cell);
        if (level.heaps.get(heap.pos) != heap) return null;
        if (heap.items.contains(item)) return viewItem(item);
        for (Item candidate : heap.items) if (candidate.isSimilar(item)) return viewItem(candidate);
        return null;
    }
    @Override public boolean placeTrap(String trapId, int cell, boolean visible) {
        validateCell(cell);
        return LevelFeatures.placeTrap(level, resolve(trapId), cell, visible) != null;
    }
    @Override public boolean placePlant(String plantId, int cell) {
        validateCell(cell);
        return LevelFeatures.placePlant(level, resolve(plantId), cell) != null;
    }
    @Override public boolean seedBlob(String blobId, int cell, int amount) {
        validateCell(cell);
        return LevelFeatures.seedBlob(level, resolve(blobId), cell, amount) != null;
    }

    void observe() {
        if (hero != null && level.heroFOV != null && (room || graphical())) {
            Dungeon.observe();
            GameScene.updateFog();
        }
    }
    @Override public boolean transitTo(int depth, int branch, int targetCell) {
        floor();
        if (!transitDestination(depth, branch) || targetCell < -1 || hero == null || !hero.isAlive()
                || !Dungeon.interfloorTeleportAllowed()) return false;
        if (room) return Authority.requestTransit(hero, depth, branch, targetCell) == null;
        if (!graphical()) return false;
        Events.LevelTransition transition = GameEvents.levelTransition(hero, depth, branch);
        if (transition != null && (transition.cancelled() || !transitDestination(transition.toDepth(), transition.toBranch())))
            return false;
        int destinationDepth = transition == null ? depth : transition.toDepth();
        int destinationBranch = transition == null ? branch : transition.toBranch();
        int destinationCell = destinationDepth == depth && destinationBranch == branch ? targetCell : -1;
        present(() -> {
            if (!Dungeon.interfloorTeleportAllowed()) return;
            InterlevelScene.returnDepth = destinationDepth;
            InterlevelScene.returnBranch = destinationBranch;
            InterlevelScene.returnPos = destinationCell;
            InterlevelScene.mode = InterlevelScene.Mode.RETURN;
            ShatteredPixelDungeon.switchNoFade(InterlevelScene.class);
        });
        return true;
    }

    private boolean transitDestination(int depth, int branch) {
        return branch == 0 && depth >= 1 && depth <= 26 || FloorRoutes.at(depth, branch) != null;
    }

    @Override public void log(String text, LogStyle style) {
        check();
        Objects.requireNonNull(text, "text");
        if (!room && !graphical()) return;
        // GLog's style methods retain their native markup and room capture.
        switch (Objects.requireNonNull(style, "style")) {
            case POSITIVE: GLog.p(text); break;
            case NEGATIVE: GLog.n(text); break;
            case WARNING: GLog.w(text); break;
            case HIGHLIGHT: GLog.h(text); break;
            default: GLog.i(text);
        }
    }
    @Override public void floatingText(int cell, String text, int rgb) {
        validateCell(cell);
        if (generation != null) return;
        Objects.requireNonNull(text, "text");
        Char actor = Actor.findChar(cell);
        if (room) {
            if (actor != null) RoomEffects.status(actor, rgb, text, -1);
        } else if (graphical()) {
            present(() -> {
                PointF point = DungeonTilemap.tileCenterToWorld(cell);
                FloatingText.show(point.x, point.y, text, rgb);
            });
        }
    }
    @Override public boolean sound(String soundId, float pitch, float volume) {
        check();
        String asset = VanillaIds.sound(resolve(soundId));
        nonnegative(pitch, "pitch");
        nonnegative(volume, "volume");
        if (generation != null || asset == null || pitch == 0 || !room && !graphical()) return false;
        if (room) RoomAudio.play(asset, volume, volume, pitch);
        else Sample.INSTANCE.play(asset, volume, pitch);
        return true;
    }
    @Override public boolean vfx(String vfxId, int fromCell, int toCell, int rgb) {
        validateCell(fromCell);
        validateCell(toCell);
        if (generation != null) return false;
        String effect = Objects.requireNonNull(vfxId, "vfxId").toLowerCase(Locale.ROOT);
        if (effect.startsWith("vanilla:")) effect = effect.substring(8);
        if ("flash".equals(effect)) {
            if (!room && !graphical()) return false;
            GameScene.flash(rgb & 0xffffff);
            return true;
        }
        if ("flare".equals(effect)) {
            if (room) RoomVisuals.flare(toCell, 6, 20f, .6f, 0f, true,
                    ((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f);
            else if (graphical()) present(() -> {
                if (hero.sprite != null && hero.sprite.parent != null)
                    new Flare(6, 20f).color(rgb & 0xffffff, true)
                            .show(hero.sprite.parent, DungeonTilemap.tileCenterToWorld(toCell), .6f);
            });
            else return false;
            return true;
        }
        if ("lightning".equals(effect)) {
            if (room) RoomEffects.lightningCross(fromCell, toCell);
            else if (graphical()) present(() -> {
                if (hero.sprite != null && hero.sprite.parent != null)
                    hero.sprite.parent.add(new Lightning(fromCell, toCell, null));
            });
            else return false;
            return true;
        }
        final int particle;
        switch (effect) {
            case "explosion": particle = Speck.ROCK; break;
            case "spark": case "sparks": particle = Speck.STAR; break;
            case "smoke": particle = Speck.SMOKE; break;
            case "heal": particle = Speck.HEALING; break;
            case "steam": particle = Speck.STEAM; break;
            case "bone": particle = Speck.BONE; break;
            case "dust": particle = Speck.DUST; break;
            case "stink": particle = Speck.STENCH; break;
            case "forge": particle = Speck.FORGE; break;
            case "evoke": particle = Speck.EVOKE; break;
            case "change": particle = Speck.CHANGE; break;
            case "question": particle = Speck.QUESTION; break;
            case "up": particle = Speck.UP; break;
            case "slow": particle = Speck.DOWN; break;
            case "confusion": particle = Speck.CONFUSION; break;
            case "poison": particle = Speck.TOXIC; break;
            case "paralysis": particle = Speck.PARALYSIS; break;
            case "discover": particle = Speck.DISCOVER; break;
            case "bubble": particle = Speck.BUBBLE; break;
            default: return false;
        }
        if (room) CellEmitter.center(toCell).burst(Speck.factory(particle), 8);
        else if (graphical()) present(() -> CellEmitter.center(toCell).burst(Speck.factory(particle), 8));
        else return false;
        return true;
    }
    @Override public void shake(float intensity, float duration) {
        check();
        nonnegative(intensity, "intensity");
        nonnegative(duration, "duration");
        if (generation != null) return;
        if (room) RoomVisuals.shake(intensity, duration);
        else if (graphical()) present(() -> Camera.main.shake(intensity, duration));
    }
    @Override public ModData dungeonData() { check(); return scoped(ModDataComponent.dungeon()); }
    @Override public ModData levelData() { return scoped(((ModDataComponent.Holder) floor()).spdBridge$modData()); }
    @Override public boolean isChallengeActive(String id) {
        check();
        String resolved = resolve(id);
        Integer mask = VanillaIds.challenge(resolved);
        return mask != null ? Dungeon.isChallenged(mask) : ModProgress.isChallengeActive(resolved);
    }
    @Override public boolean unlockBadge(String id) {
        check();
        if (generation != null || room) return false;
        String resolved = resolve(id);
        if (ModRuntime.badge(resolved) != null) return ModProgress.unlockBadge(resolved);
        Object badge = VanillaIds.value(resolved);
        if (!(badge instanceof Badges.Badge)) return false;
        Badges.unlock((Badges.Badge) badge);
        return true;
    }

    private void present(Runnable action) {
        if (!graphical()) throw new IllegalStateException("This action requires the active game scene");
        Game.runOnRenderThread(() -> deliver(action));
    }
    private boolean available() { return mounted() && hero != null && hero.isAlive() && (room || graphical()); }
    private void deliver(Runnable action) {
        if (!available()) return;
        GameWorld previous = PRESENTING.get();
        PRESENTING.set(this);
        try { action.run(); }
        finally {
            if (previous == null) PRESENTING.remove(); else PRESENTING.set(previous);
        }
    }
    private void requireRoomPrompt(boolean accepted) {
        if (!accepted) throw new IllegalStateException("This interaction requires an active room prompt");
    }
    @Override public void showMessage(String title, String body) {
        check();
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(body, "body");
        if (room) requireRoomPrompt(RoomPrompts.options(hero, null, title, body, new String[]{"OK"}, index -> { }));
        else present(() -> GameScene.show(new WndTitledMessage(null, title, body)));
    }
    @Override public void showOptions(String title, String body, List<String> choices, IntConsumer callback) {
        check();
        Objects.requireNonNull(callback, "callback");
        String[] labels = List.copyOf(choices).toArray(new String[0]);
        if (labels.length == 0) throw new IllegalArgumentException("An option prompt requires choices");
        IntConsumer select = index -> {
            if (index >= 0 && index < labels.length) deliver(() -> callback.accept(index));
        };
        if (room) requireRoomPrompt(RoomPrompts.options(hero, null, title, body, labels,
                index -> { if (index != null) select.accept(index); }));
        else present(() -> GameScene.show(new WndOptions(title, body, labels) {
            @Override protected void onSelect(int index) { select.accept(index); }
        }));
    }
    @Override public void chooseCell(String prompt, IntConsumer callback) {
        floor();
        Objects.requireNonNull(callback, "callback");
        CellSelector.Listener listener = new CellSelector.Listener() {
            @Override public String prompt() { return prompt; }
            @Override public void onSelect(Integer cell) {
                if (cell != null && cell >= 0 && cell < level.length()) deliver(() -> callback.accept(cell));
            }
        };
        if (room) requireRoomPrompt(RoomPrompts.cell(listener));
        else present(() -> GameScene.selectCell(listener));
    }
    @Override public void chooseItem(String prompt, Predicate<ItemHandle> filter, Consumer<ItemHandle> callback) {
        floor();
        Objects.requireNonNull(callback, "callback");
        WndBag.ItemSelector selector = new WndBag.ItemSelector() {
            @Override public String textPrompt() { return prompt; }
            @Override public boolean itemSelectable(Item item) {
                if (!available() || item == null || !hero.belongings.contains(item)) return false;
                boolean[] accepted = {filter == null};
                if (filter != null) deliver(() -> accepted[0] = filter.test(viewItem(item)));
                return accepted[0];
            }
            @Override public void onSelect(Item item) {
                if (itemSelectable(item)) deliver(() -> callback.accept(viewItem(item)));
            }
        };
        if (room) requireRoomPrompt(RoomPrompts.item(hero, null, selector));
        else present(() -> GameScene.selectItem(selector));
    }
    @Override public void openShop(List<ShopEntry> entries) {
        floor();
        List<ShopEntry> offers = List.copyOf(entries);
        List<String> labels = new ArrayList<>(offers.size());
        for (ShopEntry entry : offers) {
            Item item = ContentBundles.newItem(resolve(entry.itemId));
            if (item == null) throw new IllegalArgumentException("Unknown item: " + entry.itemId);
            labels.add(item.name() + " (" + entry.price + " gold)");
        }
        showOptions("Shop", "Choose an item to buy.", labels, index -> {
            ShopEntry offer = offers.get(index);
            Item item = ContentBundles.newItem(resolve(offer.itemId));
            if (item == null) return;
            int price = GameEvents.buy(hero, item, offer.price);
            if (price < 0) return;
            if (Dungeon.gold < price) {
                log("Not enough gold.", LogStyle.WARNING);
            } else {
                StartingInventory.configure(item, offer.options);
                if (StartingInventory.collect(hero.belongings.backpack, item, offer.options.quickslot) == null) {
                    log("There is no room for that item.", LogStyle.WARNING);
                    return;
                }
                hero().addGold(-price);
            }
        });
    }

    private final class NativeRandom implements GameRandom {
        @Override public int nextInt(int min, int max) {
            check();
            if (min > max) throw new IllegalArgumentException("Inverted random range");
            long range = (long) max - min + 1;
            if (range <= Integer.MAX_VALUE) return Random.IntRange(min, max);
            // Rejection sampling combines two native 16-bit draws without signed overflow.
            long limit = (1L << 32) - (1L << 32) % range;
            long sample;
            do { sample = (long) Random.Int(1 << 16) << 16 | Random.Int(1 << 16); } while (sample >= limit);
            return (int) (min + sample % range);
        }
        @Override public int normalInt(int min, int max) {
            check();
            if (min > max) throw new IllegalArgumentException("Inverted random range");
            if ((long) max - min + 1 <= Integer.MAX_VALUE) return Random.NormalIntRange(min, max);
            return (int) (((long) nextInt(min, max) + nextInt(min, max)) / 2);
        }
        @Override public float nextFloat() { check(); return Random.Float(); }
        @Override public boolean chance(float probability) {
            if (!(probability >= 0 && probability <= 1)) throw new IllegalArgumentException("Probability outside [0, 1]");
            return nextFloat() < probability;
        }
    }
}
