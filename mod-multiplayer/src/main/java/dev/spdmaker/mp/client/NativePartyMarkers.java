package dev.spdmaker.mp.client;

import com.badlogic.gdx.graphics.Pixmap;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIcon;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.HealthBar;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.Camera;
import com.watabou.noosa.ColorBlock;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Image;
import com.watabou.noosa.RenderedText;
import com.watabou.utils.DeviceCompat;
import com.watabou.utils.RectF;
import dev.spdmaker.mp.protocol.Wire;

import static dev.spdmaker.mp.client.HudText.text;

/** Non-interactive party annotations over the original scene; never creates actors. */
final class NativePartyMarkers extends Group {
    private static final float ARROW_LOGICAL = 12f;
    private static final int ARROW_SCALE = 6;
    private static final float ARROW_HEAD_HEIGHT = 4.6f;
    private static final float ARROW_HEAD_HALF_W = 4.1f;
    private static final float ARROW_SHAFT_LENGTH = ARROW_HEAD_HEIGHT;
    private static final float ARROW_SHAFT_HALF_W = 1.9f;
    private static final float ARROW_OUTLINE = 0.9f;

    private final Marker[] markers = new Marker[Wire.MAX_PLAYERS - 1];
    private final TombMarker[] tombs = new TombMarker[Wire.MAX_PLAYERS];
    private Wire.Snapshot tombView;
    private final NativeMirror mirror;
    private final RoomClient client;
    private final RectF insets;

    NativePartyMarkers(NativeMirror mirror, RoomClient client, RectF insets) {
        this.mirror = mirror;
        this.client = client;
        this.insets = insets;
        camera = PixelScene.uiCamera;
        active = false; // Annotations track their native sprites and cameras in draw().
    }

    @Override public void draw() {
        Level level = Dungeon.level;
        Wire.Snapshot view = client.snapshot();
        if (view == null || !client.joined() || view.members.size() == 1 && view.members.get(0).hp > 0) return;
        if (level == null || view.depth != Dungeon.depth || view.branch != Dungeon.branch
                || view.width != level.width() || view.height != level.height()) return;
        if (view != tombView) bindTombs(view);
        for (TombMarker tomb : tombs) if (tomb != null) tomb.place(view, level);
        int used = 0;
        for (int i = 0; i < view.members.size(); i++) {
            Wire.Member member = view.members.get(i);
            if (!shouldTrackMember(member, client.playerId(), view.depth, view.branch, level.length())) continue;
            if (used == markers.length) break;
            if (markers[used] == null) add(markers[used] = new Marker());
            markers[used++].place(view, level, member, member.hp > 0 ? mirror.partySprite(member.id) : null);
        }
        while (used < markers.length && markers[used] != null) markers[used++].visible = false;
        super.draw();
    }

    /** Living and downed teammates on the same floor stay tracked so allies can locate tombs to revive. */
    static boolean shouldTrackMember(Wire.Member member, int selfId, int depth, int branch, int levelLength) {
        return member != null && member.id != selfId
                && member.depth == depth && member.branch == branch
                && member.cell >= 0 && member.cell < levelLength;
    }

    static boolean isDowned(Wire.Member member) {
        return member != null && (member.hp <= 0 || member.decision == Wire.Decision.DOWN);
    }

    static String markerLabel(Wire.Member member) {
        String displayName = RoomScene.display(member.name, 10);
        return isDowned(member) ? displayName + " (" + text("down") + ")" : displayName + " Lv" + member.level;
    }

    private void bindTombs(Wire.Snapshot view) {
        tombView = view;
        int used = 0;
        if (view != null) {
            for (int i = 0; i < view.entities.size() && used < tombs.length; i++) {
                Wire.Entity entity = view.entities.get(i);
                if (entity.kind != Wire.Kind.TOMB) continue;
                for (int j = 0; j < view.members.size(); j++) {
                    Wire.Member member = view.members.get(j);
                    if (member.id == entity.id) {
                        if (tombs[used] == null) add(tombs[used] = new TombMarker());
                        tombs[used++].bind(entity, member);
                        break;
                    }
                }
            }
        }
        while (used < tombs.length && tombs[used] != null) tombs[used++].entity = null;
    }

