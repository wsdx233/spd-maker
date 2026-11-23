package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.ui.Button;
import com.watabou.noosa.audio.Sample;
import com.watabou.noosa.NinePatch;
import static dev.spdmaker.mp.client.HudText.text;
import com.watabou.noosa.Camera;
import com.watabou.noosa.ColorBlock;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Image;
import com.watabou.utils.RectF;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.mp.protocol.Wire;

import java.util.ArrayList;
import java.util.List;


/** Party decorations in the native scene; only the roster header handles input. */
final class NativePartyOverlay {
    private static final int[] COLORS = {0x69D1FF, 0xFFC36C, 0xA9EB78, 0xE9A3F7};

    private NativePartyOverlay() { }

    static int color(Wire.Member member) { return COLORS[member.color]; }

    static String decision(Wire.Member member) {
        switch (member.decision) {
            case OFFLINE: return text("offline");
            case DOWN: return text("down");
            case WAIT_ME: return member.waitRounds > 0 ? text("wait_rounds", member.waitRounds) : text("wait");
            case AUTO_WAIT: return text("auto_wait");
            default: break;
        }
        Wire.Intent intent = member.intent;
        if (intent == null) return text(member.decision == Wire.Decision.READY ? "ready" : "thinking");
        String action = intent.kind == Wire.IntentKind.ITEM && !intent.detail.isEmpty()
                ? text("use_item", RoomScene.display(intent.detail, 30))
                : text(intent.kind == Wire.IntentKind.WAIT ? "pass" : intent.kind.name().toLowerCase(java.util.Locale.ROOT));
        return action + (intent.turns == 0 ? " …" : intent.turns > 1 ? " ×" + intent.turns : "");
    }

    static HeroClass heroClass(Wire.Member member) {
        HeroClass type = HeroArchetypes.roomClass(member.heroClass);
        return type == null ? HeroClass.WARRIOR : type;
    }

    static final class Roster extends Group {
        private final NativeRoom room;
        private final RoomClient client;
        private final Card header;
        private final Image chevron = Icons.CHEVRON.get();
        private final RenderedTextBlock title = PixelScene.renderTextBlock(6);
        private final Row[] rows = new Row[Wire.MAX_PLAYERS - 1];
        private Wire.Snapshot last;
        private float expand = 1;
        private int teammateCount;
        private com.shatteredpixel.shatteredpixeldungeon.messages.Languages language;

        Roster(NativeRoom room, RoomClient client) {
            this.room = room;
            this.client = client;
            camera = PixelScene.uiCamera;
            add(header = new Card() {
                @Override protected void onClick() { super.onClick(); room.rosterCollapsed = !room.rosterCollapsed; }
                @Override protected String hoverText() { return text("party_hint"); }
            });
            chevron.origin.set(chevron.width() / 2, chevron.height() / 2);
            header.add(chevron);
            header.add(title);
            for (int i = 0; i < rows.length; i++) add(rows[i] = new Row());
        }

        void present(RectF lane) {
            Wire.Snapshot next = client.snapshot();
            if (next != last || language != com.shatteredpixel.shatteredpixeldungeon.messages.Messages.lang()) {
                language = com.shatteredpixel.shatteredpixeldungeon.messages.Messages.lang();
                last = next;
                teammateCount = 0;
                if (next != null && next.depth != 0) for (Wire.Member member : next.members) {
                    if (member.id != client.playerId() && teammateCount < rows.length) rows[teammateCount++].apply(member);
                }
                if (teammateCount > 0) title.text(text("party", teammateCount + 1));
            }
            visible = active = teammateCount > 0 && lane.height() >= HudRails.HEADER && lane.width() >= 54;
            if (!visible) return;
            float x = lane.left, y = lane.top;
            header.place(x, y, Math.min(lane.width(), Math.max(46, title.width() + 17)), HudRails.HEADER);
            title.setPos(x + 13, y + 3);
            chevron.x = x + 4;
            chevron.y = y + Math.round((HudRails.HEADER - chevron.height()) / 2);
            expand = Math.max(0, Math.min(1, expand + (room.rosterCollapsed ? -1 : 1) * Game.elapsed * 10));
            chevron.angle = 180 * expand;
            int fit = HudRails.rows(lane.height(), teammateCount);
            for (int i = 0; i < rows.length; i++) {
                Row row = rows[i];
                row.visible = i < fit && expand > 0;
                row.active = row.visible && !room.rosterCollapsed;
                if (row.visible) {
                    row.place(x, y + HudRails.HEADER + HudRails.GAP + i * HudRails.ROW, lane.width(), HudRails.ROW - 1);
                    row.opacity(expand);
                }
            }
        }

