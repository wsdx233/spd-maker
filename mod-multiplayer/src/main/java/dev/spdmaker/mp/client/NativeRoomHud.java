package dev.spdmaker.mp.client;

import com.badlogic.gdx.Input;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.Tag;
import com.watabou.noosa.audio.Sample;
import com.watabou.input.KeyBindings;
import com.watabou.input.KeyEvent;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Image;
import com.watabou.utils.RectF;
import com.watabou.utils.Signal;
import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.mp.protocol.Wire;
import java.util.ArrayList;
import java.util.List;
import static dev.spdmaker.mp.client.HudText.text;

final class NativeRoomHud extends Group {
    static final int MARK_KEY = Input.Keys.M;
    private final NativeRoom room;
    private final RoomClient client;
    private final NativePlay.SceneAccess access;
    private final RectF insets;
    private NativePartyOverlay.Roster roster;
    private static final int ROOM_TINT = 0x9ABFC7, WAIT_TINT = 0xC4AD76, WAIT_ACTIVE_TINT = 0xEBC674;
    private final RoomTag roomTag;
    private RoomTag waitTag;
    private List<RectF> occupied = new ArrayList<>(), priorBounds = new ArrayList<>();
    private final RectF safe = new RectF(), leftLane = new RectF(), rightLane = new RectF(), waitLane = new RectF();
    private int priorUsed = -1;
    private boolean priorParty, priorCanWait;
    private final Signal.Listener<KeyEvent> key = this::key;
    private float waitProgress;

    NativeRoomHud(NativeRoom room, RoomClient client, GameScene scene) {
        this.room = room;
        this.client = client;
        insets = scene.getCommonInsets(); // Same lifetime as the native HUD; resizing recreates GameScene.
        access = (NativePlay.SceneAccess) scene;
        camera = PixelScene.uiCamera;
        add(roomTag = new RoomTag(ROOM_TINT, Icons.SCROLL_GREY, room::chat, room::openQuickMenu));
        KeyEvent.addKeyListener(key);
        layoutHud();
    }

    void onAllyPickup(int seatId, dev.spdmaker.bridge.RoomEffects.Event event) {
        if (roster != null) roster.triggerPickup(seatId, event);
    }

    void onAllyAttack(int seatId, dev.spdmaker.bridge.RoomEffects.Event event) {
        if (roster != null) roster.triggerAttack(seatId, event);
    }

    void onAllyDamage(int seatId, int amount) {
        if (roster != null) roster.triggerDamage(seatId, amount);
    }

    private static boolean sameRect(RectF a, RectF b) {
        return a.left == b.left && a.top == b.top && a.right == b.right && a.bottom == b.bottom;
    }

    static boolean markShortcutAvailable() { return !KeyBindings.isKeyBound(MARK_KEY); }

    private boolean key(KeyEvent event) {
        if (event.pressed && event.code == MARK_KEY && markShortcutAvailable()
                && !GameScene.interfaceBlockingHero() && room.canMark()) {
            room.selectMark();
            return true;
        }
        return false;
    }

    @Override public void destroy() {
        KeyEvent.removeKeyListener(key);
        super.destroy();
    }

    @Override public void draw() {
        long start = FrameTrace.begin();
        try {
            layoutHud(); // Native tags and the wrapping log can change during vanilla's update.
            super.draw();
        } finally {
            FrameTrace.end(FrameTrace.Phase.ROOM_HUD, start);
        }
    }

