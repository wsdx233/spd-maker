package dev.spdmaker.mp.client;

import com.badlogic.gdx.graphics.Pixmap;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import dev.spdmaker.mp.protocol.RoomAddress;
import static dev.spdmaker.mp.client.HudText.text;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGame;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTextInput;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTitledMessage;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.Game;
import com.watabou.noosa.Image;
import com.watabou.utils.RectF;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.SpriteRegistry;
import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomEffects.Event;
import dev.spdmaker.bridge.RoomStepTweener;
import dev.spdmaker.mp.RoomRules;
import dev.spdmaker.mp.protocol.Wire;

import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** The room controller never creates a replacement scene or gameplay HUD. */
final class NativeRoom implements NativePlay.Controller {
    private final NativeMirror objects = new NativeMirror();
    private final NativeEffects effects = new NativeEffects();
    private final RoomClient client;
    private final IntConsumer tick;
    private final NativePromptView prompts;
    // Item IDs and asset paths may refer to the same validated PNG array.
    private final Map<byte[], SmartTexture> roomTextures = new IdentityHashMap<>();
    private MirrorState applied;
    private int appliedRun;
    private boolean appliedDefeat;
    private WndOptions defeatWindow;
    private boolean defeatLeader;
    private String defeatOfflineStatus;
    private NativeMirror.Frame presenting;
    private boolean guestCommitted;
    private final IntFunction<Char> visibleActor = id -> presenting == null ? objects.actor(id) : presenting.actor(id);
    private Runnable bufferedInput;
    private int submittedRevision;
    private long submittedAt;
    private MirrorState alchemyApplied;
    private AlchemyScene alchemyScene;
    private long loggedSequence;
    private NativePartyOverlay.MapMarks mapMarks;
    boolean rosterCollapsed;
    private boolean selectingMark;
    private boolean leaving;
    private long floorChangeSeen;

    NativeRoom(RoomClient client, IntConsumer tick) {
        this.client = client;
        this.tick = tick;
        prompts = new NativePromptView(client, objects);
    }

    void enter(MirrorState initial) { switchFloor(initial, true); }

    private void switchFloor(MirrorState state, boolean initial) { switchFloor(state, initial, false); }

    private void switchFloor(MirrorState state, boolean initial, boolean fade) {
        switchFloor(state, initial, fade, client.run(), client.defeated());
    }

    private void switchFloor(MirrorState state, boolean initial, boolean fade, int run, boolean defeated) {
        Game.SceneChangeCallback install = new Game.SceneChangeCallback() {
            @Override public void beforeCreate() {
                try {
                    if (initial) NativePlay.begin(NativeRoom.this);
                    installFloor(state, run, defeated);
                } catch (IOException | RuntimeException e) { roomError(e); }
            }
            @Override public void afterCreate() { }
        };
        floorChangeSeen = 0;
        if (fade) Game.switchScene(GameScene.class, install);
        else ShatteredPixelDungeon.switchNoFade(GameScene.class, install);
    }

    void installFloor(MirrorState state, int run, boolean defeated) throws IOException {
        objects.install(state);
        applied = state;
        appliedRun = run;
        appliedDefeat = defeated;
        presenting = null;
        bufferedInput = null;
        submittedRevision = 0;
        effects.skipThrough(state.revision);
    }

    private void transition(MirrorState state) throws IOException {
        InterlevelScene.Mode mode = objects.arrivalMode(state);
        NativePlay.openInterlevel(mode, state.depth, () -> {
            if (leaving || returnToLobby()) return;
            MirrorState latest = client.mirror();
            if (latest == null) switchFloor(state, false, true, appliedRun, appliedDefeat);
            else switchFloor(latest, false, true);
        });
    }

    @Override public void updateInterlevel() {
        try {
            tick.accept(-1);
        } finally {
            samplePresentation(applied, false);
        }
    }

    private boolean returnToLobby() {
        if (!client.inLobby() && !client.stopped()) return false;
        leaving = true;
        if (!RoomScene.returnToLobby(client)) leave();
        return true;
    }

