package dev.spdmaker.bridge;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.effects.TargetedCell;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.tiles.CustomTilemap;
import com.shatteredpixel.shatteredpixeldungeon.ui.AttackIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.InventoryPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RightClickMenu;
import com.shatteredpixel.shatteredpixeldungeon.ui.TargetHealthIndicator;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGame;
import com.watabou.gltextures.SmartTexture;
import com.watabou.input.PointerEvent;
import com.watabou.noosa.Game;
import com.watabou.noosa.Image;
import com.watabou.noosa.Scene;
import com.watabou.utils.PointF;
import dev.spdmaker.api.Names;

import java.util.BitSet;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Render-thread boundary between vanilla GameScene and the multiplayer controller. */
public final class NativePlay {
    private static Controller controller;
    private static AuthorityStatics foreground;
    private static boolean alchemy;
    private static Runnable finishInterlevel;
    private static int interlevelDepth;
    private static Hero spriteHero;
    private static int spriteTier;
    private static String allySheet, localSheet, localPortrait;
    private static long varianceSeed;
    private static boolean ghostQuestCompleted;
    private static Thread renderThread;
    private static ActorProjection actors;
    private static int previousTargetId;
    private static Char soloInventoryTarget;
    private static TargetHealthIndicator soloTargetHealth;

    public interface Controller {
        void created(GameScene scene);
        boolean leaving();
        void update(GameScene scene, SceneAccess access);
        void finishUpdate(SceneAccess access);
        void updateInterlevel();
        void updateAlchemy(AlchemyScene scene);
        void alchemyAction(int target);
        void alchemyPopulate(List<Item> ingredients);
        void cell(int cell);
        void attack(int actorId);
        void appendAllyExaminations(int cell, List<Object> objects);
        void item(Item item, String action);
        void quickslot(int slot, Item item, String action);
        void bindQuickslot(int slot, Item item);
        void rest(boolean full);
        void search();
        default boolean cancel() { return false; }
        void talent(String name);
        void activateSkill(int buffId);
        SmartTexture weaponTexture(String id);
        SmartTexture assetTexture(String qualifiedPath);
        void releaseAssets();
        int addPauseControls(WndGame window, int width, int height);
    }

    /** An entry in the native examine chooser; not a Hero or an Actor. */
    public interface AllyExamination {
        String name();
        Image portrait();
        void open();
    }

    public interface QuickslotAccess { int roomSlot(); }

    public interface MotionTime { void roomTime(float time); }
    public interface MotionOrigin { void roomPreviousPos(int cell); }
    public interface HeroBuffCache {
        void roomClearBerserk();
        int roomBuffRevision();
    }

    /** Cosmetic snapshot assignment, not a move/spend (which would run game logic). */
    public static void motionFields(Char ch, int previousPos, float time) {
        ((MotionOrigin) ch).roomPreviousPos(previousPos);
        ((MotionTime) ch).roomTime(time);
    }

    public interface SelectorAccess { boolean roomSelectorIs(CellSelector.Listener listener); }

    /** Render-thread lookup view, never mounted into Actor's scheduler, ID allocator or actor maps. */
    public static final class ActorProjection {
        private final Level level = Dungeon.level;
        private final Scene scene = Game.scene();
        private IntMap<Char> byId = new IntMap<>(), pending = new IntMap<>();
        private final Char[] byCell = new Char[level.length()];
        private final IntArray occupied = new IntArray();
        private final Map<Char, Integer> ids = new IdentityHashMap<>();

        private ActorProjection() { }

        private void replace(IntMap<Char> visible) {
            // isAlive() can run vanilla callbacks. Finish filtering while all queries still
            // see the previous complete view; index updates below invoke no actor code.
            pending.clear();
            for (IntMap.Entry<Char> entry : visible) {
                Char actor = entry.value;
                int id = entry.key;
                if (id <= 0 || actor == null || !actor.isAlive() || actor.pos < 0 || actor.pos >= level.length()) continue;
                if (actor != Dungeon.hero && (!level.heroFOV[actor.pos] || actor.invisible > 0)) continue;
                pending.put(id, actor);
            }
            // Actor.pos can already be the *new* cell; clear the cells we actually indexed.
            for (int i = 0; i < occupied.size; i++) byCell[occupied.items[i]] = null;
            occupied.clear();
            for (IntMap.Entry<Char> old : byId) {
                if (pending.get(old.key) != old.value) ids.remove(old.value);
            }
            IntMap<Char> previous = byId;
            byId = pending;
            pending = previous;
            for (IntMap.Entry<Char> entry : byId) {
                if (previous.get(entry.key) != entry.value) ids.put(entry.value, entry.key);
                index(entry.value);
            }
            pending.clear();
        }