        private class Row extends Card {
            private final ColorBlock stripe = new ColorBlock(2, 15, 0xFFFFFFFF);
            private final ColorBlock track = new ColorBlock(1, 2, 0xFF392A30);
            private final ColorBlock health = new ColorBlock(1, 2, 0xFFFFFFFF);
            private final RenderedTextBlock name = PixelScene.renderTextBlock(6);
            private final RenderedTextBlock state = PixelScene.renderTextBlock(6);
            private final RenderedTextBlock floor = PixelScene.renderTextBlock(6);
            private final Image skull = Icons.SKULL.get();
            private Image avatar;
            private HeroClass type;
            private int tier = -1;
            private Wire.Member member;
            private float ratio;
            private boolean relayout;
            private float lastOpacity = -1;

            Row() {
                add(stripe); add(track); add(health); add(name); add(state); add(floor); add(skull);
                name.setHightlighting(false);
                state.setHightlighting(false);
                skull.scale.set(.6f);
            }

            void apply(Wire.Member next) {
                member = next;
                relayout = true;
                lastOpacity = -1;
                int rgb = color(member);
                stripe.hardlight(rgb);
                name.hardlight(rgb);
                ratio = member.maxHp <= 0 ? 0 : Math.max(0, Math.min(1, (float) member.hp / member.maxHp));
                health.hardlight(ratio <= .25f ? 0xC67555 : ratio <= .5f ? 0xCCA063 : 0x88AF80);
                health.visible = ratio > 0;
                HeroClass current = heroClass(member);
                if (avatar == null || type != current || tier != member.armorTier) {
                    if (avatar != null) { remove(avatar); avatar.destroy(); }
                    type = current;
                    tier = member.armorTier;
                    add(avatar = HeroSprite.avatar(type, tier));
                }
            }

            @Override void place(float x, float y, float width, float height) {
                boolean changed = relayout || x != left() || y != top() || width != width();
                super.place(x, y, width, height);
                if (!changed) return;
                relayout = false;
                stripe.x = x + 3; stripe.y = y + 4;
                avatar.x = x + 5; avatar.y = y + Math.round((height - avatar.height()) / 2);
                int start = 6 + (int) Math.ceil(avatar.width());
                float tx = x + start;
                int lineWidth = (int) width - start - 4;
                track.x = health.x = tx;
                track.y = health.y = y + 11;
                track.size(lineWidth, 2);
                health.size(Math.round(lineWidth * ratio), 2);
                floor.visible = member.depth != Dungeon.depth || member.branch != Dungeon.branch;
                if (floor.visible) {
                    floor.text(text("floor", member.depth));
                    floor.hardlight(0xDAC497);
                    floor.setPos(right() - floor.width() - 4, y + 2);
                }
                fit(name, RoomScene.display(member.name, 26), lineWidth - (floor.visible ? (int) Math.ceil(floor.width()) + 3 : 0));
                name.setPos(tx, y + 2);
                skull.visible = member.decision == Wire.Decision.DOWN;
                skull.x = tx;
                skull.y = y + 15;
                float stateX = skull.visible ? tx + skull.width() + 1 : tx;
                fit(state, decision(member), (int) (right() - stateX - 4));
                state.setPos(stateX, y + 15);
                state.hardlight(member.decision == Wire.Decision.READY ? 0xA5D4A1 : 0xD5D0CB);
            }

            void opacity(float alpha) {
                if (alpha == lastOpacity) return;
                lastOpacity = alpha;
                float faded = member.decision == Wire.Decision.OFFLINE ? alpha * .52f : alpha;
                patch.alpha(alpha * .86f);
                stripe.alpha(faded); track.alpha(faded); health.alpha(faded);
                avatar.alpha(faded); name.alpha(faded); state.alpha(faded); floor.alpha(faded); skull.alpha(faded);
            }

            @Override protected void onClick() { super.onClick(); room.openMember(member.id); }
        }
    }

