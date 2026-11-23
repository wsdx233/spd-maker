package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;

import java.lang.reflect.Constructor;
import java.util.function.IntConsumer;

/** Uses the rose's actual outfit window with server-owned equipment slots. */
public interface NativeGhostOutfit {
    void roomOutfitAnswer(IntConsumer answer);

    /** Returns true for room windows even if the response was already sent. */
    boolean roomOutfitChoose(int target);

    static Window open(DriedRose rose, IntConsumer answer) {
        try {
            Window window = Factory.CONSTRUCTOR.newInstance(rose);
            ((NativeGhostOutfit) window).roomOutfitAnswer(answer);
            return window;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot construct the native Dried Rose outfit window", e);
        }
    }

    final class Factory {
        private static final Constructor<? extends Window> CONSTRUCTOR = constructor();

        private static Constructor<? extends Window> constructor() {
            try {
                Class<?> type = Class.forName(DriedRose.class.getName() + "$WndGhostHero", false,
                        DriedRose.class.getClassLoader());
                Constructor<? extends Window> constructor = type.asSubclass(Window.class).getDeclaredConstructor(DriedRose.class);
                constructor.setAccessible(true);
                return constructor;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Missing native Dried Rose outfit constructor", e);
            }
        }
    }
}