        public Char byId(int id) { return byId.get(id); }
        public Char atCell(int cell) { return cell >= 0 && cell < byCell.length ? byCell[cell] : null; }
        public HashSet<Char> chars() { return new HashSet<>(ids.keySet()); }
        private int id(Char ch) { return ids.getOrDefault(ch, 0); }

        private void index(Char actor) {
            Char at = byCell[actor.pos];
            if (at == null) occupied.add(actor.pos);
            if (at == null || actor == Dungeon.hero || (at != Dungeon.hero && id(actor) < id(at))) {
                byCell[actor.pos] = actor;
            }
        }

        private void changedCell(Char actor, int from) {
            if (!ids.containsKey(actor)) return;
            if (byCell[from] == actor) {
                byCell[from] = null;
                for (Char other : byId.values()) {
                    if (other != actor && other.pos == from && other.isAlive()) index(other);
                }
            }
            if (actor.isAlive() && (actor == Dungeon.hero || level.heroFOV[actor.pos])) index(actor);
        }
    }

    public interface AlchemyAccess {
        void roomWorkbench(List<Item> inputs, List<Item> outputs, List<Integer> costs,
                           int energy, int toolkitEnergy, boolean canRepeat, boolean choosing);
        void roomInputClicked(AlchemyItemSlot input);
        void roomInput(AlchemyItemSlot input);
        void roomOutput(AlchemyItemSlot output);
        void roomCombine(AlchemyCombine button);
    }

    public interface AlchemyItemSlot { void item(Item item); }
    public interface AlchemyCombine { void enable(boolean enabled, int cost); }

    public interface SceneAccess {
        boolean inventoryVisible();
        void addMob(Mob mob);
        void addHeap(Heap heap);
        void addBlob(Blob blob);
        void addTarget(TargetedCell cell);
        void addAlly(HeroSprite sprite);
        void addCustomTile(CustomTilemap tile);
        void addCustomTerrain(CustomTilemap tile);
        void addCustomWall(CustomTilemap tile);
        void rebuildCustomTiles();
        // Synchronous, borrowed sets in level cell coordinates.
        void updateTerrainCells(BitSet cells);
        void updateFeatureCells(BitSet cells);
        void updateFogCells(BitSet cells);
        void addPartyMapOverlay(com.watabou.noosa.Group overlay);
        int partyHudBounds(List<com.watabou.utils.RectF> occupied);
        com.shatteredpixel.shatteredpixeldungeon.ui.Window topWindow();
    }

    public interface TileCells { void roomUpdateTileCells(BitSet cells); }
    public interface FogCells { void roomUpdateFogCells(BitSet cells); }
    public interface WallCells { void roomUpdateWallCells(BitSet cells); }

    private NativePlay() { }

    /** Install an empty client bank after the previous scene has finished destroying its views. */
    public static void begin(Controller owner) {
        if (controller != null) throw new IllegalStateException("A graphical room is already active");
        Authority.checkRenderLane();
        AuthorityStatics bank = new AuthorityStatics();
        bank.mount();
        Dungeon.customSeedText = "";
        InterlevelScene.mode = InterlevelScene.Mode.NONE;
        foreground = bank;
        ghostQuestCompleted = false;
        renderThread = Thread.currentThread();
        soloInventoryTarget = InventoryPane.lastTarget;
        soloTargetHealth = TargetHealthIndicator.instance;
        InventoryPane.lastTarget = null;
        TargetHealthIndicator.instance = null;
        controller = owner;
    }

    public static void openAlchemy() {
        if (!active()) throw new IllegalStateException("No room for alchemy");
        alchemy = true;
        discardTargeting();
        ShatteredPixelDungeon.switchNoFade(AlchemyScene.class);
    }

    public static boolean alchemyActive() { return active() && alchemy; }

    public static void openInterlevel(InterlevelScene.Mode mode, int depth, Runnable finish) {
        if (!active() || finishInterlevel != null) throw new IllegalStateException("Unexpected room floor transition");
        discardTargeting();
        finishInterlevel = finish;
        interlevelDepth = depth;
        Game.switchScene(InterlevelScene.class, new Game.SceneChangeCallback() {
            @Override public void beforeCreate() {
                InterlevelScene.mode = mode;
                InterlevelScene.curTransition = null;
                InterlevelScene.returnDepth = depth;
            }
            @Override public void afterCreate() { }
        });
    }

    public static boolean interlevelActive() { return active() && finishInterlevel != null; }
    public static int interlevelDepth() { return interlevelDepth; }

    public static boolean finishInterlevel() {
        if (!interlevelActive()) return false;
        Runnable finish = finishInterlevel;
        finishInterlevel = null;
        InterlevelScene.mode = InterlevelScene.Mode.NONE;
        finish.run();
        return true;
    }

