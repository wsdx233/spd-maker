package dev.spdmaker.mp.client;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.LifecycleListener;
import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.Archs;
import com.shatteredpixel.shatteredpixeldungeon.ui.ExitButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.input.KeyEvent;
import com.watabou.noosa.Camera;
import com.watabou.noosa.ColorBlock;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Image;
import com.watabou.noosa.Scene;
import com.watabou.noosa.ui.Component;
import com.watabou.utils.RectF;
import com.watabou.utils.Signal;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.TitleMenuItemSpec;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.NativeHeroSelect;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.ui.PlatformHostBridge;
import dev.spdmaker.mp.RoomRules;
import dev.spdmaker.mp.protocol.RoomAddress;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.server.DungeonWorld;
import dev.spdmaker.mp.server.MultiplayerSave;
import dev.spdmaker.mp.server.RoomServer;
import dev.spdmaker.mp.discovery.DiscoveryCache;
import dev.spdmaker.mp.discovery.DiscoveryOptions;
import dev.spdmaker.mp.discovery.PublicRoomOptions;
import dev.spdmaker.mp.discovery.ServerPublisher;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.URI;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

import static dev.spdmaker.mp.client.RoomUi.*;

/** Multiplayer setup and lobby. Live play is always the upstream GameScene. */
public final class RoomScene extends PixelScene {
    private static final int PORT = 8766;
    private static final int GAP = 3;
    private static final int LOBBY_HEADER = 33;
    private static final int SLOT_HEIGHT = 29;

    // Resizing recreates PixelScene. Only views are scene-owned; the session is render-thread-owned.
    private static Session session;
    private static String initialEndpoint;

    private Session state;
    private Group view;
    private boolean showingLobby, showingCreateTab, sideBySide;
    private Action name, endpoint, paste, hero, scope, transport, mode, combatMode, host, loadSave, join, joinTab, createTab;
    private Action start, invite, chat;
    private Action browse, advanced;
    private RenderedTextBlock publicStatus, publicHint;
    private String lastPublicStatus;
    private int setupWidth, lobbyWidth;
    private Slot[] slots;
    private RenderedTextBlock setupStatus, status, stats, modeLabel, latest, previous;
    private Wire.Snapshot shown;
    private Wire.Message lastMessage, secondMessage;
    private int shownId, shownPacks = -1;
    private long shownPing = Long.MIN_VALUE;
    private String lastStatus;
    private Wire.ModMismatch shownMismatch;
    private List<Wire.VacantSeat> shownSeatOffer;
    private Window seatOfferWindow;
    private Object[] shownFeedback;
    private boolean setupRefreshed;
    private int shownHero, shownHostOptions;
    private float refreshPreview;
    private int left, top, width, height;
    private Signal.Listener<KeyEvent> escape;


    public static void register(ModContext context) {
        context.messages("en", BUNDLE + ".properties");
        // Upstream's simplified Chinese language uses the tag "zh".
        context.messages("zh", BUNDLE + "_zh_CN.properties");
        context.titleMenu().add(TitleMenuItemSpec.builder("multiplayer", () -> openSetup(null))
                .label(() -> t("title"))
                .icon(TitleMenuItemSpec.Icon.vanilla("CONTROLLER"))
                .section(TitleMenuItemSpec.Section.PRIMARY)
                .after("vanilla:play")
                .build());
        context.on(Events.SceneCreated.class, 0, event -> {
            Scene scene = Game.scene();
            boolean pickingHero = NativeHeroSelect.sceneCreated(scene);
            if (!(scene instanceof RoomScene) && !pickingHero && !NativePlay.active()) closeSession();
        });
    }

    /** Opens the room setup on the render thread; an address never implies consent to connect. */
    public static void openSetup(String endpoint) {
        if (PlatformHostBridge.Host.current().multiplayerBlocked()) {
            initialEndpoint = null;
            if (Game.scene() instanceof PixelScene) {
                Game.scene().addToFront(new Options(t("title"), t("tier3_blocked"), i -> { }, t("close")));
            }
            return;
        }
        initialEndpoint = endpoint == null ? null : parseEndpoint(endpoint).toString();
        ShatteredPixelDungeon.switchNoFade(RoomScene.class);
    }

    @Override public void create() {
        super.create();
        if (session == null) session = new Session(Gdx.app);
        state = session;
        if (initialEndpoint != null) {
            state.endpoint = initialEndpoint;
            initialEndpoint = null;
        }
        // Keep navigation fixed and constrain the view to the native safe area.
        RectF insets = getCommonInsets();
        int safeLeft = (int) Math.ceil(insets.left) + 3;
        int safeRight = Camera.main.width - (int) Math.ceil(insets.right) - 3;
        int safeTop = (int) Math.ceil(insets.top) + 2;
        width = Math.min(296, safeRight - safeLeft);
        left = (safeLeft + safeRight - width) / 2;
        top = safeTop + 22;
        height = Math.max(1, Camera.main.height - (int) Math.ceil(insets.bottom) - top - 3);
        sideBySide = Game.width > Game.height && width >= 220;

        Archs arches = new Archs();
        arches.setSize(Camera.main.width, Camera.main.height);
        add(arches);
        ExitButton exit = new ExitButton() {
            @Override protected void onClick() { leaveRoom(); }
            @Override protected String hoverText() { return t(state.client == null ? "back" : "leave"); }
        };
        exit.setPos(safeRight - exit.width(), safeTop);
        RenderedTextBlock title = line(this, t("title"), 12, GOLD, 0, safeTop + 4,
                safeRight - safeLeft - exit.width() * 2 - GAP);
        title.setPos((safeLeft + safeRight - title.width()) / 2, title.top());
        align(title);
        add(exit);
        escape = event -> {
            if (event.pressed && event.code == Input.Keys.ESCAPE) {
                // Window key listeners normally consume ESC first. Keep the same order for the raw shortcut.
                leaveRoom();
                return true;
            }
            return false;
        };
        KeyEvent.addKeyListener(escape);
        refresh();
    }

    private void rebuildView(boolean lobby) {
        if (view != null) {
            remove(view);
            view.destroy();
        }
        showingLobby = lobby;
        lastPublicStatus = null;
        showingCreateTab = state.createTab;
        shown = null;
        shownPacks = -1;
        lastStatus = null;
        shownSeatOffer = null;
        if (seatOfferWindow != null && seatOfferWindow.parent != null) seatOfferWindow.hide();
        seatOfferWindow = null;
        setupRefreshed = false;
        shownPing = Long.MIN_VALUE;
        lastMessage = secondMessage = null;
        refreshPreview = 0;

        int cols = width >= 272 ? 4 : 2;
        int slotRows = (Wire.MAX_PLAYERS + cols - 1) / cols;
        int rosterExtent = LOBBY_HEADER + (lobby && state.publishing ? 26 : 0) + (SLOT_HEIGHT + GAP) * slotRows;
        boolean compact = lobby && rosterExtent + 58 > height;
        int extent = lobby ? rosterExtent + (compact ? 41 : 58) : (sideBySide ? 151 : 171);
        ScrollContent content = new ScrollContent();
        boolean scroll = extent > height;
        int x = scroll ? 0 : left;
        int y = scroll ? 0 : top + Math.min(16, (height - extent) / 4);
        int w = scroll ? width - 3 : width; // leave space for the native scroll thumb
        if (lobby) createRoom(content, x, y, w, cols, compact);
        else createSetup(content, x, y, w);
        if (scroll) {
            content.setSize(width, extent);
            ScrollPane pane = scrollPane(content);
            view = pane;
            addToFront(view);
            pane.setRect(left, top, width, height);
        } else {
            view = content;
            addToFront(view);
        }
    }

