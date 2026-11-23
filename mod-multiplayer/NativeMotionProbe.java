package dev.spdmaker.mp.client;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Scene;
import com.watabou.noosa.tweeners.PosTweener;
import com.watabou.noosa.tweeners.Tweener;
import com.watabou.utils.PointF;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.mp.protocol.Wire;

/** Drives the real sprites and their tweeners without a device or a GL backend. */
public final class NativeMotionProbe {
    public static void run(Wire.Mirror[] packets, int start, int door, int grass, int dark, int lit,
                           int heroId, int ratId, int ratHp, int heroHp) throws Exception {
        NativePlay.Controller controller = proxy(NativePlay.Controller.class, (api, method, args) -> {
            if (method.getName().equals("releaseAssets")) return null;
            throw new AssertionError("unexpected room callback " + method.getName());
        });
        Group art = new Group();
        NativePlay.SceneAccess scene = proxy(NativePlay.SceneAccess.class, (api, method, args) -> {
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
            MirrorState state = MirrorState.apply(null, packets[0]);
            NativeMirror mirror = new NativeMirror();
            NativeEffects effects = new NativeEffects();
            mirror.install(state);
            CharSprite hero = new HeroSprite();
            art.add(hero);
            check(!Dungeon.level.heroFOV[door] && !Dungeon.level.heroFOV[grass]
                    && Dungeon.level.map[door] == Terrain.DOOR, "door fixture was not dark and closed");

            state = MirrorState.apply(state, packets[1]);
            NativeMirror.Frame frame = begin(mirror, effects, scene, state);
            check(Dungeon.level.map[door] == Terrain.OPEN_DOOR && Dungeon.level.heroFOV[grass]
                    && Dungeon.hero.fieldOfView[grass], "door or fog was still stale at takeoff");
            check(mirror.actor(heroId).HP == heroHp, "snapshot HP arrived before the move completed");
            tween(effects, frame, scene, hero, "motion", start, door);
            check(mirror.actor(heroId).HP == heroHp - 1, "health cue did not play after the move");
            finish(mirror, effects, frame, scene);

            // Emulate an omitted earlier cosmetic step; a stale actor/sprite must recover at cue.from.
            Dungeon.hero.pos = start;
            hero.place(start);
            state = MirrorState.apply(state, packets[2]);
            frame = begin(mirror, effects, scene, state);
            check(!Dungeon.level.heroFOV[door] && Dungeon.level.map[grass] != Terrain.HIGH_GRASS,
                    "old sight or untrampled grass survived past takeoff");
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
            check(mirror.actor(ratId).sprite == ratArt, "committing an arrival replaced its sprite");

            frame = begin(mirror, effects, scene, MirrorState.apply(state, packets[4]));
            tween(effects, frame, scene, ratArt, "jumpTweener", lit, dark);
            finish(mirror, effects, frame, scene);
            check(mirror.actor(ratId) == null && ratArt.parent == null, "departed rat remained visible");
        } finally {
            NativePlay.beforeSceneCreate(new Scene());
            Camera.main = camera;
            Game.instance = previous;
            Game.elapsed = elapsed;
            Game.timeTotal = clock;
        }
        System.out.println("PASS native motion: door and fog at takeoff, stale-position recovery, full move/jump tweens across FOV, causal HP");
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
