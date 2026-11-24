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
import com.shatteredpixel.shatteredpixeldungeon.effects.Ripple;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.LeafParticle;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.plants.Sungrass;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTerrainTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTileSheet;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonWallsTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.FogOfWar;
import com.shatteredpixel.shatteredpixeldungeon.tiles.WallBlockingTilemap;
import com.watabou.gltextures.TextureCache;
import com.watabou.glwrap.Texture;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Scene;
import com.watabou.noosa.particles.Emitter;
import com.watabou.noosa.tweeners.PosTweener;
import com.watabou.noosa.tweeners.Tweener;
import com.watabou.utils.PointF;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.MirrorTerrain;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.mp.protocol.Wire;

/** Drives the real sprites and their tweeners without a device or a GL backend. */
public final class NativeMotionProbe {
    public static void run(Wire.Mirror[] packets, int start, int door, int grass, int dark, int lit, int stash,
                           int casualtyCell, int heroId, int ratId, int ratHp, int heroHp, int guardId,
                           int casualtyId, int allyId, int allyFrom, int allyTo, Wire.Mirror[][] crowds) throws Exception {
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
            if (method.getName().equals("updateTerrainCells") || method.getName().equals("updateFeatureCells")
                    || method.getName().equals("updateFogCells")) return null; // Direct layer tests run in visuals().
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
            byte[] grid = state.section(dev.spdmaker.mp.protocol.MirrorGrid.SEGMENT);
            check(dev.spdmaker.mp.protocol.MirrorGrid.terrain(grid, door) == MirrorTerrain.UNKNOWN
                            && dev.spdmaker.mp.protocol.MirrorGrid.terrain(grid, grass) == MirrorTerrain.UNKNOWN,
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
            consecutiveWalks(packets, scene, art, door, grass);
            boolean serial = Boolean.getBoolean("spd.probe.serialBaseline");
            GameScene cueScene = new GameScene();
            Group emitters = new Group(), ripples = new Group(), mobs = new Group();
            Group healthIndicators = new Group();
            field(GameScene.class, "emitters").set(cueScene, emitters);
            field(GameScene.class, "ripples").set(cueScene, ripples);
            field(GameScene.class, "mobs").set(cueScene, mobs);
            field(GameScene.class, "healthIndicators").set(cueScene, healthIndicators);
            sceneField.set(null, cueScene);
            try {
                for (int i = 0; i < crowds.length; i++) {
                    boolean repeat = i == 3;
                    crowd(crowds[i], scene, art, emitters, ripples, repeat ? 1 : i + 1, repeat, serial, false);
                }
                if (!serial) crowd(crowds[2], scene, art, emitters, ripples, 3, false, false, true);
            } finally {
                sceneField.set(null, oldScene);
                emitters.destroy();
                ripples.destroy();
                mobs.destroy();
                healthIndicators.destroy();
            }
        } finally {
            NativePlay.beforeSceneCreate(new Scene());
            Camera.main = camera;
            Game.instance = previous;
            Game.elapsed = elapsed;
            Game.timeTotal = clock;
        }
        System.out.println("PASS native motion: ground cues, hidden geometry, same-step reveal, grey static memory, and causal combat");
    }

