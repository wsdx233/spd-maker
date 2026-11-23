package dev.spdmaker.bridge.ui;

import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.NinePatch;
import java.util.List;

/** Runtime interfaces implemented by woven native UI classes on both JVM and ART. */
public final class MenuAccess {
    private MenuAccess() { }

    public interface Action {
        void spdBridge$titleClick();
        boolean spdBridge$titleLongClick();
    }

    public interface Background {
        NinePatch spdBridge$getBackground();
        void spdBridge$setBackground(NinePatch background);
    }

    public interface Label {
        RenderedTextBlock spdBridge$titleLabel();
    }

    public interface Children {
        List<Gizmo> spdBridge$members();
    }
}
