package dev.spdmaker.mp.client;

import com.badlogic.gdx.graphics.Pixmap;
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
import com.watabou.glscripts.Script;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import com.watabou.glwrap.Quad;
import com.watabou.glwrap.Vertexbuffer;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Image;
import com.watabou.noosa.NoosaScript;
import com.watabou.noosa.Visual;
import com.watabou.utils.PointF;
import com.watabou.utils.RectF;
import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.mp.protocol.Wire;

import java.nio.Buffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;


/** Party decorations in the native scene; only the roster header handles input. */
final class NativePartyOverlay {
    private static final int[] COLORS = {0x69D1FF, 0xFFC36C, 0xA9EB78, 0xE9A3F7};

    private NativePartyOverlay() { }

    static int color(Wire.Member member) { return color(member.color); }

    static int color(int index) { return COLORS[Math.floorMod(index, COLORS.length)]; }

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
        private final RectF placed = new RectF();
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
            boolean translated = language != com.shatteredpixel.shatteredpixeldungeon.messages.Messages.lang();
            boolean changed = translated;
            if (next != last || translated) {
                language = com.shatteredpixel.shatteredpixeldungeon.messages.Messages.lang();
                last = next;
                int count = 0;
                if (next != null && next.depth != 0) for (int i = 0; i < next.members.size(); i++) {
                    Wire.Member member = next.members.get(i);
                    if (member.id != client.playerId() && count < rows.length) {
                        changed |= rows[count++].apply(member, translated);
                    }
                }
                if (count != teammateCount || translated) {
                    teammateCount = count;
                    if (count > 0) title.text(text("party", count + 1));
                    changed = true;
                }
            }
            visible = active = teammateCount > 0 && lane.height() >= HudRails.HEADER && lane.width() >= 54;
            if (!visible) { placed.setEmpty(); return; }
            if (!changed && expand == (room.rosterCollapsed ? 0 : 1) && lane.left == placed.left
                    && lane.top == placed.top && lane.right == placed.right && lane.bottom == placed.bottom) return;
            placed.set(lane.left, lane.top, lane.right, lane.bottom);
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

            boolean apply(Wire.Member next, boolean translated) {
                // Countdown-only snapshots carry fresh Member objects but identical display inputs.
                if (!translated && member != null && member.id == next.id && member.name.equals(next.name)
                        && member.color == next.color && member.hp == next.hp && member.maxHp == next.maxHp
                        && member.armorTier == next.armorTier && member.heroClass == next.heroClass
                        && member.depth == next.depth && member.branch == next.branch && member.decision == next.decision
                        && member.waitRounds == next.waitRounds && sameCaption(member.intent, next.intent)) return false;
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
                return true;
            }

