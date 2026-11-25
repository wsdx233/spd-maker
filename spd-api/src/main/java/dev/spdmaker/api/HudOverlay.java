package dev.spdmaker.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Client-only callbacks, run in registry order on the render thread. */
public final class HudOverlay {
    /** Global overlays run in every scene; gameplay overlays run only in GameScene, solo or native room. */
    public enum Layer { GLOBAL, GAMEPLAY }

    public final Layer layer;
    public final Consumer<HudFrame> onFrame;
    public final Draw onDraw;

    public HudOverlay(Layer layer, Consumer<HudFrame> onFrame, Draw onDraw) {
        this.layer = Objects.requireNonNull(layer, "layer");
        if (onFrame == null && onDraw == null) throw new IllegalArgumentException("HUD overlay needs a callback");
        this.onFrame = onFrame;
        this.onDraw = onDraw;
    }

    @FunctionalInterface
    public interface Draw {
        void draw(HudFrame frame, HudDraw canvas);
    }

    /** Qualified overlay ID and callbacks retained by one registry revision. */
    public static final class Entry {
        public final String id;
        public final HudOverlay overlay;

        Entry(String id, HudOverlay overlay) {
            this.id = id;
            this.overlay = overlay;
        }
    }

    /** Immutable host snapshot for one presentation revision. */
    public static final class Hooks {
        public final List<Entry> global, all;
        /** Null unless at least one FrameTick subscription exists. */
        public final EventBus frameEvents;

        private Hooks(List<Entry> global, List<Entry> all, EventBus frameEvents) {
            this.global = Collections.unmodifiableList(global);
            this.all = Collections.unmodifiableList(all);
            this.frameEvents = frameEvents;
        }

        static Hooks create(List<Entry> overlays, EventBus events) {
            EventBus frameEvents = events.hasListeners(Events.FrameTick.class) ? events : null;
            if (overlays.isEmpty() && frameEvents == null) return null;
            List<Entry> global = new ArrayList<>();
            for (Entry entry : overlays) if (entry.overlay.layer == Layer.GLOBAL) global.add(entry);
            return new Hooks(global, overlays, frameEvents);
        }
    }
}