    public static void beforeSceneCreate(Scene scene) {
        if (actors != null && actors.scene != scene) discardTargeting();
        if (scene instanceof AlchemyScene && alchemy) return;
        if (scene instanceof InterlevelScene && interlevelActive()) return;
        alchemy = false;
        if (controller != null && !(scene instanceof GameScene)) {
            Controller old = controller;
            finishInterlevel = null;
            controller = null;
            renderThread = null;
            localSheet = localPortrait = null;
            InventoryPane.lastTarget = soloInventoryTarget;
            TargetHealthIndicator.instance = soloTargetHealth;
            soloInventoryTarget = null;
            soloTargetHealth = null;
            try { foreground.unmount(); }
            finally {
                foreground = null;
                old.releaseAssets();
            }
        }
    }

    public static void varianceSeed(long value) { varianceSeed = value; }
    public static long varianceSeed() { return active() ? varianceSeed : Dungeon.seedCurDepth(); }

    public static void ghostQuestCompleted(boolean completed) {
        if (active()) ghostQuestCompleted = completed;
    }

    public static boolean ghostQuestCompleted() { return ghostQuestCompleted; }

    public static Controller controller() { return Authority.active() ? null : controller; }
    public static boolean active() { return controller() != null; }

    /** Whether the string names an owner-qualified PNG, not a content ID or a local file. */
    public static boolean isAssetPath(String qualifiedPath) {
        if (qualifiedPath == null || qualifiedPath.length() > 305 || !qualifiedPath.endsWith(".png")) return false;
        int separator = qualifiedPath.indexOf(':');
        return separator > 0 && separator <= 64 && qualifiedPath.length() - separator - 1 <= 240
                && Names.isModId(qualifiedPath.substring(0, separator))
                && Names.isResourcePath(qualifiedPath.substring(separator + 1));
    }

    /** On the render thread, resolve a room PNG by {@code owner:relative/path.png}; null if unavailable. */
    public static SmartTexture assetTexture(String qualifiedPath) {
        Controller owner = controller();
        // The controller's asset table contains only paths validated at pack admission.
        return owner == null ? null : owner.assetTexture(qualifiedPath);
    }

    public static boolean roomRender() {
        return Thread.currentThread() == renderThread && active() && MirrorBundles.active() == null;
    }

    public static ActorProjection actorProjection() {
        if (!roomRender() || alchemy || finishInterlevel != null || Game.switchingScene()) return null;
        ActorProjection view = actors;
        return view != null && view.scene == Game.scene() && view.level == Dungeon.level ? view : null;
    }

    /** Publish the complete room mirror only, after Bundle restoration is over. */
    public static void projectActors(IntMap<Char> visible) {
        if (!roomRender() || !(Game.scene() instanceof GameScene) || Dungeon.level == null) return;
        ActorProjection view = actors;
        if (view != null && view.scene == Game.scene() && view.level == Dungeon.level
                && view.byCell.length == Dungeon.level.length()) {
            previousTargetId = view.id(QuickSlotButton.lastTarget);
        } else {
            previousTargetId = 0;
            view = new ActorProjection();
        }
        view.replace(visible);
        actors = view;
    }

    public static int projectedActorId(Char actor) {
        ActorProjection view = actorProjection();
        return view == null ? 0 : view.id(actor);
    }

    /** Keep cosmetic movement and death visible to native cell lookups without touching Actor's maps. */
    public static void updateProjectedCell(Char actor, int from) {
        ActorProjection view = actorProjection();
        if (view != null) view.changedCell(actor, from);
    }

    public static boolean validTarget(Char target) {
        return projectedActorId(target) > 0 && target instanceof Mob && target.isActive()
                && target.invisible <= 0 && target.alignment != Char.Alignment.ALLY
                && !Char.hasProp(target, Char.Property.OBJECT)
                && target.sprite != null && target.sprite.parent != null && target.sprite.visible
                && target.pos >= 0 && target.pos < Dungeon.level.length() && Dungeon.level.heroFOV[target.pos];
    }

    public static void refreshTargeting() {
        ActorProjection view = actorProjection();
        if (view == null || TargetHealthIndicator.instance == null || Dungeon.hero == null) return;
        Char target = QuickSlotButton.lastTarget;
        if (!validTarget(target)) {
            target = view.byId(previousTargetId); // A new record may have replaced the same server actor.
            if (!validTarget(target)) target = null;
            QuickSlotButton.cancel();
            setTarget(target);
        }
        if (Dungeon.hero.isAlive()) {
            Dungeon.hero.fieldOfView = Dungeon.level.heroFOV;
            Dungeon.hero.checkVisibleMobs();
        } else {
            QuickSlotButton.cancel();
            setTarget(null);
        }
        AttackIndicator.updateState();
    }

    public static void rememberTarget(Char target) {
        if (target != QuickSlotButton.lastTarget && validTarget(target)) {
            setTarget(target);
            AttackIndicator.updateState();
        }
    }

