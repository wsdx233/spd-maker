package dev.spdmaker.mp.client;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Sound;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.effects.Beam;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SentryRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.EmptyRoom;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.SentrySprite;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import com.watabou.noosa.Scene;
import com.watabou.noosa.audio.Sample;
import com.watabou.noosa.particles.Emitter;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.mp.protocol.MirrorSections;
import dev.spdmaker.mp.protocol.Wire;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/** Replays the TCP client's received frames in the headless GameScene, using actual native sprites and effects. */
public final class NativeSentryProbe {
    private final RoomClient client;
    private final List<MirrorState> frames = new ArrayList<>();

    public NativeSentryProbe(RoomClient client) { this.client = client; }

    public static boolean current(RoomClient client) {
        return client.mirror() != null && client.mirror().revision == client.snapshot().revision;
    }

    public void capture() {
        check(current(client), "missing TCP mirror frame");
        frames.add(client.mirror());
    }

    public void run(int door, int danger, int sentryId, int initialHp, int finalHp) throws Exception {
        NativePlay.Controller controller = proxy(NativePlay.Controller.class, (object, method, args) -> {
            if (method.getName().equals("releaseAssets")) return null;
            throw new AssertionError("unexpected headless room callback " + method.getName());
        });
        Game previous = Game.instance;
        Camera camera = Camera.main;
        float elapsed = Game.elapsed, clock = Game.timeTotal;
        check(Gdx.audio != null, "the headless backend must provide its audio device stub");
        @SuppressWarnings("unchecked") Map<Object, Sound> samples = (Map<Object, Sound>) field(Sample.class, "ids").get(Sample.INSTANCE);
        int[] sounds = new int[2];
        // Observe Sample's actual playback call without opening a physical device.
        Sound charge = samples.put(Assets.Sounds.CHARGEUP, sound(sounds, 0));
        Sound ray = samples.put(Assets.Sounds.RAY, sound(sounds, 1));
        Field staticScene = field(GameScene.class, "scene");
        Object priorScene = staticScene.get(null);
        NativePlay.begin(controller);
        try {
            new Game(null, null);
            Camera.main = new Camera(0, 0, 320, 240, 1f);
            NativeMirror mirror = new NativeMirror();
            NativeEffects effects = new NativeEffects();
            MirrorState first = frames.get(0);
            mirror.install(first);
            effects.skipThrough(first.revision);
            GameScene scene = new GameScene();
            NativePlay.SceneAccess access = proxy(NativePlay.SceneAccess.class, (object, method, args) -> {
                switch (method.getName()) {
                    case "updateTerrainCells": case "updateFeatureCells": case "updateFogCells": return null;
                    default: return method.invoke(scene, args);
                }
            });
            Group mobs = new Group(), emitters = new Group(), beams = new Group();
            mobs.camera = Camera.main; // The real scene gives mob sprites an inherited camera for visibility checks.
            for (String layer : List.of("heaps", "statuses", "floorEmitters", "healthIndicators", "emoicons", "ripples")) {
                field(GameScene.class, layer).set(scene, new Group());
            }
            field(GameScene.class, "mobs").set(scene, mobs);
            field(GameScene.class, "emitters").set(scene, emitters);
            field(GameScene.class, "effects").set(scene, beams);
            staticScene.set(null, scene);
            HeroSprite hero = new HeroSprite();
            mobs.add(hero);
            hero.link(Dungeon.hero);
            check(mirror.actor(sentryId) == null && Dungeon.level.map[door] == Terrain.DOOR,
                    "client saw the sentry through the closed door");

            boolean charged = false, attracted = false, burst = false, hpDropped = false;
            SentrySprite sentrySprite = null;
            Emitter sentryEmitter = null;
            int rays = 0;
            Method geometry = NativeMirror.Frame.class.getDeclaredMethod("geometry", NativePlay.SceneAccess.class);
            geometry.setAccessible(true);
            for (int index = 1; index < frames.size(); index++) {
                NativeMirror.Frame frame = mirror.frame(frames.get(index));
                effects.prepare(frame);
                // Omit only tile/fog texture uploads; native mob/particle/effect rendering uses the real scene groups.
                staticScene.set(null, null);
                geometry.invoke(frame, access);
                staticScene.set(null, scene);
                int raysBefore = sounds[1], hpBefore = Dungeon.hero.HP;
                int beamsBefore = countBeams(beams);
                for (int tick = 0; tick < 32; tick++) {
                    effects.replay(frame, access, 1f);
                    if (!effects.playing()) break;
                    Game.elapsed = .125f;
                    Game.timeTotal += Game.elapsed;
                    mobs.update();
                }
                check(!effects.playing(), "native effect timeline did not settle");
                int newRays = sounds[1] - raysBefore;
                if (newRays != 0) {
                    check(charged && Dungeon.hero.pos == danger && newRays == 1, "unexpected ray sound or skipped charge");
                    check(countBeams(beams) == beamsBefore + 1, "ray audio played without a native DeathRay");
                    check(Dungeon.hero.HP < hpBefore, "the beam did not update HP through the impact cue");
                    hpDropped = true;
                    rays += newRays;
                }
                mirror.commit(frame, access, effects);
                effects.committed();
                Char sentry = mirror.actor(sentryId);
                check(sentry instanceof SentryRoom.Sentry && sentry.sprite instanceof SentrySprite.Red,
                        "visible native sentry or sprite failed to restore");
                if (sentrySprite == null) {
                    check(Dungeon.level.map[door] == Terrain.OPEN_DOOR, "sentry loaded before door opened");
                    sentrySprite = (SentrySprite) sentry.sprite;
                    sentryEmitter = (Emitter) field(SentrySprite.class, "chargeParticles").get(sentrySprite);
                    check(sentryEmitter != null && !sentryEmitter.on, "idle sentry did not link its native emitter");
                    rejectInvalidRoom(mirror, frame.state, access, sentryId);
                } else {
                    check(sentry.sprite == sentrySprite, "snapshot update replaced the native sprite");
                }
                charged |= sentryEmitter.on;
                Game.elapsed = .125f;
                Game.timeTotal += Game.elapsed;
                emitters.update();
                attracted |= children(sentryEmitter).stream().anyMatch(MagicMissile.MagicParticle.class::isInstance);
                for (Gizmo emitter : children(emitters)) {
                    if (emitter instanceof Emitter) {
                        burst |= children((Emitter) emitter).stream().anyMatch(MagicMissile.WardParticle.class::isInstance);
                    }
                }
            }
            check(charged && attracted && sounds[0] > 0, "missing native charge animation, particles or audio");
            check(rays == 2 && hpDropped, "expected two native shots and impact cues, got " + rays);
            check(burst, "native shot did not emit Ward particles");
            check(Dungeon.hero.HP == finalHp && finalHp < initialHp, "final client HP did not match authority");
            check(!sentryEmitter.on && Dungeon.hero.pos == danger - 1, "leaving danger did not clear the native charge");
        } finally {
            staticScene.set(null, priorScene);
            restore(samples, Assets.Sounds.CHARGEUP, charge);
            restore(samples, Assets.Sounds.RAY, ray);
            NativePlay.beforeSceneCreate(new Scene());
            Camera.main = camera;
            Game.instance = previous;
            Game.elapsed = elapsed;
            Game.timeTotal = clock;
        }
    }

