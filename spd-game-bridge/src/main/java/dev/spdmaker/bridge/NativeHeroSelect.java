package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.HeroSelectScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.watabou.noosa.Game;
import com.watabou.noosa.Scene;

import java.util.function.IntConsumer;

/** Render-thread state for a room's visit to the native class picker. */
public final class NativeHeroSelect {
    private static Class<? extends PixelScene> returnScene;
    private static IntConsumer onConfirm;
    private static HeroClass selection;

    private NativeHeroSelect() {}

    public static void open(int classId, Class<? extends PixelScene> destination, IntConsumer confirm) {
        if (Game.switchingScene() || active()) return;
        selection = HeroArchetypes.roomClass(classId);
        if (selection == null) selection = HeroClass.WARRIOR;
        returnScene = destination;
        onConfirm = confirm;
        ShatteredPixelDungeon.switchNoFade(HeroSelectScene.class);
    }

    /** Returns true for the room picker, including when the native scene is recreated on resize. */
    public static boolean sceneCreated(Scene scene) {
        if (returnScene != null && scene instanceof HeroSelectScene) return true;
        returnScene = null;
        onConfirm = null;
        selection = null;
        return false;
    }

    public static boolean active() {
        return returnScene != null && Game.scene() instanceof HeroSelectScene;
    }

    public static String classTitle(int classId) {
        HeroClass heroClass = HeroArchetypes.roomClass(classId);
        return Messages.titleCase((heroClass == null ? HeroClass.WARRIOR : heroClass).title());
    }

    public static HeroClass selectedClass() {
        return active() ? selection : GamesInProgress.selectedClass;
    }

    private static int classId(HeroClass heroClass) { return HeroArchetypes.roomSlot(heroClass); }

    public static void select(HeroClass heroClass) {
        if (!active()) GamesInProgress.selectedClass = heroClass;
        else if (classId(heroClass) >= 0) selection = heroClass;
    }

    public static void finish(boolean confirmed) {
        if (!active() || Game.switchingScene()) return;
        int id = classId(selection);
        if (confirmed && id < 0) return;
        ShatteredPixelDungeon.switchNoFade(returnScene);
        if (confirmed) onConfirm.accept(id);
    }
}
