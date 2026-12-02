package dev.spdmaker.mp.server;

import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.lua.LuaMods;
import dev.spdmaker.lua.LuaRoomPacks;
import dev.spdmaker.mp.RoomRules;
import dev.spdmaker.mp.discovery.DiscoveryCache;
import dev.spdmaker.mp.discovery.PublicRoomOptions;
import dev.spdmaker.mp.discovery.ServerPublisher;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.NettyTransport;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/** Single-owner room; Netty callbacks answer status probes or enqueue bounded game messages. */
public final class RoomServer implements AutoCloseable, NettyTransport.Listener {
    private static final int MAX_INBOUND = 1024; // Only clients send to this listener.
    private static final int MAX_FORMAL_CONNECTIONS = 16;
    private static final long DECISION_TIME = TimeUnit.MILLISECONDS.toNanos(Wire.DECISION_MILLIS);
    private static final long WAIT_ME_TIME = TimeUnit.MILLISECONDS.toNanos(Wire.WAIT_ME_MILLIS);
    private static final long CHAT_COOLDOWN = TimeUnit.MILLISECONDS.toNanos(450);
    private static final long PING_COOLDOWN = TimeUnit.MILLISECONDS.toNanos(100);
    private static final long MARK_COOLDOWN = TimeUnit.MILLISECONDS.toNanos(700);
    private static final long ERROR_LINGER = TimeUnit.SECONDS.toNanos(1);
    // Soft limit: finish an indivisible actor, transition or seat projection before yielding.
    private static final long HOST_SLICE = TimeUnit.MILLISECONDS.toNanos(5);
    private static final long WALK_COALESCE_WINDOW = TimeUnit.MILLISECONDS.toNanos(35);

    private final String version;
    private final Long fixedSeed;
    private final Wire.Mode mode;
    private final DungeonWorld.CombatMode combatMode;
    private final LuaMods.RoomShare share;
    private final Map<String, String> requiredMods;
    private final List<Pack> packs = new ArrayList<>();
    private final ArrayBlockingQueue<Inbound> inbox = new ArrayBlockingQueue<>(128);
    // Only peers that start a game handshake are routed to the authority inbox.
    private final Set<NettyTransport.Peer> directPeers = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final RemoteOutbox outbox = new RemoteOutbox();
    private final Map<NettyTransport.Peer, Connection> peers = new LinkedHashMap<>();
    private final Map<Integer, Player> players = new LinkedHashMap<>();
    private final Map<LevelWorldContext, Window> windows = new LinkedHashMap<>();
    private final WindowPass windowPass = new WindowPass();
    private PublicationPass publicationPass;
    private boolean publishPending;
    private NettyTransport.Endpoint endpoint;
    private NettyTransport.Endpoint p2pEndpoint;
    private ServerPublisher publisher;
    private LocalConnection local;
    private DungeonWorld world;
    private Thread owner;
    private int nextId = 1;
    private int revision;
    // Presentation revisions include votes and countdowns; native state does not.
    private long worldVersion;
    private int nextRound;
    private int run;
    private long lastRunSeed;
    private boolean defeated;
    private Wire.RoomState roomState;
    private long nextSnapshot;
    private boolean tickingSnapshot;
    private boolean dirty;
    private int hostSeatId;
    private String activeSaveId;
    private String activeSaveName;
    private volatile boolean closed;
    private volatile Wire.StatusReply status;
    private String failure;

    private RoomServer(String version, Long fixedSeed, Wire.Mode mode, DungeonWorld.CombatMode combatMode,
                       LuaMods.RoomShare share) throws IOException {
        this.version = version;
        this.fixedSeed = fixedSeed;
        this.mode = java.util.Objects.requireNonNull(mode);
        this.combatMode = java.util.Objects.requireNonNull(combatMode);
        this.share = share;
        requiredMods = share.requiredMods();
        Wire.validateRequiredMods(requiredMods);
        for (LuaRoomPacks.Archive archive : share.archives()) packs.add(new Pack(archive));
        status = new Wire.StatusReply(0, Wire.VERSION, version, "SPD Room", mode,
                combatMode == DungeonWorld.CombatMode.SYNC ? 0 : 1, Wire.Phase.LOBBY,
                0, Wire.MAX_PLAYERS, requiredMods.size(), false);
    }

    public static RoomServer listen(InetSocketAddress bind, boolean webSocket, String gameVersion,
                                    Wire.Mode mode) throws IOException {
        return listenConfigured(bind, webSocket, gameVersion, null, mode, DungeonWorld.CombatMode.SYNC);
    }

    public static RoomServer listen(InetSocketAddress bind, boolean webSocket, String gameVersion,
                                    Wire.Mode mode, DungeonWorld.CombatMode combatMode) throws IOException {
        return listenConfigured(bind, webSocket, gameVersion, null, mode, combatMode);
    }

    /** Explicitly keep a seed across expeditions for a pinned server or reproducible test. */
    public static RoomServer listen(InetSocketAddress bind, boolean webSocket, String gameVersion, long seed,
                                    Wire.Mode mode) throws IOException {
        return listenConfigured(bind, webSocket, gameVersion, seed, mode, DungeonWorld.CombatMode.SYNC);
    }

    public static RoomServer listen(InetSocketAddress bind, boolean webSocket, String gameVersion, long seed,
                                    Wire.Mode mode, DungeonWorld.CombatMode combatMode) throws IOException {
        return listenConfigured(bind, webSocket, gameVersion, seed, mode, combatMode);
    }

    private static RoomServer listenConfigured(InetSocketAddress bind, boolean webSocket, String gameVersion,
                                               Long fixedSeed, Wire.Mode mode, DungeonWorld.CombatMode combatMode) throws IOException {
        String version = RoomRules.gameVersion(gameVersion);
        if (version.isEmpty()) throw new IOException("A game version is required");
        LuaMods.RoomShare share = LuaMods.shareForRoom();
        try {
            RoomServer room = new RoomServer(version, fixedSeed, mode, combatMode, share);
            room.endpoint = NettyTransport.listen(bind, webSocket, Wire.MAX_FRAME, room);
            return room;
        } catch (IOException | RuntimeException e) {
            share.close();
            throw e;
        }
    }

    public InetSocketAddress address() { return endpoint.address(); }
    public String failure() { return failure; }
    public boolean closed() { return closed; }
    public boolean canSave() { return !closed && world != null && !defeated; }
    public String activeSaveId() { return activeSaveId; }
    public String activeSaveName() { return activeSaveName; }

    /** The UDP endpoint accepts the same room listener and shares the formal connection/seat limits. */
    public void attachP2pEndpoint(NettyTransport.Endpoint udp) {
        checkOwner();
        if (closed || p2pEndpoint != null) throw new IllegalStateException("UDP endpoint unavailable");
        p2pEndpoint = java.util.Objects.requireNonNull(udp);
        configureStatus(status.roomName, true);
    }

    public void publish(DiscoveryCache cache, PublicRoomOptions options, boolean websocket) {
        checkOwner();
        if (closed || publisher != null) throw new IllegalStateException("Room publication unavailable");
        String roomName = options.name.isEmpty() ? status.roomName : options.name;
        configureStatus(roomName, p2pEndpoint != null);
        publisher = new ServerPublisher(cache, options, websocket, address(), this, this::statusSnapshot,
                available -> configureStatus(roomName, available));
    }

    public ServerPublisher.State publicStatus() {
        return publisher == null ? ServerPublisher.State.PRIVATE : publisher.state();
    }

    public String publicIdentity() { return publisher == null ? null : publisher.identity(); }

    public boolean publicBtSkipped() { return publisher != null && publisher.btSkipped(); }

