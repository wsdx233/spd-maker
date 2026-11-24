package dev.spdmaker.mp.client;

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
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Group;
import com.watabou.noosa.Image;
import com.watabou.noosa.RenderedText;
import com.watabou.utils.DeviceCompat;
import com.watabou.utils.RectF;
import dev.spdmaker.mp.protocol.Wire;

/** Non-interactive party annotations over the original scene; never creates actors. */
final class NativePartyMarkers extends Group {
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
            if (member.id == client.playerId() || member.hp <= 0 || member.cell < 0 || member.cell >= level.length()) continue;
            if (used == markers.length) break;
            if (markers[used] == null) add(markers[used] = new Marker());
            markers[used++].place(member, mirror.partySprite(member.id));
        }
        while (used < markers.length && markers[used] != null) markers[used++].visible = false;
        super.draw();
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
            // Use PixelScene's font scale without rebuilding a text block as the camera pans.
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
        private final HealthBar health = new HealthBar();
        private final Image arrow = Icons.RIGHTARROW.get();
        private final BuffIcon[] icons = new BuffIcon[3];
        private final int[] iconIds = {-1, -1, -1};
        private Wire.Member last;
        private float ratio;

        Marker() {
            visible = false;
            name.setHightlighting(false);
            arrow.origin.set(arrow.width() / 2, arrow.height() / 2);
            health.setSize(16, 2);
            add(health);
            for (int i = 0; i < icons.length; i++) add(icons[i] = new BuffIcon(BuffIndicator.NONE, false));
            add(arrow);
            add(name);
        }

        private void placeLabel(float x, float y) {
            if (name.left() != x || name.top() != y) name.setPos(x, y);
        }

        void place(Wire.Member member, HeroSprite sprite) {
            visible = true;
            if (last != member) {
                if (last == null || last.level != member.level || !last.name.equals(member.name)) {
                    name.text(RoomScene.display(member.name, 10) + " Lv" + member.level);
                }
                if (last == null || last.color != member.color) {
                    int color = NativePartyOverlay.color(member);
                    name.hardlight(color);
                    arrow.hardlight(color);
                }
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
            int width = Dungeon.level.width();
            float worldX = sprite != null ? sprite.x + sprite.width() / 2 : (member.cell % width + .5f) * DungeonTilemap.SIZE;
            float worldY = sprite != null ? sprite.y : (member.cell / width + .5f) * DungeonTilemap.SIZE;
            float x = ((worldX - world.scroll.x) * world.zoom + world.x - ui.x) / ui.zoom + ui.scroll.x;
            float y = ((worldY - world.scroll.y) * world.zoom + world.y - ui.y) / ui.zoom + ui.scroll.y;
            float left = insets.left + 12, right = ui.width - insets.right - 12;
            float top = insets.top + 24, bottom = ui.height - insets.bottom - 24;
            boolean overhead = sprite != null && sprite.isVisible() && x >= left && x <= right && y >= top && y <= bottom;
            arrow.visible = !overhead;
            health.visible = overhead;
            if (overhead) {
                placeLabel(PixelScene.align(ui, x - name.width() / 2), PixelScene.align(ui, y - 10));
                float hx = PixelScene.align(ui, x - 8), hy = PixelScene.align(ui, y - 3);
                if (health.left() != hx || health.top() != hy) health.setPos(hx, hy);
            } else {
                float dx = x - ui.width / 2, dy = y - ui.height / 2;
                float edge = Math.max(Math.abs(dx) / Math.max(1, (right - left) / 2),
                        Math.abs(dy) / Math.max(1, (bottom - top) / 2));
                float arrowX = clamp(ui.width / 2 + dx / Math.max(1, edge), left, right);
                float arrowY = clamp(ui.height / 2 + dy / Math.max(1, edge), top, bottom);
                arrow.x = arrowX - arrow.width() / 2;
                arrow.y = arrowY - arrow.height() / 2;
                arrow.angle = (float) Math.toDegrees(Math.atan2(dy, dx));
                placeLabel(clamp(arrowX - name.width() / 2, insets.left + 2, ui.width - insets.right - name.width() - 2), arrowY + 6);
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
    }

    private static float clamp(float value, float lower, float upper) {
        return Math.max(lower, Math.min(upper, value));
    }
}