    private void createSetup(Group group, int x, int y, int w) {
        setupWidth = w;
        card(group, Chrome.Type.TOAST_TR_HEAVY, x, y, w, 36);
        Image identityAvatar = avatar(state.hero, 0);
        identityAvatar.scale.set(2);
        identityAvatar.x = x + 4 + (28 - identityAvatar.width()) / 2;
        identityAvatar.y = y + (36 - identityAvatar.height()) / 2;
        align(identityAvatar);
        group.add(identityAvatar);
        line(group, t("identity"), 7, GOLD, x + 33, y + 5, w - 38);
        int half = (w - 42) / 2;
        name = button(group, "", Icons.PREFS, t("edit_name"), this::editName,
                x + 32, y + 15, half, BUTTON);
        hero = button(group, "", Icons.CHEVRON, t("choose_class"), this::chooseHero,
                x + 32 + half + GAP, y + 15, w - half - 40, BUTTON);
        y += 36 + GAP;
        joinTab = createTab = null;
        endpoint = paste = join = scope = transport = mode = combatMode = host = loadSave = null;
        browse = advanced = null;
        if (sideBySide) {
            int panel = (w - GAP) / 2;
            createJoinCard(group, x, y, panel, true);
            createHostCard(group, x + panel + GAP, y, w - panel - GAP, true);
        } else {
            int tab = (w - GAP) / 2;
            joinTab = button(group, t("join_room"), null, null, () -> state.createTab = false, x, y, tab, BUTTON);
            createTab = button(group, t("create_room"), null, null, () -> state.createTab = true,
                    x + tab + GAP, y, w - tab - GAP, BUTTON);
            joinTab.accent(!state.createTab);
            createTab.accent(state.createTab);
            y += BUTTON + GAP;
            if (state.createTab) createHostCard(group, x, y, w, false);
            else createJoinCard(group, x, y, w, false);
        }
        y += 93 + GAP;
        card(group, Chrome.Type.TOAST_TR, x, y, w, 15);
        setupStatus = label(group, 6, WARM, x + 5, y + 4);
    }

    private void createJoinCard(Group group, int x, int y, int w, boolean heading) {
        card(group, Chrome.Type.TOAST_TR, x, y, w, 93);
        if (heading) line(group, t("join_room"), 8, GOLD, x + 5, y + 5, w - 10);
        else line(group, t("address"), 7, GOLD, x + 5, y + 6, w - 10);
        line(group, t(heading ? "address" : "join_hint"), 6, MUTED, x + 5, y + 17, w - 10);
        endpoint = button(group, "", null, t("edit_address"), this::editEndpoint,
                x + 4, y + 27, w - 28, BUTTON);
        paste = button(group, "", Icons.PASTE, t("paste_address"), this::pasteEndpoint,
                x + w - 21, y + 27, BUTTON, BUTTON);
        join = button(group, t("join_room"), Icons.RIGHTARROW, t("join_tip"), this::confirmJoin,
                x + 4, y + 50, w - 8, 19);
        join.accent(true);
        browse = button(group, t("server_list"), null, null, this::openBrowser, x + 4, y + 72, w - 8, BUTTON);
    }

    private void createHostCard(Group group, int x, int y, int w, boolean heading) {
        card(group, Chrome.Type.TOAST_TR, x, y, w, 93);
        line(group, t(heading ? "create_room" : "host_options"), 8, GOLD, x + 5, y + 5, w - 10);
        line(group, t("host_hint"), 6, MUTED, x + 5, y + 17, w - 10);
        int half = (w - 11) / 2;
        scope = button(group, "", null, t("visibility"), this::selectScope,
                x + 4, y + 26, half, 14);
        transport = button(group, "", null, t("transport_tip"), () -> state.websocket = !state.websocket,
                x + 7 + half, y + 26, w - half - 11, 14);
        mode = button(group, "", Icons.STAIRS, t("floor_rules"), this::selectMode,
                x + 4, y + 41, half, 14);
        combatMode = button(group, "", Icons.TARGET, t("combat_rules"), this::selectCombatMode,
                x + 7 + half, y + 41, w - half - 11, 14);
        host = button(group, t("host_room"), Icons.PLUS, t("host_tip"), this::host,
                x + 4, y + 56, half, 15);
        host.accent(true);
        loadSave = button(group, t("mp_saves"), Icons.DATA, t("mp_saves_tip"), this::openLoadSaves,
                x + 7 + half, y + 56, w - half - 11, 15);
        advanced = button(group, t("network_settings"), null, null, () -> networkSettings(true),
                x + 4, y + 73, w - 8, BUTTON);
    }

    private void createRoom(Group group, int x, int y, int w, int cols, boolean compact) {
        lobbyWidth = w;
        card(group, Chrome.Type.TOAST_TR_HEAVY, x, y, w, LOBBY_HEADER - GAP);
        int badgeW = 34;
        status = label(group, 7, GOLD, x + 5, y + 4);
        card(group, Chrome.Type.TOAST_TR, x + w - badgeW - 3, y + 3, badgeW, 11);
        modeLabel = label(group, 6, COOL, x + w - badgeW, y + 5);
        String endpoint = state.server == null ? state.client.endpoint().toASCIIString() : state.hostAddress;
        line(group, endpoint, 6, MUTED, x + 5, y + 14, w - 10);
        stats = label(group, 6, INK, x + 5, y + 23);
        y += LOBBY_HEADER;
        if (state.publishing) {
            card(group, Chrome.Type.TOAST_TR, x, y, w, 23);
            publicStatus = label(group, 6, GOLD, x + 5, y + 4);
            publicHint = label(group, 6, MUTED, x + 5, y + 13);
            y += 26;
        }

        slots = new Slot[Wire.MAX_PLAYERS];
        for (int i = 0; i < slots.length; i++) {
            int col = i % cols;
            int from = (w + GAP) * col / cols, to = (w + GAP) * (col + 1) / cols;
            slots[i] = new Slot(group, x + from, y + (SLOT_HEIGHT + GAP) * (i / cols), to - from - GAP);
        }
        y += (SLOT_HEIGHT + GAP) * ((slots.length + cols - 1) / cols);
        int previewHeight = compact ? 21 : 36;
        card(group, Chrome.Type.TOAST_TR, x, y, w, previewHeight);
        line(group, t("chat_title"), 7, GOLD, x + 5, y + (compact ? 3 : 4), w - 10);
        previous = compact ? null : label(group, 6, MUTED, x + 5, y + 15);
        latest = line(group, t(state.lan && state.server != null ? "share_lan_hint" : "no_messages"),
                6, INK, x + 5, y + (compact ? 12 : 24), w - 10);

        y += previewHeight + GAP;
        int buttonHeight = compact ? BUTTON : 19;
        int startW = (w - 3 * GAP) * 35 / 100;
        int shareW = (w - 3 * GAP) * 25 / 100;
        int chatW = (w - 3 * GAP) * 19 / 100;
        start = button(group, t(w < 152 ? "start_short" : "start"), null, t("start_tip"), this::startRoom, x, y, startW, buttonHeight);
        start.accent(true);
        invite = button(group, t("share"), w >= 176 ? Icons.COPY : null, t("share_tip"), this::shareInvite,
                x + startW + GAP, y, shareW, buttonHeight);
        chat = button(group, t("chat"), w >= 176 ? Icons.SCROLL_GREY : null, t("chat_tip"), this::openChat,
                x + startW + shareW + 2 * GAP, y, chatW, buttonHeight);
        int remaining = startW + shareW + chatW + 3 * GAP;
        button(group, t("leave_short"), w >= 176 ? Icons.EXIT : null, t("leave"), this::leaveRoom,
                x + remaining, y, w - remaining, buttonHeight);
    }

