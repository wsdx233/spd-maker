package dev.spdmaker.mp.client;

import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.lua.LuaMods;
import dev.spdmaker.lua.LuaRoomPacks;
import dev.spdmaker.mp.RoomRules;
import dev.spdmaker.mp.discovery.DiscoveryCache;
import dev.spdmaker.mp.discovery.DiscoveryOptions;
import dev.spdmaker.mp.discovery.P2pRooms;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.server.LocalMirror;
import dev.spdmaker.mp.server.RoomServer;
import dev.spdmaker.mp.transport.NettyTransport;
import dev.spdmaker.mp.transport.nat.AddressGuard;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Render-thread owned client. I/O and validation never run game actions or install mods. */
public final class RoomClient implements AutoCloseable {
    private static final long RETRY = TimeUnit.SECONDS.toNanos(2);
    // Candidate gathering, signaling and punching take up to about 13 seconds together.
    private static final long P2P_CONNECT_TIMEOUT = TimeUnit.SECONDS.toNanos(16);
    private static final String GATHERING = "Gathering network…";
    private static final String STRICT_NAT = "NAT traversal failed (strict NAT)";
    private static final long PING_INTERVAL = TimeUnit.SECONDS.toNanos(4);
    private static final long MARK_LIFETIME = TimeUnit.SECONDS.toNanos(3);
    private static final int LOG_LENGTH = 24;
    // Buffer a burst of resolved turns, but bound catch-up after a suspended client resumes.
    static final int VISUAL_QUEUE_LENGTH = 12;

    private final URI uri;
    private final RoomServer localServer;
    private final boolean p2p;
    private final Dialer dialer;
    private final LuaMods.ClientRoom luaRoom;
    private final String version;
    private final String name;
    private final int heroClass;
    private final String archetypeId;
    private final ArrayDeque<Wire.Message> chat = new ArrayDeque<>();
    private List<Wire.Message> messageView = Collections.emptyList();
    private long messageSequence;
    private final Set<String> packIds = new HashSet<>();
    private final Map<String, byte[]> loadingTextures = new LinkedHashMap<>();
    private final Map<String, byte[]> loadingAssets = new LinkedHashMap<>();
    private final Wire.MarkCell[] marks = new Wire.MarkCell[Wire.MAX_PLAYERS];
    private final long[] markExpires = new long[Wire.MAX_PLAYERS];
    private Map<String, byte[]> textures = Collections.emptyMap();
    private Map<String, byte[]> assets = Collections.emptyMap();
    private Attempt attempt;
    private NettyTransport.Peer peer;
    private String token = "";
    private String status = "Connecting";
    private int playerId;
    private long retryAt;
    private long disconnectedAt;
    private long deadline;
    private long nextPing;
    private long lastPing;
    private long pingMillis = -1;
    private int transferBytes;
    private LuaRoomPacks.Budget packBudget = new LuaRoomPacks.Budget();
    private Download download;
    private Wire.RoomState roomState;
    private Wire.Snapshot snapshot;
    private MirrorState mirror;
    private final ArrayDeque<MirrorState> visualQueue = new ArrayDeque<>(VISUAL_QUEUE_LENGTH);
    private Wire.Prompt prompt;
    private long snapshotReceived;
    private int answeredPrompt;
    private int quickslotInFlight;
    private Wire.ModMismatch modMismatch;
    private List<Wire.VacantSeat> seatOffer;
    private Wire.MemberProfile inspectedProfile;
    private long inspectedProfileSequence;
    private boolean welcomed;
    private boolean ready;
    private boolean joined;
    private boolean everJoined;
    private boolean stopped;
    private Throwable protocolFailure;

    /** Creating a client opts into this room's temporary presentation asset download. */
    public RoomClient(URI endpoint, String gameVersion, String name, int heroClass) {
        this(endpoint, gameVersion, name, heroClass, null);
    }

    RoomClient(URI endpoint, String gameVersion, String name, int heroClass, RoomServer localServer) {
        this(endpoint, gameVersion, name, heroClass, localServer, null, null, false);
    }

