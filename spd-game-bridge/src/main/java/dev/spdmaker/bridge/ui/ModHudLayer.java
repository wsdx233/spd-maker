package dev.spdmaker.bridge.ui;

import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.noosa.Camera;
import com.watabou.noosa.ColorBlock;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.RenderedText;
import com.watabou.noosa.Scene;
import com.watabou.utils.DeviceCompat;
import dev.spdmaker.api.HudDraw;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** A draw-only scene member; all visual blocks are reused until this scene is destroyed. */
final class ModHudLayer extends Gizmo implements HudDraw {
    private final ArrayList<Block> blocks = new ArrayList<>();
    private final ArrayList<Label> labels = new ArrayList<>();
    private final ArrayList<Gizmo> commands = new ArrayList<>();
    private Camera view;
    private int blockCount, labelCount, commandCount, textZoom;
    private Thread drawingOwner;

    ModHudLayer() { active = false; }

    void prepare(Camera view) {
        this.view = view;
        blockCount = labelCount = commandCount = 0;
        visible = false;
        textZoom = 0;
    }

    void begin() { drawingOwner = Thread.currentThread(); }
    void end() { drawingOwner = null; }

    void place(Scene scene) {
        if (commandCount == 0) return;
        visible = true;
        List<Gizmo> members = ((MenuAccess.Children) scene).spdBridge$members();
        // Match the parent Group's locking around its member list; never reorder its other nodes.
        synchronized (scene) {
            if (parent != scene) scene.addToFront(this);
            int own = -1, before = members.size();
            for (int i = 0; i < members.size(); i++) {
                Gizmo child = members.get(i);
                if (child == this) own = i;
                else if (child instanceof Window && before == members.size()) before = i;
                if (own >= 0 && before != members.size()) break;
            }
            if (before > own) before--;
            if (own >= 0 && own != before) {
                members.remove(own);
                members.add(before, this);
            }
        }
    }

    @Override public void draw() {
        for (int i = 0; i < commandCount; i++) commands.get(i).draw();
    }

    @Override public void destroy() {
        for (int i = 0; i < blocks.size(); i++) blocks.get(i).destroy();
        for (int i = 0; i < labels.size(); i++) labels.get(i).destroy();
        blocks.clear();
        labels.clear();
        commands.clear();
        super.destroy();
    }

    @Override public void rect(float x, float y, float width, float height, int argb) {
        requireDraw();
        finite(x, y, width, height);
        if (width > 0 && height > 0 && (argb >>> 24) != 0) {
            Block block = nextBlock();
            block.segment = false;
            block.x = x;
            block.y = y;
            block.angle = 0;
            block.size(width, height);
            emit(block, argb);
        }
    }

    @Override public void line(float x1, float y1, float x2, float y2, int argb) {
        requireDraw();
        finite(x1, y1, x2, y2);
        if ((argb >>> 24) != 0) segment(x1, y1, x2, y2, argb);
    }

    @Override public void polyline(float[] xy, int pointCount, int argb) {
        requireDraw();
        if (pointCount < 0 || pointCount > xy.length / 2) throw new IllegalArgumentException("Invalid HUD point count");
        if ((argb >>> 24) == 0 || pointCount < 2) return;
        for (int i = 0; i < pointCount * 2; i++) {
            if (!Float.isFinite(xy[i])) throw new IllegalArgumentException("Non-finite HUD point");
        }
        for (int i = 2; i < pointCount * 2; i += 2) segment(xy[i - 2], xy[i - 1], xy[i], xy[i + 1], argb);
    }

    @Override public void text(float x, float y, String text, int size, int rgb) {
        requireDraw();
        if (size < 1 || size > 64 || !Float.isFinite(x) || !Float.isFinite(y)) {
            throw new IllegalArgumentException("Invalid HUD text geometry");
        }
        if (Objects.requireNonNull(text, "text").isEmpty()) return;
        Label label;
        if (labelCount == labels.size()) {
            label = new Label();
            labels.add(label);
        } else label = labels.get(labelCount);
        labelCount++;
        if (textZoom == 0) textZoom = Math.max(1, Math.round(view.zoom * DeviceCompat.getRealPixelScaleX()));
        int scaledSize = textZoom * size;
        if (scaledSize != label.scaledSize) {
            label.size(scaledSize);
            label.scaledSize = scaledSize;
        }
        if (!text.equals(label.text())) label.text(text);
        label.scale.set(1f / textZoom);
        label.camera = view;
        label.x = Math.round(x * view.zoom) / view.zoom;
        label.y = Math.round(y * view.zoom) / view.zoom;
        label.hardlight(rgb & 0xffffff);
        enqueue(label);
    }

    private void segment(float x1, float y1, float x2, float y2, int argb) {
        if (x1 == x2 && y1 == y2) return;
        Block block = nextBlock();
        if (!block.segment || block.startX != x1 || block.startY != y1 || block.endX != x2 || block.endY != y2) {
            double dx = (double) x2 - x1, dy = (double) y2 - y1;
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            if (!Float.isFinite(length)) return;
            block.segment = true;
            block.startX = x1;
            block.startY = y1;
            block.endX = x2;
            block.endY = y2;
            block.x = x1 + (float) (dy / length * 0.5);
            block.y = y1 - (float) (dx / length * 0.5);
            block.angle = (float) Math.toDegrees(Math.atan2(dy, dx));
            block.size(length, 1);
        }
        emit(block, argb);
    }

    private Block nextBlock() {
        if (blockCount == blocks.size()) blocks.add(new Block());
        return blocks.get(blockCount);
    }

    private void emit(Block block, int argb) {
        blockCount++;
        block.camera = view;
        if (argb != block.argb) {
            block.argb = argb;
            block.hardlight(argb & 0xffffff);
            block.alpha((argb >>> 24) / 255f);
        }
        enqueue(block);
    }

    private void enqueue(Gizmo visual) {
        if (commandCount == commands.size()) commands.add(visual);
        else commands.set(commandCount, visual);
        commandCount++;
    }

    private void requireDraw() {
        if (drawingOwner != Thread.currentThread()) throw new IllegalStateException("HUD canvas is not active");
    }

    private static void finite(float a, float b, float c, float d) {
        if (!Float.isFinite(a) || !Float.isFinite(b) || !Float.isFinite(c) || !Float.isFinite(d)) {
            throw new IllegalArgumentException("Non-finite HUD geometry");
        }
    }

    private static final class Block extends ColorBlock {
        int argb = 0xffffffff;
        boolean segment;
        float startX, startY, endX, endY;

        // A single shared white texture is tinted regardless of the number of colors used.
        Block() { super(1, 1, 0xffffffff); }
    }

    private static final class Label extends RenderedText {
        int scaledSize;
    }
}