    private static final class Slot {
        private final Group group;
        private final float x, y, width;
        private final RenderedTextBlock name, hero, role;
        private final ColorBlock ribbon;
        private Image portrait;
        private int lastClass = -1, lastTier = -1;
        private Wire.Member lastMember;
        private boolean lastLeader, lastSelf, initialized;

        Slot(Group group, float x, float y, float width) {
            this.group = group;
            this.x = x;
            this.y = y;
            this.width = width;
            card(group, Chrome.Type.TOAST_TR, x, y, width, SLOT_HEIGHT);
            ribbon = new ColorBlock(2, SLOT_HEIGHT - 8, 0xffa9a9a9);
            ribbon.x = x + 4;
            ribbon.y = y + 4;
            group.add(ribbon);
            name = label(group, 7, INK, x + 23, y + 3);
            hero = label(group, 6, MUTED, x + 23, y + 12);
            role = label(group, 6, GOLD, x + 23, y + 20);
            update(null, false, false);
        }

        void update(Wire.Member member, boolean leader, boolean self) {
            if (initialized && leader == lastLeader && self == lastSelf && sameSeat(member, lastMember)) return;
            initialized = true;
            lastLeader = leader;
            lastSelf = self;
            lastMember = member;
            boolean empty = member == null;
            boolean offline = !empty && member.decision == Wire.Decision.OFFLINE;
            int classId = empty ? -1 : member.heroClass;
            int tier = empty ? -1 : member.armorTier;
            if (classId != lastClass || tier != lastTier) {
                if (portrait != null) {
                    group.remove(portrait);
                    portrait.destroy();
                    portrait = null;
                }
                if (!empty) {
                    portrait = avatar(classId, tier);
                    portrait.x = x + 8;
                    portrait.y = y + 6;
                    group.add(portrait);
                }
                lastClass = classId;
                lastTier = tier;
            }
            ribbon.hardlight(empty ? 0x737b82 : NativePartyOverlay.color(member));
            ribbon.alpha(empty || offline ? 0.55f : 1f);
            if (portrait != null) portrait.alpha(offline ? 0.5f : 1f);
            name.setPos(x + (empty ? 10 : 23), name.top());
            hero.setPos(x + (empty ? 10 : 23), hero.top());
            name.hardlight(empty || offline ? MUTED : INK);
            role.hardlight(offline ? MUTED : GOLD);
            float textW = width - (empty ? 14 : 27);
            fit(name, empty ? t("empty_slot") : member.name, textW);
            fit(hero, empty ? t("awaiting_player") : classTitle(classId), textW);
            fit(role, empty ? "" : t(leader ? (self ? "host_you" : "leader")
                    : (offline ? "offline" : self ? "you" : "ready")), textW);
        }

        private static boolean sameSeat(Wire.Member a, Wire.Member b) {
            return a == b || a != null && b != null && a.id == b.id && a.heroClass == b.heroClass
                    && a.armorTier == b.armorTier && a.color == b.color && a.decision == b.decision && a.name.equals(b.name);
        }
    }

    private static Image avatar(int id, int tier) {
        HeroClass type = HeroArchetypes.roomClass(id);
        // An optional archetype requires matching installation to play it; guests may still see its seat.
        return type == null ? Icons.TALENT.get() : HeroSprite.avatar(type, tier);
    }

    private static String classTitle(int id) {
        return HeroArchetypes.roomClass(id) == null ? t("custom_class") : NativeHeroSelect.classTitle(id);
    }

    private void editName() {
        input(t("edit_name"), null, state.name, 24, t("save"), value -> {
            if (!RoomRules.name(value)) state.feedback("invalid_name");
            else {
                state.name = value;
                RoomPrefs.saveName(value);
                state.feedback(null);
            }
        });
    }

    private void chooseHero() {
        Session editing = state;
        if (!editing.closed && !editing.binding && editing.client == null) {
            NativeHeroSelect.open(editing.hero, RoomScene.class, classId -> {
                editing.hero = classId;
                RoomPrefs.saveHero(classId);
            });
        }
    }

    private void editEndpoint() {
        input(t("address"), t("address_hint"), state.endpoint, 180, t("save"), value -> {
            state.endpoint = value;
            state.feedback(null);
        });
    }

    private void pasteEndpoint() {
        String clipboard = Gdx.app.getClipboard().getContents();
        if (clipboard == null || clipboard.trim().isEmpty()) {
            state.feedback("clipboard_empty");
            return;
        }
        String value = clipboard.trim();
        try {
            parseEndpoint(value);
            state.endpoint = value;
            state.feedback("address_pasted");
        } catch (IllegalArgumentException e) {
            state.feedback(addressError(value));
        }
    }

    private void selectMode() {
        show(new Options(t("floor_rules"), t("floor_hint"),
                index -> {
                    state.mode = index == 1 ? Wire.Mode.SPLIT : Wire.Mode.GROUP;
                    state.network.put("split", index == 1);
                },
                t("group_floors"), t("split_floors")));
    }

    private void selectCombatMode() {
        show(new Options(t("combat_rules"), t("combat_hint"),
                index -> state.combatMode = index == 1 ? DungeonWorld.CombatMode.SYNC : DungeonWorld.CombatMode.FLOW,
                t("combat_flow"), t("combat_sync")));
    }

    private void selectScope() {
        show(new Options(t("visibility"), t("public_visibility_hint"), index -> {
            state.lan = index == 1;
            state.network.listed = index == 2;
            state.network.put("listed", state.network.listed);
        }, t("local_only"), t("allow_lan"), t("public_listed")));
    }

    private void openBrowser() {
        if (state.closed || state.binding || state.client != null || state.browser != null) return;
        try {
            DiscoveryOptions options = state.network.discovery();
            DiscoveryCache cache = DiscoveryCache.game();
            state.browser = new PublicRoomBrowser(cache, options, room -> {
                URI address = room.endpoint();
                if (address == null) return;
                String prompt = t("connect_to", address.toASCIIString()) + "\n\n" + t("join_warning");
                URI fallback = room.p2pEndpoint();
                if (fallback != null && !fallback.equals(address)) {
                    show(new Options(t("confirm_join"), prompt, choice -> {
                        if (choice < 2) state.connect(choice == 0 ? address : fallback, cache, options, true);
                    }, t("join_direct"), t("join_p2p"), t("cancel")));
                } else {
                    show(new Options(t("confirm_join"), prompt, choice -> {
                        if (choice == 0) state.connect(address, cache, options, true);
                    }, t("allow_join"), t("cancel")));
                }
            }, () -> networkSettings(false), () -> state.browser = null);
            show(state.browser);
            state.browser.start();
        } catch (RuntimeException e) {
            show(new Options(t("server_list"), t("network_invalid"), choice -> { }, t("close")));
        }
    }