    private static final class TombMarker extends Group {
        private final ItemSprite stone = new ItemSprite(ItemSpriteSheet.TOMB);
        private final RenderedText name;
        private Wire.Entity entity;
        private Image avatar;
        private HeroClass type;
        private int tier = -1;
        private int image = ItemSpriteSheet.TOMB;
        private int placedCell = -1, placedWidth;
        private String label;

        TombMarker() {
            visible = false;
            int zoom = Math.round(PixelScene.defaultZoom * DeviceCompat.getRealPixelScaleX());
            name = new RenderedText(5 * zoom);
            name.scale.set(1f / zoom);
            add(stone);
            add(name);
        }

        void bind(Wire.Entity next, Wire.Member member) {
            entity = next;
            if (!next.name.equals(label)) {
                label = next.name;
                name.text(RoomScene.display(label, 16));
            }
            if (image != next.image) {
                image = next.image;
                stone.view(image, null);
                placedCell = -1;
            }
            HeroClass nextType = NativePartyOverlay.heroClass(member);
            if (type != nextType || tier != member.armorTier) {
                if (avatar != null) { remove(avatar); avatar.destroy(); }
                type = nextType;
                tier = member.armorTier;
                avatar = HeroSprite.avatar(type, tier);
                add(avatar);
            }
        }

        void place(Wire.Snapshot view, Level level) {
            visible = false;
            if (view == null || entity == null) return;
            int cell = entity.cell;
            if (cell < 0 || cell >= level.length() || cell >= view.visible.length || view.visible[cell] == 0
                    || level.heroFOV == null || !level.heroFOV[cell]) return;

            Camera world = Camera.main, ui = PixelScene.uiCamera;
            stone.camera = world;
            if (placedCell != cell || placedWidth != level.width()) {
                stone.place(cell);
                placedCell = cell;
                placedWidth = level.width();
            }
            if (!stone.isVisible()) return;

            float x = ((stone.x + stone.width() / 2 - world.scroll.x) * world.zoom + world.x - ui.x) / ui.zoom + ui.scroll.x;
            float y = ((stone.y - world.scroll.y) * world.zoom + world.y - ui.y) / ui.zoom + ui.scroll.y;
            float left = x - (avatar.width() + 2 + name.width()) / 2;
            avatar.x = PixelScene.align(ui, left);
            avatar.y = PixelScene.align(ui, y - avatar.height());
            name.x = PixelScene.align(ui, left + avatar.width() + 2);
            name.y = PixelScene.align(ui, y - (avatar.height() + name.height()) / 2);
            visible = true;
        }
    }

    private final class Marker extends Group {
        private final RenderedTextBlock name = PixelScene.renderTextBlock(5);
        private final ColorBlock distBg = new ColorBlock(1, 1, 0xB810141B);
        private final RenderedTextBlock distLabel = PixelScene.renderTextBlock(5);
        private final HealthBar health = new HealthBar();
        private final Image arrow = new Image();
        private final BuffIcon[] icons = new BuffIcon[3];
        private final int[] iconIds = {-1, -1, -1};
        private Object arrowKey;
        private int arrowColor = -1;
        private Wire.Member last;
        private boolean lastDead;
        private float ratio;
        private int lastEdgeTiles = -2;
        private com.shatteredpixel.shatteredpixeldungeon.messages.Languages lastLang;
        private com.shatteredpixel.shatteredpixeldungeon.messages.Languages lastNameLang;

        Marker() {
            visible = false;
            name.setHightlighting(false);
            distLabel.setHightlighting(false);
            health.setSize(16, 2);
            add(health);
            for (int i = 0; i < icons.length; i++) add(icons[i] = new BuffIcon(BuffIndicator.NONE, false));
            add(arrow);
            add(distBg);
            add(distLabel);
            add(name);
        }

        private void placeLabel(float x, float y) {
            if (name.left() != x || name.top() != y) name.setPos(x, y);
        }