    private static class Card extends Button {
        final NinePatch patch = Chrome.get(Chrome.Type.TOAST_TR);

        Card() { camera = PixelScene.uiCamera; addToBack(patch); patch.alpha(.86f); }

        void place(float x, float y, float width, float height) {
            if (left() == x && top() == y && width() == width && height() == height) return;
            setRect(x, y, width, height);
            patch.x = x; patch.y = y;
            patch.size(width, height);
        }

        @Override protected void onClick() { Sample.INSTANCE.play(Assets.Sounds.CLICK); }
    }

    static void fit(RenderedTextBlock label, String value, int width) {
        label.visible = width > 0;
        label.text(value);
        int chars = value.codePointCount(0, value.length());
        while (label.width() > width && chars > 1) label.text(RoomScene.display(value, --chars));
        if (label.width() > width) label.visible = false;
    }

    static final class MapMarks extends Group {
        private static final int TILE = DungeonTilemap.SIZE;
        private final RoomClient client;
        private final Group lines = new Group(), symbols = new Group();
        private final List<ColorBlock> pixels = new ArrayList<>();
        private final ColorBlock rejected = new ColorBlock(TILE, TILE, 0xFFD62E36);
        private float rejectedAt = Float.NEGATIVE_INFINITY;
        private static final int CHOOSING = Wire.IntentKind.values().length, WAITING = CHOOSING + 1;
        private final Image[][] icons = new Image[Wire.MAX_PLAYERS][WAITING + 1];
        private final Image[] marks = new Image[Wire.MAX_PLAYERS];
        private int used;
        private Wire.Snapshot last;
        private boolean joined;

        MapMarks(RoomClient client) {
            this.client = client;
            camera = Camera.main;
            add(lines);
            add(symbols);
            rejected.visible = false;
            add(rejected);
        }

        void reject(int cell, Wire.Snapshot view) {
            rejected.x = x(cell, view) - TILE / 2f;
            rejected.y = y(cell, view) - TILE / 2f;
            rejectedAt = Game.timeTotal;
        }

        @Override public void draw() {
            Wire.Snapshot view = client.snapshot();
            if (last != view || joined != client.joined()) {
                last = view;
                joined = client.joined();
                used = 0;
                for (Image[] slot : icons) for (Image icon : slot) if (icon != null) icon.visible = false;
                if (joined && view != null && view.depth == Dungeon.depth && view.branch == Dungeon.branch) {
                    for (Wire.Member member : view.members) {
                        if (member.intent != null) {
                            drawIntent(view, member);
                        } else if (member.id != client.playerId() && member.cell >= 0 && view.visible[member.cell] != 0) {
                            if (member.decision == Wire.Decision.THINKING) {
                                drawIcon(view, member, member.cell, CHOOSING, Icons.INFO);
                            } else if (member.decision == Wire.Decision.WAIT_ME) {
                                drawIcon(view, member, member.cell, WAITING, Icons.BUSY);
                            }
                        }
                    }
                }
                for (int i = used; i < pixels.size(); i++) pixels.get(i).visible = false;
            }
            updateMarks(view);
            float opacity = 1f - (Game.timeTotal - rejectedAt) / .55f;
            rejected.visible = joined && opacity > 0f;
            if (rejected.visible) rejected.alpha(.58f * opacity);
            super.draw();
        }

        private void updateMarks(Wire.Snapshot view) {
            long now = System.nanoTime();
            for (int color = 0; color < marks.length; color++) {
                Wire.MarkCell mark = client.mapMark(color, now);
                boolean visible = mark != null && view != null && mark.depth == Dungeon.depth && mark.branch == Dungeon.branch
                        && mark.depth == view.depth && mark.branch == view.branch
                        && mark.cell < view.visible.length && view.visible[mark.cell] != 0;
                Image icon = marks[color];
                if (visible) {
                    if (icon == null) {
                        icon = marks[color] = Icons.TARGET.get();
                        icon.hardlight(COLORS[color]);
                        symbols.add(icon);
                    }
                    icon.x = x(mark.cell, view) - icon.width() / 2;
                    icon.y = y(mark.cell, view) - icon.height() / 2;
                }
                if (icon != null) icon.visible = visible;
            }
        }

