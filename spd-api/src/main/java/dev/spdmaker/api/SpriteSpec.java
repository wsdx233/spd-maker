package dev.spdmaker.api;

import java.util.Objects;

/** Immutable animation description for a mob or NPC. Texture paths are relative to the owner mod unless qualified. */
public final class SpriteSpec {
    public static final int MAX_FRAMES = 256;
    public final String texture, baseSprite;
    public final Integer tint;
    public final int width, height, fps;
    private final int[] idle, run, attack, die;

    public SpriteSpec(String texture, int width, int height, int fps, int[] idle, int[] run, int[] attack, int[] die) {
        this.texture = Objects.requireNonNull(texture, "texture");
        int separator = texture.indexOf(':');
        String path = separator < 0 ? texture : texture.substring(separator + 1);
        if ((separator >= 0 && !Names.isModId(texture.substring(0, separator))) || !Names.isResourcePath(path)
                || width < 1 || width > 512 || height < 1 || height > 512 || fps < 1 || fps > 120) {
            throw new IllegalArgumentException("Invalid sprite sheet dimensions, frame rate or texture path");
        }
        this.width = width;
        this.height = height;
        this.fps = fps;
        this.idle = frames(idle, new int[]{0});
        this.run = frames(run, this.idle);
        this.attack = frames(attack, this.idle);
        this.die = frames(die, this.idle);
        baseSprite = null;
        tint = null;
    }

    public SpriteSpec(String baseSprite, Integer tint) {
        if (baseSprite != null && (!Names.isQualifiedId(baseSprite) || !baseSprite.startsWith("vanilla:"))) {
            throw new IllegalArgumentException("Expected a vanilla sprite id");
        }
        if (tint != null && (tint < 0 || tint > 0xFFFFFF)) throw new IllegalArgumentException("Invalid RGB tint");
        this.baseSprite = baseSprite;
        this.tint = tint;
        texture = null;
        width = height = fps = 0;
        idle = run = attack = die = new int[0];
    }

    private static int[] frames(int[] sequence, int[] fallback) {
        if (sequence == null) return fallback;
        if (sequence.length == 0 || sequence.length > MAX_FRAMES) throw new IllegalArgumentException("Invalid sprite animation length");
        int[] copy = sequence.clone();
        for (int frame : copy) if (frame < 0) throw new IllegalArgumentException("Negative sprite frame");
        return copy;
    }

    public int[] idle() { return idle.clone(); }
    public int[] run() { return run.clone(); }
    public int[] attack() { return attack.clone(); }
    public int[] die() { return die.clone(); }
}
