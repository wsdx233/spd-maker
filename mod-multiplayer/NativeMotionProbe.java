package dev.spdmaker.mp.client;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;
import java.lang.reflect.Method;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.ToxicGas;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.plants.Sungrass;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTerrainTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTileSheet;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonWallsTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.FogOfWar;
import com.shatteredpixel.shatteredpixeldungeon.tiles.WallBlockingTilemap;
import com.watabou.gltextures.TextureCache;
import com.watabou.glwrap.Texture;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Scene;
import com.watabou.noosa.tweeners.PosTweener;
import com.watabou.noosa.tweeners.Tweener;
import com.watabou.utils.PointF;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.MirrorTerrain;
import dev.spdmaker.mp.protocol.Wire;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

/** Drives the real sprites and their tweeners without a device or a GL backend. */
public final class NativeMotionProbe {
    public static void run(Wire.Mirror[] packets, int start, int door, int grass, int dark, int lit, int stash,
                           int casualtyCell, int heroId, int ratId, int ratHp, int heroHp, int guardId,
                           int casualtyId, int allyId, int allyFrom, int allyTo) throws Exception {
        NativePlay.Controller controller = proxy(NativePlay.Controller.class, (api, method, args) -> {
            if (method.getName().equals("releaseAssets")) return null;
            throw new AssertionError("unexpected room callback " + method.getName());
        });
        Group art = new Group();
        NativePlay.SceneAccess scene = proxy(NativePlay.SceneAccess.class, (api, method, args) -> {
            if (method.getName().equals("addHeap")) {
                Heap heap = (Heap) args[0];
                heap.sprite = new ItemSprite();
                art.add(heap.sprite);
                heap.sprite.link(heap);
                return null;
            }
            if (method.getName().equals("addBlob") && args[0] instanceof ToxicGas) return null;
            if (method.getName().equals("addAlly")) {
                art.add((HeroSprite) args[0]);
                return null;
            }
            if (!method.getName().equals("addMob")) throw new AssertionError("unexpected scene change " + method.getName());
            Mob mob = (Mob) args[0];
            mob.sprite = mob.sprite();
            art.add(mob.sprite);
            mob.sprite.link(mob);
            mob.sprite.visible = Dungeon.level.heroFOV[mob.pos];
            return null;
        });
        Game previous = Game.instance;
        Camera camera = Camera.main;
        float elapsed = Game.elapsed, clock = Game.timeTotal;
        NativePlay.begin(controller);
        try {
            new Game(null, null);
            Camera.main = new Camera(0, 0, 320, 240, 1f);
            art.camera = Camera.main;
            MirrorState state = MirrorState.apply(null, packets[0]);
            NativeMirror mirror = new NativeMirror();
            NativeEffects effects = new NativeEffects();
            mirror.install(state);
            CharSprite hero = new HeroSprite();
            art.add(hero);
            JSONObject wireMap = new JSONObject(new String(state.section(MirrorState.MAP), StandardCharsets.UTF_8));
            check(wireMap.getJSONArray("map").getInt(door) == MirrorTerrain.UNKNOWN
                            && wireMap.getJSONArray("map").getInt(grass) == MirrorTerrain.UNKNOWN,
                    "unseen door or high grass was sent as geometry");
            check(!Dungeon.level.heroFOV[door] && !Dungeon.level.heroFOV[grass]
                            && MirrorTerrain.get(Dungeon.level)[door] == MirrorTerrain.UNKNOWN
                            && Dungeon.level.solid[door], "unknown cell was not a safe, non-rendering sentinel");
            check(Dungeon.level.heaps.get(stash) == null && Dungeon.level.plants.get(stash) == null
                    && Dungeon.level.traps.get(stash) == null && Dungeon.level.blobs.isEmpty()
                    && mirror.actor(guardId) == null, "unknown feature escaped the wire");
            visuals(door, grass, stash, 0);

            state = MirrorState.apply(state, packets[1]);
            NativeMirror.Frame frame = begin(mirror, effects, scene, state);
            check(Dungeon.level.map[door] == Terrain.OPEN_DOOR && Dungeon.level.heroFOV[grass]
                    && Dungeon.hero.fieldOfView[grass], "door or fog was still stale at takeoff");
            visuals(door, grass, stash, 1);
            Heap rememberedChest = Dungeon.level.heaps.get(stash);
            check(rememberedChest != null && rememberedChest.seen && rememberedChest.type == Heap.Type.CHEST
                            && rememberedChest.peek().getClass() != com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingStone.class
                            && Dungeon.level.plants.get(stash) instanceof Sungrass && Dungeon.level.traps.get(stash).active,
                    "static features were not revealed together or the chest disclosed its contents");
            Blob gas = Dungeon.level.blobs.get(ToxicGas.class);
            check(gas != null && gas.cur[stash] == 10 && gas.cur[dark] == 0, "visible gas was late or hidden density leaked");
            check(frame.actor(guardId) != null && frame.actor(guardId).sprite.visible && frame.actor(guardId).HP == ratHp
                    && frame.actor(casualtyId) != null && frame.actor(casualtyId).isAlive()
                    && Dungeon.level.heaps.get(casualtyCell) == null,
                    "same-turn combat HP, death, or drop arrived before the move completed");
            check(mirror.actor(heroId).HP == heroHp, "snapshot HP arrived before the move completed");
            tween(effects, frame, scene, hero, "motion", start, door);
            check(mirror.actor(heroId).HP == heroHp - 1, "health cue did not play after the move");
            check(frame.actor(guardId).HP == ratHp - 1 && frame.actor(casualtyId).HP == 0
                    && Dungeon.level.heaps.get(casualtyCell) == null, "combat cues or drop timing changed: guard="
                    + frame.actor(guardId).HP + ", casualty=" + frame.actor(casualtyId).HP);
            finish(mirror, effects, frame, scene);
            check(mirror.actor(casualtyId) == null && Dungeon.level.heaps.get(casualtyCell) != null,
                    "death and drop were not committed");

            // Emulate an omitted earlier cosmetic step; a stale actor/sprite must recover at cue.from.
            Dungeon.hero.pos = start;
            hero.place(start);
            state = MirrorState.apply(state, packets[2]);
            frame = begin(mirror, effects, scene, state);
            check(!Dungeon.level.heroFOV[door] && Dungeon.level.map[grass] != Terrain.HIGH_GRASS,
                    "old sight or untrampled grass survived past takeoff");
            visuals(door, grass, stash, 2);
            check(Dungeon.level.heaps.get(stash) == rememberedChest && rememberedChest.sprite.visible
                    && Dungeon.level.plants.get(stash) instanceof Sungrass && Dungeon.level.traps.get(stash).active
                    && Dungeon.level.map[stash] == Terrain.TRAP && Dungeon.level.blobs.isEmpty(),
                    "unseen changes replaced grey static memory or moving gas survived behind it");
            tween(effects, frame, scene, hero, "motion", door, grass);
            finish(mirror, effects, frame, scene);

            check(mirror.actor(ratId) == null && !Dungeon.level.heroFOV[dark] && !Dungeon.level.heroFOV[lit],
                    "rat was already visible to the old mirror");
            state = MirrorState.apply(state, packets[3]);
            frame = begin(mirror, effects, scene, state);
            Mob rat = (Mob) frame.actor(ratId);
            check(rat != null && rat.sprite.visible && rat.HP == ratHp, "rat flashed in or got final HP before its motion");
            CharSprite ratArt = rat.sprite;
            GameScene flightScene = new GameScene();
            Group flights = new Group();
            field(GameScene.class, "effects").set(flightScene, flights);
            field(GameScene.class, "mobs").set(flightScene, art);
            Field sceneField = field(GameScene.class, "scene");
            Object oldScene = sceneField.get(null);
            sceneField.set(null, flightScene);
            try {
                tween(effects, frame, scene, ratArt, "motion", dark, lit);
                check(effects.playing() && rat.HP == ratHp, "projectile did not hold back impact HP");
                Field members = field(Group.class, "members");
                Group flight = (Group) ((List<?>) members.get(flights)).stream().filter(Group.class::isInstance)
                        .findFirst().orElseThrow();
                PosTweener projectile = (PosTweener) ((List<?>) members.get(flight)).stream().filter(PosTweener.class::isInstance)
                        .findFirst().orElseThrow();
                Game.elapsed = projectile.interval / 2;
                Game.timeTotal += Game.elapsed;
                projectile.update();
                effects.replay(frame, scene, 1f);
                check(effects.playing() && rat.HP == ratHp, "impact replayed during flight");
                Game.elapsed = projectile.interval;
                Game.timeTotal += Game.elapsed;
                projectile.update();
                effects.replay(frame, scene, 1f);
                check(rat.HP == ratHp - 1, "impact did not replay using pending FOV after projectile arrival");
            } finally {
                sceneField.set(null, oldScene);
                flights.destroy();
            }
            finish(mirror, effects, frame, scene);
            check(Dungeon.level.heaps.get(stash) == null && Dungeon.level.plants.get(stash) == null
                    && Dungeon.level.traps.get(stash) == null && Dungeon.level.map[stash] == Terrain.EMPTY,
                    "observable changes did not clear remembered features");
            check(mirror.actor(ratId).sprite == ratArt, "committing an arrival replaced its sprite");

            state = MirrorState.apply(state, packets[4]);
            frame = begin(mirror, effects, scene, state);
            tween(effects, frame, scene, ratArt, "jumpTweener", lit, dark);
            finish(mirror, effects, frame, scene);
            check(mirror.actor(ratId) == null && ratArt.parent == null, "departed rat remained visible");

            check(mirror.partySprite(2) == null && MirrorTerrain.unknown(allyTo), "teammate fixture is not hidden");
            frame = begin(mirror, effects, scene, MirrorState.apply(state, packets[5]));
            HeroSprite ally = mirror.partySprite(2);
            check(ally != null && ally.ch == frame.actor(allyId) && Dungeon.level.heroFOV[allyTo]
                    && Dungeon.level.map[allyTo] == Terrain.GRASS && Dungeon.level.heaps.get(allyTo) != null,
                    "teammate movement began without updating shared sight and statics");
            tween(effects, frame, scene, ally, "motion", allyFrom, allyTo);
            finish(mirror, effects, frame, scene);
            check(mirror.partySprite(2) == ally, "teammate sprite was not retained at commit");
        } finally {
            NativePlay.beforeSceneCreate(new Scene());
            Camera.main = camera;
            Game.instance = previous;
            Game.elapsed = elapsed;
            Game.timeTotal = clock;
        }
        System.out.println("PASS native motion: hidden geometry, same-step reveal, grey static memory, and causal combat");
    }