    /** Immutable metadata, safe to read from a network or publisher thread. */
    public Wire.StatusReply statusSnapshot() { return status; }

    public synchronized void configureStatus(String roomName, boolean p2pAvailable) {
        Wire.StatusReply current = status;
        status = new Wire.StatusReply(0, Wire.VERSION, current.gameVersion, roomName, current.mode,
                current.combatMode, current.phase, current.playerCount, current.maxPlayers,
                current.requiredModCount, p2pAvailable);
    }

    private synchronized void refreshStatus() {
        int count = 0;
        for (Player player : players.values()) if (online(player)) count++;
        Wire.Phase phase = roomPhase();
        Wire.StatusReply current = status;
        if (current.playerCount == count && current.phase == phase) return;
        status = new Wire.StatusReply(0, Wire.VERSION, current.gameVersion, current.roomName, current.mode,
                current.combatMode, phase, count, current.maxPlayers, current.requiredModCount, current.p2pAvailable);
    }

    private Wire.Phase roomPhase() {
        return world == null ? Wire.Phase.LOBBY : defeated ? Wire.Phase.DEFEATED : Wire.Phase.PLAYING;
    }

    /** Restore a saved multiplayer expedition on the room owner thread before connecting clients. */
    public void restoreFromSave(MultiplayerSave.Loaded loaded) throws IOException {
        if (owner == null) owner = Thread.currentThread();
        checkOwner();
        if (closed || world != null || !players.isEmpty()) throw new IOException("Room is already initialized");
        Wire.ModMismatch mismatch = RoomRules.requiredModMismatch(loaded.summary.requiredMods, requiredMods);
        if (mismatch != null) throw new IOException("Required Lua mods do not match this save");
        int maxId = 0;
        for (Wire.VacantSeat seat : loaded.summary.seats) {
            Player member = new Player(seat.id, seat.name, seat.heroClass, seat.color);
            member.joined = true;
            member.expires = Long.MAX_VALUE;
            players.put(member.id, member);
            if (seat.id > maxId) maxId = seat.id;
        }
        nextId = Math.max(nextId, maxId + 1);
        hostSeatId = loaded.summary.hostSeatId;
        activeSaveId = loaded.summary.id;
        activeSaveName = loaded.summary.name;
        world = DungeonWorld.loadFromBundle(loaded.world, mode, combatMode, id -> {
            Player member = players.get(id);
            return member != null && online(member);
        });
        run = 1;
        defeated = world.defeated();
        syncWindows(System.nanoTime());
        worldChanged();
        refreshStatus();
    }

    /** Save the active multiplayer expedition to a new or existing local slot on the owner thread. */
    public MultiplayerSave.Summary saveGame(String saveId, String saveName) throws IOException {
        if (owner == null) owner = Thread.currentThread();
        checkOwner();
        if (closed || world == null || defeated) throw new IOException("No active expedition to save");
        // Settle any in-progress host turn slice before snapshotting the world.
        while (windowPass.remaining != null) advanceWindows(System.nanoTime(), -1, 0);
        String id = saveId != null && MultiplayerSave.validSaveId(saveId) ? saveId : MultiplayerSave.newSaveId();
        String label = saveName == null ? "" : saveName.trim();
        if (label.isEmpty()) label = defaultSaveName();
        int currentHostSeat = hostSeatId;
        for (Connection connection : peers.values()) {
            if (isLocal(connection) && connection.player != null) {
                currentHostSeat = connection.player.id;
                break;
            }
        }
        if (currentHostSeat <= 0) {
            Player lead = leader();
            currentHostSeat = lead != null ? lead.id : players.keySet().iterator().next();
        }
        com.watabou.utils.Bundle worldBundle = world.saveToBundle();
        MultiplayerSave.Summary summary = new MultiplayerSave.Summary(
                id, label, version, System.currentTimeMillis(), mode, combatMode,
                currentHostSeat, world.maxDepth(), requiredMods, world.allSeatSummaries());
        MultiplayerSave.save(summary, worldBundle);
        hostSeatId = currentHostSeat;
        activeSaveId = id;
        activeSaveName = label;
        broadcast(new Wire.Message(0, "Room", "The host saved the expedition."));
        return summary;
    }

    public String defaultSaveName() {
        if (world == null) return "Save";
        int depth = world.maxDepth();
        Player lead = leader();
        String leadName = lead != null ? lead.name
                : (players.isEmpty() ? "Party" : players.values().iterator().next().name);
        return "F" + depth + " · " + leadName + (players.size() > 1 ? " (" + players.size() + ")" : "");
    }

    public interface LocalListener extends NettyTransport.Listener {
        boolean receivedSnapshot(NettyTransport.Peer peer, Wire.Snapshot snapshot);
        boolean receivedMirror(NettyTransport.Peer peer, LocalMirror frame);
        boolean receivedLocalPacket(NettyTransport.Peer peer, byte[] payload);
    }

    /** Open on the room owner lane. The public listener remains available to remote players. */
    public NettyTransport.Endpoint connectLocal(LocalListener client) throws IOException {
        checkOwner();
        if (closed || local != null && !local.closed()) throw new IOException("Local connection unavailable");
        local = new LocalConnection(address(), client, this);
        try {
            local.open();
            return local;
        } catch (IOException | RuntimeException e) {
            local.close();
            throw e;
        }
    }

    @Override public void opened(NettyTransport.Peer peer) {
        if (!peer.supportsStatusProbe()) enqueue(peer, Inbound.OPEN, null);
    }

    @Override public void closed(NettyTransport.Peer peer) {
        if (!peer.supportsStatusProbe() || directPeers.remove(peer)) enqueue(peer, Inbound.CLOSED, null);
    }

    @Override public void received(NettyTransport.Peer peer, byte[] payload) {
        if (closed || payload.length > MAX_INBOUND && !Wire.isBoundedHelloFrame(payload)) {
            peer.close();
            return;
        }
        if (peer.supportsStatusProbe() && !directPeers.contains(peer)) {
            // Netty dispatches callbacks serially and sendAndClose stops reading synchronously.
            if (Wire.isStatusQueryFrame(payload)) {
                try {
                    Wire.StatusQuery query = (Wire.StatusQuery) Wire.decode(payload);
                    peer.sendAndClose(Wire.encodeStatusReply(statusSnapshot(), query.nonce));
                } catch (IOException malformed) {
                    peer.close();
                }
            } else {
                directPeers.add(peer);
                enqueue(peer, Inbound.FIRST_FRAME, payload);
            }
            return;
        }
        enqueue(peer, Inbound.FRAME, payload);
    }

    private void enqueue(NettyTransport.Peer peer, int kind, byte[] payload) {
        if (closed || !inbox.offer(new Inbound(peer, kind, payload))) peer.close();
    }

    public void tick() {
        tick(-1);
    }

    public boolean localTurnPending() { return windowPass.remaining != null || publishPending || publicationPass != null; }

    /** Local GameScene supplies its fully presented mirror revision, or 0 while replaying. */
    public void tick(int localPresentedRevision) {
        tick(localPresentedRevision, localPresentedRevision >= 0 ? System.nanoTime() + HOST_SLICE : 0);
    }