    private void networkSettings(boolean hosting) {
        RoomPrefs.Network prefs = state.network;
        List<String> labels = new java.util.ArrayList<>();
        List<Runnable> actions = new java.util.ArrayList<>();
        if (hosting) {
            setting(labels, actions, hosting, "room_name", prefs.name, 96, value -> {
                if (!value.isEmpty() && !RoomRules.name(value)) throw new IllegalArgumentException();
                prefs.name = value;
            });
            setting(labels, actions, hosting, "local_port", prefs.localPort == 0 ? "" : Integer.toString(prefs.localPort), 5,
                    value -> prefs.localPort = port(value));
            setting(labels, actions, hosting, "public_port", prefs.publicPort == 0 ? "" : Integer.toString(prefs.publicPort), 5,
                    value -> {
                        int port = port(value);
                        if (port != 0 && port < 1024) throw new IllegalArgumentException();
                        prefs.publicPort = port;
                    });
            setting(labels, actions, hosting, "public_host", prefs.host, 253, value -> {
                new PublicRoomOptions(state.name, value, 0, prefs.p2p, prefs.bt, prefs.discovery());
                prefs.host = value;
            });
            labels.add(t(prefs.p2p ? "p2p_enabled" : "p2p_disabled"));
            actions.add(() -> {
                prefs.p2p = !prefs.p2p;
                prefs.put("p2p", prefs.p2p);
                networkSettings(true);
            });
            labels.add(t(prefs.bt ? "bt_enabled" : "bt_disabled"));
            actions.add(() -> {
                prefs.bt = !prefs.bt;
                prefs.put("bt", prefs.bt);
                networkSettings(true);
            });
        }
        setting(labels, actions, hosting, "relays", prefs.relays, 1024, value -> {
            DiscoveryOptions.parse(value, prefs.trackers, prefs.stun, prefs.udpRelay);
            prefs.relays = value;
        });
        setting(labels, actions, hosting, "trackers", prefs.trackers, 1024, value -> {
            DiscoveryOptions.parse(prefs.relays, value, prefs.stun, prefs.udpRelay);
            prefs.trackers = value;
        });
        setting(labels, actions, hosting, "stun", prefs.stun, 1024, value -> {
            DiscoveryOptions.parse(prefs.relays, prefs.trackers, value, prefs.udpRelay);
            prefs.stun = value;
        });
        setting(labels, actions, hosting, "udp_relay", prefs.udpRelay, 253, value -> {
            DiscoveryOptions.parse(prefs.relays, prefs.trackers, prefs.stun, value);
            prefs.udpRelay = value;
        });
        if (!hosting) {
            labels.add(t("server_list"));
            actions.add(this::openBrowser);
        }
        show(new RoomUi.Settings(t("network_settings"), labels.toArray(new String[0]), actions.toArray(new Runnable[0])));
    }

    private void setting(List<String> labels, List<Runnable> actions, boolean hosting, String key,
                         String value, int limit, Consumer<String> change) {
        labels.add(t(key));
        actions.add(() -> input(t(key), t(key + "_hint"), value, limit, t("save"), edited -> {
            try {
                change.accept(edited);
                if ("local_port".equals(key) || "public_port".equals(key)) state.network.put(key, port(edited));
                else state.network.put("room_name".equals(key) ? "name" : key, edited);
                networkSettings(hosting);
            } catch (IllegalArgumentException e) {
                show(new Options(t(key), t("network_invalid"), index -> networkSettings(hosting), t("close")));
            }
        }));
    }

    private static int port(String value) {
        if (!value.isEmpty() && !value.matches("[0-9]{1,5}")) throw new IllegalArgumentException();
        int port = value.isEmpty() ? 0 : Integer.parseInt(value);
        if (port < 0 || port > 65535) throw new IllegalArgumentException();
        return port;
    }

    private void confirmJoin() {
        final URI address;
        try {
            address = parseEndpoint(state.endpoint);
        } catch (IllegalArgumentException e) {
            state.feedback(addressError(state.endpoint));
            show(new Options(t("address"), t(state.info), index -> { }, t("close")));
            return;
        }
        show(new Options(t("confirm_join"), t("connect_to", address.toASCIIString()) + "\n\n" + t("join_warning"),
                index -> { if (index == 0) state.connect(address); }, t("allow_join"), t("cancel")));
    }

    static URI parseEndpoint(String address) {
        return RoomAddress.parse(address);
    }

    private static String addressError(String address) {
        return address.indexOf(':') < 0 && address.regionMatches(true, 0, "SPD1-", 0, 5)
                ? "invalid_invite" : "invalid_address";
    }

    private void host() {
        if (state.network.listed) {
            show(new Options(t("confirm_host"), t("public_host_warning"),
                    index -> { if (index == 0) state.host(); }, t("public_listed"), t("cancel")));
            return;
        }
        if (state.lan) {
            show(new Options(t("confirm_host"), t("host_warning"),
                    index -> { if (index == 0) state.host(); }, t("host_lan"), t("cancel")));
        } else state.host();
    }

    private void openLoadSaves() {
        List<MultiplayerSave.Summary> saves = MultiplayerSave.list();
        if (saves.isEmpty()) {
            show(new Options(t("mp_saves"), t("mp_saves_empty"), index -> { }, t("close")));
            return;
        }
        show(new SaveListModal(saves));
    }

    private void hostFromSave(MultiplayerSave.Summary summary) {
        if (state.network.listed) {
            show(new Options(t("confirm_host"), t("public_host_warning"),
                    index -> { if (index == 0) state.hostFromSave(summary); }, t("public_listed"), t("cancel")));
            return;
        }
        if (state.lan) {
            show(new Options(t("confirm_host"), t("host_warning"),
                    index -> { if (index == 0) state.hostFromSave(summary); }, t("host_lan"), t("cancel")));
        } else state.hostFromSave(summary);
    }

    static String formatSaveTime(long millis) {
        if (millis <= 0) return "—";
        return new SimpleDateFormat("MM-dd HH:mm", Locale.ROOT).format(new Date(millis));
    }