        private void ensureArrow(int rgb) {
            if (arrowKey != null && arrowColor == rgb) return;
            if (arrowKey != null) TextureCache.remove(arrowKey);
            arrowColor = rgb;
            Pixmap pixmap = drawChunkyArrow(rgb);
            arrowKey = pixmap;
            SmartTexture texture = TextureCache.get(pixmap);
            texture.filter(SmartTexture.LINEAR, SmartTexture.LINEAR);
            arrow.texture(texture);
            arrow.origin.set(arrow.width / 2f, arrow.height / 2f);
            arrow.scale.set(ARROW_LOGICAL / arrow.width, ARROW_LOGICAL / arrow.height);
        }

        void place(Wire.Snapshot view, Level level, Wire.Member member, HeroSprite sprite) {
            boolean dead = isDowned(member);
            int color = NativePartyOverlay.color(member);
            var lang = com.shatteredpixel.shatteredpixeldungeon.messages.Messages.lang();
            if (last != member || lastDead != dead || lastNameLang != lang) {
                if (last == null || lastDead != dead || lastNameLang != lang
                        || last.level != member.level || !last.name.equals(member.name)) {
                    name.text(markerLabel(member));
                    lastDead = dead;
                    lastNameLang = lang;
                }
                if (last == null || last.color != member.color) {
                    name.hardlight(color);
                    distLabel.hardlight(0xFFF2D0);
                }
                ensureArrow(color);
                float nextRatio = member.maxHp == 0 ? 0 : (float) member.hp / member.maxHp;
                if (last == null || nextRatio != ratio) health.level(ratio = nextRatio);
                for (int i = 0; i < icons.length; i++) {
                    int id = i < member.effects.size() ? member.effects.get(i).icon : BuffIndicator.NONE;
                    if (id >= 0 && id < BuffIndicator.NONE && id != iconIds[i]) icons[i].refresh(id);
                    iconIds[i] = id;
                }
                last = member;
            }
            Camera world = Camera.main, ui = PixelScene.uiCamera;
            int width = level.width();
            float worldX = !dead && sprite != null ? sprite.x + sprite.width() / 2 : (member.cell % width + .5f) * DungeonTilemap.SIZE;
            float worldY = !dead && sprite != null ? sprite.y : (member.cell / width + .5f) * DungeonTilemap.SIZE;
            float x = ((worldX - world.scroll.x) * world.zoom + world.x - ui.x) / ui.zoom + ui.scroll.x;
            float y = ((worldY - world.scroll.y) * world.zoom + world.y - ui.y) / ui.zoom + ui.scroll.y;
            float left = insets.left + 14, right = ui.width - insets.right - 14;
            float top = insets.top + 26, bottom = ui.height - insets.bottom - 26;
            boolean inBounds = x >= left && x <= right && y >= top && y <= bottom;
            if (dead) {
                boolean tombVisible = member.cell < view.visible.length && view.visible[member.cell] != 0
                        && level.heroFOV != null && level.heroFOV[member.cell];
                if (tombVisible && inBounds) {
                    // TombMarker already displays the tombstone, avatar, and name right on screen.
                    visible = false;
                    return;
                }
            }
            visible = true;
            boolean overhead = !dead && sprite != null && sprite.isVisible() && inBounds;
            arrow.visible = !overhead;
            health.visible = overhead;
            if (overhead) {
                distBg.visible = distLabel.visible = false;
                placeLabel(PixelScene.align(ui, x - name.width() / 2), PixelScene.align(ui, y - 10));
                float hx = PixelScene.align(ui, x - 8), hy = PixelScene.align(ui, y - 3);
                if (health.left() != hx || health.top() != hy) health.setPos(hx, hy);
            } else {
                float dx = x - ui.width / 2f, dy = y - ui.height / 2f;
                float edge = Math.max(Math.abs(dx) / Math.max(1f, (right - left) / 2f),
                        Math.abs(dy) / Math.max(1f, (bottom - top) / 2f));
                float arrowX = clamp(ui.width / 2f + dx / Math.max(1f, edge), left, right);
                float arrowY = clamp(ui.height / 2f + dy / Math.max(1f, edge), top, bottom);
                float dirLen = (float) Math.hypot(dx, dy);
                float ux = dirLen > 0.001f ? dx / dirLen : 1f;
                float uy = dirLen > 0.001f ? dy / dirLen : 0f;
                float bob = (float) Math.sin(Game.timeTotal * 4.5f + member.color) * 1.1f;
                float drawX = arrowX + ux * bob;
                float drawY = arrowY + uy * bob;
                arrow.x = drawX - arrow.origin.x;
                arrow.y = drawY - arrow.origin.y;
                arrow.angle = (float) Math.toDegrees(Math.atan2(dy, dx));

                // Distance in tiles from camera visible edge to teammate world position.
                float viewLeft = world.scroll.x, viewRight = world.scroll.x + world.width;
                float viewTop = world.scroll.y, viewBottom = world.scroll.y + world.height;
                float outX = worldX < viewLeft ? viewLeft - worldX : (worldX > viewRight ? worldX - viewRight : 0f);
                float outY = worldY < viewTop ? viewTop - worldY : (worldY > viewBottom ? worldY - viewBottom : 0f);
                float outDist = (float) Math.hypot(outX, outY);
                int edgeTiles = outDist <= 0.5f ? 0 : Math.max(1, (int) Math.ceil(outDist / DungeonTilemap.SIZE));

                if (edgeTiles != lastEdgeTiles || lang != lastLang) {
                    lastEdgeTiles = edgeTiles;
                    lastLang = lang;
                    if (edgeTiles > 0) distLabel.text(text("edge_tiles", edgeTiles));
                    else distLabel.text("");
                }

                float labelY = arrowY + 7f;
                float maxLabelBottom = ui.height - insets.bottom - 14f;
                if (labelY > maxLabelBottom) labelY = arrowY - 14f;

                float nameX = clamp(arrowX - name.width() / 2f, insets.left + 2, ui.width - insets.right - name.width() - 2);
                placeLabel(PixelScene.align(ui, nameX), PixelScene.align(ui, labelY));

                distLabel.visible = distBg.visible = edgeTiles > 0;
                if (edgeTiles > 0) {
                    float dw = distLabel.width() + 4f;
                    float dh = distLabel.height() + 2f;
                    float dxPos = clamp(arrowX - dw / 2f, insets.left + 2, ui.width - insets.right - dw - 2);
                    float dyPos = labelY > arrowY ? name.bottom() + 1f : name.top() - dh - 1f;
                    distBg.x = PixelScene.align(ui, dxPos);
                    distBg.y = PixelScene.align(ui, dyPos);
                    distBg.size(dw, dh);
                    distLabel.setPos(PixelScene.align(ui, dxPos + 2f), PixelScene.align(ui, dyPos + 1f));
                }
            }
            int count = Math.min(icons.length, member.effects.size());
            for (int i = 0; i < icons.length; i++) {
                Image icon = icons[i];
                icon.visible = overhead && i < count && iconIds[i] >= 0 && iconIds[i] < BuffIndicator.NONE;
                if (icon.visible) {
                    icon.x = x + i * 7 - count * 3.5f;
                    icon.y = y - 18;
                }
            }
        }