    private void tick(int localPresentedRevision, long deadline) {
        if (closed) return;
        if (owner == null) owner = Thread.currentThread();
        checkOwner();
        // A defeat choice can close/replace the dungeon during dispatch. Never lend
        // that root across the choice. Ordinary ticks borrow lazily from validation
        // through publication; callbacks suspend the loan before leaving this owner.
        try (Authority.Scope batch = world == null || defeated ? null : world.batch()) {
            if (publishPending || publicationPass != null) {
                publishTick(deadline);
                return;
            }
            if (windowPass.remaining == null) {
                long inboxStart = FrameTrace.begin();
                try {
                    for (int i = 0; i < 64; i++) {
                        Inbound event = inbox.poll();
                        if (event == null) break;
                        dispatch(event, System.nanoTime());
                    }
                } finally {
                    FrameTrace.end(FrameTrace.Phase.HOST_INBOX, inboxStart);
                }
                expire(System.nanoTime());
            }
            if (world != null) {
                if (windowPass.remaining != null || !world.defeated()) {
                    long windowsStart = FrameTrace.begin();
                    try {
                        if (!advanceWindows(System.nanoTime(), localPresentedRevision, deadline)) return;
                    } finally {
                        FrameTrace.end(FrameTrace.Phase.HOST_WINDOWS, windowsStart);
                    }
                }
                if (!defeated && world.defeated()) settleDefeat();
                for (String notice; (notice = world.takeNotice()) != null;) broadcast(new Wire.Message(0, "Room", notice));
                for (Player player : players.values()) {
                    if (!online(player)) continue;
                    // A gift or other conditional prompt can become invalid without a response.
                    if (player.connection.promptId != 0 && player.connection.promptId != world.promptId(player.id)) {
                        worldChanged();
                    } else if (!dirty && world.hasPendingEffects(player.id)) {
                        dirty = true;
                    }
                }
            }
            if (dirty) {
                if (world != null && sliceSpent(deadline)) publishPending = true;
                else publishTick(deadline);
            }
        } catch (RuntimeException | LinkageError e) {
            failure = "The room stopped due to a game error";
            System.err.println("[SPD Multiplayer] " + failure);
            e.printStackTrace(System.err);
            try {
                broadcast(new Wire.Error(failure));
            } finally {
                close(true);
            }
        }
    }

    private static boolean sliceSpent(long deadline) {
        return deadline != 0 && System.nanoTime() - deadline >= 0;
    }

    private void publishTick(long deadline) {
        long start = FrameTrace.begin();
        try {
            publishPending = false;
            publish(System.nanoTime(), deadline);
        } finally {
            FrameTrace.end(FrameTrace.Phase.HOST_PUBLISH, start);
        }
    }

    private void dispatch(Inbound event, long now) {
        if (event.kind == Inbound.OPEN || event.kind == Inbound.FIRST_FRAME) {
            peers.put(event.peer, new Connection(event.peer, LocalConnection.forRoomPeer(event.peer), now));
            if (event.kind == Inbound.OPEN) return;
        }
        Connection connection = peers.get(event.peer);
        if (connection == null) return;
        if (event.kind == Inbound.CLOSED) {
            peers.remove(event.peer);
            disconnect(connection, now);
            return;
        }
        if (connection.rejected || connection.remote != null && connection.remote.retired()) return;
        try {
            accept(connection, Wire.decode(event.payload), now);
        } catch (IOException e) {
            reject(connection, "Invalid room message", now);
            if (connection.player != null) forgetAction(connection.player);
        }
    }

    private void accept(Connection connection, Wire.Packet incoming, long now) throws IOException {
        if (connection.player == null) {
            if (connection.awaitingSeat) {
                if (!(incoming instanceof Wire.ClaimSeat)) throw new IOException("Expected seat selection");
                claimSeat(connection, ((Wire.ClaimSeat) incoming).seatId, now);
                return;
            }
            if (!(incoming instanceof Wire.Hello)) throw new IOException("Expected hello");
            hello(connection, (Wire.Hello) incoming, now);
            return;
        }
        if (!connection.ready) {
            if (incoming instanceof Wire.PackAck && !connection.packsDone) {
                acknowledge(connection, ((Wire.PackAck) incoming).offset);
            } else if (incoming instanceof Wire.Ready && connection.packsDone) {
                connection.ready = true;
                connection.player.joined = true;
                connection.deadline = now + RoomRules.IDLE_NANOS;
                refreshStatus();
                if (world != null) worldChanged();
                else dirty = true;
            } else {
                throw new IOException("Invalid handshake sequence");
            }
            return;
        }
        connection.deadline = now + RoomRules.IDLE_NANOS;
        Player player = connection.player;
        if (incoming instanceof Wire.Ping) {
            if (now - connection.lastPing >= PING_COOLDOWN) {
                connection.lastPing = now;
                send(connection, new Wire.Pong(((Wire.Ping) incoming).token));
            }
        } else if (incoming instanceof Wire.MarkCell) {
            markCell(connection, (Wire.MarkCell) incoming, now);
        } else if (incoming instanceof Wire.Chat) {
            String text = ((Wire.Chat) incoming).text.trim();
            if (now - connection.lastChat >= CHAT_COOLDOWN && RoomRules.chat(text)) {
                connection.lastChat = now;
                broadcast(new Wire.Message(player.id, player.name, text));
            }
        } else if (incoming instanceof Wire.Start) {
            if (world == null && connection.state != null && connection.state.phase == Wire.Phase.LOBBY
                    && connection.state.run == run) {
                if (player == leader()) start(now);
                else send(connection, new Wire.Error("Only the room leader can start"));
            }
        } else if (incoming instanceof Wire.DefeatChoice) {
            chooseAfterDefeat(player, (Wire.DefeatChoice) incoming, now);
        } else if (incoming instanceof Wire.Action) {
            act(player, (Wire.Action) incoming, now);
        } else if (incoming instanceof Wire.BindQuickslot) {
            Wire.BindQuickslot binding = (Wire.BindQuickslot) incoming;
            if (acceptingWindow(player, binding.round, binding.depth, binding.branch, now) != null) {
                String error = world.bindQuickslot(player.id, binding);
                if (error == null) worldChanged();
                else send(player.connection, new Wire.Error(error));
            }
        } else if (incoming instanceof Wire.WaitMe) {
            waitMe(player, (Wire.WaitMe) incoming, now);
        } else if (incoming instanceof Wire.SetActivity) {
            Wire.Activity next = ((Wire.SetActivity) incoming).activity;
            if (world != null && onlineHero(player) && player.activity != next) {
                player.activity = next;
                dirty = true;
            }
        } else if (incoming instanceof Wire.InspectMember) {
            if (world != null && online(player) && now - connection.lastInspect >= PING_COOLDOWN) {
                connection.lastInspect = now;
                Wire.MemberProfile profile = world.memberProfile(((Wire.InspectMember) incoming).seatId);
                if (profile != null) send(connection, profile);
            }
        } else {
            throw new IOException("Unexpected client packet");
        }
    }

    private void markCell(Connection sender, Wire.MarkCell target, long now) {
        Player player = sender.player;
        if (now - sender.lastMark < MARK_COOLDOWN || world == null || !onlineHero(player)) return;
        LevelWorldContext floor = world.currentFloor(player.id);
        if (floor == null || target.depth != floor.depth || target.branch != floor.branch
                || !world.seesCell(player.id, floor, target.cell)) return;
        sender.lastMark = now;
        Wire.MapMark mark = new Wire.MapMark(player.id, target);
        for (Player recipient : players.values()) {
            if (online(recipient) && world.seesCell(recipient.id, floor, target.cell)) send(recipient.connection, mark);
        }
    }