    /** A new run can have exactly the same floor geometry as the defeated run. */
    private boolean followLifecycle() {
        if (returnToLobby()) return true;
        boolean newRun = client.run() > 0 && client.run() != appliedRun;
        if (!newRun && (!client.defeated() || appliedDefeat)) return false;
        prompts.clear();
        if (selectingMark && Game.scene() instanceof GameScene) GameScene.cancelCellSelector();
        selectingMark = false;
        Dungeon.hero.ready = false;
        bufferedInput = null;
        presenting = null;
        effects.skipThrough(applied.revision);
        MirrorState latest = client.mirror();
        // Recreate vanilla's views to close inventory, pause, and other windows along with selectors.
        if (latest != null) switchFloor(latest, false);
        return true;
    }

    private void syncDefeatWindow() {
        boolean leader = client.leader();
        String offlineStatus = client.joined() ? null : client.status();
        if (defeatWindow != null && defeatWindow.parent != null) {
            if (leader == defeatLeader && Objects.equals(offlineStatus, defeatOfflineStatus)) return;
            defeatWindow.hide();
        }
        defeatLeader = leader;
        defeatOfflineStatus = offlineStatus;
        String message = leader ? text("defeat_leader") : text("defeat_wait");
        if (offlineStatus != null) message += "\n\n" + RoomScene.localizedStatus(offlineStatus);
        int run = appliedRun;
        defeatWindow = new WndOptions(text("defeat_title"), message, leader
                ? new String[]{text("defeat_restart"), text("defeat_lobby"), text("leave")}
                : new String[]{text("leave")}) {
            @Override public void onBackPressed() { }

            @Override protected void onSelect(int index) {
                if (!leader || index == 2) leave();
                else client.chooseAfterDefeat(run,
                        index == 0 ? Wire.DefeatAction.RESTART : Wire.DefeatAction.RETURN_TO_LOBBY);
            }
        };
        GameScene.show(defeatWindow);
    }

    @Override public void created(GameScene scene) {
        if (leaving) return;
        prompts.reset();
        defeatWindow = null;
        selectingMark = false;
        alchemyScene = null;
        alchemyApplied = null;
        try {
            objects.update(applied, (NativePlay.SceneAccess) scene);
            effects.syncVaultLocks(objects.vaultLocks());
        } catch (IOException | RuntimeException e) { roomError(e); return; }
        // Vanilla ordinarily installs the default listener when its Actor thread makes the hero ready.
        GameScene.ready();
        NativePlay.refreshTargeting();
        RectF insets = scene.getCommonInsets();
        NativePlay.SceneAccess access = (NativePlay.SceneAccess) scene;
        mapMarks = new NativePartyOverlay.MapMarks(client, this, objects);
        access.addPartyMapOverlay(mapMarks);
        scene.add(new NativePartyMarkers(objects, client, insets));
        scene.add(new NativeRoomHud(this, client, scene));
    }

    boolean showsPartyMap() {
        return !leaving && !appliedDefeat && appliedRun == client.run() && !Game.switchingScene();
    }

    boolean partyPlaybackPending() { return presenting != null || applied != client.mirror() || client.presentationPending(); }

    Event partyMotion(HeroSprite sprite) { return effects.motion(sprite); }

    @Override public void update(GameScene scene, NativePlay.SceneAccess access) {
        guestCommitted = false;
        try {
            updatePlay(access);
        } finally {
            samplePresentation(applied, true);
        }
    }

    @Override public void finishUpdate(NativePlay.SceneAccess access) {
        if (presenting == null || guestCommitted || leaving || Game.switchingScene()) return;
        MirrorState landing = presenting.state, latest = client.mirror();
        // Commit a landed guest frame even if its next stride is already queued. Never
        // commit across a full baseline reset or floor switch, or start new cues at TAIL.
        if (latest == null || landing.baselineRevision != latest.baselineRevision
                || landing.depth != latest.depth || landing.branch != latest.branch
                || !effects.canCommit(presenting)) return;
        long start = FrameTrace.begin();
        try {
            commitPresented(access);
            syncInputReady();
        } catch (IOException | RuntimeException e) {
            roomError(e);
        } finally {
            FrameTrace.end(FrameTrace.Phase.ROOM_LANDING_COMMIT, start);
            FrameTrace.end(FrameTrace.Phase.ROOM_UPDATE, start);
            samplePresentation(applied, true);
        }
    }

