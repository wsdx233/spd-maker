package dev.spdmaker.mp.client;

import com.badlogic.gdx.graphics.Pixmap;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIcon;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.Button;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.watabou.glscripts.Script;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import com.watabou.glwrap.Quad;
import com.watabou.glwrap.Vertexbuffer;
import com.watabou.noosa.BitmapText;
import com.watabou.noosa.Camera;
import com.watabou.noosa.ColorBlock;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Image;
import com.watabou.noosa.NinePatch;
import com.watabou.noosa.NoosaScript;
import com.watabou.noosa.Visual;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.PointF;
import com.watabou.utils.RectF;
import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomItemArt;
import dev.spdmaker.mp.protocol.Wire;

import java.nio.Buffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static dev.spdmaker.mp.client.HudText.text;

/** Party decorations in the native scene; only the roster header and rows handle input. */
final class NativePartyOverlay {
    private static final int[] COLORS = {0x69D1FF, 0xFFC36C, 0xA9EB78, 0xE9A3F7};

    private NativePartyOverlay() { }

    static int color(Wire.Member member) { return color(member.color); }

    static int color(int index) { return COLORS[Math.floorMod(index, COLORS.length)]; }

    static String activityText(Wire.Activity activity) {
        if (activity == null || activity == Wire.Activity.NONE) return "";
        switch (activity) {
            case BAG: return text("activity_bag");
            case HERO: return text("activity_hero");
            case JOURNAL: return text("activity_journal");
            case INSPECT: return text("activity_inspect");
            case ALCHEMY: return text("activity_alchemy");
            case SHOP: return text("activity_shop");
            case PROMPT: return text("activity_prompt");
            case FOLLOWING: return text("activity_following");
            case REVIVING: return text("activity_reviving");
            case RESTING: return text("activity_resting");
            case PAUSED: return text("activity_paused");
            default: return "";
        }
    }

    static String decision(Wire.Member member) {
        switch (member.decision) {
            case OFFLINE: return text("offline");
            case DOWN: return text("down");
            case WAIT_ME: return member.waitRounds > 0 ? text("wait_rounds", member.waitRounds) : text("wait");
            case AUTO_WAIT: return text("auto_wait");
            default: break;
        }
        String activity = activityText(member.activity);
        Wire.Intent intent = member.intent;
        if (intent == null) {
            if (!activity.isEmpty()) return activity;
            return text(member.decision == Wire.Decision.READY ? "ready" : "thinking");
        }
        String action = intent.kind == Wire.IntentKind.ITEM && !intent.detail.isEmpty()
                ? text("use_item", RoomScene.display(intent.detail, 30))
                : text(intent.kind == Wire.IntentKind.WAIT ? "pass" : intent.kind.name().toLowerCase(java.util.Locale.ROOT));
        if (!activity.isEmpty() && member.activity != Wire.Activity.FOLLOWING && member.activity != Wire.Activity.RESTING) {
            return activity;
        }
        return action + (intent.turns == 0 ? " …" : intent.turns > 1 ? " ×" + intent.turns : "");
    }

    static String statusLine(Wire.Member member, RoomClient client) {
        String base = decision(member);
        if (client != null && (member.decision == Wire.Decision.THINKING || member.decision == Wire.Decision.WAIT_ME)) {
            int ms = client.memberRemainingMillis(member);
            if (ms > 0) {
                int sec = (ms + 999) / 1000;
                return base + " " + text("seconds", sec);
            }
        }
        return base;
    }

    static String distanceText(Wire.Member member, Wire.Member self, int mapWidth) {
        if (member == null) return "";
        if (member.depth != Dungeon.depth || member.branch != Dungeon.branch) {
            return text("floor", member.depth);
        }
        if (self == null || member.cell < 0 || self.cell < 0 || mapWidth <= 0) return "";
        int dx = Math.abs((member.cell % mapWidth) - (self.cell % mapWidth));
        int dy = Math.abs((member.cell / mapWidth) - (self.cell / mapWidth));
        int dist = Math.max(dx, dy);
        return dist <= 1 ? text("dist_adj") : text("dist_tiles", dist);
    }

    static HeroClass heroClass(Wire.Member member) {
        HeroClass type = HeroArchetypes.roomClass(member.heroClass);
        return type == null ? HeroClass.WARRIOR : type;
    }

    static final class Roster extends Group {
        private final NativeRoom room;
        private final RoomClient client;
        private final Card header;
        private final Card settingsBtn;
        private final Card waitBtn;
        private final Image settingsIcon = Icons.PREFS.get();
        private final Image waitIcon = Icons.BUSY.get();
        private final Image chevron = Icons.CHEVRON.get();
        private final RenderedTextBlock title = PixelScene.renderTextBlock(6);
        private final Row[] rows = new Row[Wire.MAX_PLAYERS - 1];
        private final Group toastsLayer = new Group();
        private final List<CardToast> toasts = new ArrayList<>();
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

            add(settingsBtn = new Card() {
                @Override protected void onClick() { super.onClick(); room.openQuickMenu(); }
                @Override protected String hoverText() { return text("room_settings_hint"); }
            });
            float prefsScale = Math.min(1f, 10f / Math.max(1f, Math.max(settingsIcon.width, settingsIcon.height)));
            settingsIcon.scale.set(prefsScale);
            settingsBtn.add(settingsIcon);

            add(waitBtn = new Card() {
                @Override protected void onClick() {
                    if (room.canWait()) {
                        super.onClick();
                        room.waitMe(false);
                    }
                }
                @Override protected boolean onLongClick() {
                    if (room.canWait()) {
                        super.onClick();
                        room.waitMe(true);
                        return true;
                    }
                    return false;
                }
                @Override protected String hoverText() { return text("wait_hint"); }
            });
            float waitScale = Math.min(1f, 10f / Math.max(1f, Math.max(waitIcon.width, waitIcon.height)));
            waitIcon.scale.set(waitScale);
            waitBtn.add(waitIcon);

            for (int i = 0; i < rows.length; i++) add(rows[i] = new Row());
            toastsLayer.camera = PixelScene.uiCamera;
            add(toastsLayer);
        }