    private void act(Player player, Wire.Action action, long now) {
        Window window = acceptingWindow(player, action.round, action.depth, action.branch, now);
        if (window == null) return;
        if (action.command == Wire.Command.CANCEL) {
            boolean cleared = window.actions.remove(player.id) != null;
            stopAutomaticAction(player);
            if (cleared) dirty = true;
            return;
        }
        if (action.command == Wire.Command.TALENT) {
            if (window.actions.containsKey(player.id)) return;
            String error = world.upgradeTalent(player.id, action);
            if (error != null) send(player.connection, new Wire.Error(error));
            else worldChanged();
            return;
        }
        if (world.isInstantAction(player.id, action)) {
            int previousPrompt = world.promptId(player.id);
            String error = world.executeInstantAction(player.id, action, now);
            if (error != null) {
                send(player.connection, new Wire.Error(error));
                if (previousPrompt != world.promptId(player.id)) worldChanged();
            } else {
                window.actions.remove(player.id); // Replace a queued vote only after the selector action succeeds.
                if (previousPrompt != 0 && world.promptId(player.id) == 0 && window.combat
                        && expired(window, player, now) && window.promptGraceUsed.add(player.id)) {
                    window.admitted.put(player.id, now);
                }
                worldChanged();
            }
            return;
        }
        String error = world.validate(player.id, action);
        if (error != null) {
            send(player.connection, new Wire.Error(error));
        } else {
            stopAutomaticAction(player);
            window.startClock(now);
            window.actions.put(player.id, action);
            dirty = true;
        }
    }

    private void waitMe(Player player, Wire.WaitMe request, long now) {
        Window window = acceptingWindow(player, request.round, request.depth, request.branch, now);
        if (window == null) return;
        if (request.lock) {
            if (player.waitRounds > 0) return;
            player.waitRounds = Wire.WAIT_ME_ROUNDS;
        } else if (player.waitRounds > 0 || !window.waiting.add(player.id)) {
            return;
        }
        window.actions.remove(player.id);
        window.startClock(now);
        String notice = request.lock ? " locked Wait Me for five decisions." : " asked the party to wait.";
        broadcast(new Wire.Message(0, "Room", player.name + notice));
        dirty = true;
        stopAutomaticAction(player);
    }

    private void worldChanged() {
        worldVersion++;
        dirty = true;
    }

    private void stopAutomaticAction(Player player) {
        if (world.hasAutomaticAction(player.id)) {
            world.stopAutomaticAction(player.id);
            worldChanged(); // Cancelling a rest also clears native Hero.resting.
        }
    }

    private Window acceptingWindow(Player player, int round, int depth, int branch, long now) {
        if (world == null || !onlineHero(player) || world.incapacitated(player.id)) return null;
        Window window = windows.get(world.currentFloor(player.id));
        if (window == null || window.token(player.id) != round || window.depth != depth || window.branch != branch
                || window.autoWaited.contains(player.id)
                || (!window.actions.containsKey(player.id) && expired(window, player, now))) return null;
        return window;
    }

    private boolean expired(Window window, Player player, long now) {
        long deadline = deadline(window, player);
        return deadline != Long.MAX_VALUE && now - deadline >= 0;
    }

    private long deadline(Window window, Player player) {
        if (world.promptId(player.id) != 0) {
            if (window.combat || window.collectiveTravel || isWaiting(window, player)) {
                return world.promptOpenedAt(player.id) + WAIT_ME_TIME;
            }
            return Long.MAX_VALUE;
        }
        if (!window.clockStarted || !window.combat && !window.collectiveTravel && !isWaiting(window, player)) {
            return Long.MAX_VALUE;
        }
        return Math.max(window.startedAt, window.admitted.getOrDefault(player.id, window.startedAt))
                + (isWaiting(window, player) ? WAIT_ME_TIME : DECISION_TIME);
    }

    private static boolean isWaiting(Window window, Player player) {
        return player.waitRounds > 0 || window.waiting.contains(player.id);
    }

    private void hello(Connection connection, Wire.Hello hello, long now) {
        connection.peer.handshakeComplete();
        if (hello.version != Wire.VERSION || !hello.gameVersion.equals(version)) {
            reject(connection, "Incompatible multiplayer protocol or SPD version", now);
            return;
        }
        Wire.ModMismatch mismatch = RoomRules.requiredModMismatch(requiredMods, hello.requiredMods);
        if (mismatch != null) {
            reject(connection, mismatch, now);
            return;
        }
        String name = hello.name.trim();
        if (!RoomRules.name(name) || HeroArchetypes.roomClass(hello.heroClass) == null
                || hello.heroClass == Wire.MODDED_HERO && !hello.archetypeId.equals(HeroArchetypes.configuredId())) {
            reject(connection, "Invalid player name or class (custom heroes require the same archetype on the server)", now);
            return;
        }
        int formal = 0;
        for (Connection candidate : peers.values()) {
            if (candidate.formal && !candidate.rejected) formal++;
        }
        if (formal >= MAX_FORMAL_CONNECTIONS) {
            reject(connection, "The room has too many connections", now);
            return;
        }
        connection.formal = true;
        Player player = null;
        if (!hello.resumeToken.isEmpty()) {
            if (RoomRules.token(hello.resumeToken)) for (Player member : players.values()) {
                if (member.token.equals(hello.resumeToken)) { player = member; break; }
            }
            if (player == null || (player.connection == null && world == null && now >= player.expires)) {
                reject(connection, "The reconnect window has expired", now);
                return;
            }
        } else if (world != null) {
            if (isLocal(connection) && hostSeatId > 0) {
                Player preferred = players.get(hostSeatId);
                if (preferred != null && preferred.connection == null) {
                    takeOverSeat(connection, preferred, name, now);
                    return;
                }
            }
            List<Wire.VacantSeat> vacant = vacantSeats();
            if (vacant.isEmpty()) {
                reject(connection, "This expedition has already started", now);
                return;
            }
            if (vacant.size() == 1) {
                takeOverSeat(connection, players.get(vacant.get(0).id), name, now);
                return;
            }
            connection.awaitingSeat = true;
            connection.pendingName = name;
            connection.deadline = now + RoomRules.PACK_DEADLINE_NANOS;
            send(connection, new Wire.SeatOffer(vacant));
            return;
        } else {
            if (players.size() >= Wire.MAX_PLAYERS || nextId == Integer.MAX_VALUE) {
                reject(connection, "The room is full", now);
                return;
            }
            int colors = 0;
            for (Player member : players.values()) colors |= 1 << member.color;
            player = new Player(nextId++, name, hello.heroClass, Integer.numberOfTrailingZeros(~colors));
            players.put(player.id, player);
        }
        attachConnection(connection, player, now);
    }

    private List<Wire.VacantSeat> vacantSeats() {
        if (world == null) return Collections.emptyList();
        List<Wire.VacantSeat> vacant = new ArrayList<>(Wire.MAX_PLAYERS);
        for (Player member : players.values()) {
            if (member.connection != null) continue;
            Wire.VacantSeat seat = world.vacantSeat(member.id);
            if (seat != null) vacant.add(seat);
        }
        return vacant;
    }

    private void claimSeat(Connection connection, int seatId, long now) {
        if (world == null) {
            reject(connection, "The expedition has ended; join the lobby again", now);
            return;
        }
        Player chosen = players.get(seatId);
        if (chosen != null && chosen.connection == null) {
            takeOverSeat(connection, chosen, connection.pendingName, now);
            return;
        }
        List<Wire.VacantSeat> remaining = vacantSeats();
        if (remaining.isEmpty()) {
            reject(connection, "That hero is no longer available", now);
            return;
        }
        connection.deadline = now + RoomRules.PACK_DEADLINE_NANOS;
        send(connection, new Wire.SeatOffer(remaining));
    }