    private static void crowd(Wire.Mirror[] pair, NativePlay.SceneAccess scene, Group art, Group emitters,
                              Group ripples, int enemies, boolean repeat, boolean serial, boolean interrupt) throws Exception {
        MirrorState initial = MirrorState.apply(null, pair[0]);
        NativeMirror mirror = new NativeMirror();
        NativeEffects effects = new NativeEffects();
        mirror.install(initial);
        effects.skipThrough(initial.revision);
        CharSprite[] sprites = new CharSprite[1 + enemies];
        sprites[0] = new HeroSprite();
        art.add(sprites[0]);
        int n = 1;
        for (Mob mob : Dungeon.level.mobs) {
            if (interrupt && n == enemies) {
                // Vanilla Tengu places itself immediately rather than creating a PosTweener.
                mob.sprite = new com.shatteredpixel.shatteredpixeldungeon.sprites.TenguSprite();
                art.add(mob.sprite);
                mob.sprite.link(mob);
            } else scene.addMob(mob);
            sprites[n++] = mob.sprite;
        }
        check(n == sprites.length, "wrong visible enemy count");
        int origin = Dungeon.hero.pos, hp = Dungeon.hero.HP;
        MirrorState state = MirrorState.apply(initial, pair[1]);
        List<RoomEffects.Event> cues = RoomEffects.decode(state.effects, Dungeon.level.length());
        for (RoomEffects.Kind expected : List.of(RoomEffects.Kind.SOUND, RoomEffects.Kind.LINE,
                RoomEffects.Kind.LOG, RoomEffects.Kind.EMO_ICON)) {
            check(cues.stream().anyMatch(c -> c.kind == expected), "missing interleaved cue: " + expected);
        }
        int nextMotion = 1;
        while (nextMotion < cues.size() && !RoomEffects.motion(cues.get(nextMotion).kind)) nextMotion++;
        check(cues.get(0).kind == RoomEffects.Kind.MOVE && mirror.actor(cues.get(0).actor) == Dungeon.hero
                        && nextMotion < cues.size() && mirror.actor(cues.get(nextMotion).actor) instanceof Mob,
                "ground cue fixture is not between the hero and enemy strides");
        List<RoomEffects.Event> interleaved = cues.subList(1, nextMotion);
        check(interleaved.stream().anyMatch(c -> c.kind == RoomEffects.Kind.RIPPLE && c.from == origin + 2),
                "missing independent water ripple");
        check(interleaved.stream().anyMatch(c -> c.kind == RoomEffects.Kind.PARTICLES && c.actor == 0
                        && c.from == origin + 1 && c.particleOrigin() == RoomEffects.ParticleOrigin.CELL
                        && c.particleFactory() == LeafParticle.LEVEL_SPECIFIC), "missing interleaved HighGrass leaves");
        Field members = field(Group.class, "members");
        List<?> particles = (List<?>) members.get(emitters), water = (List<?>) members.get(ripples);
        long particleBaseline = runningEmitters(particles);
        int rippleBaseline = water.size();
        Game.timeTotal = 0;
        NativeMirror.Frame frame = begin(mirror, effects, scene, state);
        long startedEmitters = runningEmitters(particles) - particleBaseline;
        int startedRipples = water.size() - rippleBaseline;
        // CharSprite.move already supplies one ripple at the wet origin, even in serial playback.
        check(startedEmitters == (serial ? 0 : 1) && startedRipples == (serial ? 1 : 2),
                "wrong takeoff effects: emitters=" + startedEmitters + ", ripples=" + startedRipples);
        Field walk = field(CharSprite.class, "motion"), jump = field(CharSprite.class, "jumpTweener");
        if (interrupt) {
            check(effects.motion(sprites[3]) == null && at(sprites[3], sprites[3].worldToCamera(sprites[3].ch.pos)),
                    "instant move did not release its slot at the destination");
            check(effects.motion(sprites[1]) != null && effects.motion(sprites[2]) != null, "missing cleanup fixture walks");
            sprites[1].ch.invisible++;
            art.remove(sprites[2]); // sibling tweener is still in the group
            effects.replay(frame, scene, 1f);
            check(!sprites[1].visible && walk.get(sprites[1]) == null && walk.get(sprites[2]) == null
                            && effects.motion(sprites[1]) == null && effects.motion(sprites[2]) == null,
                    "hidden/detached stride still active");
        }
        check(effects.motion(sprites[0]).to == origin + 1, "second stride displaced first stride at takeoff");
        int ticks = 0, starts = 0;
        Tweener[] previous = new Tweener[sprites.length];
        while (effects.playing() && ticks < 60) {
            // Fixed render clock, one update per active native tween (never sum the tween intervals).
            Game.elapsed = .01f;
            Game.timeTotal += Game.elapsed;
            int running = 0;
            for (int i = 0; i < sprites.length; i++) {
                CharSprite sprite = sprites[i];
                Tweener step = (Tweener) walk.get(sprite);
                if (step == null) step = (Tweener) jump.get(sprite);
                RoomEffects.Event cue = effects.motion(sprite);
                check((step == null) == (cue == null), "route cue disagrees with live stride");
                if (step != null) {
                    running++;
                    if (step != previous[i]) {
                        starts++;
                        check(at(sprite, sprite.worldToCamera(cue.from)) && cue.to == sprite.ch.pos,
                                "stride started away from its route origin");
                    }
                    step.update();
                    if (i == 0 && !serial && !repeat && !interrupt && effects.motion(sprite) == null) {
                        // The hero has arrived, but the rats haven't received their final tick yet.
                        effects.replay(frame, scene, 1f);
                        check(effects.playing() && Dungeon.hero.HP == hp, "commit/impact overtook a rat");
                        if (enemies == 2) check(runningEmitters(particles) == particleBaseline + 1,
                                "battle particles overtook the last enemy stride");
                    }
                }
                previous[i] = step;
            }
            if (ticks == 0) check(running == (serial || interrupt ? 1 : 1 + enemies), "wrong takeoff cohort: " + running);
            ticks++;
            effects.replay(frame, scene, 1f);
            if (repeat && effects.motion(sprites[0]) != null) {
                check(runningEmitters(particles) == particleBaseline + (serial && ticks < 10 ? 0 : 1),
                        "actor-attributed leaves overtook the hero stride");
            }
        }
        int expectedTicks = repeat ? (serial ? 35 : 20) : serial ? 10 * (1 + enemies) : 10;
        check(ticks == expectedTicks && starts == (interrupt ? 1 : sprites.length + (repeat ? 1 : 0)),
                "unexpected playback: enemies=" + enemies + ", repeat=" + repeat + ", ticks=" + ticks + ", starts=" + starts);
        check(Dungeon.hero.HP == hp - (repeat || enemies == 2 ? 1 : 0), "health cue not delivered at arrival");
        check(runningEmitters(particles) == particleBaseline + (enemies == 2 || repeat ? 2 : 1),
                "ground or deferred battle particles did not play");
        check(water.size() == rippleBaseline + 2 && water.get(rippleBaseline + 1) instanceof Ripple
                        && ((Ripple) water.get(rippleBaseline + 1)).x == DungeonTilemap.tileToWorld(origin + 2).x,
                "independent water cue did not play at its cell");
        for (CharSprite sprite : sprites) {
            check(effects.motion(sprite) == null && at(sprite, sprite.worldToCamera(sprite.ch.pos)), "unfinished stride at commit");
        }
        finish(mirror, effects, frame, scene);
        if (!interrupt) System.out.printf("Native playback: hero + %d enemies%s = %d ms (10 ms render ticks)%n",
                enemies, repeat ? ", repeated hero stride and 150 ms enemy jump" : "", ticks * 10);
    }