    private void updatePlay(NativePlay.SceneAccess access) {
        if (leaving) return;
        boolean local = client.local();
        if (local) {
            // A click unblocked by the preceding landing must enter the inbox before the
            // only authority tick, ahead of the previous route's automatic continuation.
            if (presenting != null && effects.readyToReplay() && !present(access, false)) return;
            dispatchBuffered();
        }
        tick.accept(local ? hostPresentedRevision() : -1);
        if (followLifecycle() || !present(access, true)) return;
        if (!local) {
            dispatchBuffered();
            if (waitingForGuestStride()) RoomStepTweener.blendGuestLanding();
        }
        syncHud();
    }

    private void dispatchBuffered() {
        if (bufferedInput == null) return;
        if (client.prompt() != null) {
            bufferedInput = null;
        } else if (canSubmit()) {
            Runnable pending = bufferedInput;
            bufferedInput = null;
            dispatch(pending);
        }
    }

    private boolean waitingForGuestStride() {
        if (bufferedInput != null || client.prompt() != null || !effects.heroWalking()) return false;
        MirrorState current = presenting != null ? presenting.state : applied;
        if (current == null || current != client.mirror()) return false;
        if (presenting != null && !effects.loneWalk()) return false;
        Wire.Snapshot view = client.snapshot();
        if (view == null || view.combat || view.depth != current.depth || view.branch != current.branch) return false;
        Wire.Member self = client.member();
        return self != null && self.cell == Dungeon.hero.pos && self.intent != null
                && self.intent.kind == Wire.IntentKind.MOVE && !self.intent.route.isEmpty();
    }

    private void samplePresentation(MirrorState cursor, boolean queuedPlayback) {
        if (!FrameTrace.sampling()) return;
        FrameTrace.set(FrameTrace.Value.ROOM_MODE, client.local() ? 1 : 2);
        Wire.Snapshot snapshot = client.snapshot();
        int flags = (presenting != null ? 1 : 0) | (effects.playing() ? 2 : 0)
                | (bufferedInput != null ? 4 : 0) | (snapshot != null && snapshot.combat ? 8 : 0);
        FrameTrace.set(FrameTrace.Value.ROOM_FLAGS, flags);
        MirrorState latest = client.mirror();
        FrameTrace.set(FrameTrace.Value.APPLIED_REV, cursor == null ? 0 : cursor.revision);
        FrameTrace.set(FrameTrace.Value.RECEIVED_REV, latest == null ? 0 : latest.revision);
        int backlog = queuedPlayback ? client.pendingVisualBacklog(cursor) : (latest != null && latest != cursor ? 1 : 0);
        FrameTrace.set(FrameTrace.Value.BACKLOG, backlog);
    }

    private int hostPresentedRevision() {
        // A buffered click gets first refusal when the previous stride lands.
        return bufferedInput == null && presenting == null && applied != null && applied == client.mirror()
                && !effects.heroMoving() && !Game.switchingScene() ? applied.revision : 0;
    }

    /** Drain already-ready visuals until a scene switch or the next native animation barrier. */
    private boolean present(NativePlay.SceneAccess access, boolean housekeeping) {
        MirrorState latest = client.mirror();
        try {
            if (latest == null) {
                presenting = null;
                bufferedInput = null;
                effects.skipThrough(applied.revision);
            } else {
                MirrorState next = client.nextVisualMirror(applied);
                for (int i = 0; i < RoomClient.VISUAL_QUEUE_LENGTH; i++) {
                    if (next != null && next != applied && objects.requiresScene(next)) {
                        prompts.clear();
                        bufferedInput = null;
                        Dungeon.hero.ready = false;
                        if (next.depth != applied.depth || next.branch != applied.branch) {
                            if (floorChangeSeen == 0) floorChangeSeen = System.nanoTime();
                            if (presenting != null && effects.playing() && System.nanoTime() - floorChangeSeen < 300_000_000L) {
                                if (housekeeping) effects.update(visibleActor, true);
                                effects.replay(presenting, access, 2f);
                                return false;
                            }
                            transition(next);
                        } else switchFloor(next, false);
                        return false;
                    }
                    if (presenting == null && next != null && next != applied) {
                        presenting = objects.frame(next);
                        long start = FrameTrace.begin();
                        try {
                            effects.prepare(presenting);
                        } finally {
                            FrameTrace.end(FrameTrace.Phase.MIRROR_FRAME, start);
                        }
                    }
                    // Housekeeping runs once per render tick, never between adjacent motion cues.
                    if (housekeeping && i == 0) {
                        effects.update(visibleActor, presenting != null);
                    }
                    if (presenting == null) break;
                    // A guest can receive several turns at once. Keep starting available
                    // motion without stacking multiple full scene reconciliations in one paint.
                    int backlog = client.visualBacklog();
                    float rate = 1f + Math.min(.5f, .08f * Math.max(0, backlog - 2));
                    effects.replay(presenting, access, rate);
                    if (guestCommitted || !effects.canCommit(presenting)) break;
                    commitPresented(access);
                    if (applied == latest) break;
                    next = client.nextVisualMirror(applied);
                }
            }
        } catch (IOException | RuntimeException e) {
            roomError(e);
            return false;
        }
        return true;
    }