    private void takeOverSeat(Connection connection, Player player, String joinName, long now) {
        String oldName = player.name;
        boolean renamed = joinName != null && !joinName.isEmpty() && !oldName.equals(joinName);
        if (renamed) {
            player.name = joinName;
            if (world != null) world.renameSeat(player.id, joinName);
        }
        // Rotate the resume token so the previous player's stale link cannot displace the replacement.
        player.token = UUID.randomUUID().toString();
        player.expires = Long.MAX_VALUE;
        player.joined = true;
        connection.awaitingSeat = false;
        connection.pendingName = null;
        attachConnection(connection, player, now);
        broadcast(new Wire.Message(0, "Room", renamed
                ? player.name + " took over " + oldName + "'s hero."
                : player.name + " rejoined the expedition."));
    }

    private void attachConnection(Connection connection, Player player, long now) {
        Connection previous = player.connection;
        player.connection = connection;
        forgetAction(player);
        if (previous != null) {
            previous.player = null;
            abort(previous);
        }
        connection.player = player;
        connection.deadline = now + RoomRules.PACK_DEADLINE_NANOS;
        if (send(connection, new Wire.Welcome(player.id, player.token, requiredMods))) nextPack(connection);
    }

    private void nextPack(Connection connection) {
        if (connection.packIndex == packs.size()) {
            connection.packsDone = send(connection, new Wire.PacksDone());
            return;
        }
        Pack pack = packs.get(connection.packIndex);
        connection.ack = connection.sent = 0;
        if (send(connection, new Wire.PackStart(pack.archive.id, pack.archive.bytes.length, pack.hash))) {
            sendChunks(connection, pack.archive.bytes);
        }
    }

    private void acknowledge(Connection connection, int offset) throws IOException {
        byte[] data = packs.get(connection.packIndex).archive.bytes;
        if (offset != Math.min(connection.ack + Wire.CHUNK_SIZE, data.length) || offset > connection.sent) {
            throw new IOException("Invalid pack acknowledgement");
        }
        connection.ack = offset;
        if (offset == data.length) {
            connection.packIndex++;
            nextPack(connection);
        } else {
            sendChunks(connection, data);
        }
    }

    private void sendChunks(Connection connection, byte[] data) {
        while (connection.sent < data.length && connection.sent - connection.ack < RoomRules.PACK_WINDOW * Wire.CHUNK_SIZE) {
            int offset = connection.sent;
            int end = Math.min(offset + Wire.CHUNK_SIZE, data.length);
            if (!send(connection, new Wire.PackData(offset, Arrays.copyOfRange(data, offset, end)))) return;
            connection.sent = end;
        }
    }

    private Player leader() {
        for (Player member : players.values()) if (online(member)) return member;
        return null;
    }

    private void settleDefeat() {
        defeated = true;
        resetWindows();
        worldChanged();
        refreshStatus();
    }

    private void chooseAfterDefeat(Player player, Wire.DefeatChoice choice, long now) {
        if (!defeated || choice.run != run) return;
        if (player != leader()) {
            send(player.connection, new Wire.Error("Only the room leader can choose after defeat"));
            return;
        }
        world.close();
        world = null;
        defeated = false;
        activeSaveId = null;
        activeSaveName = null;
        hostSeatId = 0;
        // Free seats that were left vacant during the ended expedition.
        players.values().removeIf(member -> member.connection == null);
        // Keep the lobby roster, resume tokens, transports, and shared packs. Mirrors and prompts
        // belong to one dungeon, even when the replacement starts on an identical floor.
        // Leave already admitted publications in order, then send the new room state and a full mirror.
        for (Connection connection : peers.values()) {
            connection.mirror = null;
            connection.snapshot = null;
            connection.mirrorRevision = 0;
            connection.promptId = 0;
        }
        if (choice.action == Wire.DefeatAction.RESTART) start(now);
        else {
            worldChanged();
            refreshStatus();
        }
    }

    private void resetWindows() {
        for (LevelWorldContext floor : windows.keySet()) floor.resetForcedTurnClock();
        windows.clear();
        for (Player member : players.values()) {
            member.waitRounds = 0;
            world.clearPrompt(member.id);
            world.stopAutomaticAction(member.id);
        }
    }

    private void start(long now) {
        List<DungeonWorld.Seat> seats = new ArrayList<>(Wire.MAX_PLAYERS);
        for (Iterator<Player> it = players.values().iterator(); it.hasNext();) {
            Player member = it.next();
            if (member.joined) {
                seats.add(new DungeonWorld.Seat(member.id, member.name, member.heroClass, member.color));
            } else {
                // A pending first-time join is not yet a member. A reconnect is still seated.
                if (member.connection != null) reject(member.connection, "This expedition has already started", now);
                it.remove();
            }
        }
        // The same lobby can start several expeditions. Seed the new world, not the listener.
        long seed;
        if (fixedSeed != null) {
            seed = fixedSeed;
        } else {
            do {
                seed = ThreadLocalRandom.current().nextLong();
            } while (run != 0 && seed == lastRunSeed);
        }
        world = new DungeonWorld(seats, seed, mode, combatMode, id -> {
            Player member = players.get(id);
            return member != null && online(member);
        });
        lastRunSeed = seed;
        ++run;
        // Revisions and decision tokens never rewind: late packets from old runs cannot match.
        syncWindows(System.nanoTime());
        worldChanged();
        refreshStatus();
    }

    private void syncWindows(long now) {
        windows.keySet().removeIf(floor -> {
            if (hasOnlineHero(floor)) return false;
            floor.resetForcedTurnClock();
            return true;
        });
        for (Player player : players.values()) {
            if (!onlineHero(player)) continue;
            LevelWorldContext floor = world.currentFloor(player.id);
            Window window = windows.get(floor);
            if (window == null) {
                boolean floorCombat = combatMode == DungeonWorld.CombatMode.SYNC && world.combat(floor);
                window = new Window(world.depth(floor), world.branch(floor), now, floorCombat);
                windows.put(floor, window);
                dirty = true;
            } else if (floor != null && floor.rosterChanged) {
                window.combat = combatMode == DungeonWorld.CombatMode.SYNC && world.combat(floor);
                if (window.combat) window.startClock(now);
                worldChanged();
            }
            // A hero arriving on an already active split floor still gets a full decision window.
            if (!window.tokens.containsKey(player.id)) {
                window.admitted.put(player.id, now);
                window.tokens.put(player.id, ++nextRound);
            }
            if (floor != null) floor.rosterChanged = false;
        }
    }

    private boolean advanceWindows(long now, int localPresentedRevision, long deadline) {
        WindowPass pass = windowPass;
        if (pass.remaining == null) {
            syncWindows(now);
            if (windows.isEmpty()) return true;
            pass.remaining = windows.entrySet().iterator();
            pass.now = now;
            pass.localPresentedRevision = localPresentedRevision;
            pass.resolved = false;
        }
        // Don't admit mutations or publish a partial round between actor slices. A split
        // arrival still happens only after all floors selected by this pass have resolved.
        while (pass.turn != null || pass.remaining.hasNext()) {
            if (pass.turn == null && !prepareWindow(pass.remaining.next(), pass)) continue;
            if (!world.advance(pass.turn, deadline)) return false;
            pass.resolved = true;
            if (world.defeated()) break;
            if (pass.forced) pass.turn.floor.forcedTurnSettled(System.nanoTime());
            if (pass.reset || pass.turn.enteredCombat) {
                pass.remaining.remove();
            } else {
                // Ordinary peaceful actions do not invalidate a teammate's in-flight click.
                for (int id : pass.window.actions.keySet()) pass.window.tokens.put(id, ++nextRound);
                pass.window.actions.clear();
                pass.window.clockStarted = false;
            }
            pass.turn = null;
            if (pass.remaining.hasNext() && sliceSpent(deadline)) return false;
        }
        pass.clear();
        if (tickingSnapshot && now - nextSnapshot >= 0) dirty = true;
        if (pass.resolved) {
            if (!world.defeated()) world.finishTransitions();
            long settled = System.nanoTime();
            for (Map.Entry<LevelWorldContext, Window> entry : windows.entrySet()) {
                LevelWorldContext floor = entry.getKey();
                Window window = entry.getValue();
                window.tokens.keySet().removeIf(id -> world.currentFloor(id) != floor);
                window.admitted.keySet().retainAll(window.tokens.keySet());
                window.waiting.retainAll(window.tokens.keySet());
                window.promptGraceUsed.retainAll(window.tokens.keySet());
            }
            if (!world.defeated()) syncWindows(settled);
            for (Player player : players.values()) {
                String error = world.takeTransitionError(player.id);
                String actionError = world.takeActionError(player.id);
                if (actionError != null && online(player)) send(player.connection, new Wire.Error(actionError));
                if (error != null && online(player)) send(player.connection, new Wire.Error(error));
            }
            worldChanged(); // Includes migrations, arrivals and prompts settled after all floors.
        }
        return true;
    }