    private final class SaveListModal extends Modal {
        SaveListModal(List<MultiplayerSave.Summary> saves) {
            int w = Math.min(204, Math.max(modalWidth(), 160));
            RenderedTextBlock heading = line(this, t("mp_saves"), 9, GOLD, 0, 1, w);
            float y = heading.bottom() + 3;
            RenderedTextBlock hint = label(this, 6, MUTED, 0, y);
            hint.text(t("mp_saves_hint"), w);
            y = hint.bottom() + 4;

            Component list = new Component();
            int rowH = 26;
            float ry = 0;
            for (MultiplayerSave.Summary entry : saves) {
                String modeSummary = modeText(entry.mode) + "·"
                        + t(entry.combatMode == DungeonWorld.CombatMode.SYNC ? "combat_sync" : "combat_flow");
                String label = display(entry.name, 22) + "\n"
                        + t("mp_save_meta", entry.maxDepth, entry.seats.size(), modeSummary, formatSaveTime(entry.savedAt));
                StyledButton option = new StyledButton(Chrome.Type.GREY_BUTTON_TR, label, 6) {
                    @Override protected void onClick() {
                        hide();
                        showSaveDetail(entry);
                    }
                };
                option.multiline = true;
                option.icon(Icons.DATA.get());
                option.textColor(INK);
                option.setRect(0, ry, w, rowH);
                list.add(option);
                ry += rowH + 2;
            }
            int listH = (int) Math.ceil(ry - 2);
            int maxListH = Math.max(rowH, modalHeight() - (int) y - BUTTON - 6);
            if (listH > maxListH) {
                list.setSize(w, listH);
                ScrollPane scroll = new ScrollPane(list);
                add(scroll);
                scroll.setRect(0, y, w, maxListH);
                y += maxListH + 3;
            } else {
                list.setPos(0, y);
                add(list);
                y += listH + 3;
            }
            button(this, t("close"), null, null, this::hide, 0, y, w, BUTTON);
            resize(w, (int) Math.ceil(y + BUTTON));
        }
    }

    private void showSaveDetail(MultiplayerSave.Summary entry) {
        StringBuilder details = new StringBuilder();
        details.append(t("mp_save_meta", entry.maxDepth, entry.seats.size(),
                modeText(entry.mode) + "·" + t(entry.combatMode == DungeonWorld.CombatMode.SYNC ? "combat_sync" : "combat_flow"),
                formatSaveTime(entry.savedAt)));
        for (Wire.VacantSeat seat : entry.seats) {
            details.append('\n').append("• ").append(display(seat.name, 16))
                    .append(" — ").append(classTitle(seat.heroClass))
                    .append(" Lv.").append(seat.level).append(' ');
            if (seat.alive) details.append(HudText.text("hp", seat.hp, seat.maxHp));
            else details.append(HudText.text("down"));
            details.append(" · ").append(HudText.text("location", seat.depth));
        }
        show(new Options(display(entry.name, 26), details.toString(), index -> {
            if (index == 0) hostFromSave(entry);
            else if (index == 1) {
                show(new Options(t("delete_save"), t("delete_save_confirm", display(entry.name, 26)), confirm -> {
                    if (confirm == 0) {
                        MultiplayerSave.delete(entry.id);
                        openLoadSaves();
                    } else {
                        showSaveDetail(entry);
                    }
                }, t("delete_save"), t("cancel")));
            } else {
                openLoadSaves();
            }
        }, t("host_from_save"), t("delete_save"), t("back_short")));
    }

    private void startRoom() {
        RoomClient client = state.client;
        if (client != null) client.start();
    }

    private static boolean playing(Wire.Snapshot snapshot) {
        return snapshot != null && snapshot.depth > 0;
    }

    private static boolean canStart(Wire.Snapshot snapshot, int self) {
        return snapshot != null && !playing(snapshot) && !snapshot.entities.isEmpty()
                && snapshot.entities.get(0).id == self;
    }

    static String roster(Wire.Snapshot snapshot, int self) {
        boolean playing = playing(snapshot);
        StringBuilder text = new StringBuilder();
        if (playing) {
            for (Wire.Member member : snapshot.members) {
                if (text.length() > 0) text.append("\n\n");
                text.append(display(member.name, 24));
                if (member.id == self) text.append(" (you)");
                text.append(" — Lv ").append(member.level).append(" • ").append(member.hp).append('/').append(member.maxHp)
                        .append(" HP • Floor ").append(member.depth).append("\n").append(NativePartyOverlay.decision(member));
                for (Wire.Effect effect : member.effects) text.append("\n  ").append(display(effect.name, 40));
            }
            return text.toString();
        }
        for (Wire.Entity entity : snapshot.entities) {
            if (entity.kind != Wire.Kind.PLAYER) continue;
            boolean leader = text.length() == 0;
            if (text.length() != 0) text.append('\n');
            text.append(display(entity.name, 16));
            if (entity.id == self) text.append(" (you)");
            if (leader) text.append(" — leader");
        }
        return text.length() == 0 ? "No players." : text.toString();
    }


    static String currentInviteCode() {
        return session != null && session.server != null ? session.inviteCode : "";
    }

    static boolean returnToLobby(RoomClient client) {
        if (session == null || session.closed || session.client != client) return false;
        ShatteredPixelDungeon.switchNoFade(RoomScene.class);
        return true;
    }

    private void shareInvite() {
        RoomClient client = state.client;
        if (client == null || !client.joined()) return;
        String code = currentInviteCode();
        String identity = state.server == null ? null : state.server.publicIdentity();
        if (identity != null) {
            if (code.isEmpty()) {
                shareP2p(identity);
            } else {
                show(new Options(t("share"), t("share_code_hint"), choice -> {
                    if (choice == 0) Gdx.app.getClipboard().setContents(code);
                    if (choice == 1) shareP2p(identity);
                }, t("copy_code"), t("p2p_invite"), t("close")));
            }
            return;
        }
        if (state.server != null && code.isEmpty()) {
            show(new Options(t("share"), t(state.lan || state.publishing ? "share_no_address" : "share_local"),
                    index -> { }, t("close")));
            return;
        }
        boolean isCode = !code.isEmpty();
        String value = isCode ? code : client.endpoint().toASCIIString();
        show(new Options(t(isCode ? "invite_code" : "address"), value + "\n\n"
                + t(isCode ? "share_code_hint" : "share_address_hint"), index -> {
            if (index == 0) Gdx.app.getClipboard().setContents(value);
        }, t(isCode ? "copy_code" : "copy_address"), t("close")));
    }

    private void shareP2p(String identity) {
        String value = "p2p://" + identity;
        show(new Options(t("p2p_invite"), value + "\n\n" + t("p2p_invite_hint"), index -> {
            if (index == 0) Gdx.app.getClipboard().setContents(value);
        }, t("copy_address"), t("close")));
    }

    private void openChat() {
        RoomClient client = state.client;
        if (client != null && client.joined()) show(new RoomLobbyChat(client, this::show));
    }

    @Override public void update() {
        if (!state.closed) {
            state.tick();
            RoomClient client = state.client;
            if (client != null && client.joined() && !client.inLobby() && client.mirror() != null
                    && !Game.switchingScene()) {
                new NativeRoom(client, state::tick, state.hostControls()).enter(client.mirror());
                return;
            }
            refresh();
        }
        super.update();
    }

    private void refresh() {
        RoomClient client = state.client;
        boolean inRoom = client != null;
        if (view == null || showingLobby != inRoom || (!inRoom && showingCreateTab != state.createTab)) {
            rebuildView(inRoom);
        }
        if (inRoom) refreshLobby(client);
        else refreshSetup();
    }