        @Override public synchronized void destroy() {
            super.destroy();
            if (arrowKey != null) {
                TextureCache.remove(arrowKey);
                arrowKey = null;
            }
        }
    }

    /**
     * Self-drawn solid short arrow (triangle head + rectangle shaft of equal length) with a clean
     * external dark outline (pointing right at angle 0).
     */
    private static Pixmap drawChunkyArrow(int rgb) {
        int size = Math.round(ARROW_LOGICAL * ARROW_SCALE);
        Pixmap pixmap = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pixmap.setBlending(Pixmap.Blending.None);
        int fillR = (rgb >> 16) & 0xFF, fillG = (rgb >> 8) & 0xFF, fillB = rgb & 0xFF;
        int outR = 0x14, outG = 0x17, outB = 0x1F;
        float half = ARROW_LOGICAL / 2f;
        float sample = 1f / ARROW_SCALE;

        for (int py = 0; py < size; py++) {
            float y = Math.abs((py + 0.5f) / ARROW_SCALE - half);
            for (int px = 0; px < size; px++) {
                float x = (px + 0.5f) / ARROW_SCALE - half;
                float sd = arrowSdf(x, y);
                // External outline: sd <= 0 is full solid color; 0 < sd <= ARROW_OUTLINE is crisp dark border.
                float outerAlpha = clamp((ARROW_OUTLINE - sd) / sample + 0.5f, 0f, 1f);
                int alpha = Math.round(255f * outerAlpha);
                if (alpha <= 0) {
                    pixmap.drawPixel(px, py, 0);
                } else {
                    float fillMix = clamp((-sd) / sample + 0.5f, 0f, 1f);
                    int r = Math.round(outR + (fillR - outR) * fillMix);
                    int g = Math.round(outG + (fillG - outG) * fillMix);
                    int b = Math.round(outB + (fillB - outB) * fillMix);
                    int col = (r << 16) | (g << 8) | b;
                    pixmap.drawPixel(px, py, (col << 8) | alpha);
                }
            }
        }
        return pixmap;
    }