    private boolean prepareWindow(Map.Entry<LevelWorldContext, Window> entry, WindowPass pass) {
        LevelWorldContext floor = entry.getKey();
        Window window = entry.getValue();
        long now = pass.now;
        boolean capable = false;
        for (Player player : players.values()) {
            if (!onlineHero(player) || world.currentFloor(player.id) != floor) continue;
            if (world.incapacitated(player.id)) {
                if (window.actions.remove(player.id) != null) dirty = true;
                window.autoWaited.remove(player.id);
                if (world.promptId(player.id) != 0) {
                    world.clearPrompt(player.id);
                    worldChanged();
                }
                stopAutomaticAction(player);
            } else {
                capable = true;
            }
        }
        if (window.combat || window.actions.isEmpty()) {
            window.collectiveTravel = false;
        } else if (dirty || pass.resolved || window.travelVersion != worldVersion) {
            // A native stair click only needs reclassification when the dungeon changes.
            window.collectiveTravel = requiresCollectiveTravel(window);
            window.travelVersion = worldVersion;
        }
        boolean shared = window.combat || window.collectiveTravel;
        if (window.collectiveTravel) {
            window.actions.entrySet().removeIf(action -> world.isAutomaticStep(action.getKey(), action.getValue()));
        } else {
            queueAutomaticSteps(floor, window, now, pass.localPresentedRevision);
        }
        boolean ready = allReady(floor, window, shared, now);
        boolean forced = floor.forcedTurnDue(now, !capable && hasOnlineHero(floor));
        if (!ready && !forced) return false;

        for (int id : window.actions.keySet()) {
            Player player = players.get(id);
            if (player.waitRounds > 0) player.waitRounds--;
        }
        pass.window = window;
        pass.forced = forced;
        pass.reset = forced || shared || !window.waiting.isEmpty();
        boolean checkCombat = combatMode == DungeonWorld.CombatMode.SYNC && !pass.reset;
        pass.turn = new DungeonWorld.Resolution(floor, window.actions, window.combat, checkCombat, now);
        return true;
    }

    private boolean requiresCollectiveTravel(Window window) {
        for (Map.Entry<Integer, Wire.Action> action : window.actions.entrySet()) {
            if (world.collectiveTravel(action.getKey(), action.getValue())) return true;
        }
        return false;
    }

    private void queueAutomaticSteps(LevelWorldContext floor, Window window, long now, int localPresentedRevision) {
        boolean queuedAnyWalker = false;
        for (Player player : players.values()) {
            if (!onlineHero(player) || world.currentFloor(player.id) != floor || world.incapacitated(player.id)
                    || window.actions.containsKey(player.id) || isWaiting(window, player)
                    || !world.hasAutomaticAction(player.id)) continue;
            DungeonWorld.WalkPace pace = DungeonWorld.WalkPace.CLOCK;
            if (localPresentedRevision >= 0 && isLocal(player.connection)
                    && canPaceLocalWalk(floor, window, player)) {
                pace = localPresentedRevision != 0 && localPresentedRevision == player.connection.mirrorRevision
                        ? DungeonWorld.WalkPace.LANDED : DungeonWorld.WalkPace.REPLAYING;
            }
            boolean walking = world.isAutomaticWalking(player.id);
            Wire.Action step = world.nextAutomaticStep(player.id, window.token(player.id), window.depth, window.branch, now, pace);
            if (step != null) {
                window.startClock(now);
                window.actions.put(player.id, step);
                dirty = true;
                if (walking) queuedAnyWalker = true;
            } else if (!world.hasAutomaticAction(player.id)) {
                worldChanged(); // nextAutomaticStep cancelled an interrupted action.
            }
        }
        // Coalesce other walking teammates whose next stride is within WALK_COALESCE_WINDOW
        // into the same server tick so party members lock into a synchronized smooth beat.
        if (queuedAnyWalker) {
            for (Player player : players.values()) {
                if (!onlineHero(player) || world.currentFloor(player.id) != floor || world.incapacitated(player.id)
                        || window.actions.containsKey(player.id) || isWaiting(window, player)
                        || !world.isAutomaticWalking(player.id)) continue;
                if (localPresentedRevision >= 0 && isLocal(player.connection)
                        && canPaceLocalWalk(floor, window, player)) continue;
                if (!world.walkStepDueSoon(player.id, now, WALK_COALESCE_WINDOW)) continue;
                Wire.Action step = world.nextAutomaticStep(player.id, window.token(player.id), window.depth, window.branch,
                        now, DungeonWorld.WalkPace.LANDED);
                if (step != null) {
                    window.startClock(now);
                    window.actions.put(player.id, step);
                    dirty = true;
                }
            }
        }
    }

    private boolean canPaceLocalWalk(LevelWorldContext floor, Window window, Player host) {
        if (window.waiting.isEmpty() && !window.combat) return true;
        for (Player other : players.values()) {
            if (other != host && onlineHero(other) && world.currentFloor(other.id) == floor
                    && (window.combat || isWaiting(window, other))) return false;
        }
        return true;
    }

    private boolean onlineHero(Player player) {
        return online(player) && !world.finished() && world.alive(player.id);
    }

    private static boolean online(Player player) {
        return player.connection != null && player.connection.ready && !player.connection.rejected;
    }

    private boolean hasOnlineHero(LevelWorldContext floor) {
        for (Player player : players.values()) {
            if (onlineHero(player) && world.currentFloor(player.id) == floor) return true;
        }
        return false;
    }

    private boolean allReady(LevelWorldContext floor, Window window, boolean shared, long now) {
        boolean ready = true;
        for (Player player : players.values()) {
            if (!onlineHero(player) || world.currentFloor(player.id) != floor || window.actions.containsKey(player.id)) continue;
            boolean capable = !world.incapacitated(player.id);
            if (!expired(window, player, now)) {
                if (capable && (shared || isWaiting(window, player))) ready = false;
                continue;
            }
            boolean hadPrompt = world.promptId(player.id) != 0;
            if (hadPrompt) {
                world.clearPrompt(player.id);
                worldChanged();
            }
            if (window.combat && capable && !hadPrompt) {
                window.actions.put(player.id, new Wire.Action(window.token(player.id), window.depth, window.branch, Wire.Command.WAIT, 0));
                window.autoWaited.add(player.id);
                dirty = true;
            }
        }
        if (ready && !window.combat && window.actions.isEmpty()) window.clockStarted = false;
        return ready && !window.actions.isEmpty();
    }