    private void refreshSetup() {
        boolean enabled = !state.binding;
        name.text(state.name);
        if (!setupRefreshed || shownHero != state.hero) {
            hero.text(classTitle(state.hero));
            shownHero = state.hero;
        }
        name.enabled(enabled);
        hero.enabled(enabled);
        if (joinTab != null) {
            joinTab.enabled(enabled);
            createTab.enabled(enabled);
        }
        if (endpoint != null) {
            endpoint.text(state.endpoint.isEmpty() ? t("address") : state.endpoint);
            endpoint.enabled(enabled);
            paste.enabled(enabled);
            join.enabled(enabled);
            browse.enabled(enabled);
        }
        if (host != null) {
            int options = (state.network.listed ? 16 : 0) | (state.lan ? 1 : 0)
                    | (state.websocket ? 2 : 0) | (state.mode == Wire.Mode.SPLIT ? 4 : 0)
                    | (state.combatMode == DungeonWorld.CombatMode.SYNC ? 8 : 0);
            if (!setupRefreshed || options != shownHostOptions) {
                scope.text(t(state.network.listed ? "public_listed" : state.lan ? "lan" : "local_only"));
                transport.text(state.websocket ? "WebSocket" : "TCP");
                mode.text(t(state.mode == Wire.Mode.SPLIT ? "split" : "group"));
                combatMode.text(t(state.combatMode == DungeonWorld.CombatMode.SYNC ? "combat_sync" : "combat_flow"));
                shownHostOptions = options;
            }
            scope.enabled(enabled);
            transport.enabled(enabled);
            mode.enabled(enabled);
            combatMode.enabled(enabled);
            host.enabled(enabled);
            advanced.enabled(enabled);
            if (loadSave != null) loadSave.enabled(enabled);
        }
        if (!setupRefreshed || shownFeedback != state.infoArgs) {
            shownFeedback = state.infoArgs;
            String message = state.info == null ? t("setup_ready") : t(state.info, state.infoArgs);
            setupStatus.hardlight(state.info == null || "address_pasted".equals(state.info) ? COOL : WARM);
            fit(setupStatus, message, setupWidth - 13);
        }
        setupRefreshed = true;
    }

    private void refreshLobby(RoomClient client) {
        Wire.Snapshot snapshot = client.snapshot();
        int self = client.playerId();
        boolean ready = client.joined();
        boolean rosterChanged = snapshot != shown || self != shownId;
        if (rosterChanged) {
            List<Wire.Member> members = snapshot == null ? java.util.Collections.emptyList() : snapshot.members;
            for (int i = 0; i < slots.length; i++) {
                Wire.Member member = i < members.size() ? members.get(i) : null;
                slots[i].update(member, member != null && canStart(snapshot, member.id), member != null && member.id == self);
            }
            shown = snapshot;
            shownId = self;
        }
        start.enabled(client.inLobby() && client.leader());
        invite.enabled(ready);
        chat.enabled(ready);

        if (state.publishing && state.server != null) {
            ServerPublisher.State publication = state.server.publicStatus();
            boolean masked = state.server.publicBtSkipped();
            String publicationKey = masked && publication == ServerPublisher.State.FRP
                    ? "public_frp_mask" : "public_" + publication.name().toLowerCase(Locale.ROOT);
            if (!publicationKey.equals(lastPublicStatus)) {
                lastPublicStatus = publicationKey;
                fit(publicStatus, t(publicationKey), lobbyWidth - 10);
                String hint = Gdx.app.getType() == Application.ApplicationType.Android ? "public_foreground"
                        : masked ? "public_bt_skipped" : "";
                fit(publicHint, hint.isEmpty() ? "" : t(hint), lobbyWidth - 10);
            }
        }
        String failure = state.server == null ? null : state.server.failure();
        String currentStatus = failure != null ? failure : client.status();
        if (!Objects.equals(lastStatus, currentStatus)) {
            lastStatus = currentStatus;
            status.hardlight(ready && failure == null ? GOLD : WARM);
            fit(status, localizedStatus(currentStatus), width - 50);
            if (snapshot == null) fit(modeLabel, state.server != null ? modeText(state.mode) : "—", 29);
        }
        Wire.ModMismatch mismatch = client.modMismatch();
        if (mismatch != null && mismatch != shownMismatch) showMismatch(mismatch);
        shownMismatch = mismatch;
        List<Wire.VacantSeat> offer = client.seatOffer();
        if (offer != shownSeatOffer) {
            if (seatOfferWindow != null && seatOfferWindow.parent != null) seatOfferWindow.hide();
            seatOfferWindow = null;
            shownSeatOffer = offer;
            if (offer != null && !offer.isEmpty()) show(seatOfferWindow = new SeatPicker(client, offer));
        }
        int packs = client.sharedLuaCount();
        long ms = client.pingMillis();
        if (rosterChanged || ms != shownPing || packs != shownPacks) {
            int players = snapshot == null ? 0 : snapshot.entities.size();
            if (snapshot != null) fit(modeLabel, modeText(snapshot.mode), 29);
            fit(stats, t("lobby_stats", players, Wire.MAX_PLAYERS, packs, ms < 0 ? "—" : t("latency", ms)), width - 13);
            shownPacks = packs;
            shownPing = ms;
        }

        refreshPreview -= Game.elapsed;
        if (refreshPreview > 0f) return;
        refreshPreview = 0.25f;
        List<Wire.Message> messages = client.messages();
        int count = messages.size();
        Wire.Message message = count == 0 ? null : messages.get(count - 1);
        Wire.Message second = count < 2 ? null : messages.get(count - 2);
        if (message != lastMessage) {
            lastMessage = message;
            fit(latest, message == null ? t("no_messages") : RoomLobbyChat.messageLine(message), width - 13);
        }
        if (previous != null && second != secondMessage) {
            secondMessage = second;
            fit(previous, second == null ? "" : RoomLobbyChat.messageLine(second), width - 13);
        }
    }

    private final class SeatPicker extends Modal {
        private final RoomClient target;
        private boolean picked;

        SeatPicker(RoomClient client, List<Wire.VacantSeat> seats) {
            target = client;
            int w = Math.min(200, Math.max(modalWidth(), 156));
            RenderedTextBlock heading = line(this, t("choose_vacant_title"), 9, GOLD, 0, 1, w);
            float y = heading.bottom() + 3;
            RenderedTextBlock hint = label(this, 6, MUTED, 0, y);
            hint.text(t("choose_vacant_hint"), w);
            y = hint.bottom() + 4;

            Component list = new Component();
            int rowH = 26;
            float ry = 0;
            for (Wire.VacantSeat seat : seats) {
                String floor = seat.branch == 0
                        ? HudText.text("location", seat.depth)
                        : HudText.text("branch_location", seat.depth, seat.branch);
                String statusText = seat.alive
                        ? HudText.text("hp", seat.hp, seat.maxHp) + " · " + floor
                        : HudText.text("down") + " · " + floor;
                String titleLine = display(seat.name, 16) + " — " + classTitle(seat.heroClass) + " Lv." + seat.level;
                StyledButton option = new StyledButton(Chrome.Type.GREY_BUTTON_TR, titleLine + "\n" + statusText, 6) {
                    @Override protected void onClick() {
                        picked = true;
                        hide();
                        if (!state.closed && state.client == target) target.claimSeat(seat.id);
                    }
                };
                option.multiline = true;
                option.icon(avatar(seat.heroClass, seat.armorTier));
                option.textColor(NativePartyOverlay.color(seat.color));
                option.setRect(0, ry, w, rowH);
                list.add(option);
                ry += rowH + 2;
            }
            int listH = (int) Math.ceil(ry - 2);
            int maxListH = Math.max(rowH, modalHeight() - (int) y - BUTTON - 6);
            if (listH > maxListH) {
                list.setSize(w, listH);
                ScrollPane scroll = new ScrollPane(list);
                add(scroll);
                scroll.setRect(0, y, w, maxListH);
                y += maxListH + 3;
            } else {
                list.setPos(0, y);
                add(list);
                y += listH + 3;
            }
            button(this, t("cancel"), null, null, this::cancelPick, 0, y, w, BUTTON);
            resize(w, (int) Math.ceil(y + BUTTON));
        }