            private boolean sameCaption(Wire.Intent a, Wire.Intent b) {
                return a == b || a != null && b != null && a.kind == b.kind && a.turns == b.turns && a.detail.equals(b.detail);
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
        private final NativeRoom room;
        private final NativeMirror mirror;
        private final Group routes = new Group() {
            @Override public void draw() {
                long start = FrameTrace.begin();
                try {
                    super.draw();
                } finally {
                    FrameTrace.end(FrameTrace.Phase.ROUTE_DRAW, start);
                }
            }
        };
        private final Group boxes = new Group(), symbols = new Group();
        private final RouteArrow[] arrows = new RouteArrow[Wire.MAX_PLAYERS];
        private final List<ColorBlock> pixels = new ArrayList<>();
        private final ColorBlock rejected = new ColorBlock(TILE, TILE, 0xFFD62E36);
        private float rejectedAt = Float.NEGATIVE_INFINITY;
        private static final int CHOOSING = Wire.IntentKind.values().length, WAITING = CHOOSING + 1;
        private final Image[][] icons = new Image[Wire.MAX_PLAYERS][WAITING + 1];
        private final Image[] marks = new Image[Wire.MAX_PLAYERS];
        private int used;
        private Wire.Snapshot last;

        MapMarks(RoomClient client, NativeRoom room, NativeMirror mirror) {
            this.client = client;
            this.room = room;
            this.mirror = mirror;
            camera = Camera.main;
            active = false; // Children are positioned and faded explicitly by draw().
            add(routes);
            add(boxes);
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
            Wire.Snapshot view = client.joined() && client.playing() && room.showsPartyMap() ? client.snapshot() : null;
            if (view != null && (Dungeon.level == null || view.depth != Dungeon.depth || view.branch != Dungeon.branch
                    || view.width != Dungeon.level.width() || view.height != Dungeon.level.height())) view = null;
            if (view == null) {
                if (last != null) updateRoutes(null);
                last = null;
                rejectedAt = Float.NEGATIVE_INFINITY;
                return;
            }
            // Route previews and rejected clicks are local feedback even in a one-seat room.
            boolean party = view.members.size() > 1;
            boxes.visible = symbols.visible = party;
            if (party && last != view && !sameSymbols(last, view)) {
                used = 0;
                for (Image[] slot : icons) for (Image icon : slot) if (icon != null) icon.visible = false;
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
                for (int i = used; i < pixels.size(); i++) pixels.get(i).visible = false;
            }
            last = view;
            updateRoutes(view);
            if (party) updateMarks(view);
            float opacity = 1f - (Game.timeTotal - rejectedAt) / .55f;
            rejected.visible = opacity > 0f;
            if (rejected.visible) rejected.alpha(.58f * opacity);
            super.draw();
        }

        private static boolean sameSymbols(Wire.Snapshot old, Wire.Snapshot view) {
            if (old == null || old.width != view.width || old.depth != view.depth || old.branch != view.branch
                    || old.members.size() != view.members.size()) return false;
            for (int i = 0; i < view.members.size(); i++) {
                Wire.Member a = old.members.get(i), b = view.members.get(i);
                if (a.id != b.id || a.color != b.color || a.cell != b.cell || a.decision != b.decision
                        || a.cell >= 0 && old.visible[a.cell] != view.visible[b.cell]) return false;
                if (a.intent != b.intent && (a.intent == null || b.intent == null || a.intent.kind != b.intent.kind
                        || a.intent.cell != b.intent.cell || hasRoute(a) != hasRoute(b))) return false;
            }
            return true;
        }

        private void updateRoutes(Wire.Snapshot view) {
            long start = FrameTrace.begin();
            try {
                prepareRoutes(view);
            } finally {
                FrameTrace.end(FrameTrace.Phase.ROUTE_DRAW, start);
            }
        }

        private void prepareRoutes(Wire.Snapshot view) {
            for (RouteArrow arrow : arrows) if (arrow != null) {
                arrow.visible = false;
                if (view == null) arrow.previous = null;
            }
            if (view == null) return;
            boolean pending = room.partyPlaybackPending();
            for (Wire.Member member : view.members) {
                RouteArrow arrow = arrows[member.color];
                if (member.hp <= 0 || member.depth != view.depth || member.branch != view.branch || member.cell < 0) {
                    if (arrow != null) arrow.previous = null;
                    continue;
                }
                HeroSprite sprite = member.id == client.playerId() && Dungeon.hero.sprite instanceof HeroSprite
                        ? (HeroSprite) Dungeon.hero.sprite : mirror.partySprite(member.id);
                RoomEffects.Event motion = sprite == null ? null : room.partyMotion(sprite);
                if (arrow == null) {
                    if (!hasRoute(member) && (motion == null || motion.kind != RoomEffects.Kind.MOVE)) continue;
                    arrow = arrows[member.color] = new RouteArrow(color(member));
                    routes.add(arrow);
                }
                arrow.place(view, member, sprite, motion, pending);
            }
        }

        private static boolean hasRoute(Wire.Member member) {
            return member.intent != null && !member.intent.route.isEmpty();
        }

        private static boolean known(Wire.Snapshot view, int cell) {
            return cell >= 0 && cell < view.tiles.length && (view.visible[cell] != 0 || (view.tiles[cell] & 255) != 255)
                    && (Dungeon.level.heroFOV[cell] || Dungeon.level.visited[cell] || Dungeon.level.mapped[cell]);
        }

        private static boolean neighbor(int a, int b, int width) {
            return a != b && Math.abs(a % width - b % width) <= 1 && Math.abs(a / width - b / width) <= 1;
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
            if (hasRoute(member)) return; // The route's single arrowhead already marks the destination.
            int rgb = color(member);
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
            rect(x + inset, y + inset, side, 1, rgb, .94f);
            rect(x + inset, y + TILE - inset - 1, side, 1, rgb, .94f);
            rect(x + inset, y + inset + 1, 1, side - 2, rgb, .94f);
            rect(x + TILE - inset - 1, y + inset + 1, 1, side - 2, rgb, .94f);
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

        private void rect(float x, float y, float width, float height, int color, float alpha) {
            if (used == pixels.size()) {
                ColorBlock pixel = new ColorBlock(0, 0, 0xFFFFFFFF);
                pixels.add(pixel);
                boxes.add(pixel);
            }
            ColorBlock pixel = pixels.get(used++);
            pixel.x = x;
            pixel.y = y;
            pixel.size(width, height);
            pixel.hardlight(color);
            pixel.alpha(alpha);
            pixel.visible = true;
        }

        private static final int MAX_POINTS = 2 * Wire.MAX_PREVIEW_STEPS + 2;
        private static final float OUTER = 2.25f, INNER = 1.15f, BORDER = OUTER - INNER;
        private static final float OPACITY = .82f, MIN_LENGTH = .04f;
        private static final float HEAD_HALF_BASE = 4.5f, HEAD_HALF_TEXTURE = 5.5f;
        private static final float ROOT_3 = (float) Math.sqrt(3), HEAD_LENGTH = HEAD_HALF_BASE * ROOT_3;

        private static final class RouteArrow extends Group {
            private final RouteStroke stroke;
            private final Image head = new Image();
            private final int rgb, dark;
            private Object headKey;
            private final float[] xs = new float[MAX_POINTS], ys = new float[MAX_POINTS];
            private int count, tailCell, previousTailCell;
            private Wire.Member previous;
            private HeroSprite lastSprite;
            private int lastAnchor = -1;
            private float lastZoom, lastWidth, lastHeight;
            private PointF anchorPosition;

            RouteArrow(int rgb) {
                this.rgb = rgb;
                dark = rgb >> 2 & 0x3F3F3F;
                add(stroke = new RouteStroke(rgb, dark));
                add(head);
            }

            void place(Wire.Snapshot view, Wire.Member member, HeroSprite sprite, RoomEffects.Event motion, boolean pending) {
                if (previous != null && previous.id != member.id) previous = null;
                Wire.Member earlier = previous;
                if (!pending || earlier == null) previous = hasRoute(member) ? member : null;
                if (sprite == null || sprite.ch == null || !sprite.ch.isAlive() || sprite.parent == null
                        || !sprite.visible || (sprite.ch != Dungeon.hero && sprite.ch.invisible > 0)
                        || motion != null && motion.kind != RoomEffects.Kind.MOVE) return;

                int from = motion == null ? sprite.ch.pos : motion.from;
                int anchor = motion == null ? from : motion.to;
                if (!known(view, anchor) || motion != null && !neighbor(from, anchor, view.width)) return;
                if (sprite != lastSprite || anchor != lastAnchor || Camera.main.zoom != lastZoom
                        || sprite.width() != lastWidth || sprite.height() != lastHeight) {
                    lastSprite = sprite;
                    lastAnchor = anchor;
                    lastZoom = Camera.main.zoom;
                    lastWidth = sprite.width();
                    lastHeight = sprite.height();
                    anchorPosition = sprite.worldToCamera(anchor);
                }
                // Remove the sprite's perspective/centering offset, but keep its actual sub-tile tween displacement.
                xs[0] = x(anchor, view) + (sprite.x - anchorPosition.x);
                ys[0] = y(anchor, view) + (sprite.y - anchorPosition.y);
                int col = (int) Math.floor(xs[0] / TILE), row = (int) Math.floor(ys[0] / TILE);
                int startCell = col + row * view.width;
                if (col < 0 || col >= view.width || row < 0 || row >= view.height || !known(view, startCell)
                        || sprite.ch != Dungeon.hero && !Dungeon.level.heroFOV[startCell]) return;

                count = 1;
                tailCell = from;
                previousTailCell = -1;
                if (motion != null && !append(view, anchor)) return;

                int next = after(member, anchor);
                if (next >= 0) {
                    previous = member;
                    append(view, member.intent.route, next, member.intent.route.size());
                } else if (anchor == member.cell) {
                    previous = null;
                } else if (pending) {
                    // Stitch only a previously disclosed prefix to the new authoritative position.
                    // Never extend an old goal after an interruption, or infer a shortcut across a missing step.
                    int start = after(earlier, anchor), end = after(earlier, member.cell);
                    if (start >= 0 && end > start && append(view, earlier.intent.route, start, end) && hasRoute(member)) {
                        append(view, member.intent.route, 0, member.intent.route.size());
                    }
                }
                if (count < 2) return;

                int last = count - 1;
                float tipX = xs[last], tipY = ys[last];
                float dx = tipX - xs[last - 1], dy = tipY - ys[last - 1];
                float length = length(dx, dy);
                if (length < MIN_LENGTH) return;
                dx /= length;
                dy /= length;
                float headSize = Math.min(1f, length / (HEAD_LENGTH + 1.25f));
                // Cut the shaft on the very same plane used by the triangle's image origin.
                xs[last] = tipX - dx * HEAD_LENGTH * headSize;
                ys[last] = tipY - dy * HEAD_LENGTH * headSize;
                float alpha = OPACITY * Math.min(1f, length / 3);
                stroke.place(xs, ys, count, alpha, headSize);
                if (headKey == null) {
                    Pixmap pixmap = triangle(rgb, dark);
                    headKey = pixmap;
                    SmartTexture texture = TextureCache.get(pixmap);
                    texture.filter(SmartTexture.LINEAR, SmartTexture.LINEAR);
                    head.texture(texture);
                    head.origin.set(0, head.height / 2f);
                }
                head.scale.set(HEAD_LENGTH * headSize / head.width, 2 * HEAD_HALF_TEXTURE * headSize / head.height);
                head.x = xs[last];
                head.y = ys[last] - head.origin.y;
                head.angle = (float) Math.toDegrees(Math.atan2(dy, dx));
                head.alpha(alpha);
                visible = true;
            }

            /** Index of the first remaining route cell when standing at cell, or -1 if not on the route. */
            private static int after(Wire.Member plan, int cell) {
                if (plan == null || !hasRoute(plan)) return -1;
                if (plan.cell == cell) return 0;
                List<Integer> steps = plan.intent.route;
                for (int i = 0; i < steps.size(); i++) if (steps.get(i) == cell) return i + 1;
                return -1;
            }

            private boolean append(Wire.Snapshot view, List<Integer> cells, int start, int end) {
                for (int i = start; i < end; i++) if (!append(view, cells.get(i))) return false;
                return true;
            }

            private boolean append(Wire.Snapshot view, int cell) {
                // Don't double back over the segment that is still being played.
                if (cell == previousTailCell || !known(view, cell) || !neighbor(tailCell, cell, view.width)) return false;
                xs[count] = x(cell, view);
                ys[count++] = y(cell, view);
                previousTailCell = tailCell;
                tailCell = cell;
                return true;
            }

            @Override public synchronized void destroy() {
                super.destroy();
                if (headKey != null) TextureCache.remove(headKey);
            }
        }

        /** The base is clipped by x=0 on the quad, with no transparent padding behind the butt. */
        private static Pixmap triangle(int rgb, int dark) {
            int width = Math.round(HEAD_LENGTH * 8), height = Math.round(2 * HEAD_HALF_TEXTURE * 8);
            Pixmap pixmap = new Pixmap(width, height, Pixmap.Format.RGBA8888);
            pixmap.setBlending(Pixmap.Blending.None);
            float sample = .125f;
            for (int y = 0; y < height; y++) {
                float across = Math.abs((y + .5f) * 2 * HEAD_HALF_TEXTURE / height - HEAD_HALF_TEXTURE);
                for (int x = 0; x < width; x++) {
                    float along = (x + .5f) * HEAD_LENGTH / width;
                    float side = (HEAD_HALF_BASE - along / ROOT_3 - across) * ROOT_3 / 2;
                    int color = Math.min(along, side) < BORDER ? dark : rgb;
                    int coverage = Math.round(255 * Math.max(0, Math.min(1, side / sample + .5f)));
                    pixmap.drawPixel(x, y, color << 8 | coverage);
                }
            }
            return pixmap;
        }

        private static float length(float x, float y) { return (float) Math.sqrt(x * x + y * y); }

        /** One joined outline ring and one fill, with no alpha overlap at bends or caps. */
        private static final class RouteStroke extends Visual {
            private static final int START = 1, CAP = 2, JOIN = 3;
            private final int rgb, dark;
            private final FloatBuffer vertices = Quad.createSet(3 * MAX_POINTS + 1);
            private Vertexbuffer buffer;
            private int outlineQuads, fillQuads, size;
            private float tipScale, secondLength, secondNX, secondNY;
            private final float[] pathX = new float[MAX_POINTS], pathY = new float[MAX_POINTS];
            private final float[] nx = new float[MAX_POINTS], ny = new float[MAX_POINTS];

            RouteStroke(int rgb, int dark) {
                super(0, 0, 0, 0);
                this.rgb = rgb;
                this.dark = dark;
            }

            void place(float[] xs, float[] ys, int count, float alpha, float tipScale) {
                alpha(alpha);
                // The two-point mesh has no fixed vertices, even while the head shrinks.
                boolean changed = size != count || count > 2 && this.tipScale != tipScale;
                for (int i = 1; count > 2 && i < count && !changed; i++) {
                    changed = pathX[i] != xs[i] || pathY[i] != ys[i];
                }
                if (changed) rebuild(xs, ys, count, tipScale);

                float dx = xs[1] - xs[0], dy = ys[1] - ys[0], len = length(dx, dy);
                float alongX = len == 0 ? secondNY : dx / len;
                float alongY = len == 0 ? -secondNX : dy / len;
                float cap = Math.min(BORDER, len * .45f);
                float firstNX = -alongY, firstNY = alongX;
                float joinNX = firstNX, joinNY = firstNY;
                if (count == 2) {
                    firstNX *= tipScale;
                    firstNY *= tipScale;
                    joinNX = firstNX;
                    joinNY = firstNY;
                } else {
                    // Limit the live miter as the first segment shortens so the quads never fold over.
                    float miter = Math.max(.001f, 1 + firstNX * secondNX + firstNY * secondNY);
                    joinNX = (firstNX + secondNX) / miter;
                    joinNY = (firstNY + secondNY) / miter;
                    float clip = miterClip(joinNX, joinNY, firstNX, firstNY, len - cap, secondLength);
                    joinNX *= clip;
                    joinNY *= clip;
                }
                section(START, xs[0], ys[0], firstNX, firstNY);
                section(CAP, xs[0] + cap * alongX, ys[0] + cap * alongY, firstNX, firstNY);
                section(JOIN, xs[1], ys[1], joinNX, joinNY);
            }

            private void section(int index, float x, float y, float normalX, float normalY) {
                // The stroke shader reads the model uniform as center.xy/normal.xy columns.
                int column = 4 * (index - 1);
                matrix[column] = x;
                matrix[column + 1] = y;
                matrix[column + 2] = normalX;
                matrix[column + 3] = normalY;
            }

            private static float miterClip(float mx, float my, float nx, float ny, float before, float after) {
                float extension = OUTER * Math.abs(mx * ny - my * nx);
                float limit = .45f * Math.min(before, after);
                return extension > limit ? limit / extension : 1;
            }

            private void rebuild(float[] xs, float[] ys, int count, float tipScale) {
                size = count;
                this.tipScale = tipScale;
                if (count > 2) {
                    System.arraycopy(xs, 1, pathX, 1, count - 1);
                    System.arraycopy(ys, 1, pathY, 1, count - 1);
                    float dx = xs[2] - xs[1], dy = ys[2] - ys[1];
                    secondLength = length(dx, dy);
                    secondNX = -dy / secondLength;
                    secondNY = dx / secondLength;
                    float prevX = secondNX, prevY = secondNY, prevLen = secondLength;
                    for (int i = 2; i < count - 1; i++) {
                        dx = xs[i + 1] - xs[i];
                        dy = ys[i + 1] - ys[i];
                        float len = length(dx, dy);
                        float curX = -dy / len, curY = dx / len;
                        float miter = Math.max(.001f, 1 + prevX * curX + prevY * curY);
                        float mx = (prevX + curX) / miter, my = (prevY + curY) / miter;
                        float clip = miterClip(mx, my, prevX, prevY, prevLen, len);
                        nx[i] = mx * clip;
                        ny[i] = my * clip;
                        prevX = curX;
                        prevY = curY;
                        prevLen = len;
                    }
                    nx[count - 1] = prevX * tipScale;
                    ny[count - 1] = prevY * tipScale;
                }

                ((Buffer) vertices).clear();
                quad(START, CAP, OUTER, -OUTER);
                for (int end = JOIN; end <= count + 1; end++) {
                    quad(end - 1, end, OUTER, INNER);
                    quad(end - 1, end, -INNER, -OUTER);
                }
                outlineQuads = 2 * (count - 1) + 1;
                for (int end = JOIN; end <= count + 1; end++) quad(end - 1, end, INNER, -INNER);
                fillQuads = count - 1;
                if (buffer == null) buffer = new Vertexbuffer(vertices);
                else buffer.updateVertices(vertices, 0, vertices.position());
            }

            private void quad(int a, int b, float outer, float inner) {
                vertex(a, outer);
                vertex(b, outer);
                vertex(b, inner);
                vertex(a, inner);
            }

            private void vertex(int section, float width) {
                if (section <= JOIN) {
                    vertices.put(0f).put(0f).put(section).put(width);
                } else {
                    int i = section - 2;
                    vertices.put(pathX[i] + nx[i] * width).put(pathY[i] + ny[i] * width).put(0f).put(0f);
                }
            }

            // World-space vertices, not Visual's zero-sized screen-culling bounds.
            @Override public boolean isVisible() { return visible; }

            @Override public void draw() {
                if (buffer == null) return;
                Camera camera = camera();
                if (camera == null) camera = Camera.main;
                // Keep Noosa's camera/scissor cache in sync with the ordinary images around the stroke.
                NoosaScript.get().camera(camera);
                RouteStrokeScript script = Script.use(RouteStrokeScript.class);
                if (camera != null && camera.matrix != null) script.uCamera.valueM4(camera.matrix);
                script.uModel.valueM4(matrix);
                drawPass(script, dark, outlineQuads, 0);
                drawPass(script, rgb, fillQuads, outlineQuads);
            }

            private void drawPass(RouteStrokeScript script, int color, int count, int offset) {
                script.uColorM.value4f((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, am);
                script.drawQuadSet(buffer, count, offset);
            }

            @Override public void destroy() {
                super.destroy();
                if (buffer != null) buffer.delete();
            }
        }

        private static float x(int cell, Wire.Snapshot view) { return (cell % view.width + .5f) * TILE; }
        private static float y(int cell, Wire.Snapshot view) { return (cell / view.width + .5f) * TILE; }
    }

    /** Static world vertices use section 0; three live cross-sections share uniform center/normal pairs. */
    public static final class RouteStrokeScript extends NoosaScript {
        @Override protected String shader() {
            return "uniform mat4 uCamera;\n"
                    + "uniform mat4 uModel;\n"
                    + "attribute vec4 aXYZW;\n"
                    + "attribute vec2 aUV;\n"
                    + "void main() {\n"
                    + "  vec2 p = aXYZW.xy;\n"
                    + "  if (aUV.x > 0.5) {\n"
                    + "    vec4 s = aUV.x < 1.5 ? uModel[0] : (aUV.x < 2.5 ? uModel[1] : uModel[2]);\n"
                    + "    p = s.xy + aUV.y * s.zw;\n"
                    + "  }\n"
                    + "  gl_Position = uCamera * vec4(p, 0.0, 1.0);\n"
                    + "}\n//\n"
                    + "#ifdef GL_ES\nprecision mediump float;\n#endif\n"
                    + "uniform vec4 uColorM;\n"
                    + "void main() { gl_FragColor = uColorM; }\n";
        }
    }
}