    private void forgetAction(Player player) {
        player.waitRounds = 0;
        player.activity = Wire.Activity.NONE;
        if (world == null) return;
        world.clearPrompt(player.id);
        world.forgetGiftOffers(player.id);
        world.stopAutomaticAction(player.id);
        worldChanged(); // Replacements and drops invalidate gifts even without an active window.
        LevelWorldContext floor = world.currentFloor(player.id);
        Window window = windows.get(floor);
        if (window == null) return;
        if (!hasOnlineHero(floor)) {
            windows.remove(floor);
            floor.resetForcedTurnClock();
        } else {
            window.actions.remove(player.id);
            window.waiting.remove(player.id);
            window.autoWaited.remove(player.id);
            window.admitted.remove(player.id);
            window.tokens.remove(player.id);
        }
    }

    private void expire(long now) {
        // Also forget overflow-dropped closes: a peer cannot occupy a room slot indefinitely.
        for (Iterator<Connection> it = peers.values().iterator(); it.hasNext();) {
            Connection connection = it.next();
            if (now >= connection.deadline || connection.remote != null && connection.remote.retired()) {
                closeTransport(connection);
                it.remove();
                disconnect(connection, now);
            }
        }
        for (Iterator<Player> it = players.values().iterator(); it.hasNext();) {
            Player player = it.next();
            if (world == null && player.connection == null && now >= player.expires) {
                it.remove();
                dirty = true;
            }
        }
    }

    private void disconnect(Connection connection, long now) {
        if (connection.remote != null) outbox.retire(connection.remote);
        Player player = connection.player;
        if (player != null && player.connection == connection) {
            player.connection = null;
            refreshStatus();
            if (world != null) {
                // Keep the hero in the dungeon as a vacant seat for mid-game takeover or reconnect.
                player.expires = Long.MAX_VALUE;
                if (player.joined) broadcast(new Wire.Message(0, "Room", player.name + " left the hero vacant."));
            } else {
                player.expires = now + (player.joined ? RoomRules.RECONNECT_NANOS : 0L);
            }
            forgetAction(player);
            dirty = true;
        }
    }

    private void publish(long now, long sliceDeadline) {
        if (publicationPass == null) beginPublication(now);
        PublicationPass pass = publicationPass;
        if (pass == null) return;
        // Capture one stable revision for all seats before any transport callback.
        while (pass.projected < pass.count) {
            Connection connection = pass.seats[pass.projected++];
            connection.publication = project(pass, connection);
            if (pass.projected < pass.count && sliceSpent(sliceDeadline)) return;
        }
        while (pass.sent < pass.count) {
            Connection connection = pass.seats[pass.sent++];
            DungeonWorld.Publication view = connection.publication;
            connection.publication = null;
            if (sendState(connection)) publish(connection, view, pass.sequence);
            if (pass.sent < pass.count && sliceSpent(sliceDeadline)) return;
        }
        publicationPass = null;
    }

    private void beginPublication(long now) {
        int sequence = ++revision;
        dirty = false;
        tickingSnapshot = false;
        nextSnapshot = now + TimeUnit.SECONDS.toNanos(1);
        Player leader = leader();
        if (leader == null) return;
        Wire.Phase phase = roomPhase();
        if (roomState == null || roomState.phase != phase || roomState.run != run || roomState.leaderId != leader.id) {
            roomState = new Wire.RoomState(phase, run, leader.id);
        }
        if (world == null) {
            for (Player player : players.values()) {
                if (online(player)) sendState(player.connection);
            }
            List<Wire.Entity> entities = new ArrayList<>(Wire.MAX_PLAYERS);
            List<Wire.Member> members = new ArrayList<>(Wire.MAX_PLAYERS);
            for (Player member : players.values()) {
                if (online(member)) {
                    entities.add(new Wire.Entity(member.id, Wire.Kind.PLAYER, member.name, 0, 0, 0, "", 0));
                    members.add(new Wire.Member(member.id, member.name, 0, 0, -1, 0, 0, 0, member.heroClass, 0,
                            Collections.emptyList(), Wire.Decision.READY, 0, member.color, null));
                } else if (member.joined) {
                    members.add(new Wire.Member(member.id, member.name, 0, 0, -1, 0, 0, 0, member.heroClass, 0,
                            Collections.emptyList(), Wire.Decision.OFFLINE, 0, member.color, null));
                }
            }
            broadcast(new Wire.Snapshot(sequence, 0, 0, 0, mode, Wire.Stair.NONE, 0, 0, false, 0,
                    new byte[0], entities, Collections.emptyList(), 0, new byte[0], members));
            return;
        }
        PublicationPass pass = new PublicationPass(sequence, now);
        for (Player player : players.values()) {
            Window window = windows.get(world.currentFloor(player.id));
            Wire.Decision decision = decisionFor(player, window);
            pass.decisions.put(player.id, decision);
            if (decision != Wire.Decision.OFFLINE && decision != Wire.Decision.DOWN && player.waitRounds > 0) {
                pass.waitRounds.put(player.id, player.waitRounds);
            }
            if (decision != Wire.Decision.OFFLINE && decision != Wire.Decision.DOWN
                    && player.activity != Wire.Activity.NONE) {
                pass.activities.put(player.id, player.activity);
            }
            if (window != null && (decision == Wire.Decision.THINKING || decision == Wire.Decision.WAIT_ME)) {
                long deadline = deadline(window, player);
                if (deadline != Long.MAX_VALUE) {
                    long nanos = Math.max(0L, deadline - now);
                    int left = (int) TimeUnit.NANOSECONDS.toMillis(nanos + 999_999L);
                    if (left > 0) {
                        pass.remaining.put(player.id, left);
                        tickingSnapshot = true;
                    }
                }
            }
            if (online(player)) pass.seats[pass.count++] = player.connection;
        }
        publicationPass = pass;
    }

    private boolean sendState(Connection connection) {
        if (connection.state == roomState) return true;
        if (!send(connection, roomState)) return false;
        connection.state = roomState;
        return true;
    }

    private DungeonWorld.Publication project(PublicationPass pass, Connection connection) {
        Player player = connection.player;
        Window window = windows.get(world.currentFloor(player.id));
        boolean combat = window != null && window.combat;
        int left = pass.remaining.getOrDefault(player.id, 0);
        boolean capture = connection.mirror == null || connection.mirrorWorldVersion != worldVersion;
        // Snapshot assigns item IDs before mirror capture in the same authority mount.
        return world.publication(player.id, pass.sequence, window == null ? 0 : window.token(player.id),
                combat, left, pass.decisions, pass.waitRounds, pass.remaining, pass.activities,
                window == null ? Collections.emptyMap() : window.actions,
                capture, connection.promptId, connection.snapshot);
    }

    private void publish(Connection connection, DungeonWorld.Publication view, int sequence) {
        long start = view.mirror == null ? 0 : FrameTrace.begin();
        try {
            WorldMirror.Delta delta = view.mirror == null ? null
                    : view.mirror.delta(connection.mirror, sequence, connection.mirrorRevision);
            boolean admitted;
            if (isLocal(connection)) {
                world.suspendBatch();
                admitted = connection.local.sendSnapshot(view.snapshot)
                        && (delta == null || connection.local.sendMirror(delta.localFrame()))
                        && (view.prompt == null || connection.local.sendPacket(Wire.encode(view.prompt)));
            } else {
                // The published DTOs own their data. The worker never sees the publication or the world.
                admitted = outbox.offer(connection.remote, view.snapshot, delta, view.prompt);
            }
            if (!admitted) {
                abort(connection);
                return;
            }
            connection.snapshot = view.snapshot;
            if (view.prompt != null) connection.promptId = view.prompt.id;
            if (view.mirror != null) {
                // An empty diff is still a successful capture, but not a new baseline.
                connection.mirrorWorldVersion = worldVersion;
                if (delta != null) {
                    connection.mirror = view.mirror;
                    connection.mirrorRevision = sequence;
                }
            }
        } catch (IOException e) {
            abort(connection);
            System.err.println("[SPD Multiplayer] Invalid native room state: " + e);
        } finally {
            if (view.mirror != null) FrameTrace.end(FrameTrace.Phase.HOST_MIRROR_SEND, start);
        }
    }