    /** Signed distance to solid arrow fill (<= 0 inside fill, > 0 outside) for mirrored y >= 0. */
    static float arrowSdf(float x, float y) {
        float ay = Math.abs(y);
        // Rectangle shaft: visible length ARROW_SHAFT_LENGTH ([-L, 0]), overlapped slightly (+0.5 inside head) to avoid any internal AA seam.
        float rdx = Math.max(-ARROW_SHAFT_LENGTH - x, x - 0.5f);
        float rdy = ay - ARROW_SHAFT_HALF_W;
        float sdRect = (rdx <= 0f && rdy <= 0f)
                ? Math.max(rdx, rdy)
                : (float) Math.hypot(Math.max(rdx, 0f), Math.max(rdy, 0f));

        // Triangle head: base at x = 0 (|y| <= ARROW_HEAD_HALF_W), tip at (ARROW_HEAD_HEIGHT, 0)
        float dBase = -x;
        float dSlope = edgeSignedDist(x, ay, ARROW_HEAD_HEIGHT, 0f, 0f, ARROW_HEAD_HALF_W);
        float sdTri;
        if (dBase <= 0f && dSlope <= 0f) {
            sdTri = Math.max(dBase, dSlope);
        } else {
            float d1 = segmentDist(x, ay, 0f, 0f, 0f, ARROW_HEAD_HALF_W);
            float d2 = segmentDist(x, ay, ARROW_HEAD_HEIGHT, 0f, 0f, ARROW_HEAD_HALF_W);
            sdTri = Math.min(d1, d2);
        }
        return Math.min(sdRect, sdTri);
    }

    /** Positive outside (to the left of directed segment a->b when y>=0), negative inside. */
    private static float edgeSignedDist(float px, float py, float ax, float ay, float bx, float by) {
        float ex = bx - ax, ey = by - ay;
        float len = (float) Math.hypot(ex, ey);
        // Outward normal for (tip -> upper wing -> notch) going counter-clockwise in screen-mirrored space:
        float nx = ey / len, ny = -ex / len;
        return (px - ax) * nx + (py - ay) * ny;
    }

    private static float segmentDist(float px, float py, float ax, float ay, float bx, float by) {
        float vx = bx - ax, vy = by - ay;
        float wx = px - ax, wy = py - ay;
        float len2 = vx * vx + vy * vy;
        float t = len2 <= 0f ? 0f : Math.max(0f, Math.min(1f, (wx * vx + wy * vy) / len2));
        float cx = ax + t * vx, cy = ay + t * vy;
        return (float) Math.hypot(px - cx, py - cy);
    }

    private static float clamp(float value, float lower, float upper) {
        return Math.max(lower, Math.min(upper, value));
    }
}