        private Row rowForSeat(int seatId) {
            for (int i = 0; i < teammateCount; i++) {
                if (rows[i].member != null && rows[i].member.id == seatId) return rows[i];
            }
            return null;
        }

        void triggerPickup(int seatId, RoomEffects.Event event) {
            Row row = rowForSeat(seatId);
            if (row == null || !row.visible) return;
            spawnToast(CardToast.pickup(row, color(row.member), event));
        }

        void triggerAttack(int seatId, RoomEffects.Event event) {
            Row row = rowForSeat(seatId);
            if (row == null || !row.visible) return;
            row.startAttackAnim();
            spawnToast(CardToast.attack(row, color(row.member)));
        }

        void triggerDamage(int seatId, int amount) {
            Row row = rowForSeat(seatId);
            if (row == null || !row.visible || amount <= 0) return;
            row.startDamageAnim(amount);
            spawnToast(CardToast.damage(row, amount));
        }

        private void spawnToast(CardToast toast) {
            if (toasts.size() >= 12) {
                CardToast oldest = toasts.remove(0);
                toastsLayer.remove(oldest);
                oldest.destroy();
            }
            toasts.add(toast);
            toastsLayer.add(toast);
        }

        void present(RectF lane) {
            Wire.Snapshot next = client.snapshot();
            Wire.Member self = client.member();
            int mapWidth = next != null && next.width > 0 ? next.width
                    : (Dungeon.level != null ? Dungeon.level.width() : 0);
            boolean translated = language != com.shatteredpixel.shatteredpixeldungeon.messages.Messages.lang();
            boolean changed = translated;
            if (next != last || translated) {
                language = com.shatteredpixel.shatteredpixeldungeon.messages.Messages.lang();
                last = next;
                int count = 0;
                if (next != null && next.depth != 0) for (int i = 0; i < next.members.size(); i++) {
                    Wire.Member member = next.members.get(i);
                    if (member.id != client.playerId() && count < rows.length) {
                        changed |= rows[count++].apply(member, self, mapWidth, translated);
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
            float targetExpand = room.rosterCollapsed ? 0 : 1;
            boolean animatingExpand = expand != targetExpand;
            if (changed || animatingExpand || lane.left != placed.left
                    || lane.top != placed.top || lane.right != placed.right || lane.bottom != placed.bottom) {
                placed.set(lane.left, lane.top, lane.right, lane.bottom);
                float x = lane.left, y = lane.top;
                float btnSize = HudRails.HEADER;
                float btnGap = 2f;
                float maxHeaderW = Math.max(38f, lane.width() - 2f * (btnSize + btnGap));
                float headerW = Math.min(maxHeaderW, Math.max(46f, title.width() + 17f));
                header.place(x, y, headerW, HudRails.HEADER);
                title.setPos(x + 13, y + 3);
                chevron.x = x + 4;
                chevron.y = y + Math.round((HudRails.HEADER - chevron.height()) / 2);

                float sx = x + headerW + btnGap;
                settingsBtn.place(sx, y, btnSize, btnSize);
                settingsIcon.x = PixelScene.align(sx + (btnSize - settingsIcon.width()) / 2f);
                settingsIcon.y = PixelScene.align(y + (btnSize - settingsIcon.height()) / 2f);

                float wx = sx + btnSize + btnGap;
                waitBtn.place(wx, y, btnSize, btnSize);
                waitIcon.x = PixelScene.align(wx + (btnSize - waitIcon.width()) / 2f);
                waitIcon.y = PixelScene.align(y + (btnSize - waitIcon.height()) / 2f);

                expand = Math.max(0, Math.min(1, expand + (room.rosterCollapsed ? -1 : 1) * Game.elapsed * 10));
                chevron.angle = 180 * expand;
                int fit = HudRails.rows(lane.height(), teammateCount);
                for (int i = 0; i < rows.length; i++) {
                    Row row = rows[i];
                    row.visible = i < fit && expand > 0;
                    row.active = row.visible && !room.rosterCollapsed;
                    if (row.visible) {
                        row.place(x, y + HudRails.HEADER + HudRails.GAP + i * HudRails.ROW, lane.width(), HudRails.ROW - 2);
                        row.opacity(expand);
                    }
                }
            }
            boolean canWait = room.canWait();
            boolean waiting = self != null && (self.waitRounds > 0 || self.decision == Wire.Decision.WAIT_ME);
            waitBtn.patch.alpha(canWait ? 0.92f : 0.45f);
            waitIcon.alpha(canWait ? 1f : 0.45f);
            if (waiting) {
                waitBtn.patch.hardlight(0xEBC674);
                waitIcon.hardlight(0xFFE588);
            } else {
                waitBtn.patch.resetColor();
                waitIcon.resetColor();
            }
            for (int i = 0; i < teammateCount; i++) {
                if (rows[i].visible) rows[i].tickAnim(expand);
            }
            updateToasts();
        }

        private void updateToasts() {
            if (toasts.isEmpty()) return;
            for (Iterator<CardToast> it = toasts.iterator(); it.hasNext();) {
                CardToast toast = it.next();
                if (!toast.row.visible || !toast.tick()) {
                    toastsLayer.remove(toast);
                    toast.destroy();
                    it.remove();
                }
            }
            // Assign horizontal stacking slots per row so simultaneous pickups sit side-by-side cleanly.
            for (int r = 0; r < teammateCount; r++) {
                Row row = rows[r];
                int slot = 0;
                for (int i = 0; i < toasts.size(); i++) {
                    CardToast toast = toasts.get(i);
                    if (toast.row == row) toast.positionAt(slot++);
                }
            }
        }

        private class Row extends Card {
            private static final int MAX_MINI_BUFFS = 4;
            private final ColorBlock stripe = new ColorBlock(2, 24, 0xFFFFFFFF);
            private final ColorBlock flashOverlay = new ColorBlock(1, 1, 0xFFFF3636);
            private final ColorBlock hpTrack = new ColorBlock(1, 4, 0xFF392328);
            private final ColorBlock hpTrail = new ColorBlock(1, 4, 0xFFEAD49A);
            private final ColorBlock hpShield = new ColorBlock(1, 4, 0xFF6CD2FF);
            private final ColorBlock hpFill = new ColorBlock(1, 4, 0xFFFFFFFF);
            private final ColorBlock expTrack = new ColorBlock(1, 2, 0xFF2B2418);
            private final ColorBlock expFill = new ColorBlock(1, 2, 0xFFE8C149);
            private final ColorBlock lvBg = new ColorBlock(1, 1, 0xC8141822);
            private final BitmapText lvBadge = new BitmapText(PixelScene.pixelFont);
            private final BitmapText hpNumbers = new BitmapText(PixelScene.pixelFont);
            private final RenderedTextBlock name = PixelScene.renderTextBlock(6);
            private final RenderedTextBlock dist = PixelScene.renderTextBlock(5);
            private final RenderedTextBlock state = PixelScene.renderTextBlock(5);
            private final Image skull = Icons.SKULL.get();
            private final BuffIcon[] buffIcons = new BuffIcon[MAX_MINI_BUFFS];
            private final int[] buffIconIds = {-1, -1, -1, -1};
            private Image avatar;
            private HeroClass type;
            private int tier = -1;
            private Wire.Member member;
            private Wire.Member selfRef;
            private int mapWidth;
            private float hpRatio, trailRatio, shieldRatio, expRatio;
            private boolean relayout;
            private float lastOpacity = -1;
            private float baseX, baseY, cardW, cardH;
            private float attackAnim, damageAnim;
            private float lastDamageAt = -10f;
            private int lastShownSec = -1;
            private String lastDist = "";

            Row() {
                add(stripe);
                add(hpTrack);
                add(hpTrail);
                add(hpShield);
                add(hpFill);
                add(expTrack);
                add(expFill);
                add(name);
                add(dist);
                add(state);
                add(skull);
                add(lvBg);
                add(lvBadge);
                add(hpNumbers);
                for (int i = 0; i < MAX_MINI_BUFFS; i++) {
                    add(buffIcons[i] = new BuffIcon(BuffIndicator.NONE, false));
                    buffIcons[i].scale.set(0.85f);
                    buffIcons[i].visible = false;
                }
                flashOverlay.visible = false;
                add(flashOverlay);
                name.setHightlighting(false);
                dist.setHightlighting(false);
                state.setHightlighting(false);
                lvBadge.hardlight(0xFFE38E);
                hpNumbers.hardlight(0xFFFFFF);
                skull.scale.set(.55f);
            }

            void startAttackAnim() {
                attackAnim = 0.24f;
            }

            void startDamageAnim(int amount) {
                damageAnim = 0.35f;
                lastDamageAt = Game.timeTotal;
                if (trailRatio < hpRatio) trailRatio = hpRatio;
            }

            boolean apply(Wire.Member next, Wire.Member self, int width, boolean translated) {
                Wire.Member prev = member;
                boolean hpDropped = prev != null && prev.id == next.id && next.hp < prev.hp
                        && Game.timeTotal - lastDamageAt > 0.25f;
                int dropAmount = hpDropped ? prev.hp - next.hp : 0;

                String nextDist = distanceText(next, self, width);
                int nextSec = (next.decision == Wire.Decision.THINKING || next.decision == Wire.Decision.WAIT_ME)
                        ? (client.memberRemainingMillis(next) + 999) / 1000 : 0;
                if (!translated && prev != null && prev.id == next.id && prev.name.equals(next.name)
                        && prev.color == next.color && prev.hp == next.hp && prev.maxHp == next.maxHp
                        && prev.shield == next.shield && prev.level == next.level && prev.exp == next.exp
                        && prev.maxExp == next.maxExp && prev.armorTier == next.armorTier
                        && prev.heroClass == next.heroClass && prev.depth == next.depth && prev.branch == next.branch
                        && prev.decision == next.decision && prev.waitRounds == next.waitRounds
                        && prev.activity == next.activity && nextSec == lastShownSec
                        && nextDist.equals(lastDist) && sameCaption(prev.intent, next.intent)
                        && sameEffects(prev.effects, next.effects)) {
                    member = next;
                    selfRef = self;
                    mapWidth = width;
                    return false;
                }
                member = next;
                selfRef = self;
                mapWidth = width;
                lastDist = nextDist;
                lastShownSec = nextSec;
                relayout = true;
                lastOpacity = -1;
                int rgb = color(member);
                stripe.hardlight(rgb);
                name.hardlight(rgb);
                float nextHpRatio = member.maxHp <= 0 ? 0f : Math.max(0f, Math.min(1f, (float) member.hp / member.maxHp));
                if (prev == null || prev.id != next.id) trailRatio = nextHpRatio;
                else if (nextHpRatio < hpRatio) trailRatio = Math.max(trailRatio, hpRatio);
                else if (nextHpRatio > trailRatio) trailRatio = nextHpRatio;
                hpRatio = nextHpRatio;
                shieldRatio = member.maxHp <= 0 ? 0f : Math.max(0f, Math.min(1f, (float) (member.hp + member.shield) / member.maxHp));
                expRatio = member.maxExp <= 0 ? 0f : Math.max(0f, Math.min(1f, (float) member.exp / member.maxExp));
                hpFill.hardlight(hpRatio <= .25f ? 0xD9594C : hpRatio <= .5f ? 0xDEA24E : 0x6BBF6B);
                hpFill.visible = hpRatio > 0f;
                hpShield.visible = member.shield > 0 && shieldRatio > hpRatio;
                expFill.visible = expRatio > 0f;

                HeroClass current = heroClass(member);
                if (avatar == null || type != current || tier != member.armorTier) {
                    if (avatar != null) { remove(avatar); avatar.destroy(); }
                    type = current;
                    tier = member.armorTier;
                    add(avatar = HeroSprite.avatar(type, tier));
                    bringToFront(lvBg);
                    bringToFront(lvBadge);
                    bringToFront(flashOverlay);
                }

                for (int i = 0; i < MAX_MINI_BUFFS; i++) {
                    int id = i < member.effects.size() ? member.effects.get(i).icon : BuffIndicator.NONE;
                    if (id >= 0 && id < BuffIndicator.NONE && id != buffIconIds[i]) {
                        buffIcons[i].refresh(id);
                    }
                    buffIconIds[i] = id;
                }

                if (hpDropped && visible) {
                    startDamageAnim(dropAmount);
                    spawnToast(CardToast.damage(this, dropAmount));
                }
                return true;
            }

            private boolean sameCaption(Wire.Intent a, Wire.Intent b) {
                return a == b || a != null && b != null && a.kind == b.kind && a.turns == b.turns && a.detail.equals(b.detail);
            }

            private boolean sameEffects(List<Wire.Effect> a, List<Wire.Effect> b) {
                int ca = Math.min(MAX_MINI_BUFFS, a.size()), cb = Math.min(MAX_MINI_BUFFS, b.size());
                if (ca != cb) return false;
                for (int i = 0; i < ca; i++) if (a.get(i).icon != b.get(i).icon) return false;
                return true;
            }

            @Override void place(float x, float y, float width, float height) {
                boolean changed = relayout || x != baseX || y != baseY || width != cardW || height != cardH;
                baseX = x;
                baseY = y;
                cardW = width;
                cardH = height;
                super.place(x, y, width, height);
                if (!changed || member == null) return;
                relayout = false;

                stripe.size(2, Math.max(8, height - 6));
                stripe.x = x + 3;
                stripe.y = y + 3;

                avatar.x = x + 6;
                avatar.y = y + 3;

                lvBadge.text("Lv" + member.level);
                lvBadge.scale.set(0.62f);
                lvBadge.measure();
                float lvW = lvBadge.width() + 2f;
                float lvH = lvBadge.height() + 1f;
                lvBg.size(lvW, lvH);
                lvBg.x = x + 5;
                lvBg.y = y + height - lvH - 2;
                lvBadge.x = lvBg.x + 1;
                lvBadge.y = lvBg.y;

                int start = 8 + Math.max((int) Math.ceil(avatar.width()), (int) Math.ceil(lvW));
                float tx = x + start;
                int lineWidth = Math.max(16, (int) width - start - 4);

                // Row 1: Name + Distance / Floor
                String distStr = distanceText(member, selfRef, mapWidth);
                dist.visible = !distStr.isEmpty();
                if (dist.visible) {
                    dist.text(distStr);
                    boolean otherFloor = member.depth != Dungeon.depth || member.branch != Dungeon.branch;
                    dist.hardlight(otherFloor ? 0xDAC497 : 0x9BE0F0);
                    dist.setPos(x + width - dist.width() - 4, y + 2);
                }
                int nameLimit = lineWidth - (dist.visible ? (int) Math.ceil(dist.width()) + 3 : 0);
                fit(name, RoomScene.display(member.name, 20), nameLimit);
                name.setPos(tx, y + 2);

                // Row 2: HP + Shield bar & crisp HP readout
                float barY = y + 11;
                hpTrack.x = hpTrail.x = hpShield.x = hpFill.x = tx;
                hpTrack.y = hpTrail.y = hpShield.y = hpFill.y = barY;
                hpTrack.size(lineWidth, 4);
                hpTrail.size(Math.round(lineWidth * Math.max(hpRatio, trailRatio)), 4);
                hpTrail.visible = trailRatio > hpRatio + 0.005f;
                hpShield.size(Math.round(lineWidth * shieldRatio), 4);
                hpFill.size(Math.max(hpRatio > 0 ? 1 : 0, Math.round(lineWidth * hpRatio)), 4);

                String hpTxt = member.shield > 0
                        ? member.hp + "+" + member.shield + "/" + member.maxHp
                        : member.hp + "/" + member.maxHp;
                hpNumbers.text(hpTxt);
                hpNumbers.scale.set(0.58f);
                hpNumbers.measure();
                hpNumbers.visible = hpNumbers.width() <= lineWidth - 2;
                hpNumbers.x = tx + lineWidth - hpNumbers.width() - 1;
                hpNumbers.y = barY - 0.5f;

                // Row 3: EXP bar
                float expY = y + 16;
                expTrack.x = expFill.x = tx;
                expTrack.y = expFill.y = expY;
                expTrack.size(lineWidth, 2);
                expFill.size(Math.max(expRatio > 0 ? 1 : 0, Math.round(lineWidth * expRatio)), 2);

                // Row 4: Status/Countdown on left + compact Buff icons on right
                int buffCount = 0;
                for (int i = 0; i < MAX_MINI_BUFFS; i++) {
                    if (buffIconIds[i] >= 0 && buffIconIds[i] < BuffIndicator.NONE) buffCount++;
                }
                float buffsWidth = buffCount > 0 ? buffCount * 7f + 2f : 0f;
                float buffX = x + width - 4 - buffCount * 7f;
                float buffY = y + 20;
                int placedBuff = 0;
                for (int i = 0; i < MAX_MINI_BUFFS; i++) {
                    boolean show = buffIconIds[i] >= 0 && buffIconIds[i] < BuffIndicator.NONE;
                    buffIcons[i].visible = show;
                    if (show) {
                        buffIcons[i].x = buffX + placedBuff * 7f;
                        buffIcons[i].y = buffY;
                        placedBuff++;
                    }
                }

                skull.visible = member.decision == Wire.Decision.DOWN;
                skull.x = tx;
                skull.y = y + 21;
                float stateX = skull.visible ? tx + skull.width() + 1 : tx;
                int stateW = (int) (x + width - stateX - 4 - buffsWidth);
                fit(state, statusLine(member, client), Math.max(0, stateW));
                state.setPos(stateX, y + 21);
                boolean counting = (member.decision == Wire.Decision.THINKING || member.decision == Wire.Decision.WAIT_ME)
                        && client.memberRemainingMillis(member) > 0;
                state.hardlight(counting ? 0xF3D078
                        : member.decision == Wire.Decision.READY ? 0xA5D4A1
                        : member.activity != Wire.Activity.NONE ? 0xB8E0F6 : 0xD5D0CB);

                flashOverlay.x = x + 1;
                flashOverlay.y = y + 1;
                flashOverlay.size(Math.max(1, width - 2), Math.max(1, height - 2));
            }

            void tickAnim(float alpha) {
                if (member == null) return;
                // Smooth live countdown update every second
                if (member.decision == Wire.Decision.THINKING || member.decision == Wire.Decision.WAIT_ME) {
                    int sec = (client.memberRemainingMillis(member) + 999) / 1000;
                    if (sec != lastShownSec) {
                        lastShownSec = sec;
                        relayout = true;
                        place(baseX, baseY, cardW, cardH);
                    }
                }
                // Trailing HP drain animation
                if (trailRatio > hpRatio) {
                    trailRatio = Math.max(hpRatio, trailRatio - Game.elapsed * 0.9f);
                    float lineWidth = hpTrack.width();
                    hpTrail.size(Math.round(lineWidth * trailRatio), 4);
                    hpTrail.visible = trailRatio > hpRatio + 0.005f;
                }
                // Attack lunge animation on avatar & stripe
                if (attackAnim > 0f) {
                    attackAnim = Math.max(0f, attackAnim - Game.elapsed);
                    float t = 1f - attackAnim / 0.24f;
                    float lunge = (float) Math.sin(t * Math.PI) * 4.5f;
                    avatar.x = baseX + 6 + lunge;
                    float boost = (float) Math.sin(t * Math.PI) * 0.45f;
                    avatar.ra = avatar.ga = boost;
                    avatar.ba = boost * 0.4f;
                    if (attackAnim == 0f) {
                        avatar.x = baseX + 6;
                        avatar.ra = avatar.ga = avatar.ba = 0f;
                    }
                }
                // Damage shake + crimson flash overlay
                if (damageAnim > 0f) {
                    damageAnim = Math.max(0f, damageAnim - Game.elapsed);
                    float p = damageAnim / 0.35f;
                    float shake = (float) Math.sin(p * Math.PI * 6f) * 2.8f * p;
                    patch.x = baseX + shake;
                    flashOverlay.visible = true;
                    flashOverlay.x = baseX + 1 + shake;
                    flashOverlay.alpha(0.42f * p * alpha);
                    if (damageAnim == 0f) {
                        patch.x = baseX;
                        flashOverlay.visible = false;
                    }
                }
            }

            void opacity(float alpha) {
                if (alpha == lastOpacity) return;
                lastOpacity = alpha;
                float faded = member != null && member.decision == Wire.Decision.OFFLINE ? alpha * .52f : alpha;
                patch.alpha(alpha * .88f);
                stripe.alpha(faded);
                hpTrack.alpha(faded);
                hpTrail.alpha(faded);
                hpShield.alpha(faded);
                hpFill.alpha(faded);
                expTrack.alpha(faded);
                expFill.alpha(faded);
                lvBg.alpha(faded * 0.85f);
                lvBadge.alpha(faded);
                hpNumbers.alpha(faded * 0.9f);
                if (avatar != null) avatar.alpha(faded);
                name.alpha(faded);
                dist.alpha(faded);
                state.alpha(faded);
                skull.alpha(faded);
                for (BuffIcon icon : buffIcons) icon.alpha(faded);
            }

            @Override protected void onClick() {
                super.onClick();
                if (member != null) room.openMember(member.id);
            }
        }

        /** Right-side fast slide-in / pause / slide-left-out event badge for teammate pickup, attack, damage. */
        private static final class CardToast extends Group {
            private static final int KIND_PICKUP = 0, KIND_ATTACK = 1, KIND_DAMAGE = 2;
            final Row row;
            private final int kind;
            private final float inDur, holdDur, outDur;
            private final float width, height;
            private final ColorBlock bg;
            private final ColorBlock accent;
            private final Visual content;
            private float elapsed;

            private CardToast(Row row, int kind, int accentColor, Visual content, float w, float h,
                              float inDur, float holdDur, float outDur) {
                this.row = row;
                this.kind = kind;
                this.inDur = inDur;
                this.holdDur = holdDur;
                this.outDur = outDur;
                this.width = w;
                this.height = h;
                this.content = content;
                camera = PixelScene.uiCamera;

                bg = new ColorBlock(w, h, kind == KIND_DAMAGE ? 0xD83A1014 : 0xD8141822);
                accent = new ColorBlock(2, h, 0xFF000000 | accentColor);
                add(bg);
                add(accent);
                add(content);
            }

            static CardToast pickup(Row row, int playerColor, RoomEffects.Event event) {
                ItemSprite sprite = new ItemSprite(new RoomItemArt(event));
                float scale = Math.min(1f, 13f / Math.max(1f, Math.max(sprite.width(), sprite.height())));
                sprite.scale.set(scale);
                return new CardToast(row, KIND_PICKUP, playerColor, sprite, 18f, 18f, 0.16f, 0.70f, 0.20f);
            }

            static CardToast attack(Row row, int playerColor) {
                ItemSprite icon = new ItemSprite(ItemSpriteSheet.SHORTSWORD, null);
                float scale = Math.min(1f, 12f / Math.max(1f, Math.max(icon.width(), icon.height())));
                icon.scale.set(scale);
                return new CardToast(row, KIND_ATTACK, playerColor, icon, 16f, 16f, 0.12f, 0.22f, 0.18f);
            }

            static CardToast damage(Row row, int amount) {
                BitmapText txt = new BitmapText("-" + amount, PixelScene.pixelFont);
                txt.scale.set(0.8f);
                txt.hardlight(0xFF7474);
                txt.measure();
                float w = Math.max(16f, txt.width() + 7f);
                return new CardToast(row, KIND_DAMAGE, 0xFF4545, txt, w, 13f, 0.10f, 0.34f, 0.24f);
            }

            boolean tick() {
                elapsed += Game.elapsed;
                return elapsed < inDur + holdDur + outDur;
            }

            void positionAt(int slot) {
                float anchorX = row.right() + 3f + slot * 20f;
                float anchorY = row.top() + (row.height() - height) / 2f;
                float dx = 0f, dy = 0f, alpha = 1f;
                if (elapsed < inDur) {
                    // Phase 1: fast slide in from right (cubic ease-out) + alpha 0 -> 1
                    float t = elapsed / inDur;
                    float ease = 1f - (1f - t) * (1f - t) * (1f - t);
                    dx = (1f - ease) * 18f;
                    alpha = ease;
                } else if (elapsed < inDur + holdDur) {
                    // Phase 2: steady pause next to the teammate card
                    dx = 0f;
                    alpha = 1f;
                    if (kind == KIND_DAMAGE) {
                        dy = -((elapsed - inDur) / holdDur) * 2.5f;
                    }
                } else {
                    // Phase 3: fast slide out to left (quadratic ease-in) + alpha 1 -> 0
                    float t = Math.min(1f, (elapsed - inDur - holdDur) / outDur);
                    float ease = t * t;
                    if (kind == KIND_DAMAGE) {
                        dy = -2.5f - ease * 6f;
                    } else {
                        dx = -ease * 16f;
                    }
                    alpha = 1f - ease;
                }
                float px = anchorX + dx;
                float py = anchorY + dy;
                bg.x = px;
                bg.y = py;
                accent.x = px;
                accent.y = py;
                content.x = px + 2f + (width - 2f - content.width()) / 2f;
                content.y = py + (height - content.height()) / 2f;
                bg.alpha(alpha * 0.88f);
                accent.alpha(alpha);
                content.alpha(alpha);
            }
        }
    }

    private static class Card extends Button {
        final NinePatch patch = Chrome.get(Chrome.Type.TOAST_TR);

        Card() { camera = PixelScene.uiCamera; addToBack(patch); patch.alpha(.88f); }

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
        private static final int BADGE_CHOOSING = Wire.IntentKind.values().length;
        private static final int BADGE_WAITING = BADGE_CHOOSING + 1;
        private static final int BADGE_PICKUP = BADGE_WAITING + 1;
        private static final int BADGE_UNLOCK = BADGE_PICKUP + 1;
        private static final int BADGE_ALCHEMY = BADGE_UNLOCK + 1;
        private static final int BADGE_REVIVE = BADGE_ALCHEMY + 1;
        private static final int BADGE_CHEST = BADGE_REVIVE + 1;
        private static final int BADGE_BUY = BADGE_CHEST + 1;
        private static final int BADGE_ACTIVITY_BASE = BADGE_BUY + 1;
        private static final int BADGE_SLOTS = BADGE_ACTIVITY_BASE + Wire.Activity.values().length;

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
        private final Image[][] icons = new Image[Wire.MAX_PLAYERS][BADGE_SLOTS];
        private final int[] intentSlots = new int[Wire.MAX_PLAYERS];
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
            boolean party = view.members.size() > 1;
            boxes.visible = symbols.visible = party;
            if (party) {
                renderPartyActions(view);
            }
            last = view;
            updateRoutes(view);
            if (party) updateMarks(view);
            float opacity = 1f - (Game.timeTotal - rejectedAt) / .55f;
            rejected.visible = opacity > 0f;
            if (rejected.visible) rejected.alpha(.58f * opacity);
            super.draw();
        }

        private void renderPartyActions(Wire.Snapshot view) {
            used = 0;
            for (Image[] slot : icons) for (Image icon : slot) if (icon != null) icon.visible = false;
            float t = Game.timeTotal;
            for (Wire.Member member : view.members) {
                if (member.hp <= 0 || member.depth != view.depth || member.branch != view.branch || member.cell < 0) continue;
                boolean other = member.id != client.playerId();
                if (member.intent != null) {
                    drawIntent(view, member, t);
                } else if (other && member.cell < view.visible.length && view.visible[member.cell] != 0) {
                    if (member.activity != Wire.Activity.NONE) {
                        drawFloatingBadge(view, member, member.cell, BADGE_ACTIVITY_BASE + member.activity.ordinal(),
                                activityIcon(member.activity), activityTint(member.activity, color(member)), t);
                    } else if (member.decision == Wire.Decision.WAIT_ME) {
                        drawFloatingBadge(view, member, member.cell, BADGE_WAITING, Icons.BUSY, 0xF3D078, t);
                    } else if (member.decision == Wire.Decision.THINKING && view.combat) {
                        drawFloatingBadge(view, member, member.cell, BADGE_CHOOSING, Icons.INFO, color(member), t);
                    }
                }
                // Even if an intent exists on another tile, show UI activity above teammate when inspecting/bag/etc.
                boolean selfIntentBadge = member.intent != null && !hasRoute(member)
                        && (member.intent.cell < 0 || member.intent.cell == member.cell);
                if (other && member.intent != null && !selfIntentBadge && member.activity != Wire.Activity.NONE
                        && member.activity != Wire.Activity.FOLLOWING && member.activity != Wire.Activity.RESTING
                        && member.cell < view.visible.length && view.visible[member.cell] != 0) {
                    drawFloatingBadge(view, member, member.cell, BADGE_ACTIVITY_BASE + member.activity.ordinal(),
                            activityIcon(member.activity), activityTint(member.activity, color(member)), t);
                }
            }
            for (int i = used; i < pixels.size(); i++) pixels.get(i).visible = false;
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
            float pulse = (float) Math.sin(Game.timeTotal * 7f);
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
                        icon.origin.set(icon.width / 2f, icon.height / 2f);
                        symbols.add(icon);
                    }
                    float s = 0.85f + 0.16f * pulse;
                    icon.scale.set(s);
                    icon.x = x(mark.cell, view) - icon.origin.x;
                    icon.y = y(mark.cell, view) - icon.origin.y;
                    drawCornerBrackets(x(mark.cell, view) - TILE / 2f, y(mark.cell, view) - TILE / 2f,
                            COLORS[color], 0.9f + 0.1f * pulse, 1f + 0.8f * Math.max(0f, pulse));
                }
                if (icon != null) icon.visible = visible;
            }
        }

        private void drawIntent(Wire.Snapshot view, Wire.Member member, float t) {
            Wire.Intent intent = member.intent;
            int rgb = color(member);
            if (hasRoute(member)) {
                // Pulsing destination accent at final waypoint tile
                int dest = intent.route.get(intent.route.size() - 1);
                if (dest >= 0 && dest < view.tiles.length && known(view, dest)) {
                    float pulse = 0.5f + 0.5f * (float) Math.sin(t * 5.5f + member.color);
                    drawCornerBrackets(x(dest, view) - TILE / 2f, y(dest, view) - TILE / 2f,
                            rgb, 0.55f + 0.35f * pulse, 2.2f - 0.8f * pulse);
                }
                return;
            }
            if (view != last) intentSlots[member.color] = intentSlotKey(view, intent);
            int slotKey = intentSlots[member.color];
            Icons badgeIcon = intentBadgeIcon(slotKey, intent.kind);
            int semanticColor = intentBadgeTint(slotKey, intent.kind, rgb);
            if (intent.cell < 0 || intent.cell == member.cell) {
                int anchor = intent.cell >= 0 ? intent.cell : member.cell;
                if (anchor >= 0 && anchor < view.visible.length && view.visible[anchor] != 0) {
                    float pulse = 0.5f + 0.5f * (float) Math.sin(t * 5f + member.color);
                    if (intent.kind == Wire.IntentKind.SEARCH) {
                        rect(x(anchor, view) - TILE / 2f + 1, y(anchor, view) - TILE / 2f + 1,
                                TILE - 2, TILE - 2, semanticColor, 0.10f + 0.14f * pulse);
                    }
                    drawFloatingBadge(view, member, anchor, slotKey, badgeIcon, semanticColor, t);
                }
                return;
            }
            float tx = x(intent.cell, view) - TILE / 2f;
            float ty = y(intent.cell, view) - TILE / 2f;
            float pulse = 0.5f + 0.5f * (float) Math.sin(t * 6f + member.color);
            // Soft semantic tile fill + breathing corner brackets
            rect(tx + 1.5f, ty + 1.5f, TILE - 3f, TILE - 3f, semanticColor, 0.12f + 0.12f * pulse);
            drawCornerBrackets(tx, ty, rgb, 0.78f + 0.22f * pulse, 0.8f + member.color * 0.4f + (1f - pulse) * 0.9f);
            // Flowing aiming dots from teammate to target cell
            if (member.cell >= 0 && member.cell < view.visible.length && view.visible[member.cell] != 0) {
                drawAimingDots(x(member.cell, view), y(member.cell, view),
                        x(intent.cell, view), y(intent.cell, view), semanticColor, t);
            }
            drawFloatingBadge(view, member, intent.cell, slotKey, badgeIcon, semanticColor, t);
        }

        /** Animated pulsing corner brackets with dark outline backing. */
        private void drawCornerBrackets(float x, float y, int rgb, float alpha, float inset) {
            float arm = 4f;
            float left = x + inset, right = x + TILE - inset;
            float top = y + inset, bottom = y + TILE - inset;
            int dark = 0x10131A;
            // Subtle dark shadow + bright 1.2px brackets at 4 corners
            // Top-left
            rect(left - 0.5f, top - 0.5f, arm + 1f, 2f, dark, alpha * 0.65f);
            rect(left - 0.5f, top - 0.5f, 2f, arm + 1f, dark, alpha * 0.65f);
            rect(left, top, arm, 1.1f, rgb, alpha);
            rect(left, top, 1.1f, arm, rgb, alpha);
            // Top-right
            rect(right - arm - 0.5f, top - 0.5f, arm + 1f, 2f, dark, alpha * 0.65f);
            rect(right - 1.5f, top - 0.5f, 2f, arm + 1f, dark, alpha * 0.65f);
            rect(right - arm, top, arm, 1.1f, rgb, alpha);
            rect(right - 1.1f, top, 1.1f, arm, rgb, alpha);
            // Bottom-left
            rect(left - 0.5f, bottom - 1.5f, arm + 1f, 2f, dark, alpha * 0.65f);
            rect(left - 0.5f, bottom - arm - 0.5f, 2f, arm + 1f, dark, alpha * 0.65f);
            rect(left, bottom - 1.1f, arm, 1.1f, rgb, alpha);
            rect(left, bottom - arm, 1.1f, arm, rgb, alpha);
            // Bottom-right
            rect(right - arm - 0.5f, bottom - 1.5f, arm + 1f, 2f, dark, alpha * 0.65f);
            rect(right - 1.5f, bottom - arm - 0.5f, 2f, arm + 1f, dark, alpha * 0.65f);
            rect(right - arm, bottom - 1.1f, arm, 1.1f, rgb, alpha);
            rect(right - 1.1f, bottom - arm, 1.1f, arm, rgb, alpha);
        }

        /** Animated flowing dotted aiming trajectory between source and target cells. */
        private void drawAimingDots(float x0, float y0, float x1, float y1, int rgb, float t) {
            float dx = x1 - x0, dy = y1 - y0;
            float dist = (float) Math.hypot(dx, dy);
            if (dist < 10f) return;
            int dots = Math.max(2, Math.min(7, (int) (dist / 8f)));
            float phase = (t * 1.8f) % 1f;
            for (int i = 0; i < dots; i++) {
                float u = (i + phase) / dots;
                if (u < 0.14f || u > 0.88f) continue;
                float px = x0 + dx * u;
                float py = y0 + dy * u;
                float fade = Math.min(1f, Math.min((u - 0.14f) * 5f, (0.88f - u) * 5f));
                rect(px - 1.2f, py - 1.2f, 2.4f, 2.4f, 0x10131A, 0.55f * fade);
                rect(px - 0.8f, py - 0.8f, 1.6f, 1.6f, rgb, 0.92f * fade);
            }
        }

        /** Sleek floating animated pill badge above a teammate or target tile. */
        private void drawFloatingBadge(Wire.Snapshot view, Wire.Member member, int cell, int slotKey,
                                       Icons source, int tint, float t) {
            float cx = x(cell, view);
            float cy = y(cell, view);
            HeroSprite sprite = member.cell == cell
                    ? (member.id == client.playerId() && Dungeon.hero.sprite instanceof HeroSprite
                        ? (HeroSprite) Dungeon.hero.sprite : mirror.partySprite(member.id))
                    : null;
            float anchorX = sprite != null ? sprite.x + sprite.width() / 2f : cx;
            float anchorY = sprite != null ? sprite.y - 7.5f : cy - TILE / 2f - 4f;
            // Spread overlapping badges slightly by player color index
            anchorX += (member.color - 1.5f) * 1.2f;
            float bob = (float) Math.sin(t * 4.2f + member.color * 1.4f) * 1.15f;
            float bx = anchorX - 5.5f;
            float by = anchorY - 5.5f + bob;

            // Dark pill with player-colored bottom edge
            int playerColor = color(member);
            rect(bx - 0.5f, by - 0.5f, 12f, 12f, 0x0D1017, 0.72f);
            rect(bx, by, 11f, 10f, 0x181E2B, 0.88f);
            rect(bx, by + 10f, 11f, 1.2f, playerColor, 0.96f);

            int itemSpriteId = badgeItemSprite(slotKey);
            Image icon = icons[member.color][slotKey];
            if (icon == null) {
                icon = icons[member.color][slotKey] = itemSpriteId >= 0
                        ? new ItemSprite(itemSpriteId, null)
                        : source.get();
                float targetSize = itemSpriteId >= 0 ? 8.5f : 7.5f;
                icon.scale.set(targetSize / Math.max(1f, Math.max(icon.width(), icon.height())));
                symbols.add(icon);
            }
            if (itemSpriteId < 0) icon.hardlight(tint);
            icon.x = bx + (11f - icon.width()) / 2f;
            icon.y = by + (10f - icon.height()) / 2f;
            icon.visible = true;
        }

        private static int badgeItemSprite(int slotKey) {
            if (slotKey == Wire.IntentKind.ATTACK.ordinal()) return ItemSpriteSheet.SHORTSWORD;
            if (slotKey == Wire.IntentKind.ITEM.ordinal()) return ItemSpriteSheet.POTION_AZURE;
            if (slotKey == BADGE_PICKUP) return ItemSpriteSheet.BACKPACK;
            if (slotKey == BADGE_CHEST) return ItemSpriteSheet.CHEST;
            if (slotKey == BADGE_UNLOCK) return ItemSpriteSheet.IRON_KEY;
            return -1;
        }

        private static int intentSlotKey(Wire.Snapshot view, Wire.Intent intent) {
            if (intent.kind != Wire.IntentKind.INTERACT || intent.cell < 0 || intent.cell >= view.tiles.length) {
                return intent.kind.ordinal();
            }
            // Use the same per-viewer snapshot as the intent, not a possibly older animated mirror.
            for (Wire.Entity entity : view.entities) {
                if (entity.cell != intent.cell) continue;
                if (entity.kind == Wire.Kind.TOMB) return BADGE_REVIVE;
                if (entity.kind == Wire.Kind.HEAP) {
                    if (Heap.Type.HEAP.name().equals(entity.visual)) return BADGE_PICKUP;
                    if (Heap.Type.FOR_SALE.name().equals(entity.visual)) return BADGE_BUY;
                    return BADGE_CHEST;
                }
            }
            int terrain = view.tiles[intent.cell] & 255;
            if (terrain == Terrain.LOCKED_DOOR || terrain == Terrain.HERO_LKD_DR
                    || terrain == Terrain.CRYSTAL_DOOR || terrain == Terrain.LOCKED_EXIT) return BADGE_UNLOCK;
            if (terrain == Terrain.ALCHEMY) return BADGE_ALCHEMY;
            return intent.kind.ordinal();
        }

        private static Icons intentBadgeIcon(int slotKey, Wire.IntentKind kind) {
            if (slotKey == BADGE_REVIVE) return Icons.PLUS;
            if (slotKey == BADGE_BUY) return Icons.COIN_SML;
            if (slotKey == BADGE_ALCHEMY) return Icons.ALCHEMY;
            return icon(kind);
        }

        private static int intentBadgeTint(int slotKey, Wire.IntentKind kind, int fallback) {
            if (slotKey == BADGE_REVIVE) return 0x8AF29B;
            if (slotKey == BADGE_ALCHEMY) return 0x6CE8D6;
            if (slotKey == BADGE_PICKUP || slotKey == BADGE_UNLOCK) return 0xFFE07A;
            return intentTint(kind, fallback);
        }

        private static Icons icon(Wire.IntentKind kind) {
            switch (kind) {
                case MOVE: return Icons.RIGHTARROW;
                case ATTACK: return Icons.TARGET;
                case ITEM: return Icons.BACKPACK_LRG;
                case INTERACT: return Icons.PREFS;
                case SEARCH: return Icons.MAGNIFY;
                case WAIT: return Icons.BUSY;
                case REST: return Icons.SLEEP;
                case STAIRS: return Icons.STAIRS;
                case SKILL: return Icons.TALENT;
                default: return Icons.PREFS;
            }
        }

        private static int intentTint(Wire.IntentKind kind, int fallback) {
            switch (kind) {
                case ATTACK: return 0xFF6B6B;
                case ITEM: return 0x72E0FF;
                case INTERACT: return 0xFFD27D;
                case SKILL: return 0xE29CFF;
                case STAIRS: return 0xFFE07A;
                case SEARCH: return 0x9AF2B2;
                case REST: return 0xA8C8FF;
                default: return fallback;
            }
        }

        private static Icons activityIcon(Wire.Activity activity) {
            switch (activity) {
                case BAG: return Icons.BACKPACK_LRG;
                case HERO: return Icons.RANKINGS;
                case JOURNAL: return Icons.JOURNAL;
                case INSPECT: return Icons.MAGNIFY;
                case ALCHEMY: return Icons.ALCHEMY;
                case SHOP: return Icons.COIN_SML;
                case PROMPT: return Icons.INFO;
                case FOLLOWING: return Icons.COMPASS;
                case REVIVING: return Icons.PLUS;
                case RESTING: return Icons.SLEEP;
                case PAUSED: return Icons.PREFS;
                default: return Icons.INFO;
            }
        }

        private static int activityTint(Wire.Activity activity, int fallback) {
            switch (activity) {
                case BAG: return 0xFFD97D;
                case HERO: return 0x8EDBFF;
                case JOURNAL: return 0xD4C09B;
                case ALCHEMY: return 0x6CE8D6;
                case SHOP: return 0xFFE26A;
                case REVIVING: return 0x8AF29B;
                case RESTING: return 0xA8C8FF;
                case PAUSED: return 0xC4CBD4;
                default: return fallback;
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

            @Override public boolean isVisible() { return visible; }

            @Override public void draw() {
                if (buffer == null) return;
                Camera camera = camera();
                if (camera == null) camera = Camera.main;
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