    private static long runningEmitters(List<?> particles) {
        return particles.stream().filter(p -> p instanceof Emitter && ((Emitter) p).on).count();
    }

    @SuppressWarnings("unchecked")
    private static void consecutiveWalks(Wire.Mirror[] packets, NativePlay.SceneAccess scene, Group art,
                                         int door, int grass) throws Exception {
        // The unsupported fixture URI is rejected before Netty opens a socket. Feed the queue directly.
        try (RoomClient client = new RoomClient(java.net.URI.create("fixture://replay"), Game.version, "Walker", 0)) {
            NativeRoom room = new NativeRoom(client, () -> { });
            MirrorState initial = MirrorState.apply(null, packets[0]);
            NativeMirror mirror = (NativeMirror) field(NativeRoom.class, "objects").get(room);
            mirror.install(initial);
            field(NativeRoom.class, "applied").set(room, initial);
            HeroSprite hero = new HeroSprite();
            art.add(hero);
            java.util.Deque<MirrorState> queue = (java.util.Deque<MirrorState>) field(RoomClient.class, "visualQueue").get(client);
            MirrorState first = MirrorState.apply(initial, packets[1]);
            MirrorState second = MirrorState.apply(first, packets[2]);
            queue.add(first);
            queue.add(second);
            field(RoomClient.class, "mirror").set(client, second);
            Field motion = field(CharSprite.class, "motion");
            PointF junction = hero.worldToCamera(door);
            boolean reached = false;
            int deadFrames = 0;
            for (int i = 0; i < 30 && !at(hero, hero.worldToCamera(grass)); i++) {
                Game.elapsed = 1f / 60f;
                Game.timeTotal += Game.elapsed;
                room.update(null, scene); // HEAD, followed by the native scene's tweener update.
                Tweener walking = (Tweener) motion.get(hero);
                if (walking != null) walking.update();
                if (at(hero, junction)) {
                    if (reached) deadFrames++;
                    reached = true;
                }
            }
            System.out.println("Queued walk: stationary frames at the junction=" + deadFrames);
            check(reached && at(hero, hero.worldToCamera(grass)) && deadFrames == 0,
                    "two ready steps did not interpolate back-to-back");
        }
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
        // A stall in the preceding host tick must not consume the entire newly started walk.
        Game.elapsed = fieldName.equals("motion") ? motion.interval : motion.interval / 3;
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