    private static void rejectInvalidRoom(NativeMirror mirror, MirrorState state, NativePlay.SceneAccess scene, int id)
            throws Exception {
        reject(mirror, state, scene, id, mob -> mob.optJSONObject("room").put("right", Integer.MAX_VALUE));
        reject(mirror, state, scene, id, mob -> mob.optJSONObject("room").put("__className", SentryRoom.class.getName()));
        reject(mirror, state, scene, id, mob -> mob.optJSONObject("room").put("nested", new JSONObject()));
        reject(mirror, state, scene, id, mob -> mob.put("another_room", mob.optJSONObject("room")));
    }

    @FunctionalInterface
    private interface CorruptRoom { void apply(JSONObject mob) throws Exception; }

    private static void reject(NativeMirror mirror, MirrorState state, NativePlay.SceneAccess scene, int id,
                               CorruptRoom corrupt) throws Exception {
        JSONObject actors = new JSONObject(new String(state.section(MirrorSections.ENTITIES), StandardCharsets.UTF_8));
        for (int i = 0; i < actors.getJSONArray("mobs").length(); i++) {
            JSONObject mob = actors.getJSONArray("mobs").getJSONObject(i);
            if (mob.getInt("id") != id) continue;
            check(EmptyRoom.class.getName().equals(mob.getJSONObject("room").getString("__className")), "wrong room fixture");
            corrupt.apply(mob);
        }
        byte[] raw = actors.toString().getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream zip = new GZIPOutputStream(bytes)) { zip.write(raw); }
        Wire.Mirror patch = new Wire.Mirror(state.revision + 1, state.revision, state.depth, state.branch,
                List.of(new Wire.MirrorSegment(MirrorSections.ENTITIES, raw.length, bytes.toByteArray())));
        MirrorState invalid = MirrorState.apply(state, patch);
        try {
            mirror.update(invalid, scene);
            throw new AssertionError("unvalidated sentry room accepted");
        } catch (IOException expected) {
            check(expected.getMessage().startsWith("Invalid native mirror"), "validation failed after restoring an object");
        }
    }

    private static int countBeams(Group art) throws Exception {
        return (int) children(art).stream().filter(Beam.DeathRay.class::isInstance).count();
    }

    @SuppressWarnings("unchecked")
    private static List<Gizmo> children(Group group) throws Exception {
        return (List<Gizmo>) field(Group.class, "members").get(group);
    }

    private static Sound sound(int[] count, int index) {
        return proxy(Sound.class, (object, method, args) -> {
            if (!method.getName().equals("play")) throw new AssertionError("unexpected sound call " + method.getName());
            count[index]++;
            return (long) count[index];
        });
    }

    private static void restore(Map<Object, Sound> samples, String key, Sound previous) {
        if (previous == null) samples.remove(key);
        else samples.put(key, previous);
    }

    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
