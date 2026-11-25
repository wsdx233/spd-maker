package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.sprites.MobSprite;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Scene;
import com.watabou.noosa.tweeners.AlphaTweener;
import com.watabou.utils.PointF;
import com.watabou.utils.RectF;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomDeathVisual;
import dev.spdmaker.bridge.RoomEffects.SpritePresentation;

import java.lang.reflect.Proxy;

/** Standalone no-GL probe; all visual time advances at exact binary fractions of a second. */
public final class DeathVisualProbe {
    private static final int CELL = 9;

    private DeathVisualProbe() { }

    public static void run() {
        NativePlay.Controller controller = (NativePlay.Controller) Proxy.newProxyInstance(
                NativePlay.Controller.class.getClassLoader(), new Class<?>[]{NativePlay.Controller.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("releaseAssets")) return null;
                    throw new AssertionError("unexpected room callback " + method.getName());
                });
        float previousElapsed = Game.elapsed;
        NativePlay.begin(controller);
        try {
            deathThenFade();
            fall();
            cancellation();
        } finally {
            NativePlay.beforeSceneCreate(new Scene());
            Game.elapsed = previousElapsed;
        }
        System.out.println("PASS native death visuals: isolated animation, three-second fade, chasm fall and owned-tween cleanup");
    }

    private static void deathThenFade() {
        ArtGroup art = new ArtGroup();
        ProbeSprite sprite = spawn(art);
        sprite.paused = true;
        check(near(presentation(sprite).spdBridge$roomDeath(CELL), 3.375f), "death lifetime omitted its animation or fade");
        check(sprite.x == CELL * 16 && sprite.playingDeath(), "native death clip did not start at the cue cell");
        RoomDeathVisual tween = art.ownedTween();
        check(tween.interval == 3 && presentation(sprite).spdBridge$roomDeath(CELL) == 0,
                "death fade duration changed or duplicate death restarted playback");
        for (int i = 0; i < 3; i++) tick(art, .125f);
        check(sprite.frameIndex() == 2 && sprite.alpha() == 1 && tween.elapsed == 0,
                "fade started before the final death frame finished");
        tick(art, .125f);
        check(tween.elapsed == .125f && sprite.playingDeath(), "final death frame did not start its owned fade");
        for (int i = 0; i < 21; i++) tick(art, .125f);
        check(sprite.alive && sprite.parent == art && sprite.alpha() > 0 && sprite.alpha() < .1f,
                "corpse disappeared before the full fade");
        tick(art, .125f);
        tick(art, .125f);
        check(!sprite.alive && sprite.parent == null && sprite.listener == sprite
                && !tween.alive && tween.parent == null, "completed fade leaked its sprite, listener, or owned tween");
        art.destroy();
    }

    private static void fall() {
        ArtGroup art = new ArtGroup();
        ProbeSprite sprite = spawn(art);
        sprite.playAction();
        check(presentation(sprite).spdBridge$roomFall(CELL) == 1, "wrong native fall lifetime");
        RoomDeathVisual tween = art.ownedTween();
        check(sprite.origin.x == 8 && sprite.origin.y == 16 - DungeonTilemap.SIZE / 2f,
                "fall did not pivot around the mob's feet");
        tick(art, .25f);
        check(!sprite.playingDeath() && sprite.alive && near(Math.abs(sprite.angle), 180f)
                        && near(sprite.scale.x, .75f) && near(sprite.scale.y, .75f)
                        && near(sprite.alpha(), .75f) && near(sprite.y, 35f),
                "chasm fall did not preserve the native spin, shrink, drift and opacity");
        tick(art, .25f);
        tick(art, .25f);
        check(sprite.alive && sprite.parent == art, "fall ended before one second");
        tick(art, .25f);
        check(!sprite.alive && sprite.parent == null && sprite.listener == sprite && tween.parent == null,
                "completed fall leaked its sprite, listener or owned tween");
        art.destroy();
    }

    private static void cancellation() {
        ArtGroup art = new ArtGroup();
        ProbeSprite killed = spawn(art);
        presentation(killed).spdBridge$roomDeath(CELL);
        RoomDeathVisual tween = art.ownedTween();
        AlphaTweener unrelated = new AlphaTweener(killed, 0, 10);
        unrelated.active = false;
        art.add(unrelated);
        tick(art, .5f); // Cancel a running fade, not just the pre-fade listener.
        killed.killAndErase();
        check(tween.parent == null && killed.listener == killed && unrelated.parent == art && unrelated.alive,
                "kill did not erase exactly the owned tween");

        ProbeSprite detached = spawn(art);
        presentation(detached).spdBridge$roomFall(CELL);
        tween = art.ownedTween();
        art.erase(detached);
        tick(art, .125f); // The sibling also observes direct scene-group detachment.
        check(tween.parent == null && detached.listener == detached && detached.alive,
                "detach left a fall tween or killed the detached sprite");

        ProbeSprite hidden = spawn(art);
        presentation(hidden).spdBridge$roomFall(CELL);
        tween = art.ownedTween();
        tick(art, .25f);
        hidden.visible = false;
        tick(art, .25f);
        check(tween.parent == null && hidden.listener == hidden && hidden.scale.x == 1
                && hidden.angularSpeed == 0, "FOV cancellation left a tweener or fall pose behind");
        presentation(hidden).spdBridge$roomClearDeath();
        hidden.killAndErase();

        ProbeSprite sceneSprite = spawn(art);
        presentation(sceneSprite).spdBridge$roomDeath(CELL);
        tween = art.ownedTween();
        art.destroy();
        check(tween.parent == null && !tween.alive && sceneSprite.listener == sceneSprite,
                "scene destruction did not clear the pending death listener and tween");
    }

    private static ProbeSprite spawn(ArtGroup art) {
        ProbeSprite sprite = new ProbeSprite();
        art.add(sprite);
        return sprite;
    }

    private static SpritePresentation presentation(MobSprite sprite) { return (SpritePresentation) sprite; }

    private static void tick(Group art, float delta) {
        Game.elapsed = delta;
        art.update();
    }

    private static boolean near(float a, float b) { return Math.abs(a - b) < .001f; }

    private static void check(boolean condition, String failure) {
        if (!condition) throw new AssertionError(failure);
    }

    private static final class ArtGroup extends Group {
        ArtGroup() { camera = new Camera(0, 0, 320, 240, 1f); }

        RoomDeathVisual ownedTween() {
            RoomDeathVisual found = null;
            for (Object member : members) {
                if (!(member instanceof RoomDeathVisual)) continue;
                check(found == null, "more than one owned corpse tweener");
                found = (RoomDeathVisual) member;
            }
            check(found != null, "missing owned corpse tweener");
            return found;
        }
    }

    private static final class ProbeSprite extends MobSprite {
        private final Animation action = new Animation(8, false).frames(new RectF());

        ProbeSprite() {
            die = new Animation(8, false).frames(new RectF(), new RectF(), new RectF());
            width = height = 16;
        }

        void playAction() { play(action); }
        boolean playingDeath() { return curAnim == die; }
        int frameIndex() { return curFrame; }

        @Override public void frame(RectF frame) { } // Synthetic frames need no texture or GL.
        @Override public PointF worldToCamera(int cell) { return new PointF(cell * 16, 32); }
        @Override public void die() { throw new AssertionError("room death called a subclass's die()"); }
        @Override public void fall() { throw new AssertionError("room fall called a subclass's fall()"); }
        @Override public void onComplete(Animation animation) {
            throw new AssertionError("terminal visual dispatched a simulation/subclass completion");
        }
    }
}