    private void commitPresented(NativePlay.SceneAccess access) throws IOException {
        objects.commit(presenting, access, effects);
        effects.committed();
        effects.syncVaultLocks(objects.vaultLocks());
        applied = presenting.state;
        presenting = null;
        guestCommitted = !client.local();
        NativePlay.refreshTargeting();
    }

    private void syncHud() {
        long start = FrameTrace.begin();
        try {
            syncHudContents();
        } finally {
            FrameTrace.end(FrameTrace.Phase.ROOM_HUD, start);
        }
    }

    private void syncHudContents() {
        boolean mirrorCurrent = applied == client.mirror() && presenting == null && !effects.heroMoving()
                && !client.presentationPending();
        syncInputReady();
        if (appliedDefeat) {
            syncDefeatWindow();
            return;
        }
        Wire.Prompt current = client.prompt();
        if (selectingMark && (!Dungeon.hero.ready || current != null)) GameScene.cancelCellSelector();
        if (mirrorCurrent && client.joined() && current != null && current.kind.alchemy() && !Game.switchingScene()) {
            prompts.clear();
            alchemyApplied = applied;
            NativePlay.openAlchemy();
            return;
        }
        prompts.sync(mirrorCurrent);
        long sequence = client.messageSequence();
        if (sequence != loggedSequence) {
            List<Wire.Message> messages = client.messages();
            int unread = (int) Math.min(messages.size(), sequence - loggedSequence);
            for (int i = messages.size() - unread; i < messages.size(); i++) {
                Wire.Message message = messages.get(i);
                GLog.i("%s: %s", RoomMessages.sender(message.playerId, message.name),
                        RoomMessages.messageText(message.playerId, message.text));
            }
            loggedSequence = sequence;
        }
    }

    private void syncInputReady() {
        // Vanilla widgets must receive input during cosmetic playback; dispatch is buffered.
        Dungeon.hero.ready = client.deciding() && Dungeon.hero.isAlive();
    }

    @Override public void updateAlchemy(AlchemyScene scene) {
        try {
            updateAlchemyRoom(scene);
        } finally {
            samplePresentation(alchemyApplied, false);
        }
    }

    private void updateAlchemyRoom(AlchemyScene scene) {
        if (leaving || Game.switchingScene()) return;
        tick.accept(-1);
        if (followLifecycle()) return;
        MirrorState next = client.mirror();
        Wire.Prompt current = client.prompt();
        try {
            if (!client.joined() || current == null || !current.kind.alchemy()
                    || next != null && objects.requiresScene(next)) {
                prompts.clear();
                // The old GameScene sprites have been destroyed. Rebuild from the latest mirror,
                // but keep this controller, its transport and the mounted foreground bank.
                switchFloor(next == null ? alchemyApplied : next, false);
                return;
            }
            if (next != null && next != alchemyApplied) {
                objects.updateAlchemyInventory(next);
                alchemyApplied = next;
            }
        } catch (IOException | RuntimeException e) {
            roomError(e);
            return;
        }
        if (alchemyScene != scene) {
            alchemyScene = scene;
            prompts.recreateAlchemy();
        }
        prompts.syncAlchemy(scene);
    }

    @Override public void alchemyAction(int target) { prompts.alchemyAction(target); }
    @Override public void alchemyPopulate(List<Item> ingredients) { prompts.alchemyPopulate(ingredients); }