    private void layoutHud() {
        Wire.Snapshot snapshot = client.snapshot();
        boolean party = snapshot != null && snapshot.members.size() > 1;
        boolean canWait = party && room.canWait();
        float right = camera.width - insets.right, bottom = camera.height - insets.bottom;
        float edge = (float) Math.floor(right), x = edge - Tag.SIZE;
        // Native tags and log lines can move without a new room packet. Sample their bounds,
        // but don't solve the same lanes or place the same widgets again on every draw.
        List<RectF> swap = priorBounds;
        priorBounds = occupied;
        occupied = swap;
        int used = access.partyHudBounds(occupied);
        boolean layout = used != priorUsed || safe.right != right || safe.bottom != bottom
                || party != priorParty || canWait != priorCanWait;
        for (int i = 0; !layout && i < used; i++) layout = !sameRect(occupied.get(i), priorBounds.get(i));
        if (layout) {
            priorUsed = used;
            priorParty = party;
            priorCanWait = canWait;
            safe.set(insets.left, insets.top, right, bottom);
            if (party) {
                int width = HudRails.rosterWidth(safe.width());
                HudRails.lane(safe, occupied, used, safe.left + HudRails.GAP, width, HudRails.HEADER, leftLane);
            }
            HudRails.lane(safe, occupied, used, x, Tag.SIZE, Tag.SIZE, rightLane);
            roomTag.visible = roomTag.active = rightLane.height() >= Tag.SIZE && x >= safe.left;
            if (roomTag.visible) roomTag.place(x, rightLane.top, Tag.SIZE);
            if (canWait && roomTag.visible) {
                waitLane.set(safe.left, rightLane.top + Tag.SIZE, safe.right, safe.bottom);
                HudRails.lane(waitLane, occupied, used, x, Tag.SIZE, Tag.SIZE, waitLane);
            }
        }
        if (party) {
            if (roster == null) add(roster = new NativePartyOverlay.Roster(room, client));
            roster.present(leftLane);
        } else if (roster != null) roster.active = roster.visible = false;
        Wire.Member self = client.member();
        int seconds = snapshot != null && snapshot.combat ? (client.remainingMillis() + 999) / 1000 : 0;
        boolean submitted = self != null && self.decision == Wire.Decision.READY;
        boolean changing = submitted && client.deciding() && client.prompt() == null;
        roomTag.hint = !client.joined() ? "reconnecting" : changing ? "change" : "room_hint";
        if (!client.joined()) {
            roomTag.status("…", Icons.INFO, .6f + .35f * (float) Math.sin(Game.timeTotal * 5));
        } else if (submitted) {
            roomTag.status("", Icons.CHECKED, 1);
        } else {
            roomTag.status(roomTag.countdown(seconds), Icons.SCROLL_GREY, 1);
        }

        boolean rosterHandlesWait = roster != null && roster.visible;
        boolean showWait = canWait && !rosterHandlesWait && snapshot != null && snapshot.combat
                && roomTag.visible && waitLane.height() >= Tag.SIZE;
        waitProgress = showWait ? Math.min(1, waitProgress + Game.elapsed * 9) : 0;
        if (showWait && waitTag == null) {
            add(waitTag = new RoomTag(WAIT_TINT, Icons.BUSY, () -> room.waitMe(false), () -> room.waitMe(true)));
            waitTag.hint = "wait_hint";
        }
        if (waitTag != null) waitTag.visible = waitTag.active = showWait;
        if (showWait) {
            waitTag.place(Math.min(edge - 1, x + (int) ((1 - waitProgress) * 12)), waitLane.top,
                    Tag.SIZE - (int) ((1 - waitProgress) * 12));
            boolean waiting = self != null && (self.waitRounds > 0 || self.decision == Wire.Decision.WAIT_ME);
            waitTag.tint(waiting ? WAIT_ACTIVE_TINT : WAIT_TINT);
            waitTag.status(waitTag.rounds(self == null ? 0 : self.waitRounds), Icons.BUSY, waitProgress);
        }
    }

    private static final class RoomTag extends Tag {
        private final Runnable click, hold;
        private final RenderedTextBlock label = PixelScene.renderTextBlock(6);
        private Image icon;
        private Icons source;
        private String hint;
        private float opacity = -1;
        private int tint, seconds;
        private String countdown = "";
        private int waitRounds;
        private String rounds = "";
        private com.shatteredpixel.shatteredpixeldungeon.messages.Languages countdownLanguage;

        RoomTag(int tint, Icons icon, Runnable click, Runnable hold) {
            super(tint);
            this.tint = tint;
            setColor(tint); // Tag creates its chrome before its constructor assigns the tint.
            this.click = click;
            this.hold = hold;
            camera = PixelScene.uiCamera;
            add(label);
            status("", icon, 1);
        }

        String countdown(int seconds) {
            var language = com.shatteredpixel.shatteredpixeldungeon.messages.Messages.lang();
            if (this.seconds != seconds || countdownLanguage != language) {
                this.seconds = seconds;
                countdownLanguage = language;
                countdown = seconds > 0 ? text("seconds", seconds) : "";
            }
            return countdown;
        }

        String rounds(int value) {
            if (waitRounds != value) {
                waitRounds = value;
                rounds = value == 0 ? "" : Integer.toString(value);
            }
            return rounds;
        }

        void tint(int next) {
            if (tint == next) return;
            tint = next;
            setColor(next);
        }

        void place(float x, float y, float width) {
            if (left() != x || top() != y || width() != width || height() != SIZE) setRect(x, y, width, SIZE);
        }

        void status(String value, Icons symbol, float opacity) {
            boolean changed = source != symbol || !value.equals(label.text());
            if (source != symbol) {
                if (icon != null) { remove(icon); icon.destroy(); }
                source = symbol;
                add(icon = symbol.get());
                if (symbol == Icons.CHECKED) icon.hardlight(0x83CB8C);
            }
            if (!value.equals(label.text())) label.text(value);
            if (changed) layout();
            if (changed || this.opacity != opacity) {
                this.opacity = opacity;
                icon.alpha(opacity);
                label.alpha(opacity);
            }
        }

        @Override protected void layout() {
            super.layout();
            if (icon == null) return;
            boolean split = label.text() != null && !label.text().isEmpty();
            label.visible = split;
            icon.x = left() + Math.round((width() - icon.width()) / 2);
            icon.y = top() + (split ? 2 : Math.round((height() - icon.height()) / 2));
            label.setPos(left() + Math.round((width() - label.width()) / 2), bottom() - 8);
        }

        @Override protected void onClick() { Sample.INSTANCE.play(Assets.Sounds.CLICK); click.run(); }
        @Override protected boolean onLongClick() { Sample.INSTANCE.play(Assets.Sounds.CLICK); hold.run(); return true; }
        @Override protected String hoverText() { return hint == null ? null : text(hint); }
    }
}