    private static void setTarget(Char target) {
        QuickSlotButton.lastTarget = target;
        InventoryPane.lastTarget = target;
        if (TargetHealthIndicator.instance != null) TargetHealthIndicator.instance.target(target);
    }

    private static void discardTargeting() {
        QuickSlotButton.cancel();
        setTarget(null);
        actors = null;
        previousTargetId = 0;
    }

    public static boolean hasCellSelector(CellSelector.Listener listener) {
        return listener != null && roomRender() && Game.scene() instanceof SelectorAccess
                && ((SelectorAccess) Game.scene()).roomSelectorIs(listener);
    }

    public static void quickslot(int slot) {
        Controller owner = controller();
        if (owner == null || owner.leaving() || Game.switchingScene() || Dungeon.hero == null
                || !Dungeon.hero.isAlive() || slot < 0 || slot >= QuickSlot.SIZE) return;
        Item item = Dungeon.quickslot.getItem(slot);
        if (item == null || !Dungeon.quickslot.isNonePlaceholder(slot) || !Dungeon.hero.belongings.contains(item)
                || (Dungeon.hero.belongings.lostInventory() && !item.keptThroughLostInventory())) return;
        String action = item.defaultAction();
        if (action != null) owner.quickslot(slot, item, action);
    }

    public static boolean showAllyContextMenu(List<Object> objects) {
        // Vanilla assumes the first object has a gameplay action. A teammate-only cell does not.
        if (objects.isEmpty() || !(objects.get(0) instanceof AllyExamination)) return false;
        GameScene scene = (GameScene) Game.scene();
        String examine = Messages.get(GameScene.class, "examine");
        AllyExamination first = (AllyExamination) objects.get(0);
        boolean single = objects.size() == 1;
        String[] options = new String[objects.size()];
        if (single) options[0] = "_" + examine + "_";
        else for (int i = 0; i < options.length; i++) {
            options[i] = "_" + examine + ":_ " + ((AllyExamination) objects.get(i)).name();
        }
        RightClickMenu menu = new RightClickMenu(single ? first.portrait() : Icons.INFO.get(),
                single ? first.name() : Messages.get(GameScene.class, "multiple"), options) {
            @Override public void onSelect(int index) { GameScene.examineObject(objects.get(index)); }
        };
        scene.addToFront(menu);
        menu.camera = PixelScene.uiCamera;
        PointF mouse = PointerEvent.currentHoverPos();
        PointF pos = menu.camera.screenToCamera((int) mouse.x, (int) mouse.y);
        menu.setPos(pos.x - 3, pos.y - 3);
        return true;
    }

    /** usesTargeting controls vanilla auto-aim, not whether the action opens a cell selector. */
    public static boolean opensItemAim(Item item, String action) {
        return Item.AC_THROW.equals(action) || Wand.AC_ZAP.equals(action) && (item instanceof Wand || item instanceof MagesStaff);
    }

    public static boolean useItem(Item item, Hero hero, String action) {
        Controller connected = controller();
        if (connected == null || hero != Dungeon.hero) return false;
        if (action != null) connected.item(item, action);
        return true;
    }

    public static Hero spriteHero() { return spriteHero == null ? Dungeon.hero : spriteHero; }
    public static int spriteTier(Hero hero) { return spriteHero == hero ? spriteTier : hero.tier(); }

    public static boolean localHeroArt(String sheet, String portrait) {
        if (!active()) return false;
        boolean changed = !java.util.Objects.equals(sheet, localSheet) || !java.util.Objects.equals(portrait, localPortrait);
        localSheet = sheet;
        localPortrait = portrait;
        return changed;
    }

    public static String heroSpriteSheet(HeroClass type) {
        if (!active()) return type.spritesheet();
        HeroClass base = HeroArchetypes.base(type);
        String asset = spriteHero != null ? allySheet : Dungeon.hero != null && type == Dungeon.hero.heroClass ? localSheet : null;
        return MirrorMapArt.textureKey(asset, base.spritesheet(), true);
    }

    public static Image roomPortrait(HeroClass type, int tier, String portrait) {
        SmartTexture texture = assetTexture(portrait);
        return texture == null ? HeroSprite.avatar(HeroArchetypes.base(type), tier) : new Image(texture);
    }

    public static Image localHeroPortrait(Hero hero) {
        return active() && hero == Dungeon.hero ? roomPortrait(hero.heroClass, hero.tier(), localPortrait) : null;
    }

    public static HeroSprite allySprite(Hero ally, int tier, String sheet) {
        if (spriteHero != null || !active()) throw new IllegalStateException("Unexpected remote hero sprite construction");
        spriteHero = ally;
        spriteTier = tier;
        allySheet = sheet;
        try { return new HeroSprite(); }
        finally { spriteHero = null; allySheet = null; }
    }
}
