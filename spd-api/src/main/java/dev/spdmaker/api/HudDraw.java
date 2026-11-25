package dev.spdmaker.api;

/** Draw-only canvas. Use only on the render thread during the current onDraw callback. */
public interface HudDraw {
    default void panel(float x, float y, float width, float height, int argb) {
        rect(x, y, width, height, argb);
    }

    void rect(float x, float y, float width, float height, int argb);

    /** A one-logical-pixel line. */
    void line(float x1, float y1, float x2, float y2, int argb);

    /** Reads all x,y pairs in the array immediately; the caller can reuse the array. */
    default void polyline(float[] xy, int argb) { polyline(xy, xy.length / 2, argb); }

    /** Reads pointCount consecutive x,y pairs from xy immediately; host implementation hook. */
    void polyline(float[] xy, int pointCount, int argb);
    /** One line of literal text; size is in logical pixels and color is opaque RGB. */
    void text(float x, float y, String text, int size, int rgb);
}