        private void cancelPick() {
            picked = true;
            hide();
            if (!state.closed && state.client == target) {
                if (state.server == null) state.disconnectClient();
                else leaveRoom();
            }
        }

        @Override public void onBackPressed() {
            if (!picked) cancelPick();
            else super.onBackPressed();
        }
    }

    private void showMismatch(Wire.ModMismatch mismatch) {
        int w = Math.min(220, width - 8), h = Math.min(150, height - 12);
        int chars = Math.max(1, (w - 10) / 6);
        StringBuilder body = new StringBuilder();
        appendMismatch(body, "mods_missing", mismatch.missing, chars);
        appendMismatch(body, "mods_extra", mismatch.extra, chars);
        appendMismatch(body, "mods_changed", mismatch.changed, chars);
        Window window = new Window();
        RenderedTextBlock title = renderTextBlock(t("incompatible_mods"), 7);
        title.maxWidth(w);
        title.hardlight(GOLD);
        window.add(title);
        int y = (int) Math.ceil(title.bottom()) + 4;
        Component content = new Component();
        RenderedTextBlock details = label(content, 6, INK, 0, 0);
        details.text(body.toString(), w - 4);
        content.setSize(w, (int) Math.ceil(details.bottom()) + 2);
        ScrollPane pane = new ScrollPane(content);
        window.add(pane);
        pane.setRect(0, y, w, Math.max(1, Math.min(h - y, (int) content.height())));
        window.resize(w, (int) pane.bottom());
        show(window);
    }

    private static void appendMismatch(StringBuilder body, String label, List<String> ids, int chars) {
        if (ids.isEmpty()) return;
        if (body.length() > 0) body.append("\n\n");
        body.append(t(label));
        for (String id : ids) {
            for (int from = 0; from < id.length(); from += chars) {
                body.append('\n');
                if (from != 0) body.append("  ");
                body.append(id, from, Math.min(id.length(), from + chars));
            }
        }
    }

    private static String modeText(Wire.Mode mode) {
        return t(mode == Wire.Mode.SPLIT ? "split" : "group");
    }

    /** Keep arbitrary server diagnostics intact; translate the status vocabulary used on the wire. */
    static String localizedStatus(String status) {
        String reconnect = "; reconnecting";
        if (status.endsWith(reconnect)) {
            return t("reconnecting", localizedStatus(status.substring(0, status.length() - reconnect.length())));
        }
        switch (status) {
            case "Connecting": return t("connecting");
            case "Gathering network…": return t("p2p_gathering");
            case "Signaling host…": return t("p2p_signaling");
            case "Punching NAT…": return t("p2p_punching");
            case "Connected via IPv6": return t("p2p_connected_ipv6");
            case "Connected via P2P": return t("p2p_connected");
            case "NAT traversal failed (strict NAT)": return t("p2p_strict");
            case "Lobby": return t("lobby");
            case "Playing": return t("preparing");
            case "Defeated": return HudText.text("defeat_title");
            case "Disconnected": return t("disconnected");
            case "Cannot reach the room": return t("unreachable");
            case "Room connection timed out": return t("timeout");
            case "The reconnect window has expired": return t("reconnect_expired");
            case "Validating room presentation assets": return t("validating");
            case "Invalid room protocol or unsupported presentation pack": return t("incompatible_pack");
            case "Expected tcp://host:port or ws://host:port/spd": return t("invalid_address");
            case "Invalid local room command": return t("invalid_command");
            case "Invalid room message": return t("invalid_room_message");
            case "Incompatible multiplayer protocol or SPD version": return t("incompatible_version");
            case "Required Lua mods do not match": return t("incompatible_mods");
            case "Choose a valid player name and class": return t("invalid_player");
            case "Invalid player name or class (custom heroes require the same archetype on the server)":
                return t("incompatible_hero");
            case "The room is full": return t("room_full");
            case "This expedition has already started": return t("already_started");
            case "Choose a vacant hero": return t("choose_vacant_title");
            case "Taking over hero": return t("taking_over_hero");
            case "That hero is no longer available": return t("seat_unavailable");
            case "The expedition has ended; join the lobby again": return t("expedition_ended");
            case "Required Lua mods do not match this save": return t("save_mod_mismatch");
            case "The room stopped due to a game error": return t("server_error");
            case "Room closed": return t("room_closed");
            default: return RoomMessages.notice(status);
        }
    }

    @Override protected void onBackPressed() { leaveRoom(); }

    private void leaveRoom() {
        if (state.closed) return;
        closeSession();
        ShatteredPixelDungeon.switchNoFade(TitleScene.class);
    }

    @Override public void destroy() {
        state.closeBrowser();
        KeyEvent.removeKeyListener(escape);
        super.destroy();
    }

    private void input(String title, String body, String initial, int maximum, String accept, Consumer<String> action) {
        show(new RoomUi.Input(title, body, initial, maximum, accept, value -> {
            if (!state.closed) action.accept(value);
        }));
    }

    private void show(Window window) { addToFront(window); }


    static String display(String value, int limit) {
        if (value == null) return "";
        int count = value.codePointCount(0, value.length());
        if (count > limit) value = value.substring(0, value.offsetByCodePoints(0, limit - 1)) + "…";
        return value.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
    }

    private static void closeSession() {
        if (session == null) return;
        Session old = session;
        session = null;
        old.close();
    }

    static final class Session implements LifecycleListener {
        private final Application app;
        private RoomServer server;
        private RoomClient client;
        private boolean closed, binding;
        private final RoomPrefs.Network network = new RoomPrefs.Network();
        private PublicRoomBrowser browser;
        private boolean publishing;
        private String name, endpoint = "127.0.0.1:" + PORT, info, hostAddress = "";
        private Object[] infoArgs;
        private String inviteCode = "";
        private boolean lan, websocket, createTab;
        private Wire.Mode mode = Wire.Mode.GROUP;
        private DungeonWorld.CombatMode combatMode = DungeonWorld.CombatMode.FLOW;
        private int hero;

        Session(Application app) {
            this.app = app;
            name = RoomPrefs.loadOrCreateName(t("default_player"));
            hero = RoomPrefs.loadHero();
            if (network.split) mode = Wire.Mode.SPLIT;
            app.addLifecycleListener(this);
        }

