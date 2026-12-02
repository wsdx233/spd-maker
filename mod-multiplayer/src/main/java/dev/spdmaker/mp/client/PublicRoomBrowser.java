package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.watabou.noosa.Game;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.ui.Component;
import dev.spdmaker.mp.RoomRules;
import dev.spdmaker.mp.discovery.DiscoveryCache;
import dev.spdmaker.mp.discovery.DiscoveryManager;
import dev.spdmaker.mp.discovery.DiscoveryOptions;
import dev.spdmaker.mp.discovery.ServerListing;
import dev.spdmaker.mp.protocol.Wire;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static dev.spdmaker.mp.client.RoomUi.*;

/** Render-thread view of progressively discovered public rooms. */
final class PublicRoomBrowser extends RoomUi.Modal {
    private static final int ROW = 63;
    private final int w = modalWidth(), h = Math.max(76, Math.min(228, modalHeight()));
    private final ScrollContent rows = new ScrollContent();
    private final ScrollPane pane;
    private final RenderedTextBlock hint;
    private final DiscoveryManager manager;
    private final Consumer<ServerListing> join;
    private final Runnable onDestroy;

    private List<ServerListing> rendered = Collections.emptyList();
    private List<ServerListing> pending;
    private boolean closed;

    PublicRoomBrowser(DiscoveryCache cache, DiscoveryOptions options, Consumer<ServerListing> join,
                      Runnable settings, Runnable onDestroy) {
        this.join = join;
        this.onDestroy = onDestroy;
        manager = new DiscoveryManager(cache, options);
        int half = (w - 2) / 2;
        line(this, t("server_list"), 9, GOLD, 0, 1, w);
        hint = line(this, t("discovery_searching"), 6, MUTED, 0, 13, w);
        button(this, t("discovery_refresh"), null, null, () -> {
            fit(hint, t(manager.refresh() ? "discovery_searching" : "discovery_cooldown"), w);
        }, 0, 23, half, BUTTON);
        button(this, t("network_settings"), null, null, () -> { hide(); settings.run(); },
                half + 2, 23, w - half - 2, BUTTON);
        button(this, t("discovery_unblock"), null, null, () -> {
            manager.clearBlocked();
            fit(hint, t("discovery_unblocked"), w);
        }, 0, h - BUTTON, half, BUTTON);
        button(this, t("close"), null, null, this::hide, half + 2, h - BUTTON, w - half - 2, BUTTON);
        rows.setSize(w, 1);
        pane = scrollPane(rows);
        add(pane);
        resize(w, h);
        pane.setRect(0, 42, w, h - 61);
    }

    void start() {
        try {
            manager.startDiscovery(this::receive);
        } catch (RuntimeException e) {
            hide();
            throw e;
        }
    }

    private synchronized void receive(List<ServerListing> snapshot) {
        if (!closed) pending = snapshot; // newest immutable snapshot wins
    }

    private synchronized List<ServerListing> drain() {
        List<ServerListing> snapshot = pending;
        pending = null;
        return snapshot;
    }

    @Override public void update() {
        List<ServerListing> snapshot = drain();
        if (snapshot != null && !snapshot.equals(rendered)) rebuild(snapshot);
        super.update();
    }

    private void rebuild(List<ServerListing> snapshot) {
        float scroll = rows.camera.scroll.y;
        int index = (int) (scroll / ROW);
        if (scroll > 0 && index < rendered.size()) {
            String anchor = rendered.get(index).id;
            for (int i = 0; i < snapshot.size(); i++) {
                if (anchor.equals(snapshot.get(i).id)) {
                    scroll += (i - index) * ROW;
                    break;
                }
            }
        }
        rendered = snapshot;
        rows.clearItems();
        int y = 0;
        for (ServerListing room : snapshot) {
            String route = t("route_" + room.natHint.name().toLowerCase(Locale.ROOT));
            if (room.p2pHint != null && room.p2pHint != room.natHint) {
                route += " / " + t("route_" + room.p2pHint.name().toLowerCase(Locale.ROOT));
            }
            boolean unknown = room.protocolVersion <= 0 || room.gameVersion == null || room.gameVersion.isEmpty();
            boolean compatible = room.protocolVersion == Wire.VERSION
                    && RoomRules.gameVersion(Game.version).equals(room.gameVersion);
            String version = t(unknown ? "discovery_version_unknown" : compatible ? "discovery_compatible" : "discovery_incompatible");
            int roomWidth = w - 4;
            line(rows, room.name.isEmpty() ? room.endpoint().toASCIIString() : room.name, 8, GOLD, 1, y + 1, roomWidth);
            String population = unknown ? "—" : room.playerCount + "/" + room.maxPlayers;
            String mode = unknown ? "—" : t(room.mode == Wire.Mode.SPLIT ? "split" : "group");
            line(rows, t("discovery_room_meta", population, mode, route), 6, INK, 1, y + 11, roomWidth);
            String ping = room.pingMs < 0 ? "—" : t("latency", room.pingMs);
            String mods = unknown ? t("discovery_unknown_mods") : t("discovery_mod_count", room.requiredModCount);
            String verify = room.transport == ServerListing.Transport.P2P_KCP
                    && room.verifyState == ServerListing.VerifyState.UNVERIFIED
                    ? "verify_signed" : "verify_" + room.verifyState.name().toLowerCase(Locale.ROOT);
            line(rows, t("discovery_room_stats", ping, mods, t(verify)),
                    6, MUTED, 1, y + 20, roomWidth);
            if (!unknown) line(rows, t("discovery_version", room.gameVersion, room.protocolVersion),
                    6, compatible ? MUTED : WARM, 1, y + 29, roomWidth);
            button(rows, version, null, null, () -> { hide(); join.accept(room); },
                    0, y + 39, roomWidth * 2 / 3, BUTTON);
            int blockX = roomWidth * 2 / 3 + 2;
            button(rows, t("discovery_block"), null, null, () -> manager.block(room),
                    blockX, y + 39, roomWidth - blockX, BUTTON);
            y += ROW;
        }
        rows.setSize(w, Math.max(1, y));
        rows.deactivateHotAreas();
        pane.setRect(0, 42, w, h - 61);
        pane.scrollTo(0, scroll);
    }

    void stopDiscovery() {
        synchronized (this) {
            if (closed) return;
            closed = true;
            pending = null;
        }
        manager.close();
    }

    @Override public void destroy() {
        stopDiscovery();
        onDestroy.run();
        super.destroy();
    }
}
