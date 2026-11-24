package dev.spdmaker.api.level;

import java.util.Objects;

/** A candidate for an ordinary room slot in the native regular-floor generator. */
public final class RoomSpec {
    public enum Kind { STANDARD, SPECIAL, SECRET }

    @FunctionalInterface
    public interface Paint {
        void paint(RoomContext context, RoomEditor room);
    }

    public final Kind kind;
    public final int minWidth, maxWidth, minHeight, maxHeight;
    public final int firstDepth, lastDepth;
    public final float weight;
    public final boolean uniquePerRun;
    public final Paint onPaint;

    private RoomSpec(Builder builder) {
        kind = Objects.requireNonNull(builder.kind, "kind");
        checkDimensions(builder.minWidth, builder.maxWidth);
        checkDimensions(builder.minHeight, builder.maxHeight);
        minWidth = builder.minWidth;
        maxWidth = builder.maxWidth;
        minHeight = builder.minHeight;
        maxHeight = builder.maxHeight;
        if (builder.firstDepth < 1 || builder.firstDepth > builder.lastDepth) {
            throw new IllegalArgumentException("Invalid room depth range");
        }
        firstDepth = builder.firstDepth;
        lastDepth = builder.lastDepth;
        if (!Float.isFinite(builder.weight) || builder.weight < 0) {
            throw new IllegalArgumentException("Room weight must be finite and nonnegative");
        }
        weight = builder.weight;
        uniquePerRun = builder.uniquePerRun;
        onPaint = builder.onPaint;
    }

    private static void checkDimensions(int min, int max) {
        if (min < 4 || min > max || max > 18) {
            throw new IllegalArgumentException("Room dimensions must be between 4 and 18 (including walls)");
        }
    }

    public static Builder builder() { return new Builder(); }
    public static Builder builder(Kind kind) { return builder().kind(kind); }

    public static final class Builder {
        private Kind kind = Kind.STANDARD;
        private int minWidth = 5, maxWidth = 10, minHeight = 5, maxHeight = 10;
        private int firstDepth = 1, lastDepth = Integer.MAX_VALUE;
        private float weight = 1;
        private boolean uniquePerRun;
        private Paint onPaint;

        public Builder kind(Kind value) { kind = value; return this; }
        public Builder dimensions(int minWidth, int maxWidth, int minHeight, int maxHeight) {
            this.minWidth = minWidth;
            this.maxWidth = maxWidth;
            this.minHeight = minHeight;
            this.maxHeight = maxHeight;
            return this;
        }
        public Builder depths(int first, int last) { firstDepth = first; lastDepth = last; return this; }

        /** Relative to a native fallback of weight 1 in each matching slot; 0 disables this room. */
        public Builder weight(float value) { weight = value; return this; }
        /** Allows at most one generated instance of this ID in a dungeon run, across all floors and saves. */
        public Builder uniquePerRun(boolean value) { uniquePerRun = value; return this; }
        public Builder onPaint(Paint value) { onPaint = value; return this; }
        public RoomSpec build() { return new RoomSpec(this); }
    }
}
