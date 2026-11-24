package dev.spdmaker.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Visual declarations for one mod registry revision. Texture keys are qualified PNG paths resolved by Vfs. */
public final class SpriteRegistry {
    public static final int FIRST_MOD_IMAGE = 10000;
    static final SpriteRegistry EMPTY = new Builder().build();

    private final List<ItemImage> items;
    private final Map<String, ItemImage> itemsById;
    private final Map<IconKind, Map<String, String>> icons;
    private final Map<String, Sheet> sheets;

    private SpriteRegistry(Builder declarations) {
        itemsById = Collections.unmodifiableMap(new LinkedHashMap<>(declarations.items));
        items = new ArrayList<>(itemsById.values());
        icons = new EnumMap<>(IconKind.class);
        declarations.icons.forEach((kind, entries) -> icons.put(kind, new LinkedHashMap<>(entries)));
        sheets = new LinkedHashMap<>(declarations.sheets);
    }

    /** Returns null for vanilla and unknown slots. Slots are local to the active revision; persist IDs instead. */
    public ItemImage item(int imageId) {
        if (imageId < FIRST_MOD_IMAGE) return null;
        int index = imageId - FIRST_MOD_IMAGE;
        return index < items.size() ? items.get(index) : null;
    }

    public ItemImage item(String qualifiedId) {
        return itemsById.get(qualifiedId);
    }

    public enum IconKind { BUFF, TALENT, ACTION, CHALLENGE, BADGE }

    /** Returns the icon's VFS texture key, or null when the caller should use its normal icon. */
    public String icon(IconKind kind, String qualifiedId) {
        Map<String, String> entries = icons.get(kind);
        return entries == null ? null : entries.get(qualifiedId);
    }

    public Sheet spritesheet(String qualifiedId) {
        return sheets.get(qualifiedId);
    }

    public static final class ItemImage {
        public final String id;
        public final int imageId;
        public final String texture;

        private ItemImage(String id, int imageId, String texture) {
            this.id = id;
            this.imageId = imageId;
            this.texture = texture;
        }
    }

    public enum Animation { IDLE, RUN, ATTACK, DIE, ZAP }

    /** Row-major frames, starting at zero. A single image uses the entire PNG as its idle frame. */
    public static final class Sheet {
        public final String texture;
        public final int frameWidth;
        public final int frameHeight;
        public final float fps;
        private final Map<Animation, List<Integer>> animations;
        private final int largestFrame;

        public Sheet(String texturePath, int frameWidth, int frameHeight, float fps,
                     Map<Animation, ? extends List<Integer>> frames) {
            this.texture = validatePng(texturePath);
            if (frameWidth <= 0 || frameHeight <= 0 || !Float.isFinite(fps) || fps <= 0f) {
                throw new IllegalArgumentException("Spritesheet frame dimensions and FPS must be positive");
            }
            this.frameWidth = frameWidth;
            this.frameHeight = frameHeight;
            this.fps = fps;
            Map<Animation, List<Integer>> copied = new EnumMap<>(Animation.class);
            int max = 0;
            for (Map.Entry<Animation, ? extends List<Integer>> entry : frames.entrySet()) {
                List<Integer> sequence = new ArrayList<>(entry.getValue());
                if (sequence.isEmpty()) throw new IllegalArgumentException("Empty animation: " + entry.getKey());
                for (Integer frame : sequence) {
                    if (frame == null || frame < 0) throw new IllegalArgumentException("Invalid animation frame: " + frame);
                    max = Math.max(max, frame);
                }
                copied.put(entry.getKey(), Collections.unmodifiableList(sequence));
            }
            copied.putIfAbsent(Animation.IDLE, Collections.singletonList(0));
            this.animations = copied;
            this.largestFrame = max;
        }

        private Sheet(String texturePath) {
            texture = validatePng(texturePath);
            frameWidth = frameHeight = 0;
            fps = 1f;
            animations = Collections.singletonMap(Animation.IDLE, Collections.singletonList(0));
            largestFrame = 0;
        }

        private Sheet(String texture, Sheet source) {
            this.texture = texture;
            frameWidth = source.frameWidth;
            frameHeight = source.frameHeight;
            fps = source.fps;
            animations = source.animations;
            largestFrame = source.largestFrame;
        }

        public static Sheet single(String texturePath) {
            return new Sheet(texturePath);
        }

        /** A single-image sheet has no fixed cell dimensions: use the decoded PNG's dimensions. */
        public boolean singleImage() {
            return frameWidth == 0;
        }

        /** Returns an immutable frame sequence; absent animations are empty and idle always has a frame. */
        public List<Integer> frames(Animation animation) {
            return animations.getOrDefault(animation, Collections.emptyList());
        }

        /** Checks the declared grid and every sequence against the decoded texture dimensions. */
        public boolean fits(int textureWidth, int textureHeight) {
            if (textureWidth <= 0 || textureHeight <= 0) return false;
            return singleImage() || (textureWidth % frameWidth == 0 && textureHeight % frameHeight == 0
                    && (long) (textureWidth / frameWidth) * (textureHeight / frameHeight) > largestFrame);
        }

        Sheet qualify(String owner) {
            // Registration takes only mod-relative paths, including declarations passed between contexts.
            return new Sheet(qualifyPng(owner, texture), this);
        }
    }

    static String qualifyPng(String owner, String path) {
        return owner + ':' + validatePng(path);
    }

    private static String validatePng(String path) {
        if (!Names.isResourcePath(path) || !path.endsWith(".png")) {
            throw new IllegalArgumentException("Invalid sprite PNG path: " + path);
        }
        return path;
    }

    static final class Builder {
        private final Map<String, ItemImage> items = new LinkedHashMap<>();
        private final Map<IconKind, Map<String, String>> icons = new EnumMap<>(IconKind.class);
        private final Map<String, Sheet> sheets = new LinkedHashMap<>();

        int item(String id, String texture) {
            int imageId = Math.addExact(FIRST_MOD_IMAGE, items.size());
            SpriteRegistry.add(items, id, new ItemImage(id, imageId, texture));
            return imageId;
        }

        void add(ModContext context) {
            context.itemImages.forEach(this::item);
            context.uiIcons.forEach((kind, entries) -> entries.forEach((id, texture) -> SpriteRegistry.add(
                    icons.computeIfAbsent(kind, ignored -> new LinkedHashMap<>()), id, texture)));
            context.spritesheets.forEach((id, sheet) -> SpriteRegistry.add(sheets, id, sheet));
        }

        SpriteRegistry build() {
            return new SpriteRegistry(this);
        }
    }

    static <T> void add(Map<String, T> entries, String id, T value) {
        if (entries.putIfAbsent(id, Objects.requireNonNull(value)) != null) {
            throw new IllegalArgumentException("Duplicate visual: " + id);
        }
    }
}
