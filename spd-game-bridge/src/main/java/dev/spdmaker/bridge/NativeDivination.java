package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfDivination;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;

import java.lang.reflect.Constructor;
import java.util.ArrayList;

/** Constructs the original, display-only Divination result from the room's private previews. */
public interface NativeDivination {
    void roomDivinationDismiss(Runnable dismiss);

    static Window open(int image, ArrayList<Item> previews, Runnable dismiss) {
        ScrollOfDivination scroll = new ScrollOfDivination();
        scroll.image = image;
        try {
            Window window = Factory.CONSTRUCTOR.newInstance(scroll, previews);
            ((NativeDivination) window).roomDivinationDismiss(dismiss);
            return window;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot construct the native Divination window", e);
        }
    }

    final class Factory {
        private static final Constructor<? extends Window> CONSTRUCTOR = constructor();

        private static Constructor<? extends Window> constructor() {
            try {
                Class<?> type = Class.forName(ScrollOfDivination.class.getName() + "$WndDivination", false,
                        ScrollOfDivination.class.getClassLoader());
                Constructor<? extends Window> constructor = type.asSubclass(Window.class)
                        .getDeclaredConstructor(ScrollOfDivination.class, ArrayList.class);
                constructor.setAccessible(true);
                return constructor;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Missing native Divination window constructor", e);
            }
        }
    }
}