    RoomClient(URI endpoint, String gameVersion, String name, int heroClass, RoomServer localServer,
               DiscoveryCache cache, DiscoveryOptions options, boolean publicAddress) {
        this(endpoint, gameVersion, name, heroClass, localServer, (listener, stage) -> {
            if (isP2p(endpoint)) {
                return P2pRooms.connect(endpoint, cache == null ? DiscoveryCache.game() : cache,
                        options == null ? DiscoveryOptions.defaults() : options, listener, stage);
            }
            if (!publicAddress) return NettyTransport.connect(endpoint, Wire.MAX_FRAME, listener);
            DiscoveryCache trust = cache == null ? DiscoveryCache.game() : cache;
            String host = endpoint.getHost();
            if (host == null || trust.blocked(host)) throw new IOException("Public room address is not allowed");
            for (InetSocketAddress safe : new AddressGuard().resolve(host, endpoint.getPort())) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Room connection cancelled");
                if (!trust.blocked(safe.getAddress().getHostAddress())) {
                    return NettyTransport.connect(endpoint, safe, Wire.MAX_FRAME, listener);
                }
            }
            throw new IOException("Public room address is not allowed");
        });
    }

    @FunctionalInterface
    interface Dialer {
        NettyTransport.Endpoint connect(NettyTransport.Listener listener, Consumer<String> stage) throws IOException;
    }

    private static boolean isP2p(URI endpoint) {
        return endpoint != null && "p2p".equalsIgnoreCase(endpoint.getScheme());
    }

    RoomClient(URI endpoint, String gameVersion, String name, int heroClass, RoomServer localServer, Dialer dialer) {
        this.localServer = localServer;
        uri = endpoint;
        this.dialer = dialer;
        p2p = localServer == null && isP2p(endpoint);
        version = RoomRules.gameVersion(gameVersion);
        this.name = name.trim();
        this.heroClass = heroClass;
        archetypeId = heroClass == Wire.MODDED_HERO ? HeroArchetypes.configuredId() : "";
        if (version.isEmpty() || !RoomRules.name(this.name) || HeroArchetypes.roomClass(heroClass) == null) {
            throw new IllegalArgumentException("Choose a valid player name and class");
        }
        luaRoom = LuaMods.beginClientRoom();
        try {
            Wire.validateRequiredMods(luaRoom.requiredMods());
            connect(System.nanoTime());
        } catch (IOException error) {
            luaRoom.close();
            throw new IllegalArgumentException(error.getMessage(), error);
        } catch (RuntimeException | LinkageError error) {
            luaRoom.close();
            throw error;
        }
    }

    public Wire.Snapshot snapshot() { return snapshot; }
    int run() { return roomState == null ? 0 : roomState.run; }
    boolean inLobby() { return roomState != null && roomState.phase == Wire.Phase.LOBBY; }
    boolean playing() { return roomState != null && roomState.phase == Wire.Phase.PLAYING; }
    boolean defeated() { return roomState != null && roomState.phase == Wire.Phase.DEFEATED; }
    boolean leader() { return joined && roomState != null && roomState.leaderId == playerId; }
    MirrorState mirror() { return mirror; }

    MirrorState nextVisualMirror(MirrorState applied) {
        if (mirror == null || applied == null || mirror.depth != applied.depth || mirror.branch != applied.branch) return mirror;
        while (!visualQueue.isEmpty() && visualQueue.peekFirst().revision <= applied.revision) visualQueue.removeFirst();
        return visualQueue.isEmpty() ? mirror : visualQueue.peekFirst();
    }

    // nextVisualMirror already pruned revisions through the same-floor playback cursor.
    int visualBacklog() { return visualQueue.size(); }

    int pendingVisualBacklog(MirrorState applied) {
        if (mirror == null || mirror == applied) return 0;
        if (applied == null || mirror.depth != applied.depth || mirror.branch != applied.branch) return 1;
        // Once playback has pruned the queue, only its last commit can still be at the head.
        MirrorState first = visualQueue.peekFirst();
        return visualQueue.size() - (first == applied ? 1 : 0);
    }

    Wire.Prompt prompt() { return prompt; }
    public Wire.Member member() {
        if (snapshot != null) for (int i = 0; i < snapshot.members.size(); i++) {
            Wire.Member member = snapshot.members.get(i);
            if (member.id == playerId) return member;
        }
        return null;
    }
    public boolean deciding() {
        Wire.Member member = member();
        if (!joined || !playing() || member == null || snapshot.round == 0) return false;
        if (prompt != null && answeredPrompt == prompt.id) return false;
        return member.decision == Wire.Decision.THINKING || member.decision == Wire.Decision.WAIT_ME
                || member.decision == Wire.Decision.READY;
    }
    public int remainingMillis() {
        if (!joined || snapshot == null) return 0;
        long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - snapshotReceived);
        return (int) Math.max(0, snapshot.remainingMillis - elapsed);
    }
    public int memberRemainingMillis(Wire.Member member) {
        if (!joined || snapshot == null || member == null || member.remainingMillis <= 0) return 0;
        long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - snapshotReceived);
        return (int) Math.max(0, member.remainingMillis - elapsed);
    }
    Wire.MemberProfile inspectedProfile() { return inspectedProfile; }
    long inspectedProfileSequence() { return inspectedProfileSequence; }
    public int playerId() { return playerId; }
    public boolean joined() { return joined; }
    public String status() { return status; }
    public long pingMillis() { return pingMillis; }
    URI endpoint() { return uri; }
    int sharedLuaCount() { return packIds.size() - (packIds.contains(LuaRoomPacks.WEAPON_TEXTURES) ? 1 : 0); }
    boolean local() { return localServer != null; }
    boolean presentationPending() {
        return local() ? localServer.localTurnPending() : attempt != null
                && attempt.decodingMirrorRevision > (mirror == null ? 0 : mirror.revision);
    }
    boolean stopped() { return stopped; }
    Throwable protocolFailure() { return protocolFailure; }
    long messageSequence() { return messageSequence; }
    public List<Wire.Message> messages() {
        if (messageView == null) messageView = Collections.unmodifiableList(new ArrayList<>(chat));
        return messageView;
    }
    byte[] itemTexture(String contentId) { return textures.get(contentId); }
    byte[] assetTexture(String qualifiedPath) { return assets.get(qualifiedPath); }
    boolean hasMatchedAsset(String path) { return luaRoom.hasMatchedAsset(path); }

    Wire.MarkCell mapMark(int color, long now) {
        return joined && now - markExpires[color] < 0 ? marks[color] : null;
    }

    private void clearMarks() {
        Arrays.fill(marks, null);
    }

    public void tick() {
        if (stopped) return;
        if (localServer != null && localServer.closed()) {
            fail(localServer.failure() != null ? localServer.failure() : "Room closed");
            return;
        }
        long now = System.nanoTime();
        if (disconnectedAt != 0 && now - disconnectedAt >= RoomRules.RECONNECT_NANOS) {
            fail("The reconnect window has expired");
            return;
        }
        if (attempt == null) {
            if (now >= retryAt) connect(now);
            return;
        }
        try {
            // Network callbacks publish only to their own attempt. Once room protocol starts,
            // its status wins even if the dialer reports a late stage.
            String stage = attempt.stage;
            if (stage != null && !welcomed && !attempt.seatOffered) status = stage;
            for (int i = 0; attempt != null && i < 24; i++) {
                Event event = attempt.events.poll();
                if (event == null) break;
                if (event.kind == Event.OPEN) {
                    peer = event.peer;
                    if (p2p) deadline = now + RoomRules.PACK_DEADLINE_NANOS;
                    send(new Wire.Hello(Wire.VERSION, version, name, token, heroClass, archetypeId, luaRoom.requiredMods()));
                } else if (event.kind == Event.CLOSED) {
                    offline(now, "Disconnected");
                } else if (event.kind == Event.LOCAL_SNAPSHOT || event.kind == Event.LOCAL_MIRROR) {
                    if (!local() || event.peer != peer) throw new IOException("Invalid local room frame");
                    if (event.kind == Event.LOCAL_SNAPSHOT) {
                        accept((Wire.Snapshot) event.data, now);
                    } else {
                        long start = FrameTrace.begin();
                        try {
                            LocalMirror frame = (LocalMirror) event.data;
                            checkMirror(frame.revision, frame.depth, frame.branch);
                            acceptMirror(MirrorState.applyLocal(mirror, frame, luaRoom.matchedMods()), frame.baseRevision);
                            deadline = now + RoomRules.IDLE_NANOS;
                        } finally {
                            FrameTrace.end(FrameTrace.Phase.MIRROR_INGEST, start);
                        }
                    }
                } else if (event.kind == Event.REMOTE_MIRROR) {
                    if (event.peer != peer) throw new IOException("Unexpected mirror peer");
                    MirrorState next = (MirrorState) event.data;
                    checkMirror(next.revision, next.depth, next.branch);
                    acceptMirror(next, next.baselineRevision == next.revision ? 0 : next.baselineRevision);
                    deadline = now + RoomRules.IDLE_NANOS;
                } else if (event.kind == Event.INVALID) {
                    throw new IOException("Invalid room packet", (Throwable) event.data);
                } else {
                    accept(event.kind == Event.DATA ? Wire.decode((byte[]) event.data) : (Wire.Packet) event.data, now);
                }
            }
            if (attempt == null) return;
            if (attempt.failure != null) {
                if (!p2p && attempt.failure instanceof IllegalArgumentException) fail("Expected tcp://host:port or ws://host:port/spd");
                else offline(now, STRICT_NAT.equals(attempt.stage) ? STRICT_NAT : "Cannot reach the room");
                return;
            }
            if (download != null && download.validating && download.done) finishDownload();
            if (now >= deadline) offline(now, "Room connection timed out");
            else if (joined && now >= nextPing) ping();
        } catch (IOException | RuntimeException e) {
            protocolFailure = e;
            fail("Invalid room protocol or unsupported presentation pack");
        }
    }

    private void accept(Wire.Packet packet, long now) throws IOException {
        if (packet instanceof Wire.ModMismatch) {
            if (welcomed) throw new IOException("Unexpected required Lua mismatch");
            rejectMods((Wire.ModMismatch) packet);
        } else if (packet instanceof Wire.Error) {
            String text = ((Wire.Error) packet).reason;
            if (!RoomRules.chat(text)) throw new IOException("Invalid error text");
            if (joined) {
                answeredPrompt = 0;
                quickslotInFlight = 0;
                status = text;
                addMessage(new Wire.Message(0, "Room", text));
            } else fail(text);
        } else if (!welcomed) {
            if (packet instanceof Wire.SeatOffer) {
                if (!token.isEmpty()) throw new IOException("Unexpected seat offer during resume");
                seatOffer = ((Wire.SeatOffer) packet).seats;
                attempt.seatOffered = true;
                deadline = now + RoomRules.PACK_DEADLINE_NANOS;
                status = "Choose a vacant hero";
                return;
            }
            if (!(packet instanceof Wire.Welcome)) throw new IOException("Expected welcome");
            seatOffer = null;
            Wire.Welcome hello = (Wire.Welcome) packet;
            if (!RoomRules.token(hello.resumeToken) || (!token.isEmpty() && (!token.equals(hello.resumeToken)
                    || playerId != hello.playerId))) throw new IOException("Unexpected room identity");
            Wire.ModMismatch mismatch = RoomRules.requiredModMismatch(hello.requiredMods, luaRoom.requiredMods());
            if (mismatch != null) {
                rejectMods(mismatch);
                return;
            }
            luaRoom.markMatched();
            playerId = hello.playerId;
            token = hello.resumeToken;
            welcomed = true;
        } else if (!ready) {
            if (packet instanceof Wire.PackStart && download == null) {
                Wire.PackStart pack = (Wire.PackStart) packet;
                boolean textures = LuaRoomPacks.WEAPON_TEXTURES.equals(pack.id);
                if (!LuaRoomPacks.isPackId(pack.id) || luaRoom.requiredMods().containsKey(pack.id)
                        || (!textures && sharedLuaCount() >= LuaRoomPacks.MAX_PACKS)
                        || !packIds.add(pack.id) || pack.length > LuaRoomPacks.MAX_TRANSFER_BYTES - transferBytes) {
                    throw new IOException("Invalid room pack declaration");
                }
                transferBytes += pack.length;
                download = new Download(pack, packBudget);
                status = "Validating room presentation assets";
            } else if (packet instanceof Wire.PackData && download != null && !download.validating) {
                receive((Wire.PackData) packet);
            } else if (packet instanceof Wire.PacksDone && download == null) {
                textures = Collections.unmodifiableMap(new LinkedHashMap<>(loadingTextures));
                loadingTextures.clear();
                assets = Collections.unmodifiableMap(new LinkedHashMap<>(loadingAssets));
                loadingAssets.clear();
                ready = true;
                deadline = now + RoomRules.IDLE_NANOS;
                send(new Wire.Ready());
            } else throw new IOException("Invalid pack sequence");
        } else {
            deadline = now + RoomRules.IDLE_NANOS;
            if (packet instanceof Wire.RoomState) {
                acceptRoomState((Wire.RoomState) packet);
            } else if (packet instanceof Wire.Snapshot) {
                Wire.Snapshot next = (Wire.Snapshot) packet;
                if (roomState == null || inLobby() != (next.depth == 0)
                        || defeated() && next.round != 0) throw new IOException("Snapshot does not match room phase");
                if (!joined || snapshot == null || snapshot.revision < next.revision) {
                    if (!joined) nextPing = now;
                    if (snapshot == null || snapshot.depth != next.depth || snapshot.branch != next.branch) {
                        clearMarks();
                        clearPrompt();
                    }
                    snapshot = next;
                    snapshotReceived = now;
                }
                joined = true;
                everJoined = true;
                disconnectedAt = 0;
            } else if (packet instanceof Wire.Prompt && joined && !inLobby()) {
                Wire.Prompt next = (Wire.Prompt) packet;
                prompt = !playing() || next.id == 0 ? null : next;
                if (prompt == null) answeredPrompt = 0;
            } else if (packet instanceof Wire.Message) {
                Wire.Message message = (Wire.Message) packet;
                if (!RoomRules.name(message.name) || !RoomRules.chat(message.text)) throw new IOException("Invalid chat message");
                addMessage(message);
            } else if (packet instanceof Wire.Pong && joined) {
                if (((Wire.Pong) packet).token == lastPing) pingMillis = TimeUnit.NANOSECONDS.toMillis(now - lastPing);
            } else if (packet instanceof Wire.MapMark && joined) {
                Wire.MapMark mark = (Wire.MapMark) packet;
                if (playing() && visibleMarkCell(mark.target.depth, mark.target.branch, mark.target.cell)) {
                    for (Wire.Member member : snapshot.members) {
                        if (member.id != mark.playerId) continue;
                        marks[member.color] = mark.target;
                        markExpires[member.color] = now + MARK_LIFETIME;
                        break;
                    }
                }
            } else if (packet instanceof Wire.MemberProfile && joined) {
                inspectedProfile = (Wire.MemberProfile) packet;
                inspectedProfileSequence++;
            } else throw new IOException("Invalid server packet");
        }
    }

    private void checkMirror(int revision, int depth, int branch) throws IOException {
        if (!joined || snapshot == null || snapshot.depth != depth || snapshot.branch != branch
                || snapshot.revision != revision) throw new IOException("Native state and room snapshot do not match");
    }

    private void acceptMirror(MirrorState next, int baseRevision) {
        mirror = next;
        if (baseRevision == 0) visualQueue.clear();
        if (visualQueue.size() == VISUAL_QUEUE_LENGTH) visualQueue.removeFirst();
        visualQueue.addLast(mirror);
    }

    private void acceptRoomState(Wire.RoomState next) throws IOException {
        Wire.RoomState previous = roomState;
        if (previous != null && next.run < previous.run) throw new IOException("Stale room state");
        roomState = next;
        boolean newRun = previous == null || previous.run != next.run;
        boolean phaseChanged = previous == null || previous.phase != next.phase;
        if (newRun || phaseChanged && inLobby()) {
            snapshot = null;
            clearRunView();
        } else if (phaseChanged && defeated()) {
            clearMarks();
            clearPrompt();
        }
        if (!joined || newRun || phaseChanged) status = inLobby() ? "Lobby" : defeated() ? "Defeated" : "Playing";
    }

    private void receive(Wire.PackData data) throws IOException {
        Download pack = download;
        int wanted = Math.min(Wire.CHUNK_SIZE, pack.bytes.length - pack.offset);
        if (data.offset != pack.offset || data.data.length != wanted) throw new IOException("Noncontiguous pack data");
        System.arraycopy(data.data, 0, pack.bytes, pack.offset, wanted);
        pack.offset += wanted;
        if (pack.offset == pack.bytes.length) {
            pack.validating = true;
            background("spd-room-assets", pack::validate);
        } else send(new Wire.PackAck(pack.offset));
    }

    private void finishDownload() throws IOException {
        Download pack = download;
        if (pack.failure != null) throw pack.failure;
        for (Map.Entry<String, byte[]> texture : pack.textures.entrySet()) {
            String path = LuaRoomPacks.assetPath(texture.getKey());
            Map<String, byte[]> destination = path == null ? loadingTextures : loadingAssets;
            if (destination.putIfAbsent(path == null ? texture.getKey() : path, texture.getValue()) != null) {
                throw new IOException("Duplicate room texture: " + texture.getKey());
            }
        }
        download = null;
        send(new Wire.PackAck(pack.offset));
    }

    public void action(Wire.Command command, int target) {
        action(command, target, null);
    }

    public void nativeCell(int cell) { action(Wire.Command.NATIVE_CELL, cell); }

    public void itemAction(int itemId, String action) { action(Wire.Command.ITEM_ACTION, itemId, action); }

    void itemAction(int itemId, String action, int openerId) {
        action(Wire.Command.ITEM_ACTION, itemId, action, openerId);
    }

    boolean quickslotInFlight(int openerId) { return quickslotInFlight == openerId; }

    void bindQuickslot(int slot, int itemId) {
        if (deciding()) submit(new Wire.BindQuickslot(snapshot.round, snapshot.depth, snapshot.branch, slot, itemId));
    }

    public void rest(boolean untilHealthy) { action(Wire.Command.REST, untilHealthy ? 1 : 0); }

    public void search() { action(Wire.Command.SEARCH, 0); }

    public void cancel() { action(Wire.Command.CANCEL, 0); }

    public void follow(int seatId) { action(Wire.Command.FOLLOW, seatId); }

    public void gotoCell(int cell) { action(Wire.Command.GOTO_CELL, cell); }

    public void swap(int seatId) { action(Wire.Command.SWAP, seatId); }

    void setActivity(Wire.Activity activity) {
        if (joined && playing()) submit(new Wire.SetActivity(activity));
    }

    void inspectMember(int seatId) {
        if (joined && playing() && seatId > 0) submit(new Wire.InspectMember(seatId));
    }

    void activateSkill(int buffId) { action(Wire.Command.ACTIVATE_SKILL, buffId); }

    void respond(Wire.Prompt current, int target) {
        if (current == prompt) action(Wire.Command.PROMPT_RESPONSE, target, Integer.toString(current.id));
    }

    public void talent(String vanillaTalentName) {
        if (deciding()) submit(new Wire.Action(snapshot.round, snapshot.depth, snapshot.branch,
                Wire.Command.TALENT, 0, vanillaTalentName));
    }

    private void action(Wire.Command command, int target, String token) {
        action(command, target, token, 0);
    }

    private void action(Wire.Command command, int target, String token, int openerId) {
        if (!deciding()) return;
        try {
            send(new Wire.Action(snapshot.round, snapshot.depth, snapshot.branch, command, target, token, openerId));
            quickslotInFlight = openerId;
            if (command == Wire.Command.PROMPT_RESPONSE && prompt != null) answeredPrompt = prompt.id;
        } catch (IOException e) {
            status = "Invalid local room command";
        }
    }

    public void waitMe(boolean lock) {
        if (deciding()) submit(new Wire.WaitMe(snapshot.round, snapshot.depth, snapshot.branch, lock));
    }
    public void start() { if (inLobby() && leader()) submit(new Wire.Start()); }

    void chooseAfterDefeat(int run, Wire.DefeatAction action) {
        if (defeated() && leader() && run == run()) submit(new Wire.DefeatChoice(run, action));
    }

    public void chat(String text) {
        String clean = text.trim();
        if (joined && RoomRules.chat(clean)) submit(new Wire.Chat(clean));
    }

    public void ping() {
        if (!joined) return;
        long now = System.nanoTime();
        lastPing = now;
        nextPing = now + PING_INTERVAL;
        submit(new Wire.Ping(now));
    }

    void markCell(int cell) {
        if (joined && playing() && snapshot != null && visibleMarkCell(snapshot.depth, snapshot.branch, cell)) {
            submit(new Wire.MarkCell(snapshot.depth, snapshot.branch, cell));
        }
    }

    private boolean visibleMarkCell(int depth, int branch, int cell) {
        return snapshot != null && snapshot.depth == depth && snapshot.branch == branch
                && cell >= 0 && cell < snapshot.visible.length && snapshot.visible[cell] != 0;
    }

    private void submit(Wire.Packet packet) {
        try {
            send(packet);
        } catch (IOException e) {
            status = "Invalid local room command";
        }
    }

    private void send(Wire.Packet packet) throws IOException {
        if (peer != null) {
            peer.send(Wire.encode(packet));
            if (packet instanceof Wire.Action) FrameTrace.add(FrameTrace.Value.ACTION_SUBMITS, 1);
        }
    }

    private void addMessage(Wire.Message message) {
        if (chat.size() == LOG_LENGTH) chat.removeFirst();
        chat.addLast(message);
        messageView = null;
        messageSequence++;
    }

    private void connect(long now) {
        Attempt opening = new Attempt(local(), luaRoom.requiredMods());
        attempt = opening;
        deadline = now + (p2p ? P2P_CONNECT_TIMEOUT : RoomRules.PACK_DEADLINE_NANOS);
        if (p2p) status = GATHERING;
        if (local()) opening.connect((listener, stage) -> localServer.connectLocal(opening));
        else opening.start(dialer);
    }

    private void offline(long now, String cause) {
        resetConnection();
        if (everJoined) {
            if (disconnectedAt == 0) disconnectedAt = now;
            status = cause + "; reconnecting";
            retryAt = now + RETRY;
        } else fail(cause);
    }

    Wire.ModMismatch modMismatch() { return modMismatch; }

    List<Wire.VacantSeat> seatOffer() { return seatOffer; }

    void claimSeat(int seatId) {
        if (!welcomed && seatOffer != null && peer != null && seatId > 0) {
            seatOffer = null;
            status = "Taking over hero";
            deadline = System.nanoTime() + RoomRules.PACK_DEADLINE_NANOS;
            submit(new Wire.ClaimSeat(seatId));
        }
    }

    private void rejectMods(Wire.ModMismatch mismatch) {
        modMismatch = mismatch;
        fail("Required Lua mods do not match");
    }

    private void fail(String message) {
        close();
        status = message;
    }

    private void resetConnection() {
        if (attempt != null) attempt.close();
        attempt = null;
        peer = null;
        joined = ready = welcomed = false;
        seatOffer = null;
        luaRoom.clearMatch();
        pingMillis = -1;
        nextPing = 0;
        download = null;
        clearRunView();
        transferBytes = 0;
        packBudget = new LuaRoomPacks.Budget();
        packIds.clear();
        loadingTextures.clear();
        loadingAssets.clear();
    }

    private void clearRunView() {
        clearMarks();
        mirror = null;
        visualQueue.clear();
        clearPrompt();
    }

    private void clearPrompt() {
        prompt = null;
        answeredPrompt = 0;
        quickslotInFlight = 0;
    }

    @Override public void close() {
        stopped = true;
        resetConnection();
        token = "";
        textures = Collections.emptyMap();
        assets = Collections.emptyMap();
        snapshot = null;
        roomState = null;
        chat.clear();
        messageView = Collections.emptyList();
        status = "Room closed";
        luaRoom.close();
    }

    private static void background(String name, Runnable task) {
        Thread worker = new Thread(task, name);
        worker.setDaemon(true);
        worker.start();
    }

    private static final class Event {
        static final int OPEN = 0, CLOSED = 1, DATA = 2, LOCAL_SNAPSHOT = 3, LOCAL_MIRROR = 4;
        static final int PACKET = 5, REMOTE_MIRROR = 6, INVALID = 7;
        final int kind;
        final NettyTransport.Peer peer;
        final Object data;
        Event(int kind, NettyTransport.Peer peer, Object data) {
            this.kind = kind;
            this.peer = peer;
            this.data = data;
        }
    }

    private static final class Attempt implements RoomServer.LocalListener {
        // Raw network frames may burst. Backpressure stays here, never on the render thread.
        final ArrayBlockingQueue<Event> events;
        private final ArrayBlockingQueue<Event> raw;
        private final Thread decoder;
        private final Map<String, String> requiredMods;
        volatile Exception failure;
        volatile String stage;
        boolean seatOffered; // Render thread only.
        volatile int decodingMirrorRevision;
        private volatile boolean cancelled;
        private Thread connector;
        private NettyTransport.Endpoint endpoint;

        Attempt(boolean local, Map<String, String> requiredMods) {
            this.requiredMods = requiredMods;
            events = new ArrayBlockingQueue<>(local ? 24 : 8);
            raw = local ? null : new ArrayBlockingQueue<>(24);
            decoder = local ? null : new Thread(this::decode, "spd-room-decode");
            if (decoder != null) decoder.setDaemon(true);
        }

        private void decode() {
            MirrorState baseline = null;
            Wire.RoomState state = null;
            boolean matched = false;
            try {
                while (!cancelled) {
                    Event event = raw.take();
                    if (event.kind != Event.DATA) {
                        events.put(event);
                        if (event.kind == Event.CLOSED) return;
                        continue;
                    }
                    try {
                        Wire.Packet packet = Wire.decode((byte[]) event.data);
                        if (!matched) {
                            if (packet instanceof Wire.Welcome) {
                                matched = requiredMods.equals(((Wire.Welcome) packet).requiredMods);
                            } else if (packet instanceof Wire.SeatOffer) {
                                events.put(new Event(Event.PACKET, event.peer, packet));
                                continue;
                            } else if (!(packet instanceof Wire.Error) && !(packet instanceof Wire.ModMismatch)) {
                                throw new IOException("Expected required Lua manifest");
                            }
                            events.put(new Event(Event.PACKET, event.peer, packet));
                            if (!matched) return; // The owner reports the rejection; do not decode further frames.
                            continue;
                        }
                        if (packet instanceof Wire.Mirror) {
                            Wire.Mirror frame = (Wire.Mirror) packet;
                            decodingMirrorRevision = frame.revision;
                            baseline = MirrorState.prepareRemote(baseline, frame, requiredMods.keySet());
                            events.put(new Event(Event.REMOTE_MIRROR, event.peer, baseline));
                        } else {
                            if (packet instanceof Wire.RoomState) {
                                Wire.RoomState next = (Wire.RoomState) packet;
                                if (state == null || state.run != next.run
                                        || next.phase == Wire.Phase.LOBBY && state.phase != next.phase) baseline = null;
                                state = next;
                            }
                            events.put(new Event(Event.PACKET, event.peer, packet));
                        }
                    } catch (IOException | RuntimeException | LinkageError e) {
                        events.put(new Event(Event.INVALID, event.peer, e));
                        return;
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        void start(Dialer dialer) {
            decoder.start();
            connector = new Thread(() -> connect(dialer), "spd-room-connect");
            connector.setDaemon(true);
            connector.start();
        }

        void connect(Dialer dialer) {
            try {
                NettyTransport.Endpoint opened = dialer.connect(this, text -> stage = text);
                synchronized (this) {
                    if (!cancelled) {
                        endpoint = opened;
                        return;
                    }
                }
                opened.close();
            } catch (IOException | RuntimeException e) {
                failure = e;
            }
        }

        void close() {
            NettyTransport.Endpoint opened;
            synchronized (this) {
                cancelled = true;
                opened = endpoint;
                endpoint = null;
            }
            if (connector != null) connector.interrupt();
            if (decoder != null) {
                decoder.interrupt();
                raw.clear();
            }
            events.clear();
            if (opened != null) opened.close();
        }

        @Override public void opened(NettyTransport.Peer peer) { enqueue(peer, Event.OPEN, null); }
        @Override public void received(NettyTransport.Peer peer, byte[] payload) { enqueue(peer, Event.DATA, payload); }
        @Override public void closed(NettyTransport.Peer peer) { enqueue(peer, Event.CLOSED, null); }
        @Override public boolean receivedLocalPacket(NettyTransport.Peer peer, byte[] payload) {
            return enqueue(peer, Event.DATA, payload);
        }
        @Override public boolean receivedSnapshot(NettyTransport.Peer peer, Wire.Snapshot snapshot) {
            return enqueue(peer, Event.LOCAL_SNAPSHOT, snapshot);
        }
        @Override public boolean receivedMirror(NettyTransport.Peer peer, LocalMirror frame) {
            return enqueue(peer, Event.LOCAL_MIRROR, frame);
        }

        private boolean enqueue(NettyTransport.Peer peer, int kind, Object payload) {
            if (cancelled) return false;
            if ((raw == null ? events : raw).offer(new Event(kind, peer, payload))) return !cancelled;
            failure = new IOException("Room inbox overflow"); // The close event may not fit either.
            peer.close();
            return false;
        }
    }

    private static final class Download {
        final String id;
        final byte[] hash;
        final byte[] bytes;
        final LuaRoomPacks.Budget budget;
        int offset;
        boolean validating;
        volatile boolean done;
        IOException failure;
        Map<String, byte[]> textures;

        Download(Wire.PackStart start, LuaRoomPacks.Budget budget) {
            id = start.id;
            hash = start.hash;
            this.budget = budget;
            bytes = new byte[start.length];
        }

        void validate() {
            try {
                if (!MessageDigest.isEqual(hash, RoomRules.sha256(bytes))) throw new IOException("Room archive checksum mismatch");
                textures = LuaRoomPacks.receive(id, bytes, budget);
            } catch (IOException | RuntimeException e) {
                failure = new IOException("Room rejected invalid presentation assets", e);
            } finally {
                done = true;
            }
        }
    }
}