        private void drawIntent(Wire.Snapshot view, Wire.Member member) {
            Wire.Intent intent = member.intent;
            int rgb = color(member);
            int prior = member.cell, previous = -1;
            for (int step : intent.route) {
                if (prior < 0 || Math.abs(prior % view.width - step % view.width) > 1
                        || Math.abs(prior / view.width - step / view.width) > 1) break;
                line(x(prior, view), y(prior, view), x(step, view), y(step, view), rgb);
                previous = prior;
                prior = step;
            }
            if (previous >= 0) {
                float x = x(prior, view), y = y(prior, view);
                float angle = (float) Math.atan2(y - y(previous, view), x - x(previous, view));
                arrowWing(x, y, angle + .68f, rgb);
                arrowWing(x, y, angle - .68f, rgb);
            }
            if (intent.cell < 0) {
                if (member.cell >= 0 && view.visible[member.cell] != 0) {
                    drawIcon(view, member, member.cell, intent.kind.ordinal(), icon(intent.kind));
                }
                return;
            }
            float x = x(intent.cell, view) - TILE / 2f;
            float y = y(intent.cell, view) - TILE / 2f;
            int inset = member.color;
            int side = TILE - 2 * inset;
            rect(x + inset, y + inset, side, 1, rgb, .94f, 0);
            rect(x + inset, y + TILE - inset - 1, side, 1, rgb, .94f, 0);
            rect(x + inset, y + inset + 1, 1, side - 2, rgb, .94f, 0);
            rect(x + TILE - inset - 1, y + inset + 1, 1, side - 2, rgb, .94f, 0);
            drawIcon(view, member, intent.cell, intent.kind.ordinal(), icon(intent.kind));
        }

        private void drawIcon(Wire.Snapshot view, Wire.Member member, int cell, int kind, Icons source) {
            float x = x(cell, view) - TILE / 2f;
            float y = y(cell, view) - TILE / 2f;
            Image icon = icons[member.color][kind];
            if (icon == null) {
                icon = icons[member.color][kind] = source.get();
                icon.scale.set(7 / Math.max(icon.width(), icon.height()));
                icon.hardlight(color(member));
                symbols.add(icon);
            }
            icon.x = x + 1 + 7 * (member.color & 1) + (7 - icon.width()) / 2;
            icon.y = y + 1 + 7 * (member.color >> 1) + (7 - icon.height()) / 2;
            icon.visible = true;
        }

        private static Icons icon(Wire.IntentKind kind) {
            switch (kind) {
                case MOVE: return Icons.RIGHTARROW;
                case ATTACK: return Icons.TARGET;
                case ITEM: return Icons.BACKPACK_LRG;
                case SEARCH: return Icons.MAGNIFY;
                case WAIT: return Icons.BUSY;
                case REST: return Icons.SLEEP;
                case STAIRS: return Icons.STAIRS;
                case SKILL: return Icons.TALENT;
                default: return Icons.CHECKED;
            }
        }

        private void arrowWing(float x, float y, float angle, int color) {
            line(x, y, x - 5 * (float) Math.cos(angle), y - 5 * (float) Math.sin(angle), color);
        }

        private void line(float x, float y, float endX, float endY, int color) {
            float dx = endX - x, dy = endY - y;
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            if (length == 0) return;
            float angle = (float) Math.toDegrees(Math.atan2(dy, dx));
            float nx = dy / length, ny = -dx / length;
            rect(x + 2.25f * nx, y + 2.25f * ny, length, 4.5f, color >> 2 & 0x3F3F3F, .55f, angle);
            rect(x + 1.15f * nx, y + 1.15f * ny, length, 2.3f, color, .73f, angle);
        }

        private void rect(float x, float y, float width, float height, int color, float alpha, float angle) {
            if (used == pixels.size()) {
                ColorBlock pixel = new ColorBlock(0, 0, 0xFFFFFFFF);
                pixels.add(pixel);
                lines.add(pixel);
            }
            ColorBlock pixel = pixels.get(used++);
            pixel.x = x;
            pixel.y = y;
            pixel.size(width, height);
            pixel.hardlight(color);
            pixel.alpha(alpha);
            pixel.angle = angle;
            pixel.visible = true;
        }

        private static float x(int cell, Wire.Snapshot view) { return (cell % view.width + .5f) * TILE; }
        private static float y(int cell, Wire.Snapshot view) { return (cell / view.width + .5f) * TILE; }
    }
}