    @Override public void cell(int cell) {
        FrameTrace.add(FrameTrace.Value.CELL_REQUESTS, 1);
        if (!client.joined() || !client.playing() || client.prompt() != null) return;
        Wire.Snapshot view = client.snapshot();
        if (view == null || view.depth != Dungeon.depth || view.branch != Dungeon.branch
                || cell < 0 || cell >= view.tiles.length) return;
        if (Byte.toUnsignedInt(view.tiles[cell]) == 255 && view.visible[cell] == 0) {
            if (mapMarks != null) mapMarks.reject(cell, view);
            return;
        }
        int tomb = tombAt(view, cell, 0);
        if (tomb != 0) {
            buffer(() -> {
                Wire.Snapshot latest = client.snapshot();
                if (latest != null && latest.depth == view.depth && latest.branch == view.branch
                        && tombAt(latest, cell, tomb) == tomb) client.nativeCell(cell);
            });
            return;
        }
        buffer(() -> {
            Wire.Snapshot latest = client.snapshot();
            if (latest.depth == view.depth && latest.branch == view.branch && cell < latest.tiles.length
                    && (Byte.toUnsignedInt(latest.tiles[cell]) != 255 || latest.visible[cell] != 0)) {
                NativePlay.rememberTarget(com.shatteredpixel.shatteredpixeldungeon.actors.Actor.findChar(cell));
                client.nativeCell(cell);
            }
        });
    }

    private static int tombAt(Wire.Snapshot view, int cell, int expectedSeat) {
        if (cell >= view.visible.length || view.visible[cell] == 0) return 0;
        for (Wire.Entity entity : view.entities) {
            if (entity.kind == Wire.Kind.TOMB && entity.cell == cell && (expectedSeat == 0 || entity.id == expectedSeat)) {
                return entity.id;
            }
        }
        return 0;
    }

    @Override public void attack(int actorId) {
        Level floor = Dungeon.level;
        buffer(() -> {
            NativePlay.ActorProjection projection = NativePlay.actorProjection();
            if (projection == null || Dungeon.level != floor) return;
            Char target = projection.byId(actorId);
            if (NativePlay.validTarget(target) && target.isAlive() && target.alignment == Char.Alignment.ENEMY
                    && Dungeon.hero.canAttack(target)) {
                NativePlay.rememberTarget(target);
                client.action(Wire.Command.ATTACK, actorId);
            }
        });
    }

    @Override public void appendAllyExaminations(int cell, List<Object> entries) {
        Wire.Snapshot view = examinationView(cell);
        if (view == null) return;
        for (NativeMirror.AllyData ally : objects.visibleAllies()) {
            if (ally.pos == cell && ally.seat != client.playerId() && memberAt(view, ally) != null) {
                entries.add(new AllyInfo(ally));
            }
        }
    }

    private Wire.Snapshot examinationView(int cell) {
        if (leaving || Game.switchingScene() || !client.joined() || applied == null || client.mirror() != applied) return null;
        Wire.Snapshot view = client.snapshot();
        Level level = Dungeon.level;
        // Decisions can advance the public snapshot without changing the native mirror.
        if (view == null || view.revision < applied.revision || view.depth != Dungeon.depth || view.branch != Dungeon.branch
                || level == null || cell < 0 || cell >= level.length() || cell >= view.visible.length
                || view.visible[cell] == 0 || !level.heroFOV[cell]) return null;
        return view;
    }

    private static Wire.Member memberAt(Wire.Snapshot view, NativeMirror.AllyData ally) {
        for (Wire.Member member : view.members) {
            if (member.id == ally.seat && member.cell == ally.pos
                    && member.depth == view.depth && member.branch == view.branch) return member;
        }
        return null;
    }

    private final class AllyInfo implements NativePlay.AllyExamination {
        private final Level floor = Dungeon.level;
        private final NativeMirror.AllyData selected;

        AllyInfo(NativeMirror.AllyData selected) { this.selected = selected; }

        @Override public String name() { return RoomScene.display(selected.name, 26); }
        @Override public Image portrait() { return NativePlay.roomPortrait(selected.heroClass, selected.tier, selected.portrait); }

        @Override public void open() {
            if (NativePlay.controller() != NativeRoom.this || Dungeon.level != floor) return;
            // Both native selectors can remain open across a mirror update; never inspect a stale entry.
            Wire.Snapshot view = examinationView(selected.pos);
            if (view == null) return;
            for (NativeMirror.AllyData ally : objects.visibleAllies()) {
                if (ally.seat != selected.seat || ally.id != selected.id || ally.pos != selected.pos) continue;
                Wire.Member member = memberAt(view, ally);
                if (member != null) openMember(member.id);
                return;
            }
        }
    }