    private Wire.Decision decisionFor(Player player, Window window) {
        if (!world.alive(player.id)) return Wire.Decision.DOWN;
        if (!online(player) || world.finished()) return Wire.Decision.OFFLINE;
        if (world.incapacitated(player.id)) return Wire.Decision.AUTO_WAIT;
        if (window != null) {
            if (window.autoWaited.contains(player.id)) return Wire.Decision.AUTO_WAIT;
            if (window.actions.containsKey(player.id)) return Wire.Decision.READY;
            if (isWaiting(window, player)) return Wire.Decision.WAIT_ME;
        }
        return Wire.Decision.THINKING;
    }

    private void broadcast(Wire.Packet packet) {
        for (Connection connection : peers.values()) if (connection.ready && !connection.rejected) send(connection, packet);
    }

    private boolean isLocal(Connection connection) {
        return connection.local != null;
    }

    private boolean send(Connection connection, Wire.Packet packet) {
        boolean admitted;
        if (isLocal(connection)) {
            if (world != null) world.suspendBatch();
            try {
                admitted = packet instanceof Wire.Snapshot ? connection.local.sendSnapshot((Wire.Snapshot) packet)
                        : connection.local.sendPacket(Wire.encode(packet));
            } catch (IOException e) {
                throw new IllegalStateException("Invalid server packet: " + packet.getClass().getSimpleName(), e);
            }
        } else {
            admitted = outbox.offer(connection.remote, packet, null, null);
        }
        if (!admitted) abort(connection);
        return admitted;
    }

    private void abort(Connection connection) {
        // No retry or fallback send: losing any queued delta or control packet invalidates this link.
        connection.rejected = true;
        if (connection.ready) refreshStatus();
        connection.deadline = Long.MIN_VALUE;
        closeTransport(connection);
    }

    private void closeTransport(Connection connection) {
        if (connection.remote != null) outbox.retire(connection.remote);
        else if (world != null) world.suspendBatch();
        connection.peer.close();
    }

    private void reject(Connection connection, String reason, long now) {
        reject(connection, new Wire.Error(reason), now);
    }

    private void reject(Connection connection, Wire.Packet packet, long now) {
        if (send(connection, packet)) connection.deadline = now + ERROR_LINGER;
        connection.rejected = true;
        if (connection.ready) refreshStatus();
    }

    private void checkOwner() {
        if (owner != null && owner != Thread.currentThread()) throw new IllegalStateException("Room authority is thread-confined");
    }

    @Override public void close() {
        close(false);
    }

    private void close(boolean flushFatalError) {
        checkOwner();
        if (closed) return;
        closed = true;
        try {
            if (publisher != null) publisher.close();
            if (p2pEndpoint != null) p2pEndpoint.close();
            if (!flushFatalError) outbox.cancel();
            if (!flushFatalError || !outbox.finish(endpoint)) endpoint.close();
            if (local != null) local.close();
            if (world != null) world.close();
        } finally {
            share.close();
            inbox.clear();
            directPeers.clear();
            peers.clear();
            players.clear();
            windows.clear();
            windowPass.clear();
            publicationPass = null;
            publishPending = false;
            packs.clear();
            world = null;
            refreshStatus();
        }
    }

    private static final class PublicationPass {
        final int sequence;
        final long now;
        final Map<Integer, Wire.Decision> decisions = new LinkedHashMap<>();
        final Map<Integer, Integer> waitRounds = new LinkedHashMap<>();
        final Map<Integer, Integer> remaining = new LinkedHashMap<>();
        final Map<Integer, Wire.Activity> activities = new LinkedHashMap<>();
        final Connection[] seats = new Connection[Wire.MAX_PLAYERS];
        int count, projected, sent;

        PublicationPass(int sequence, long now) {
            this.sequence = sequence;
            this.now = now;
        }
    }

    private static final class WindowPass {
        Iterator<Map.Entry<LevelWorldContext, Window>> remaining;
        long now;
        int localPresentedRevision;
        boolean resolved, forced, reset;
        Window window;
        DungeonWorld.Resolution turn;

        void clear() {
            remaining = null;
            window = null;
            turn = null;
        }
    }

    private static final class Window {
        final Map<Integer, Wire.Action> actions = new LinkedHashMap<>();
        final Map<Integer, Long> admitted = new LinkedHashMap<>();
        final Map<Integer, Integer> tokens = new LinkedHashMap<>();
        final Set<Integer> waiting = new HashSet<>();
        final Set<Integer> autoWaited = new HashSet<>();
        final Set<Integer> promptGraceUsed = new HashSet<>();
        final int depth, branch;
        long startedAt;
        boolean clockStarted;
        boolean combat;
        boolean collectiveTravel;
        long travelVersion = -1;

        Window(int depth, int branch, long opened, boolean combat) {
            this.depth = depth;
            this.branch = branch;
            if (combat) startClock(opened);
            this.combat = combat;
        }

        int token(int seat) { return tokens.getOrDefault(seat, 0); }

        void startClock(long now) {
            if (!clockStarted) {
                startedAt = now;
                clockStarted = true;
            }
        }
    }

    private static final class Pack {
        final LuaRoomPacks.Archive archive;
        final byte[] hash;
        Pack(LuaRoomPacks.Archive archive) {
            this.archive = archive;
            hash = RoomRules.sha256(archive.bytes);
        }
    }

    private static final class Inbound {
        static final int OPEN = 0, CLOSED = 1, FRAME = 2, FIRST_FRAME = 3;

        final NettyTransport.Peer peer;
        final int kind;
        final byte[] payload;
        Inbound(NettyTransport.Peer peer, int kind, byte[] payload) {
            this.peer = peer;
            this.kind = kind;
            this.payload = payload;
        }
    }

    private static final class Connection {
        final NettyTransport.Peer peer;
        final LocalConnection local;
        final RemoteOutbox.Link remote;
        Player player;
        long deadline;
        long lastChat;
        long lastPing;
        long lastMark;
        long lastInspect;
        int packIndex;
        int ack;
        int sent;
        int mirrorRevision;
        long mirrorWorldVersion;
        int promptId;
        WorldMirror mirror;
        Wire.Snapshot snapshot;
        DungeonWorld.Publication publication;
        Wire.RoomState state;
        boolean formal;
        boolean ready;
        boolean packsDone;
        boolean rejected;
        boolean awaitingSeat;
        String pendingName;
        Connection(NettyTransport.Peer peer, LocalConnection local, long now) {
            this.peer = peer;
            this.local = local;
            remote = local == null ? new RemoteOutbox.Link(peer) : null;
            deadline = now + RoomRules.IDLE_NANOS;
            lastChat = now - CHAT_COOLDOWN;
            lastPing = now - PING_COOLDOWN;
            lastMark = now - MARK_COOLDOWN;
        }
    }

    private static final class Player {
        final int id;
        String name;
        final int heroClass, color;
        String token = UUID.randomUUID().toString();
        Connection connection;
        boolean joined;
        long expires;
        int waitRounds;
        Wire.Activity activity = Wire.Activity.NONE;
        Player(int id, String name, int heroClass, int color) {
            this.id = id;
            this.name = name;
            this.heroClass = heroClass;
            this.color = color;
        }
    }
}