    private static void visuals(int door, int grass, int stash, int stage) throws Exception {
        int width = Dungeon.level.width(), height = Dungeon.level.height();
        DungeonTileSheet.setupVariance(Dungeon.level.length(), 1);
        DungeonTerrainTilemap ground = new DungeonTerrainTilemap();
        DungeonWallsTilemap walls = new DungeonWallsTilemap();
        WallBlockingTilemap blockers = new WallBlockingTilemap();
        int edge = door - width;
        check((ground.image(door % width, door / width) == null) == (stage == 0)
                        && (ground.image(grass % width, grass / width) == null) == (stage == 0),
                "terrain layer drew hidden geometry or missed the revealed door/grass");
        check((walls.image(edge % width, edge / width) == null) == (stage == 0)
                        && (stage != 0 || blockers.image(door % width, door / width) == null),
                "wall layer stitched against unknown terrain or failed to show the revealed edge");

        GL20 previous = Gdx.gl;
        Gdx.gl = proxy(GL20.class, (object, method, args) -> method.getReturnType() == int.class ? 1 : null);
        try {
            FogOfWar fog = new FogOfWar(width, height);
            Pixmap pixels = fog.texture.bitmap;
            String key = "FogOfWar" + pixels.getWidth() + "x" + pixels.getHeight();
            try {
                Method texture = FogOfWar.class.getDeclaredMethod("updateTexture", boolean[].class,
                        boolean[].class, boolean[].class);
                texture.setAccessible(true);
                texture.invoke(fog, Dungeon.level.heroFOV, Dungeon.level.visited, Dungeon.level.mapped);
                if (stage == 0) {
                    check(fogAlpha(pixels, door, width) == 255 && fogAlpha(pixels, grass, width) == 255,
                            "unknown geometry was not under opaque fog");
                    // The native incremental path skips invisible cells: verify that the room writes them.
                    pixels.drawPixel((door % width) * 2, (door / width) * 2, 0);
                    fog.updateFog(door, 0);
                    texture.invoke(fog, Dungeon.level.heroFOV, Dungeon.level.visited, Dungeon.level.mapped);
                    check(fogAlpha(pixels, door, width) == 255, "incremental fog left an unknown cell transparent");
                } else if (stage == 1) {
                    check(fogAlpha(pixels, stash, width) == 0, "newly visible statics remained fogged at takeoff");
                } else {
                    int alpha = fogAlpha(pixels, stash, width);
                    check(alpha > 0 && alpha < 255, "remembered cell was not under native grey fog");
                }
            } finally {
                TextureCache.remove(key);
            }
        } finally {
            Texture.clear();
            Gdx.gl = previous;
        }
    }