    void openMember(int id) {
        Wire.Member member = member(id);
        if (member != null) GameScene.show(new WndPartyMember(this, member));
    }

    private Wire.Member member(int id) {
        Wire.Snapshot view = client.snapshot();
        if (view != null) for (Wire.Member member : view.members) if (member.id == id) return member;
        return null;
    }

    boolean canGift(int id) {
        Wire.Member member = member(id);
        if (member == null || id == client.playerId() || !client.deciding() || client.prompt() != null
                || member.decision == Wire.Decision.DOWN || member.decision == Wire.Decision.OFFLINE
                || member.hp <= 0 || Dungeon.hero == null || member.cell < 0 || examinationView(member.cell) == null
                || !Dungeon.level.adjacent(Dungeon.hero.pos, member.cell)) return false;
        for (NativeMirror.AllyData ally : objects.visibleAllies()) {
            if (ally.seat == id && ally.pos == member.cell) return true;
        }
        return false;
    }

    void gift(int id) { if (canGift(id)) client.action(Wire.Command.OFFER_GIFT, id); }

    private boolean canSubmit() {
        Wire.Snapshot view = client.snapshot();
        return !leaving && !Game.switchingScene() && view != null && applied != null && applied == client.mirror()
                && appliedRun == client.run() && view.depth == applied.depth && view.branch == applied.branch
                && presenting == null && !effects.heroMoving() && !client.presentationPending() && client.deciding() && client.prompt() == null
                && (submittedRevision != view.revision || System.nanoTime() - submittedAt >= 200_000_000L);
    }

    private void dispatch(Runnable command) {
        submittedRevision = client.snapshot().revision;
        submittedAt = System.nanoTime();
        command.run();
    }

    private void buffer(Runnable command) {
        if (!client.joined() || !client.playing() || leaving || client.prompt() != null) return;
        if (canSubmit()) {
            bufferedInput = null;
            dispatch(command);
        } else bufferedInput = command;
    }

    @Override public void rest(boolean full) { buffer(() -> client.rest(full)); }
    @Override public void search() { buffer(client::search); }
    @Override public void talent(String name) { buffer(() -> client.talent(name)); }
    @Override public void activateSkill(int buffId) { buffer(() -> client.activateSkill(buffId)); }
    @Override public void item(Item item, String action) {
        int id = objects.itemId(item);
        if (id > 0) buffer(() -> { if (objects.hasItem(id)) client.itemAction(id, action); });
    }

    @Override public void quickslot(int slot, Item item, String action) {
        int id = objects.itemId(item);
        if (id <= 0) return;
        prompts.quickslot(slot, item, action, nonce -> buffer(() -> {
            if (objects.hasItem(id) && objects.itemId(Dungeon.quickslot.getItem(slot)) == id
                    && prompts.startQuickslot(nonce)) client.itemAction(id, action, nonce);
        }));
    }

    @Override public void bindQuickslot(int slot, Item item) {
        int id = objects.itemId(item);
        if (id > 0 && client.prompt() == null) client.bindQuickslot(slot, id);
    }

    @Override public int addPauseControls(WndGame window, int width, int height) {
        StyledButton button = new StyledButton(Chrome.Type.GREY_BUTTON_TR, text("room")) {
            @Override protected void onClick() { window.hide(); openQuickMenu(); }
        };
        button.icon(Icons.INFO.get());
        button.setRect(0, height + 4, width, 20);
        window.add(button);
        return height + 24;
    }

    void openQuickMenu() { GameScene.show(new WndRoomQuickMenu(this)); }

    void openParty() {
        Wire.Snapshot view = client.snapshot();
        if (view != null) GameScene.show(new WndPartyMember.Party(this, view, client.playerId()));
    }

    boolean canWait() {
        Wire.Snapshot view = client.snapshot();
        return client.deciding() && client.prompt() == null && view != null && view.combat
                && view.round != 0 && sameFloorTeammate(view, client.playerId());
    }

    static boolean sameFloorTeammate(Wire.Snapshot view, int self) {
        for (Wire.Member member : view.members) {
            if (member.id != self && member.depth == view.depth && member.branch == view.branch
                    && member.decision != Wire.Decision.DOWN && member.decision != Wire.Decision.OFFLINE
                    && member.hp > 0) return true;
        }
        return false;
    }