        NativeRoom.HostControls hostControls() {
            if (server == null) return null;
            return new NativeRoom.HostControls() {
                @Override public boolean canSave() { return !closed && server != null && server.canSave(); }
                @Override public String activeSaveId() { return server == null ? null : server.activeSaveId(); }
                @Override public String activeSaveName() { return server == null ? null : server.activeSaveName(); }
                @Override public String defaultSaveName() { return server == null ? "" : server.defaultSaveName(); }
                @Override public String saveGame(String saveId, String saveName) {
                    if (closed || server == null) return "Room closed";
                    try {
                        server.saveGame(saveId, saveName);
                        return null;
                    } catch (IOException | RuntimeException e) {
                        return Objects.toString(e.getMessage(), e.getClass().getSimpleName());
                    }
                }
            };
        }

        private void feedback(String key, Object... args) {
            info = key;
            infoArgs = args;
        }

        void connect(URI address) {
            connect(address, null, null, false);
        }

        void connect(URI address, DiscoveryCache cache, DiscoveryOptions options, boolean publicAddress) {
            if (closed || binding || client != null) return;
            closeBrowser();
            try {
                Authority.prepareLobby();
                if ("p2p".equalsIgnoreCase(address.getScheme()) && cache == null) {
                    cache = DiscoveryCache.game();
                    options = network.discovery();
                }
                client = new RoomClient(address, Game.version, name, hero, server, cache, options, publicAddress);
            } catch (RuntimeException e) {
                feedback("connect_failed", localizedStatus(Objects.toString(e.getMessage(), e.getClass().getSimpleName())));
                if (server != null) { server.close(); server = null; }
            }
        }

        void tick() {
            if (FrameTrace.sampling()) {
                FrameTrace.set(FrameTrace.Value.ROOM_MODE, client == null ? 0 : client.local() ? 1 : 2);
            }
            tick(-1);
        }

        void tick(int localPresentedRevision) {
            tick(client, server, localPresentedRevision);
        }

        static void tick(RoomClient client, RoomServer server) {
            tick(client, server, -1);
        }

        static void tick(RoomClient client, RoomServer server, int localPresentedRevision) {
            if (server != null) {
                if (client != null) tickClient(client); // Admit HELLO/ACKs before the authority drains its inbox.
                long start = FrameTrace.begin();
                try {
                    server.tick(localPresentedRevision);
                } finally {
                    FrameTrace.end(FrameTrace.Phase.HOST_TICK, start);
                }
            }
            if (client != null) tickClient(client); // Install this tick's authoritative response, including deltas.
        }

        private static void tickClient(RoomClient client) {
            long start = FrameTrace.begin();
            try {
                client.tick();
            } finally {
                FrameTrace.end(FrameTrace.Phase.CLIENT_TICK, start);
            }
        }

        void host() {
            hostInternal(null);
        }

        void hostFromSave(MultiplayerSave.Summary saveSummary) {
            hostInternal(saveSummary);
        }

        private void hostInternal(MultiplayerSave.Summary saveSummary) {
            if (closed || binding || client != null) return;
            final PublicRoomOptions publication;
            final DiscoveryCache cache;
            try {
                publication = network.listed ? network.publication(name) : null;
                cache = publication == null ? null : DiscoveryCache.game();
            } catch (RuntimeException e) {
                feedback("network_invalid");
                return;
            }
            binding = true;
            final int listenPort = network.localPort == 0 ? PORT : network.localPort;
            feedback(saveSummary == null ? "opening_port" : "loading_save",
                    saveSummary == null ? listenPort : display(saveSummary.name, 20));
            final boolean useWs = websocket, useLan = lan || publication != null;
            final Wire.Mode floorMode = saveSummary == null ? mode : saveSummary.mode;
            final DungeonWorld.CombatMode rhythm = saveSummary == null ? combatMode : saveSummary.combatMode;
            final String version = Game.version;
            Thread worker = new Thread(() -> {
                String lanAddress = useLan ? firstLanAddress() : null;
                try {
                    MultiplayerSave.Loaded loaded = saveSummary == null ? null : MultiplayerSave.load(saveSummary.id);
                    RoomServer bound = RoomServer.listen(
                            useLan ? new InetSocketAddress(listenPort) : new InetSocketAddress("127.0.0.1", listenPort),
                            useWs, version, floorMode, rhythm);
                    app.postRunnable(() -> finishHost(bound, useWs, useLan, lanAddress, loaded, cache, publication));
                } catch (IOException | RuntimeException e) {
                    app.postRunnable(() -> {
                        if (closed) return;
                        binding = false;
                        feedback(saveSummary == null ? "host_failed" : "load_save_failed",
                                localizedStatus(Objects.toString(e.getMessage(), e.getClass().getSimpleName())));
                    });
                }
            }, "SPD multiplayer bind");
            worker.setDaemon(true);
            worker.start();
        }

        private void finishHost(RoomServer bound, boolean useWs, boolean useLan, String lanAddress,
                                MultiplayerSave.Loaded loaded, DiscoveryCache cache, PublicRoomOptions publication) {
            if (closed) { bound.close(); return; }
            binding = false;
            if (loaded != null) {
                try {
                    Authority.prepareLobby();
                    bound.restoreFromSave(loaded);
                } catch (IOException | RuntimeException e) {
                    bound.close();
                    feedback("load_save_failed", localizedStatus(Objects.toString(e.getMessage(), e.getClass().getSimpleName())));
                    return;
                }
            }
            server = bound;
            String protocol = useWs ? "ws://" : "tcp://";
            String suffix = useWs ? "/spd" : "";
            int port = bound.address().getPort();
            hostAddress = protocol + (useLan ? (lanAddress == null ? "<LAN-IP>" : lanAddress) : "127.0.0.1")
                    + ":" + port + suffix;
            inviteCode = lanAddress == null ? "" : RoomAddress.invite(URI.create(hostAddress));
            connect(URI.create(protocol + "127.0.0.1:" + port + suffix));
            publishing = server == bound && client != null && publication != null;
            if (publishing) bound.publish(cache, publication, useWs);
        }

        private static String firstLanAddress() {
            try {
                Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
                if (interfaces == null) return null;
                while (interfaces.hasMoreElements()) {
                    NetworkInterface iface = interfaces.nextElement();
                    if (!iface.isUp() || iface.isLoopback()) continue;
                    Enumeration<InetAddress> addresses = iface.getInetAddresses();
                    while (addresses.hasMoreElements()) {
                        InetAddress addr = addresses.nextElement();
                        if (addr instanceof Inet4Address && addr.isSiteLocalAddress()) return addr.getHostAddress();
                    }
                }
            } catch (SocketException | SecurityException ignored) {
                // The wildcard bind still works when the platform cannot enumerate interfaces.
            }
            return null;
        }

        void disconnectClient() {
            if (server != null || client == null) return;
            client.close();
            client = null;
        }

        private void close() {
            if (closed) return;
            closed = true;
            closeBrowser();
            app.removeLifecycleListener(this);
            try {
                if (client != null) client.close();
            } finally {
                client = null;
                if (server != null) server.close();
                server = null;
            }
        }

        void closeBrowser() {
            if (browser != null) browser.hide();
        }

        @Override public void pause() { closeBrowser(); }
        @Override public void resume() { }
        @Override public void dispose() { if (session == this) closeSession(); }
    }
}