    private static int fogAlpha(Pixmap bitmap, int cell, int width) {
        return bitmap.getPixel((cell % width) * 2, (cell / width) * 2) & 0xff;
    }

    private static NativeMirror.Frame begin(NativeMirror mirror, NativeEffects effects, NativePlay.SceneAccess scene,
                                            MirrorState state) throws Exception {
        NativeMirror.Frame frame = mirror.frame(state);
        effects.prepare(frame);
        effects.replay(frame, scene, 1f);
        check(effects.playing(), "authority sent no playable motion");
        return frame;
    }

    private static void finish(NativeMirror mirror, NativeEffects effects, NativeMirror.Frame frame,
                               NativePlay.SceneAccess scene) throws Exception {
        check(!effects.playing(), "motion did not finish its native timeline");
        mirror.commit(frame, scene, effects);
        effects.committed();
    }

    private static void tween(NativeEffects effects, NativeMirror.Frame frame, NativePlay.SceneAccess scene,
                              CharSprite sprite, String fieldName, int from, int to) throws Exception {
        Field field = field(CharSprite.class, fieldName);
        Tweener motion = (Tweener) field.get(sprite);
        PointF start = sprite.worldToCamera(from), end = sprite.worldToCamera(to);
        check(motion != null && at(sprite, start), "sprite did not start a native tween at the event origin");
        Game.elapsed = motion.interval / 3;
        Game.timeTotal += Game.elapsed;
        motion.update();
        effects.replay(frame, scene, 1f);
        check(effects.playing() && field.get(sprite) == motion && !at(sprite, start) && !at(sprite, end),
                "motion did not interpolate or was cancelled mid-step");
        Game.elapsed = motion.interval;
        Game.timeTotal += Game.elapsed;
        motion.update();
        effects.replay(frame, scene, 1f);
        check(field.get(sprite) == null && at(sprite, end), "motion failed to complete at the destination");
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static boolean at(CharSprite sprite, PointF point) {
        return Math.abs(sprite.x - point.x) < .01f && Math.abs(sprite.y - point.y) < .01f;
    }

    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static void check(boolean condition, String failure) {
        if (!condition) throw new AssertionError(failure);
    }
}