    void waitMe(boolean lock) { if (canWait()) client.waitMe(lock); }
    void ping() { client.ping(); }
    boolean canCopyInvite() { return client.joined() && !inviteCode().isEmpty(); }

    private String inviteCode() {
        String hosted = RoomScene.currentInviteCode();
        if (!hosted.isEmpty()) return hosted;
        java.net.URI endpoint = client.endpoint();
        String host = endpoint.getHost();
        if ("127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host) || "[::1]".equals(host)) return "";
        try { return RoomAddress.invite(endpoint); }
        catch (IllegalArgumentException notPrivateIpv4) { return endpoint.toASCIIString(); }
    }

    void copyInvite() {
        if (!client.joined()) return;
        String invite = inviteCode();
        if (invite.isEmpty()) return;
        com.badlogic.gdx.Gdx.app.getClipboard().setContents(invite);
        GLog.i("%s", text("copied"));
    }

    boolean canMark() {
        Wire.Snapshot view = client.snapshot();
        return !leaving && !selectingMark && !Game.switchingScene() && client.deciding() && client.prompt() == null
                && applied != null && applied == client.mirror() && presenting == null && view != null
                && view.members.size() > 1 && view.depth == Dungeon.depth && view.branch == Dungeon.branch;
    }

    void selectMark() {
        if (!canMark() || GameScene.interfaceBlockingHero()) return;
        GameScene.selectCell(new CellSelector.Listener() {
            @Override public String prompt() { return text("mark_prompt"); }
            @Override public void onSelect(Integer cell) {
                if (selectingMark && cell != null && examinationView(cell) != null) client.markCell(cell);
                selectingMark = false;
            }
        });
        selectingMark = true;
    }

    void chat() {
        List<Wire.Message> messages = client.messages();
        StringBuilder recent = new StringBuilder();
        for (int i = Math.max(0, messages.size() - 3); i < messages.size(); i++) {
            Wire.Message message = messages.get(i);
            if (recent.length() > 0) recent.append('\n');
            recent.append(RoomScene.display(RoomMessages.sender(message.playerId, message.name), 18)).append(": ")
                    .append(RoomScene.display(RoomMessages.messageText(message.playerId, message.text), 38));
        }
        GameScene.show(new WndTextInput(text("chat"), recent.length() == 0 ? null : recent.toString(),
                "", 120, false, text("send"), text("cancel")) {
            @Override public void onSelect(boolean positive, String text) {
                if (positive && RoomRules.chat(text.trim())) client.chat(text);
            }
        });
    }

    @Override public SmartTexture weaponTexture(String id) {
        SpriteRegistry.ItemImage local = ModRuntime.sprites().item(id);
        if (local != null && client.hasMatchedAsset(local.texture)) return TextureCache.get(local.texture);
        return roomTexture(client.itemTexture(id));
    }

    @Override public SmartTexture assetTexture(String qualifiedPath) {
        if (client.hasMatchedAsset(qualifiedPath)) return TextureCache.get(qualifiedPath);
        return roomTexture(client.assetTexture(qualifiedPath));
    }

    private SmartTexture roomTexture(byte[] png) {
        if (png == null || leaving) return null;
        try {
            SmartTexture texture = roomTextures.get(png);
            if (texture == null && roomTextures.containsKey(png)) return null;
            // Vanilla clears its texture cache at scene and region boundaries. It owns the
            // Pixmap after get(), so a deleted texture must be decoded again, not reinserted.
            if (texture == null || texture.bitmap == null) {
                texture = TextureCache.get(new Pixmap(png, 0, png.length));
                roomTextures.put(png, texture);
            }
            return texture;
        } catch (RuntimeException failure) {
            roomTextures.put(png, null);
            Game.reportException(failure);
            return null;
        }
    }

    @Override public void releaseAssets() {
        for (SmartTexture texture : roomTextures.values()) {
            if (texture != null && texture.bitmap != null) TextureCache.remove(texture.bitmap);
        }
        roomTextures.clear();
    }

    @Override public boolean leaving() { return leaving; }

    void leave() {
        leaving = true;
        ShatteredPixelDungeon.switchNoFade(TitleScene.class);
    }

    private void roomError(Exception e) {
        Game.reportException(e);
        leave();
    }
}
