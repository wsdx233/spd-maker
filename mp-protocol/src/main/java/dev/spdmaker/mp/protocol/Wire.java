package dev.spdmaker.mp.protocol;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Codec for one complete multiplayer packet payload. The transport supplies frame boundaries;
 * connection state, packet direction, and compatibility checks belong to the endpoints.
 *
 * <p>A packet starts with its type ID. Fields follow constructor order. Nonnegative ints and
 * length/count prefixes are minimal unsigned base-128 VarInts (least significant group first).
 * Strings are byte-length-prefixed UTF-8. Booleans use one byte (0 or 1), and signed long tokens
 * use eight big-endian bytes. A pack hash is fixed at 32 bytes, pack data has a byte count, and
 * tile byte count is implicit in the legacy snapshot dimensions. Mirror segments carry explicit
 * compressed and uncompressed byte lengths.</p>
 *
 * <p>Byte arrays in DTOs are owned data, exposed without defensive copies. Constructors take
 * ownership of supplied arrays; callers must not mutate them or arrays exposed by a DTO.
 * Decoding copies payload bytes into fresh DTO-owned arrays, independently of the input frame.
 * DTO lists are immutable and detached from caller-owned list storage.</p>
 */
public final class Wire {
    public static final int VERSION = 35; // Per-enemy contact bubbles, full-item gift splitting, downed teammate arrows.
    public static final int MAX_REQUIRED_MODS = 64;
    private static final int MAX_LUA_ID = 64;
    private static final Pattern LUA_ID = Pattern.compile("[a-z][a-z0-9_-]*");
    private static final Pattern LUA_DIGEST = Pattern.compile("[0-9a-f]{64}");
    public static final int MAX_FRAME = 128 * 1024;
    public static final int MAX_STATUS_FRAME = 1024;
    private static final int MAX_STATUS_GAME_VERSION = 32;
    private static final int MAX_STATUS_ROOM_NAME = 64;
    public static final int CHUNK_SIZE = 32 * 1024;
    public static final int MAX_PACK = 64 * 1024 * 1024;
    public static final int MAX_PLAYERS = 4;
    public static final int MODDED_HERO = 6;
    public static final int DECISION_MILLIS = 5000;
    public static final int WAIT_ME_MILLIS = 30000;
    public static final int WAIT_ME_ROUNDS = 5;
    public static final int MAX_PREVIEW_STEPS = 64;
    public static final int MAX_EFFECTS = 128;
    /** Maximum segment count in a mirror packet; also the highest valid segment ID. */
    public static final int MAX_MIRROR_SEGMENTS = 32;
    /** Aggregate gzip bytes per mirror packet, leaving room for headers within MAX_FRAME. */
    public static final int MAX_MIRROR_COMPRESSED_BYTES = 120 * 1024;
    /** Aggregate uncompressed bytes per mirror packet. */
    public static final int MAX_MIRROR_UNCOMPRESSED_BYTES = 4 * 1024 * 1024;
    public static final int MAX_ITEM_ACTION_BYTES = 128;
    public static final int MAX_PROMPT_OPTIONS = 12;
    public static final int MAX_PROMPT_ITEMS = 256;
    public static final int REWARD_CHOICES = 2;
    public static final int MAX_REWARD_BODY = 2048;
    public static final int MAX_REWARD_INFO = 4096;
    public static final int ENCHANTMENT_CHOICES = 3;
    public static final int MAX_ENCHANTMENT_INFO = 1024;
    private static final int MAX_ALCHEMY_SLOTS = 3;
    private static final int MAX_ALCHEMY_INFO = 4096;

    private static final int MAX_NAME = 96;
    private static final int MAX_TEXT = 512;
    private static final int MAX_REASON = 512;
    private static final int MAX_ID = 128;
    public static final int MAX_CONTENT_ID = 193;
    private static final int MAX_RESUME = 128;
    private static final int HASH_BYTES = 32;
    private static final int MAX_TILES = 16384;
    private static final int MAX_ENTITIES = 2048;
    private static final int MAX_INVENTORY = 256;
    private static final int MAX_EFFECT_ICON = 127;
    private static final int MAX_ITEM_IMAGE = 511;
    private static final int MIN_ENTITY_BYTES = 8;
    private static final int MIN_STACK_BYTES = 6;
    private static final int MIN_MEMBER_BYTES = 23;
    private static final int MIN_EFFECT_BYTES = 2;
    public static final int MAX_PROFILE_EQUIPMENT = 8;
    public static final int MAX_PROFILE_INFO = 1024;
    public static final int MAX_EFFECT_DESC = 512;

    private static final int HELLO = 1;
    private static final int WELCOME = 2;
    private static final int PACK_START = 3;
    private static final int PACK_DATA = 4;
    private static final int READY = 5;
    private static final int PACKS_DONE = 6;
    private static final int START = 7;
    private static final int ACTION = 8;
    private static final int SNAPSHOT = 9;
    private static final int CHAT = 10;
    private static final int MESSAGE = 11;
    private static final int PING = 12;
    private static final int PONG = 13;
    private static final int ERROR = 14;
    private static final int PACK_ACK = 15;
    private static final int WAIT_ME = 16;
    private static final int MIRROR = 17;
    private static final int PROMPT = 18;
    private static final int BIND_QUICKSLOT = 19;
    private static final int MARK_CELL = 20;
    private static final int MAP_MARK = 21;
    private static final int ROOM_STATE = 22;
    private static final int DEFEAT_CHOICE = 23;

    private static final int MOD_MISMATCH = 24;
    private static final int SEAT_OFFER = 25;
    private static final int CLAIM_SEAT = 26;
    private static final int SET_ACTIVITY = 27;
    private static final int INSPECT_MEMBER = 28;
    private static final int MEMBER_PROFILE = 29;
    private static final int STATUS_QUERY = 30;
    private static final int STATUS_REPLY = 31;
    private static final int MIN_VACANT_SEAT_BYTES = 11;
    // Type, version, identity strings, class, archetype, manifest count and entries.
    private static final int MAX_HELLO_FRAME = 1 + 5 + (2 + MAX_ID) + (1 + MAX_NAME)
            + (2 + MAX_RESUME) + 1 + (2 + MAX_ID) + 1 + MAX_REQUIRED_MODS * (2 + MAX_LUA_ID + 64);

    public static boolean isBoundedHelloFrame(byte[] frame) {
        return frame.length > 0 && frame.length <= MAX_HELLO_FRAME && frame[0] == HELLO;
    }

    /** Identifies a query by type only; decode still validates its entire payload. */
    public static boolean isStatusQueryFrame(byte[] frame) {
        return frame.length > 0 && frame[0] == STATUS_QUERY;
    }

    private Wire() {
    }

    public interface Packet {
    }

    public enum Mode {
        GROUP, SPLIT;

        private static final Mode[] CODES = values();
    }

    /** Usable stairs under the viewing hero, or NONE when no transition is available. */
    public enum Stair {
        NONE, UP, DOWN;

        private static final Stair[] CODES = values();
    }

    public enum Phase {
        LOBBY, PLAYING, DEFEATED;

        private static final Phase[] CODES = values();
    }

    public enum DefeatAction {
        RESTART, RETURN_TO_LOBBY;

        private static final DefeatAction[] CODES = values();
    }

    public enum Command {
        // Codes 3, 4, 5 and 9 were legacy commands; use NATIVE_CELL or ITEM_ACTION instead.
        MOVE(0), ATTACK(1), WAIT(2), DESCEND(6), SEARCH(7), ASCEND(8),
        NATIVE_CELL(10), ITEM_ACTION(11), REST(12), TALENT(13), PROMPT_RESPONSE(14), ACTIVATE_SKILL(15),
        OFFER_GIFT(16), REVIVE(17), CANCEL(18), FOLLOW(19), GOTO_CELL(20), SWAP(21);

        private static final Command[] CODES = values();
        private final int code;

        Command(int code) {
            this.code = code;
        }

        private static Command fromCode(int code) throws IOException {
            for (Command command : CODES) {
                if (command.code == code) return command;
            }
            throw new IOException("Unknown command: " + code);
        }
    }

    public enum Kind {
        PLAYER(0), MOB(1), HEAP(2), TOMB(3);

        private static final Kind[] CODES = values();
        private final int code;

        Kind(int code) {
            this.code = code;
        }

        private static Kind fromCode(int code) throws IOException {
            for (Kind kind : CODES) {
                if (kind.code == code) return kind;
            }
            throw new IOException("Unknown entity kind: " + code);
        }
    }

    public static final class Hello implements Packet {
        public final int version;
        public final String gameVersion;
        public final String name;
        public final String resumeToken;
        public final int heroClass;
        public final String archetypeId;
        public final Map<String, String> requiredMods;

        public Hello(int version, String gameVersion, String name, String resumeToken, int heroClass,
                     String archetypeId, Map<String, String> requiredMods) {
            this.version = version;
            this.gameVersion = gameVersion;
            this.name = name;
            this.resumeToken = resumeToken;
            this.heroClass = heroClass;
            this.archetypeId = archetypeId;
            this.requiredMods = immutableMods(requiredMods);
        }
    }

    public static final class StatusQuery implements Packet {
        public final long nonce;
        public final int clientProtocolVersion;

        public StatusQuery(long nonce, int clientProtocolVersion) {
            this.nonce = nonce;
            this.clientProtocolVersion = clientProtocolVersion;
        }
    }

    public static final class StatusReply implements Packet {
        public final long nonce;
        public final int protocolVersion;
        public final String gameVersion;
        public final String roomName;
        public final Mode mode;
        /** SYNC = 0, FLOW = 1. */
        public final int combatMode;
        public final Phase phase;
        public final int playerCount, maxPlayers, requiredModCount;
        public final boolean p2pAvailable;

        public StatusReply(long nonce, int protocolVersion, String gameVersion, String roomName, Mode mode,
                           int combatMode, Phase phase, int playerCount, int maxPlayers, int requiredModCount,
                           boolean p2pAvailable) {
            this.nonce = nonce;
            this.protocolVersion = protocolVersion;
            this.gameVersion = statusText(gameVersion, MAX_STATUS_GAME_VERSION);
            this.roomName = statusText(roomName, MAX_STATUS_ROOM_NAME);
            this.mode = mode;
            this.combatMode = combatMode;
            this.phase = phase;
            this.playerCount = playerCount;
            this.maxPlayers = maxPlayers;
            this.requiredModCount = requiredModCount;
            this.p2pAvailable = p2pAvailable;
        }
    }

    /** Truncate at a code point boundary using the wire's UTF-8 byte budget. */
    private static String statusText(String text, int maxBytes) {
        if (text == null) return "";
        StringBuilder cleaned = new StringBuilder(Math.min(text.length(), maxBytes));
        for (int i = 0, bytes = 0; i < text.length() && bytes < maxBytes;) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT
                    || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE) continue;
            bytes += cp <= 0x7f ? 1 : cp <= 0x7ff ? 2 : cp <= 0xffff ? 3 : 4;
            if (bytes > maxBytes) break;
            cleaned.appendCodePoint(cp);
        }
        return cleaned.toString();
    }

    public static final class Welcome implements Packet {
        public final int playerId;
        public final String resumeToken;
        public final Map<String, String> requiredMods;

        public Welcome(int playerId, String resumeToken, Map<String, String> requiredMods) {
            this.playerId = playerId;
            this.resumeToken = resumeToken;
            this.requiredMods = immutableMods(requiredMods);
        }
    }

    /** Required Lua differences, from the joining player's perspective. */
    public static final class ModMismatch implements Packet {
        public final List<String> missing, extra, changed;

        public ModMismatch(List<String> missing, List<String> extra, List<String> changed) {
            this.missing = Collections.unmodifiableList(new ArrayList<>(missing));
            this.extra = Collections.unmodifiableList(new ArrayList<>(extra));
            this.changed = Collections.unmodifiableList(new ArrayList<>(changed));
        }
    }

    /** Summary of one unoccupied hero seat offered for mid-game takeover. */
    public static final class VacantSeat {
        public final int id;
        public final String name;
        public final int heroClass;
        public final int armorTier;
        public final int level;
        public final int hp;
        public final int maxHp;
        public final int depth;
        public final int branch;
        public final int color;
        public final boolean alive;

        public VacantSeat(int id, String name, int heroClass, int armorTier, int level, int hp, int maxHp,
                          int depth, int branch, int color, boolean alive) {
            this.id = id;
            this.name = name;
            this.heroClass = heroClass;
            this.armorTier = armorTier;
            this.level = level;
            this.hp = hp;
            this.maxHp = maxHp;
            this.depth = depth;
            this.branch = branch;
            this.color = color;
            this.alive = alive;
        }
    }

    /** Server offer of vacant hero seats when a player joins an in-progress expedition. */
    public static final class SeatOffer implements Packet {
        public final List<VacantSeat> seats;

        public SeatOffer(List<VacantSeat> seats) {
            this.seats = Collections.unmodifiableList(new ArrayList<>(seats));
        }
    }

    /** Client selection of one vacant hero seat offered by {@link SeatOffer}. */
    public static final class ClaimSeat implements Packet {
        public final int seatId;

        public ClaimSeat(int seatId) {
            this.seatId = seatId;
        }
    }

    public static final class PackStart implements Packet {
        public final String id;
        public final int length;
        /** Owned 32-byte SHA-256 digest; do not modify. */
        public final byte[] hash;

        public PackStart(String id, int length, byte[] hash) {
            this.id = id;
            this.length = length;
            this.hash = hash;
        }
    }

    public static final class PackData implements Packet {
        public final int offset;
        /** Owned pack bytes; do not modify. */
        public final byte[] data;

        public PackData(int offset, byte[] data) {
            this.offset = offset;
            this.data = data;
        }
    }

    /** Client's contiguous byte offset after consuming a pack chunk. */
    public static final class PackAck implements Packet {
        public final int offset;

        public PackAck(int offset) {
            this.offset = offset;
        }
    }

    /** Sent by the client only, after Welcome and receipt of all packs. */
    public static final class Ready implements Packet {
        public Ready() {
        }
    }

    public static final class PacksDone implements Packet {
        public PacksDone() {
        }
    }

    public static final class Start implements Packet {
        public Start() {
        }
    }

    /** Authoritative room lifecycle and current leader; precedes the first snapshot of a new state. */
    public static final class RoomState implements Packet {
        public final Phase phase;
        /** Zero before the first expedition; increments each time a new dungeon is created. */
        public final int run;
        public final int leaderId;

        public RoomState(Phase phase, int run, int leaderId) {
            this.phase = phase;
            this.run = run;
            this.leaderId = leaderId;
        }
    }

    /** Leader's request for one specific defeated expedition, not a gameplay action. */
    public static final class DefeatChoice implements Packet {
        public final int run;
        public final DefeatAction action;

        public DefeatChoice(int run, DefeatAction action) {
            this.run = run;
            this.action = action;
        }
    }

    /**
     * Client intent for a particular decision window. Legacy commands keep their original encoding.
     * NATIVE_CELL targets a level cell (checked against the current floor by the server).
     * ITEM_ACTION targets a positive, viewer-local inventory ID followed by the exact, nonempty
     * UTF-8 action token (at most MAX_ITEM_ACTION_BYTES); the server rechecks ownership and offer.
     * A quickslot may supply a positive opener ID for the server to echo only on its CELL prompt.
     * REST targets 0 for a single rest, or 1 to use vanilla's full-rest entry point. SEARCH uses 0.
     * TALENT uses target 0 followed by the nonempty UTF-8 vanilla Talent enum name, with the same byte limit.
     * REVIVE targets the positive seat ID of the tomb's owner in the current decision window.
     */
    public static final class Action implements Packet {
        public final int round;
        public final int depth;
        public final int branch;
        public final Command command;
        public final int target;
        public final String token;
        public final int openerId;

        public Action(int round, int depth, int branch, Command command, int target) {
            this(round, depth, branch, command, target, null);
        }

        public Action(int round, int depth, int branch, Command command, int target, String token) {
            this(round, depth, branch, command, target, token, 0);
        }

        public Action(int round, int depth, int branch, Command command, int target, String token, int openerId) {
            this.round = round;
            this.depth = depth;
            this.branch = branch;
            this.command = command;
            this.target = target;
            this.token = token;
            this.openerId = openerId;
        }
    }

    /** Non-turn inventory command for the sender's current decision window. */
    public static final class BindQuickslot implements Packet {
        public final int round, depth, branch, slot, itemId;

        public BindQuickslot(int round, int depth, int branch, int slot, int itemId) {
            this.round = round;
            this.depth = depth;
            this.branch = branch;
            this.slot = slot;
            this.itemId = itemId;
        }
    }

    public enum PromptKind {
        NONE, CELL, ITEM, OPTIONS, SUBCLASS, ABILITY, BUY, SELL, ALCHEMY, ALCHEMY_ITEM, ALCHEMY_OPTIONS, UPGRADE, REWARD,
        ENCHANTMENT, AUGMENT, GHOST_OUTFIT, DIVINATION, GIFT_QUANTITY;

        private boolean hasSource() {
            return this == SUBCLASS || this == ABILITY || this == BUY || this == SELL || this == AUGMENT
                    || this == GHOST_OUTFIT || this == GIFT_QUANTITY;
        }
        public boolean alchemy() { return this == ALCHEMY || this == ALCHEMY_ITEM || this == ALCHEMY_OPTIONS; }
        private boolean hasOptions() { return this == OPTIONS || this == ALCHEMY_OPTIONS; }
        private boolean hasItems() { return this == ITEM || this == ALCHEMY_ITEM; }
    }

    /** Private seat state. id=0 clears a previously published prompt. */
    public static final class Prompt implements Packet {
        public final int id;
        public final PromptKind kind;
        public final String title, body;
        public final List<String> options;
        public final List<Integer> itemIds;
        /** Viewer-local item ID (the target for AUGMENT), or stock cell + 1 for BUY. */
        public final int sourceId;
        /** Echo of the quickslot action that directly opened this CELL prompt, or zero. */
        public final int openerId;
        public final Alchemy alchemy;
        public final Upgrade upgrade;
        public final Divination divination;
        /** In native button order. A response selects a 1-based slot, or 0 to dismiss. */
        public final List<RewardItem> rewards;
        /** Descriptions for the first three options of ENCHANTMENT; its last option is Cancel. */
        public final List<String> enchantmentInfo;

        public Prompt(int id, PromptKind kind, String title, String body, List<String> options, List<Integer> itemIds) {
            this(id, kind, title, body, options, itemIds, 0, null, null, Collections.emptyList(), Collections.emptyList());
        }

        public Prompt(int id, String title, int openerId) {
            this(id, PromptKind.CELL, title, "", Collections.emptyList(), Collections.emptyList(), 0, null, null,
                    Collections.emptyList(), Collections.emptyList(), null, openerId);
        }

        /** Progression uses native order. Trade uses 1 (buy/sell one), 2 (steal/sell all), or 0 (cancel). */
        public Prompt(int id, PromptKind kind, int sourceId) {
            this(id, kind, "", "", Collections.emptyList(), Collections.emptyList(), sourceId, null, null,
                    Collections.emptyList(), Collections.emptyList());
        }

        public Prompt(int id, Alchemy alchemy) {
            this(id, PromptKind.ALCHEMY, "", "", Collections.emptyList(), Collections.emptyList(), 0, alchemy, null,
                    Collections.emptyList(), Collections.emptyList());
        }

        public Prompt(int id, Upgrade upgrade) {
            this(id, PromptKind.UPGRADE, "", "", Collections.emptyList(), Collections.emptyList(), 0, null, upgrade,
                    Collections.emptyList(), Collections.emptyList());
        }

        public Prompt(int id, String title, String body, List<RewardItem> rewards) {
            this(id, PromptKind.REWARD, title, body, Collections.emptyList(), Collections.emptyList(), 0, null, null,
                    Collections.unmodifiableList(new ArrayList<>(rewards)), Collections.emptyList());
        }

        public Prompt(int id, String title, String body, List<String> options, List<String> enchantmentInfo) {
            this(id, PromptKind.ENCHANTMENT, title, body, options, Collections.emptyList(), 0, null, null,
                    Collections.emptyList(), Collections.unmodifiableList(new ArrayList<>(enchantmentInfo)));
        }

        public Prompt(int id, Divination divination) {
            this(id, PromptKind.DIVINATION, "", "", Collections.emptyList(), Collections.emptyList(), 0, null, null,
                    Collections.emptyList(), Collections.emptyList(), divination, 0);
        }

        private Prompt(int id, PromptKind kind, String title, String body, List<String> options, List<Integer> itemIds,
                       int sourceId, Alchemy alchemy, Upgrade upgrade, List<RewardItem> rewards, List<String> enchantmentInfo) {
            this(id, kind, title, body, options, itemIds, sourceId, alchemy, upgrade, rewards, enchantmentInfo, null, 0);
        }

        private Prompt(int id, PromptKind kind, String title, String body, List<String> options, List<Integer> itemIds,
                       int sourceId, Alchemy alchemy, Upgrade upgrade, List<RewardItem> rewards, List<String> enchantmentInfo,
                       Divination divination, int openerId) {
            this.id = id;
            this.kind = kind;
            this.title = title;
            this.sourceId = sourceId;
            this.openerId = openerId;
            this.body = body;
            this.options = Collections.unmodifiableList(new ArrayList<>(options));
            this.itemIds = Collections.unmodifiableList(new ArrayList<>(itemIds));
            this.alchemy = alchemy;
            this.upgrade = upgrade;
            this.divination = divination;
            this.rewards = rewards;
            this.enchantmentInfo = enchantmentInfo;
        }
    }

    public static final class Divination {
        public final int scrollImage;
        public final List<Discovery> items;

        public Divination(int scrollImage, List<Discovery> items) {
            this.scrollImage = scrollImage;
            this.items = Collections.unmodifiableList(new ArrayList<>(items));
        }
    }

    public static final class Discovery {
        public final int image;
        public final String titleKey, title;

        public Discovery(int image, String titleKey, String title) {
            this.image = image;
            this.titleKey = titleKey;
            this.title = title;
        }
    }

    /** Display-only snapshot. Reward objects never leave the authority. */
    public static final class RewardItem {
        public final int image;
        public final String title, info;

        public RewardItem(int image, String title, String info) {
            this.image = image;
            this.title = title;
            this.info = info;
        }
    }

    /** The source is a viewer-local inventory ID; zero denotes a consumed identification scroll. */
    public static final class Upgrade {
        public final int targetId, sourceId, detachedSprite;

        public Upgrade(int targetId, int sourceId, int detachedSprite) {
            this.targetId = targetId;
            this.sourceId = sourceId;
            this.detachedSprite = detachedSprite;
        }
    }

    /** Display data only. Item classes, recipes and mutations are never supplied by the client. */
    public static final class Alchemy {
        public final int energy, toolkitEnergy; // -1 means a pot, rather than a toolkit.
        public final boolean canRepeat;
        public final List<AlchemyItem> inputs;
        public final List<AlchemyOutput> outputs;
        public final List<Integer> eligible;

        public Alchemy(int energy, int toolkitEnergy, boolean canRepeat, List<AlchemyItem> inputs,
                       List<AlchemyOutput> outputs, List<Integer> eligible) {
            this.energy = energy;
            this.toolkitEnergy = toolkitEnergy;
            this.canRepeat = canRepeat;
            this.inputs = Collections.unmodifiableList(new ArrayList<>(inputs));
            this.outputs = Collections.unmodifiableList(new ArrayList<>(outputs));
            this.eligible = Collections.unmodifiableList(new ArrayList<>(eligible));
        }
    }

    public static final class AlchemyItem {
        public final int image, quantity;
        public final String title, info;

        public AlchemyItem(int image, int quantity, String title, String info) {
            this.image = image;
            this.quantity = quantity;
            this.title = title;
            this.info = info;
        }
    }

    public static final class AlchemyOutput {
        public final AlchemyItem item;
        public final int cost;

        public AlchemyOutput(AlchemyItem item, int cost) {
            this.item = item;
            this.cost = cost;
        }
    }

    /** Request extra decision time on this round; lock also applies to subsequent decisions. */
    public static final class WaitMe implements Packet {
        public final int round;
        public final int depth;
        public final int branch;
        public final boolean lock;

        public WaitMe(int round, int depth, int branch, boolean lock) {
            this.round = round;
            this.depth = depth;
            this.branch = branch;
            this.lock = lock;
        }
    }

    public enum Decision {
        THINKING, READY, WAIT_ME, OFFLINE, DOWN, AUTO_WAIT;

        private static final Decision[] CODES = values();
    }

    /** Visible UI or ongoing activity shown on party cards and map overlays. */
    public enum Activity {
        NONE, BAG, HERO, JOURNAL, INSPECT, ALCHEMY, SHOP, PROMPT, FOLLOWING, REVIVING, RESTING, PAUSED;

        private static final Activity[] CODES = values();
    }

    public enum IntentKind { MOVE, ATTACK, ITEM, INTERACT, SEARCH, WAIT, REST, STAIRS, SKILL }

    /** Per-viewer presentation only. Cell -1 omits the map marker; route cells start after the hero. */
    public static final class Intent {
        public final IntentKind kind;
        public final int cell;
        public final String detail;
        public final int turns;
        public final List<Integer> route;

        public Intent(IntentKind kind, int cell, String detail, int turns, List<Integer> route) {
            this.kind = kind;
            this.cell = cell;
            this.detail = detail;
            this.turns = turns;
            this.route = Snapshot.freeze(route, false);
        }
    }

    public static final class Snapshot implements Packet {
        public final int revision;
        public final int round;
        public final int depth;
        public final int branch;
        public final Mode mode;
        public final Stair stair;
        public final int width;
        public final int height;
        public final boolean combat;
        public final int remainingMillis;
        /** Owned tile bytes; do not modify. Unsigned value 255 denotes an unseen tile. */
        public final byte[] tiles;
        public final List<Entity> entities;
        public final List<Stack> inventory;
        public final int theme;
        /** Owned tile visibility bytes, one 0 or 1 per cell; do not modify. */
        public final byte[] visible;
        public final List<Member> members;

        public Snapshot(int revision, int round, int depth, int branch, Mode mode, Stair stair,
                        int width, int height, boolean combat, int remainingMillis,
                        byte[] tiles, List<Entity> entities, List<Stack> inventory,
                        int theme, byte[] visible, List<Member> members) {
            this(revision, round, depth, branch, mode, stair, width, height, combat, remainingMillis,
                    tiles, entities, inventory, theme, visible, members, false, null);
        }

        private Snapshot(int revision, int round, int depth, int branch, Mode mode, Stair stair,
                         int width, int height, boolean combat, int remainingMillis,
                         byte[] tiles, List<Entity> entities, List<Stack> inventory,
                         int theme, byte[] visible, List<Member> members, boolean ownsLists, Snapshot previous) {
            this.revision = revision;
            this.round = round;
            this.depth = depth;
            this.branch = branch;
            this.mode = mode;
            this.stair = stair;
            this.width = width;
            this.height = height;
            this.combat = combat;
            this.remainingMillis = remainingMillis;
            this.tiles = tiles;
            this.entities = previous != null && entities == previous.entities ? entities : freeze(entities, ownsLists);
            this.inventory = previous != null && inventory == previous.inventory ? inventory : freeze(inventory, ownsLists);
            this.theme = theme;
            this.visible = visible;
            this.members = previous != null && members == previous.members ? members : freeze(members, ownsLists);
        }

        /** Use only with fresh lists or lists already frozen by the preceding projection. */
        public static Snapshot projected(int revision, int round, int depth, int branch, Mode mode, Stair stair,
                                         int width, int height, boolean combat, int remainingMillis,
                                         byte[] tiles, List<Entity> entities, List<Stack> inventory,
                                         int theme, byte[] visible, List<Member> members, Snapshot previous) {
            return new Snapshot(revision, round, depth, branch, mode, stair, width, height, combat, remainingMillis,
                    tiles, entities, inventory, theme, visible, members, true, previous);
        }

        /** Mutable arrays need private ownership at the in-process transport boundary. */
        public Snapshot detachedCopy() {
            return new Snapshot(revision, round, depth, branch, mode, stair, width, height, combat, remainingMillis,
                    tiles.clone(), entities, inventory, theme, visible.clone(), members, true, this);
        }

        private static <T> List<T> freeze(List<T> items, boolean ownsList) {
            return items == null ? null : Collections.unmodifiableList(ownsList ? items : new ArrayList<>(items));
        }
    }

    /**
     * Server-to-client native object mirror. Base revision 0 denotes a full snapshot that
     * replaces the entire mirror. Otherwise apply only to the exact base revision on the
     * same depth and branch, replacing the segments with the given IDs and leaving the
     * others unchanged. Native state consists of the JSON sections in {@link MirrorSections}
     * and {@link MirrorGrid} (5); effects (4) are transient and delta-only. Endpoints
     * validate the complete retained baseline after bounded segment inflation.
     */
    public static final class Mirror implements Packet {
        public final int revision;
        public final int baseRevision;
        public final int depth;
        public final int branch;
        public final List<MirrorSegment> segments;

        public Mirror(int revision, int baseRevision, int depth, int branch, List<MirrorSegment> segments) {
            this(revision, baseRevision, depth, branch, segments, false);
        }

        private Mirror(int revision, int baseRevision, int depth, int branch, List<MirrorSegment> segments,
                       boolean ownsList) {
            this.revision = revision;
            this.baseRevision = baseRevision;
            this.depth = depth;
            this.branch = branch;
            this.segments = Snapshot.freeze(segments, ownsList);
        }
    }

    /** A complete replacement for one endpoint-defined section, not a byte patch. */
    public static final class MirrorSegment {
        private static final int GZIP_HEADER_BYTES = 10;
        private static final int GZIP_TRAILER_BYTES = 8;

        public final int id;
        public final int uncompressedLength;
        /** Owned bytes from Bundle's gzip writer (one member, no optional header fields); do not modify. */
        public final byte[] data;

        public MirrorSegment(int id, int uncompressedLength, byte[] data) {
            this.id = id;
            this.uncompressedLength = uncompressedLength;
            this.data = data;
        }

        /** Inflates to exactly the declared byte length without parsing a Bundle or loading any game objects. */
        public byte[] inflate() throws IOException {
            range(uncompressedLength, 1, MAX_MIRROR_UNCOMPRESSED_BYTES, "uncompressed mirror length");
            require(data != null, "Missing mirror data");
            range(data.length, 1, MAX_MIRROR_COMPRESSED_BYTES, "compressed mirror length");
            require(data.length >= GZIP_HEADER_BYTES + GZIP_TRAILER_BYTES + 2
                    && (data[0] & 0xff) == 0x1f && (data[1] & 0xff) == 0x8b && data[2] == 8 && data[3] == 0,
                    "Invalid mirror gzip header");
            int trailer = data.length - GZIP_TRAILER_BYTES;
            require(littleEndianInt(data, trailer + 4) == uncompressedLength, "Invalid mirror gzip size");

            // Bundle emits a single gzip member. Do not consume extra members or ignore a suffix.
            Inflater inflater = new Inflater(true);
            try {
                inflater.setInput(data, GZIP_HEADER_BYTES, data.length - GZIP_HEADER_BYTES);
                byte[] plain = new byte[uncompressedLength];
                int offset = 0;
                while (offset < plain.length) {
                    int read = inflater.inflate(plain, offset, plain.length - offset);
                    require(read > 0, "Mirror data shorter than declared length");
                    offset += read;
                }
                if (!inflater.finished()) {
                    require(inflater.inflate(plain, 0, 1) == 0, "Mirror data longer than declared length");
                }
                require(inflater.finished() && inflater.getRemaining() == GZIP_TRAILER_BYTES,
                        "Invalid mirror gzip member length");
                CRC32 crc = new CRC32();
                crc.update(plain, 0, plain.length);
                require((int) crc.getValue() == littleEndianInt(data, trailer), "Invalid mirror gzip checksum");
                return plain;
            } catch (DataFormatException e) {
                throw new IOException("Invalid compressed mirror data", e);
            } finally {
                inflater.end();
            }
        }

        private static int littleEndianInt(byte[] bytes, int offset) {
            return (bytes[offset] & 0xff) | ((bytes[offset + 1] & 0xff) << 8)
                    | ((bytes[offset + 2] & 0xff) << 16) | (bytes[offset + 3] << 24);
        }
    }

    /** A TOMB uses the dead player's seat ID, name, grave cell and vanilla tomb image. */
    public static final class Entity {
        public final int id;
        public final Kind kind;
        public final String name;
        public final int cell;
        public final int hp;
        public final int maxHp;
        public final String visual;
        public final int image;

        public Entity(int id, Kind kind, String name, int cell, int hp, int maxHp, String visual, int image) {
            this.id = id;
            this.kind = kind;
            this.name = name;
            this.cell = cell;
            this.hp = hp;
            this.maxHp = maxHp;
            this.visual = visual;
            this.image = image;
        }
    }

    public static final class Stack {
        public final int id;
        public final String name;
        public final int quantity;
        public final boolean equipped;
        /** Empty for a vanilla item. */
        public final String contentId;
        public final int image;

        public Stack(int id, String name, int quantity, boolean equipped, String contentId, int image) {
            this.id = id;
            this.name = name;
            this.quantity = quantity;
            this.equipped = equipped;
            this.contentId = contentId;
            this.image = image;
        }
    }

    public static final class Member {
        public final int id;
        public final String name;
        public final int depth;
        public final int branch;
        /** Cell on the viewer's floor, or -1 when on a different floor. */
        public final int cell;
        public final int hp;
        public final int maxHp;
        public final int shield;
        public final int level;
        public final int exp;
        public final int maxExp;
        public final int str;
        public final int heroClass;
        public final int subClass;
        public final int armorTier;
        public final List<Effect> effects;
        public final Decision decision;
        public final int waitRounds;
        public final int remainingMillis;
        public final int color;
        public final Intent intent;
        public final Activity activity;
        public final boolean autoActing;

        public Member(int id, String name, int depth, int branch, int cell, int hp, int maxHp,
                      int level, int heroClass, int armorTier, List<Effect> effects, Decision decision, int waitRounds,
                      int color, Intent intent) {
            this(id, name, depth, branch, cell, hp, maxHp, 0, level, 0, Math.max(1, 5 + level * 5), 10,
                    heroClass, 0, armorTier, effects, decision, waitRounds, 0, color, intent, Activity.NONE, false);
        }

        public Member(int id, String name, int depth, int branch, int cell, int hp, int maxHp, int shield,
                      int level, int exp, int maxExp, int str, int heroClass, int subClass, int armorTier,
                      List<Effect> effects, Decision decision, int waitRounds, int remainingMillis,
                      int color, Intent intent, Activity activity, boolean autoActing) {
            this.id = id;
            this.name = name;
            this.depth = depth;
            this.branch = branch;
            this.cell = cell;
            this.hp = hp;
            this.maxHp = maxHp;
            this.shield = shield;
            this.level = level;
            this.exp = exp;
            this.maxExp = Math.max(1, maxExp);
            this.str = str;
            this.heroClass = heroClass;
            this.subClass = subClass;
            this.armorTier = armorTier;
            this.effects = Snapshot.freeze(effects, false);
            this.decision = decision;
            this.waitRounds = waitRounds;
            this.remainingMillis = remainingMillis;
            this.color = color;
            this.intent = intent;
            this.activity = activity == null ? Activity.NONE : activity;
            this.autoActing = autoActing;
        }
    }

    /** Client UI activity indicator (bag, hero stats, journal, etc.) for teammate map & HUD display. */
    public static final class SetActivity implements Packet {
        public final Activity activity;

        public SetActivity(Activity activity) {
            this.activity = activity == null ? Activity.NONE : activity;
        }
    }

    /** Client request to inspect a teammate's detailed stats, equipment, and backpack. */
    public static final class InspectMember implements Packet {
        public final int seatId;

        public InspectMember(int seatId) {
            this.seatId = seatId;
        }
    }

    /** Read-only item preview inside {@link MemberProfile}. */
    public static final class ProfileItem {
        /** 0=weapon, 1=armor, 2=artifact, 3=misc, 4=ring, 5=secondWep, 6=backpack. */
        public final int slot;
        public final String name;
        public final int quantity;
        public final int image;
        public final String contentId;
        public final int glowColor;
        public final float glowPeriod;
        public final int level;
        public final boolean levelKnown;
        public final boolean cursed;
        public final boolean cursedKnown;
        public final String info;

        public ProfileItem(int slot, String name, int quantity, int image, String contentId,
                           int glowColor, float glowPeriod, int level, boolean levelKnown,
                           boolean cursed, boolean cursedKnown, String info) {
            this.slot = slot;
            this.name = name;
            this.quantity = quantity;
            this.image = image;
            this.contentId = contentId == null ? "" : contentId;
            this.glowColor = glowColor & 0xFFFFFF;
            this.glowPeriod = glowPeriod;
            this.level = level;
            this.levelKnown = levelKnown;
            this.cursed = cursed;
            this.cursedKnown = cursedKnown;
            this.info = info == null ? "" : info;
        }
    }

    /** Read-only buff preview with description inside {@link MemberProfile}. */
    public static final class ProfileEffect {
        public final int icon;
        public final String name;
        public final String desc;

        public ProfileEffect(int icon, String name, String desc) {
            this.icon = icon;
            this.name = name;
            this.desc = desc == null ? "" : desc;
        }
    }

    /** Server response to {@link InspectMember}: read-only teammate hero attributes and backpack. */
    public static final class MemberProfile implements Packet {
        public final int seatId;
        public final String name;
        public final int heroClass;
        public final int subClass;
        public final int armorTier;
        public final int level;
        public final int exp;
        public final int maxExp;
        public final int hp;
        public final int maxHp;
        public final int shield;
        public final int str;
        public final int baseStr;
        public final int gold;
        public final int depth;
        public final int branch;
        public final int color;
        public final List<ProfileItem> equipment;
        public final List<ProfileItem> backpack;
        public final List<ProfileEffect> effects;

        public MemberProfile(int seatId, String name, int heroClass, int subClass, int armorTier,
                             int level, int exp, int maxExp, int hp, int maxHp, int shield,
                             int str, int baseStr, int gold, int depth, int branch, int color,
                             List<ProfileItem> equipment, List<ProfileItem> backpack, List<ProfileEffect> effects) {
            this.seatId = seatId;
            this.name = name;
            this.heroClass = heroClass;
            this.subClass = subClass;
            this.armorTier = armorTier;
            this.level = level;
            this.exp = exp;
            this.maxExp = Math.max(1, maxExp);
            this.hp = hp;
            this.maxHp = maxHp;
            this.shield = shield;
            this.str = str;
            this.baseStr = baseStr;
            this.gold = gold;
            this.depth = depth;
            this.branch = branch;
            this.color = color;
            this.equipment = Snapshot.freeze(equipment, false);
            this.backpack = Snapshot.freeze(backpack, false);
            this.effects = Snapshot.freeze(effects, false);
        }
    }

    public static final class Effect {
        public final int icon;
        public final String name;

        public Effect(int icon, String name) {
            this.icon = icon;
            this.name = name;
        }
    }

    /** Client chat submission, with identity determined by the server. */
    public static final class Chat implements Packet {
        public final String text;

        public Chat(String text) {
            this.text = text;
        }
    }

    /** Authenticated server broadcast. Player ID 0 denotes a system message. */
    public static final class Message implements Packet {
        public final int playerId;
        public final String name;
        public final String text;

        public Message(int playerId, String name, String text) {
            this.playerId = playerId;
            this.name = name;
            this.text = text;
        }
    }

    public static final class Ping implements Packet {
        public final long token;

        public Ping(long token) {
            this.token = token;
        }
    }

    public static final class Pong implements Packet {
        public final long token;

        public Pong(long token) {
            this.token = token;
        }
    }

    public static final class MarkCell implements Packet {
        public final int depth, branch, cell;

        public MarkCell(int depth, int branch, int cell) {
            this.depth = depth;
            this.branch = branch;
            this.cell = cell;
        }
    }

    public static final class MapMark implements Packet {
        public final int playerId;
        public final MarkCell target;

        public MapMark(int playerId, MarkCell target) {
            this.playerId = playerId;
            this.target = target;
        }
    }

    public static final class Error implements Packet {
        public final String reason;

        public Error(String reason) {
            this.reason = reason;
        }
    }

    public static byte[] encode(Packet packet) throws IOException {
        Writer w = new Writer();
        if (packet instanceof Hello) {
            Hello p = (Hello) packet;
            w.octet(HELLO);
            w.uint(p.version, 1, Integer.MAX_VALUE, "protocol version");
            w.string(p.gameVersion, MAX_ID, "game version");
            w.string(p.name, MAX_NAME, "name");
            w.string(p.resumeToken, MAX_RESUME, "resume token");
            w.uint(p.heroClass, 0, MODDED_HERO, "hero class");
            if (p.heroClass == MODDED_HERO) w.string(p.archetypeId, MAX_ID, "archetype ID");
            if (p.version >= 32) writeMods(w, p.requiredMods);
        } else if (packet instanceof Welcome) {
            Welcome p = (Welcome) packet;
            w.octet(WELCOME);
            writeMods(w, p.requiredMods);
            w.uint(p.playerId, 1, Integer.MAX_VALUE, "player ID");
            w.string(p.resumeToken, MAX_RESUME, "resume token");
        } else if (packet instanceof PackStart) {
            PackStart p = (PackStart) packet;
            w.octet(PACK_START);
            w.string(p.id, MAX_ID, "pack ID");
            w.uint(p.length, 1, MAX_PACK, "pack length");
            w.fixedBytes(p.hash, HASH_BYTES, "pack hash");
        } else if (packet instanceof PackData) {
            PackData p = (PackData) packet;
            w.octet(PACK_DATA);
            w.uint(p.offset, 0, MAX_PACK - 1, "pack offset");
            require(p.data != null, "Missing pack data");
            w.uint(p.data.length, 1, chunkLimit(p.offset), "chunk length");
            w.bytes(p.data, p.data.length);
        } else if (packet instanceof PackAck) {
            w.octet(PACK_ACK);
            w.uint(((PackAck) packet).offset, 1, MAX_PACK, "pack acknowledgement");
        } else if (packet instanceof Ready) {
            w.octet(READY);
        } else if (packet instanceof PacksDone) {
            w.octet(PACKS_DONE);
        } else if (packet instanceof Start) {
            w.octet(START);
        } else if (packet instanceof RoomState) {
            RoomState p = (RoomState) packet;
            require(p.phase != null, "Missing room phase");
            w.octet(ROOM_STATE);
            w.octet(p.phase.ordinal());
            w.uint(p.run, p.phase == Phase.LOBBY ? 0 : 1, Integer.MAX_VALUE, "run");
            w.uint(p.leaderId, 1, Integer.MAX_VALUE, "leader ID");
        } else if (packet instanceof DefeatChoice) {
            DefeatChoice p = (DefeatChoice) packet;
            require(p.action != null, "Missing defeat action");
            w.octet(DEFEAT_CHOICE);
            w.uint(p.run, 1, Integer.MAX_VALUE, "run");
            w.octet(p.action.ordinal());
        } else if (packet instanceof Action) {
            Action p = (Action) packet;
            w.octet(ACTION);
            w.uint(p.round, "round");
            w.uint(p.depth, 1, Integer.MAX_VALUE, "depth");
            w.uint(p.branch, "branch");
            require(p.command != null, "Missing command");
            w.octet(p.command.code);
            w.uint(p.target, "target");
            validateActionPayload(p);
            if (carriesActionToken(p.command)) w.string(p.token, MAX_ITEM_ACTION_BYTES, "action token");
            if (p.command == Command.ITEM_ACTION) w.uint(p.openerId, "quickslot opener ID");
        } else if (packet instanceof BindQuickslot) {
            BindQuickslot p = (BindQuickslot) packet;
            w.octet(BIND_QUICKSLOT);
            w.uint(p.round, 1, Integer.MAX_VALUE, "round");
            w.uint(p.depth, 1, Integer.MAX_VALUE, "depth");
            w.uint(p.branch, "branch");
            w.uint(p.slot, "slot");
            w.uint(p.itemId, 1, Integer.MAX_VALUE, "item ID");
        } else if (packet instanceof WaitMe) {
            WaitMe p = (WaitMe) packet;
            w.octet(WAIT_ME);
            w.uint(p.round, 1, Integer.MAX_VALUE, "round");
            w.uint(p.depth, 1, Integer.MAX_VALUE, "depth");
            w.uint(p.branch, "branch");
            w.octet(p.lock ? 1 : 0);
        } else if (packet instanceof Prompt) {
            w.octet(PROMPT);
            writePrompt(w, (Prompt) packet);
        } else if (packet instanceof Snapshot) {
            w.octet(SNAPSHOT);
            writeSnapshot(w, (Snapshot) packet);
        } else if (packet instanceof Mirror) {
            w.octet(MIRROR);
            writeMirror(w, (Mirror) packet);
        } else if (packet instanceof Chat) {
            w.octet(CHAT);
            w.string(((Chat) packet).text, MAX_TEXT, "chat text");
        } else if (packet instanceof Message) {
            Message p = (Message) packet;
            w.octet(MESSAGE);
            w.uint(p.playerId, "player ID");
            w.string(p.name, MAX_NAME, "name");
            w.string(p.text, MAX_TEXT, "message text");
        } else if (packet instanceof Ping) {
            w.octet(PING);
            w.signedLong(((Ping) packet).token);
        } else if (packet instanceof Pong) {
            w.octet(PONG);
            w.signedLong(((Pong) packet).token);
        } else if (packet instanceof MarkCell) {
            w.octet(MARK_CELL);
            writeMark(w, (MarkCell) packet);
        } else if (packet instanceof MapMark) {
            MapMark p = (MapMark) packet;
            w.octet(MAP_MARK);
            w.uint(p.playerId, 1, Integer.MAX_VALUE, "marker ID");
            writeMark(w, p.target);
        } else if (packet instanceof ModMismatch) {
            ModMismatch p = (ModMismatch) packet;
            validateMismatch(p);
            w.octet(MOD_MISMATCH);
            writeModIds(w, p.missing);
            writeModIds(w, p.extra);
            writeModIds(w, p.changed);
        } else if (packet instanceof SeatOffer) {
            SeatOffer p = (SeatOffer) packet;
            require(p.seats != null, "Missing vacant seats");
            w.octet(SEAT_OFFER);
            w.uint(p.seats.size(), 1, MAX_PLAYERS, "vacant seat count");
            Set<Integer> seen = new HashSet<>();
            for (VacantSeat seat : p.seats) {
                require(seat != null && seen.add(seat.id), "Invalid or duplicate vacant seat");
                writeVacantSeat(w, seat);
            }
        } else if (packet instanceof ClaimSeat) {
            w.octet(CLAIM_SEAT);
            w.uint(((ClaimSeat) packet).seatId, 1, Integer.MAX_VALUE, "claimed seat ID");
        } else if (packet instanceof SetActivity) {
            SetActivity p = (SetActivity) packet;
            require(p.activity != null, "Missing activity");
            w.octet(SET_ACTIVITY);
            w.octet(p.activity.ordinal());
        } else if (packet instanceof InspectMember) {
            w.octet(INSPECT_MEMBER);
            w.uint(((InspectMember) packet).seatId, 1, Integer.MAX_VALUE, "inspected seat ID");
        } else if (packet instanceof MemberProfile) {
            w.octet(MEMBER_PROFILE);
            writeMemberProfile(w, (MemberProfile) packet);
        } else if (packet instanceof StatusQuery) {
            StatusQuery p = (StatusQuery) packet;
            w.octet(STATUS_QUERY);
            w.signedLong(p.nonce);
            w.uint(p.clientProtocolVersion, 1, Integer.MAX_VALUE, "client protocol version");
        } else if (packet instanceof StatusReply) {
            StatusReply p = (StatusReply) packet;
            writeStatusReply(w, p, p.nonce);
        } else if (packet instanceof Error) {
            w.octet(ERROR);
            w.string(((Error) packet).reason, MAX_REASON, "error reason");
        } else {
            throw new IOException("Missing or unsupported packet");
        }
        return w.out.toByteArray();
    }

    /** Encode an immutable room snapshot while echoing a request's nonce. */
    public static byte[] encodeStatusReply(StatusReply status, long nonce) throws IOException {
        Writer w = new Writer();
        writeStatusReply(w, status, nonce);
        return w.out.toByteArray();
    }

    private static void writeStatusReply(Writer w, StatusReply p, long nonce) throws IOException {
        require(p.mode != null && p.phase != null, "Missing status mode or phase");
        w.octet(STATUS_REPLY);
        w.signedLong(nonce);
        w.uint(p.protocolVersion, 1, Integer.MAX_VALUE, "protocol version");
        w.string(p.gameVersion, MAX_STATUS_GAME_VERSION, "game version");
        w.string(p.roomName, MAX_STATUS_ROOM_NAME, "room name");
        w.octet(p.mode.ordinal());
        w.uint(p.combatMode, 0, 1, "combat mode");
        w.octet(p.phase.ordinal());
        range(p.maxPlayers, 1, MAX_PLAYERS, "maximum players");
        w.uint(p.playerCount, 0, p.maxPlayers, "player count");
        w.uint(p.maxPlayers, "maximum players");
        w.uint(p.requiredModCount, 0, MAX_REQUIRED_MODS, "required mod count");
        w.octet(p.p2pAvailable ? 1 : 0);
        require(w.out.size() <= MAX_STATUS_FRAME, "Status frame too large");
    }

    private static void validateActionPayload(Action action) throws IOException {
        require(action.openerId == 0 || action.command == Command.ITEM_ACTION && action.openerId > 0,
                "Invalid quickslot opener ID");
        if (carriesActionToken(action.command)) {
            require(action.round > 0 && (action.command == Command.ITEM_ACTION ? action.target > 0
                    : action.command == Command.PROMPT_RESPONSE || action.target == 0),
                    "Invalid action target or round");
            require(action.token != null && !action.token.isEmpty(), "Missing action token");
        } else {
            require(action.token == null, "Unexpected action token");
            if (action.command == Command.NATIVE_CELL || action.command == Command.REST
                    || action.command == Command.ACTIVATE_SKILL || action.command == Command.OFFER_GIFT
                    || action.command == Command.REVIVE || action.command == Command.CANCEL
                    || action.command == Command.FOLLOW || action.command == Command.GOTO_CELL
                    || action.command == Command.SWAP) {
                require(action.round > 0, "Invalid intent round");
            }
            if (action.command == Command.REST) require(action.target <= 1, "Invalid rest mode");
            if (action.command == Command.SEARCH) require(action.target == 0, "Invalid search target");
            if (action.command == Command.CANCEL) require(action.target == 0, "Invalid cancel target");
            if (action.command == Command.ACTIVATE_SKILL) require(action.target > 0, "Invalid skill target");
            if (action.command == Command.OFFER_GIFT) require(action.target > 0, "Invalid recipient seat");
            if (action.command == Command.REVIVE) require(action.target > 0, "Invalid revive seat");
            if (action.command == Command.FOLLOW) require(action.target > 0, "Invalid follow seat");
            if (action.command == Command.SWAP) require(action.target > 0, "Invalid swap seat");
        }
    }

    private static boolean carriesActionToken(Command command) {
        return command == Command.ITEM_ACTION || command == Command.TALENT || command == Command.PROMPT_RESPONSE;
    }

    public static Packet decode(byte[] frame) throws IOException {
        require(frame != null && frame.length > 0 && frame.length <= MAX_FRAME, "Invalid frame size");
        Reader r = new Reader(frame);
        Packet packet;
        int type = r.uint("packet type");
        switch (type) {
            case STATUS_QUERY:
                packet = new StatusQuery(r.signedLong(), r.uint(1, Integer.MAX_VALUE, "client protocol version"));
                break;
            case STATUS_REPLY: {
                require(frame.length <= MAX_STATUS_FRAME, "Status frame too large");
                long nonce = r.signedLong();
                int version = r.uint(1, Integer.MAX_VALUE, "protocol version");
                String gameVersion = r.string(MAX_STATUS_GAME_VERSION, "game version");
                String roomName = r.string(MAX_STATUS_ROOM_NAME, "room name");
                Mode mode = Mode.CODES[r.uint(0, Mode.CODES.length - 1, "room mode")];
                int combatMode = r.uint(0, 1, "combat mode");
                Phase phase = Phase.CODES[r.uint(0, Phase.CODES.length - 1, "room phase")];
                int playerCount = r.uint(0, MAX_PLAYERS, "player count");
                int maxPlayers = r.uint(1, MAX_PLAYERS, "maximum players");
                require(playerCount <= maxPlayers, "Player count exceeds room capacity");
                int mods = r.uint(0, MAX_REQUIRED_MODS, "required mod count");
                StatusReply reply = new StatusReply(nonce, version, gameVersion, roomName, mode, combatMode, phase,
                        playerCount, maxPlayers, mods, r.bool());
                require(roomName.equals(reply.roomName) && gameVersion.equals(reply.gameVersion), "Invalid status text");
                packet = reply;
                break;
            }
            case HELLO: {
                int version = r.uint(1, Integer.MAX_VALUE, "protocol version");
                String gameVersion = r.string(MAX_ID, "game version"), name = r.string(MAX_NAME, "name");
                String resume = r.string(MAX_RESUME, "resume token");
                int heroClass = r.uint(0, MODDED_HERO, "hero class");
                String archetype = heroClass == MODDED_HERO ? r.string(MAX_ID, "archetype ID") : "";
                Map<String, String> mods = version >= 32 ? readMods(r) : Collections.emptyMap();
                packet = new Hello(version, gameVersion, name, resume, heroClass, archetype, mods);
                break;
            }
            case WELCOME: {
                Map<String, String> mods = readMods(r);
                packet = new Welcome(r.uint(1, Integer.MAX_VALUE, "player ID"), r.string(MAX_RESUME, "resume token"), mods);
                break;
            }
            case MOD_MISMATCH: {
                ModMismatch mismatch = new ModMismatch(readModIds(r), readModIds(r), readModIds(r));
                validateMismatch(mismatch);
                packet = mismatch;
                break;
            }
            case SEAT_OFFER: {
                int count = r.count(MAX_PLAYERS, MIN_VACANT_SEAT_BYTES, "vacant seat count");
                require(count >= 1, "Empty vacant seat offer");
                List<VacantSeat> seats = new ArrayList<>(count);
                Set<Integer> seen = new HashSet<>();
                for (int i = 0; i < count; i++) {
                    VacantSeat seat = readVacantSeat(r);
                    require(seen.add(seat.id), "Duplicate vacant seat ID");
                    seats.add(seat);
                }
                packet = new SeatOffer(seats);
                break;
            }
            case CLAIM_SEAT:
                packet = new ClaimSeat(r.uint(1, Integer.MAX_VALUE, "claimed seat ID"));
                break;
            case SET_ACTIVITY:
                packet = new SetActivity(Activity.CODES[r.uint(0, Activity.CODES.length - 1, "activity")]);
                break;
            case INSPECT_MEMBER:
                packet = new InspectMember(r.uint(1, Integer.MAX_VALUE, "inspected seat ID"));
                break;
            case MEMBER_PROFILE:
                packet = readMemberProfile(r);
                break;
            case PACK_START:
                packet = new PackStart(r.string(MAX_ID, "pack ID"), r.uint(1, MAX_PACK, "pack length"),
                        r.bytes(HASH_BYTES));
                break;
            case PACK_DATA:
                int offset = r.uint(0, MAX_PACK - 1, "pack offset");
                packet = new PackData(offset, r.bytes(r.uint(1, chunkLimit(offset), "chunk length")));
                break;
            case PACK_ACK:
                packet = new PackAck(r.uint(1, MAX_PACK, "pack acknowledgement"));
                break;
            case READY:
                packet = new Ready();
                break;
            case PACKS_DONE:
                packet = new PacksDone();
                break;
            case START:
                packet = new Start();
                break;
            case ROOM_STATE: {
                Phase phase = Phase.CODES[r.uint(0, Phase.CODES.length - 1, "room phase")];
                packet = new RoomState(phase, r.uint(phase == Phase.LOBBY ? 0 : 1, Integer.MAX_VALUE, "run"),
                        r.uint(1, Integer.MAX_VALUE, "leader ID"));
                break;
            }
            case DEFEAT_CHOICE:
                packet = new DefeatChoice(r.uint(1, Integer.MAX_VALUE, "run"),
                        DefeatAction.CODES[r.uint(0, DefeatAction.CODES.length - 1, "defeat action")]);
                break;
            case ACTION:
                int round = r.uint("round"), depth = r.uint(1, Integer.MAX_VALUE, "depth"), branch = r.uint("branch");
                Command command = Command.fromCode(r.uint("command"));
                int target = r.uint("target");
                String token = carriesActionToken(command) ? r.string(MAX_ITEM_ACTION_BYTES, "action token") : null;
                Action action = new Action(round, depth, branch, command, target, token,
                        command == Command.ITEM_ACTION ? r.uint("quickslot opener ID") : 0);
                validateActionPayload(action);
                packet = action;
                break;
            case BIND_QUICKSLOT:
                packet = new BindQuickslot(r.uint(1, Integer.MAX_VALUE, "round"),
                        r.uint(1, Integer.MAX_VALUE, "depth"), r.uint("branch"), r.uint("slot"),
                        r.uint(1, Integer.MAX_VALUE, "item ID"));
                break;
            case WAIT_ME:
                packet = new WaitMe(r.uint(1, Integer.MAX_VALUE, "round"),
                        r.uint(1, Integer.MAX_VALUE, "depth"), r.uint("branch"), r.bool());
                break;
            case SNAPSHOT:
                packet = readSnapshot(r);
                break;
            case MIRROR:
                packet = readMirror(r);
                break;
            case PROMPT:
                packet = readPrompt(r);
                break;
            case CHAT:
                packet = new Chat(r.string(MAX_TEXT, "chat text"));
                break;
            case MESSAGE:
                packet = new Message(r.uint("player ID"), r.string(MAX_NAME, "name"),
                        r.string(MAX_TEXT, "message text"));
                break;
            case PING:
                packet = new Ping(r.signedLong());
                break;
            case PONG:
                packet = new Pong(r.signedLong());
                break;
            case MARK_CELL:
                packet = readMark(r);
                break;
            case MAP_MARK:
                packet = new MapMark(r.uint(1, Integer.MAX_VALUE, "marker ID"), readMark(r));
                break;
            case ERROR:
                packet = new Error(r.string(MAX_REASON, "error reason"));
                break;
            default:
                throw new IOException("Unknown packet type: " + type);
        }
        require(!r.in.hasRemaining(), "Trailing packet bytes");
        return packet;
    }

    public static void validateRequiredMods(Map<String, String> mods) throws IOException {
        require(mods != null, "Missing required Lua manifest");
        range(mods.size(), 0, MAX_REQUIRED_MODS, "required Lua mod count");
        for (Map.Entry<String, String> entry : mods.entrySet()) {
            validateModId(entry.getKey());
            validateModDigest(entry.getValue());
        }
    }

    private static Map<String, String> immutableMods(Map<String, String> mods) {
        try {
            validateRequiredMods(mods);
        } catch (IOException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
        return mods.isEmpty() ? Collections.emptyMap() : Collections.unmodifiableMap(new LinkedHashMap<>(mods));
    }

    private static void validateModId(String id) throws IOException {
        require(id != null && id.length() <= MAX_LUA_ID && LUA_ID.matcher(id).matches(), "Invalid required Lua mod ID");
    }

    private static void validateModDigest(String digest) throws IOException {
        require(digest != null && LUA_DIGEST.matcher(digest).matches(), "Invalid required Lua mod digest");
    }

    private static void writeMods(Writer w, Map<String, String> mods) throws IOException {
        w.uint(mods.size(), 0, MAX_REQUIRED_MODS, "required Lua mod count");
        for (Map.Entry<String, String> entry : mods.entrySet()) {
            w.string(entry.getKey(), MAX_LUA_ID, "required Lua mod ID");
            w.string(entry.getValue(), 64, "required Lua mod digest");
        }
    }

    private static Map<String, String> readMods(Reader r) throws IOException {
        int count = r.count(MAX_REQUIRED_MODS, 67, "required Lua mod count");
        Map<String, String> mods = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            String id = r.string(MAX_LUA_ID, "required Lua mod ID");
            validateModId(id);
            String digest = r.string(64, "required Lua mod digest");
            validateModDigest(digest);
            require(mods.put(id, digest) == null, "Duplicate required Lua mod ID");
        }
        return mods;
    }

    private static void writeModIds(Writer w, List<String> ids) throws IOException {
        w.uint(ids.size(), 0, MAX_REQUIRED_MODS, "Lua mismatch count");
        for (String id : ids) w.string(id, MAX_LUA_ID, "Lua mismatch ID");
    }

    private static List<String> readModIds(Reader r) throws IOException {
        int count = r.count(MAX_REQUIRED_MODS, 2, "Lua mismatch count");
        List<String> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) ids.add(r.string(MAX_LUA_ID, "Lua mismatch ID"));
        return ids;
    }

    private static void validateMismatch(ModMismatch p) throws IOException {
        require((long) p.missing.size() + p.changed.size() <= MAX_REQUIRED_MODS
                && (long) p.extra.size() + p.changed.size() <= MAX_REQUIRED_MODS, "Oversized Lua mismatch");
        Set<String> seen = new HashSet<>();
        validateModIds(p.missing, seen);
        validateModIds(p.extra, seen);
        validateModIds(p.changed, seen);
        require(!seen.isEmpty(), "Empty Lua mismatch");
    }

    private static void validateModIds(List<String> ids, Set<String> seen) throws IOException {
        for (String id : ids) {
            validateModId(id);
            require(seen.add(id), "Duplicate Lua mismatch ID");
        }
    }

    private static void writeVacantSeat(Writer w, VacantSeat s) throws IOException {
        w.uint(s.id, 1, Integer.MAX_VALUE, "vacant seat ID");
        w.string(s.name, MAX_NAME, "vacant seat name");
        w.uint(s.heroClass, 0, MODDED_HERO, "vacant seat class");
        w.uint(s.armorTier, 0, 6, "vacant seat armor tier");
        w.uint(s.level, 0, 30, "vacant seat level");
        w.uint(s.hp, "vacant seat HP");
        w.uint(s.maxHp, s.hp, Integer.MAX_VALUE, "vacant seat max HP");
        w.uint(s.depth, 1, Integer.MAX_VALUE, "vacant seat depth");
        w.uint(s.branch, "vacant seat branch");
        w.uint(s.color, 0, MAX_PLAYERS - 1, "vacant seat color");
        w.octet(s.alive ? 1 : 0);
    }

    private static VacantSeat readVacantSeat(Reader r) throws IOException {
        int id = r.uint(1, Integer.MAX_VALUE, "vacant seat ID");
        String name = r.string(MAX_NAME, "vacant seat name");
        int heroClass = r.uint(0, MODDED_HERO, "vacant seat class");
        int armorTier = r.uint(0, 6, "vacant seat armor tier");
        int level = r.uint(0, 30, "vacant seat level");
        int hp = r.uint("vacant seat HP");
        int maxHp = r.uint(hp, Integer.MAX_VALUE, "vacant seat max HP");
        int depth = r.uint(1, Integer.MAX_VALUE, "vacant seat depth");
        int branch = r.uint("vacant seat branch");
        int color = r.uint(0, MAX_PLAYERS - 1, "vacant seat color");
        boolean alive = r.bool();
        return new VacantSeat(id, name, heroClass, armorTier, level, hp, maxHp, depth, branch, color, alive);
    }

    private static void writeMark(Writer w, MarkCell target) throws IOException {
        w.uint(target.depth, 1, Integer.MAX_VALUE, "mark depth");
        w.uint(target.branch, "mark branch");
        w.uint(target.cell, 0, MAX_TILES - 1, "marked cell");
    }

    private static MarkCell readMark(Reader r) throws IOException {
        return new MarkCell(r.uint(1, Integer.MAX_VALUE, "mark depth"), r.uint("mark branch"),
                r.uint(0, MAX_TILES - 1, "marked cell"));
    }

    private static void writePrompt(Writer w, Prompt p) throws IOException {
        require(p.kind != null && (p.id == 0) == (p.kind == PromptKind.NONE), "Invalid prompt");
        require(p.kind.hasSource() ? p.sourceId > 0 : p.sourceId == 0, "Invalid prompt source ID");
        require((p.kind == PromptKind.ALCHEMY) == (p.alchemy != null), "Invalid alchemy prompt");
        require((p.kind == PromptKind.UPGRADE) == (p.upgrade != null), "Invalid upgrade prompt");
        require((p.kind == PromptKind.DIVINATION) == (p.divination != null), "Invalid Divination prompt");
        require(p.rewards.size() == (p.kind == PromptKind.REWARD ? REWARD_CHOICES : 0), "Invalid reward choice count");
        require(p.enchantmentInfo.size() == (p.kind == PromptKind.ENCHANTMENT ? ENCHANTMENT_CHOICES : 0),
                "Invalid enchantment choice count");
        w.uint(p.id, "prompt ID");
        if (p.id == 0) return;
        w.octet(p.kind.ordinal());
        if (p.upgrade != null) {
            Upgrade upgrade = p.upgrade;
            require(upgrade.sourceId != upgrade.targetId, "Upgrade source equals target");
            w.uint(upgrade.targetId, 1, Integer.MAX_VALUE, "upgrade target ID");
            w.uint(upgrade.sourceId, "upgrade source ID");
            if (upgrade.sourceId == 0) w.uint(upgrade.detachedSprite, 0, MAX_ITEM_IMAGE, "detached scroll sprite");
            else require(upgrade.detachedSprite == 0, "Owned upgrade source has a detached sprite");
            return;
        }
        if (p.alchemy != null) {
            writeAlchemy(w, p.alchemy);
            return;
        }
        if (p.kind.hasSource()) {
            w.uint(p.sourceId, 1, Integer.MAX_VALUE, "prompt source ID");
            return;
        }
        if (p.divination != null) {
            w.uint(p.divination.scrollImage, 0, MAX_ITEM_IMAGE, "Divination scroll image");
            w.uint(p.divination.items.size(), 1, 4, "discovery count");
            for (Discovery item : p.divination.items) {
                require(item != null, "Missing Divination discovery");
                w.uint(item.image, 0, MAX_ITEM_IMAGE, "discovery image");
                w.string(item.titleKey, MAX_ID, "discovery title key");
                w.string(item.title, MAX_TEXT, "discovery title");
            }
            return;
        }
        w.string(p.title, MAX_TEXT, "prompt title");
        w.string(p.body, p.kind == PromptKind.REWARD ? MAX_REWARD_BODY : MAX_TEXT, "prompt body");
        if (p.kind == PromptKind.CELL) w.uint(p.openerId, "quickslot opener ID");
        if (p.kind == PromptKind.REWARD) {
            for (RewardItem reward : p.rewards) {
                require(reward != null, "Missing reward preview");
                w.uint(reward.image, 0, MAX_ITEM_IMAGE, "reward image");
                w.string(reward.title, MAX_TEXT, "reward title");
                w.string(reward.info, MAX_REWARD_INFO, "reward info");
            }
        } else if (p.kind == PromptKind.ENCHANTMENT) {
            require(p.options.size() == ENCHANTMENT_CHOICES + 1, "Invalid enchantment options");
            for (String option : p.options) w.string(option, MAX_TEXT, "enchantment option");
            for (String info : p.enchantmentInfo) w.string(info, MAX_ENCHANTMENT_INFO, "enchantment description");
        } else if (p.kind.hasOptions()) {
            w.uint(p.options.size(), 0, MAX_PROMPT_OPTIONS, "option count");
            for (String option : p.options) w.string(option, MAX_TEXT, "option");
        } else if (p.kind.hasItems()) {
            w.uint(p.itemIds.size(), 0, MAX_PROMPT_ITEMS, "item count");
            for (int id : p.itemIds) w.uint(id, 1, Integer.MAX_VALUE, "prompt item ID");
        }
    }

    private static Prompt readPrompt(Reader r) throws IOException {
        int id = r.uint("prompt ID");
        if (id == 0) return new Prompt(0, PromptKind.NONE, "", "", Collections.emptyList(), Collections.emptyList());
        PromptKind kind = PromptKind.values()[r.uint(1, PromptKind.values().length - 1, "prompt kind")];
        if (kind == PromptKind.ALCHEMY) return new Prompt(id, readAlchemy(r));
        if (kind == PromptKind.UPGRADE) {
            int target = r.uint(1, Integer.MAX_VALUE, "upgrade target ID");
            int source = r.uint("upgrade source ID");
            require(source != target, "Upgrade source equals target");
            return new Prompt(id, new Upgrade(target, source, source == 0 ? r.uint(0, MAX_ITEM_IMAGE, "detached scroll sprite") : 0));
        }
        if (kind.hasSource()) {
            return new Prompt(id, kind, r.uint(1, Integer.MAX_VALUE, "prompt source ID"));
        }
        if (kind == PromptKind.DIVINATION) {
            int image = r.uint(0, MAX_ITEM_IMAGE, "Divination scroll image");
            int count = r.uint(1, 4, "discovery count");
            List<Discovery> items = new ArrayList<>(count);
            for (int i = 0; i < count; i++) items.add(new Discovery(r.uint(0, MAX_ITEM_IMAGE, "discovery image"),
                    r.string(MAX_ID, "discovery title key"), r.string(MAX_TEXT, "discovery title")));
            return new Prompt(id, new Divination(image, items));
        }
        String title = r.string(MAX_TEXT, "prompt title");
        String body = r.string(kind == PromptKind.REWARD ? MAX_REWARD_BODY : MAX_TEXT, "prompt body");
        if (kind == PromptKind.CELL) {
            return new Prompt(id, kind, title, body, Collections.emptyList(), Collections.emptyList(), 0, null, null,
                    Collections.emptyList(), Collections.emptyList(), null, r.uint("quickslot opener ID"));
        }
        if (kind == PromptKind.REWARD) {
            List<RewardItem> rewards = new ArrayList<>(REWARD_CHOICES);
            for (int i = 0; i < REWARD_CHOICES; i++) {
                rewards.add(new RewardItem(r.uint(0, MAX_ITEM_IMAGE, "reward image"),
                        r.string(MAX_TEXT, "reward title"), r.string(MAX_REWARD_INFO, "reward info")));
            }
            return new Prompt(id, title, body, rewards);
        }
        if (kind == PromptKind.ENCHANTMENT) {
            List<String> options = new ArrayList<>(ENCHANTMENT_CHOICES + 1), info = new ArrayList<>(ENCHANTMENT_CHOICES);
            for (int i = 0; i <= ENCHANTMENT_CHOICES; i++) options.add(r.string(MAX_TEXT, "enchantment option"));
            for (int i = 0; i < ENCHANTMENT_CHOICES; i++) info.add(r.string(MAX_ENCHANTMENT_INFO, "enchantment description"));
            return new Prompt(id, title, body, options, info);
        }
        List<String> options = Collections.emptyList();
        List<Integer> items = Collections.emptyList();
        if (kind.hasOptions()) {
            int count = r.uint(0, MAX_PROMPT_OPTIONS, "option count");
            options = new ArrayList<>(count);
            for (int i = 0; i < count; i++) options.add(r.string(MAX_TEXT, "option"));
        } else if (kind.hasItems()) {
            int count = r.uint(0, MAX_PROMPT_ITEMS, "item count");
            items = new ArrayList<>(count);
            for (int i = 0; i < count; i++) items.add(r.uint(1, Integer.MAX_VALUE, "prompt item ID"));
        }
        return new Prompt(id, kind, title, body, options, items);
    }

    private static void writeAlchemy(Writer w, Alchemy a) throws IOException {
        w.uint(a.energy, "alchemy energy");
        w.uint(a.toolkitEnergy + 1, "alchemy toolkit energy");
        w.octet(a.canRepeat ? 1 : 0);
        w.uint(a.inputs.size(), 0, MAX_ALCHEMY_SLOTS, "alchemy input count");
        for (AlchemyItem input : a.inputs) writeAlchemyItem(w, input);
        w.uint(a.outputs.size(), 0, MAX_ALCHEMY_SLOTS, "alchemy output count");
        for (AlchemyOutput output : a.outputs) {
            writeAlchemyItem(w, output.item);
            w.uint(output.cost, "alchemy cost");
        }
        w.uint(a.eligible.size(), 0, MAX_PROMPT_ITEMS, "alchemy eligible count");
        for (int id : a.eligible) w.uint(id, 1, Integer.MAX_VALUE, "alchemy eligible item ID");
    }

    private static Alchemy readAlchemy(Reader r) throws IOException {
        int energy = r.uint("alchemy energy"), toolkitEnergy = r.uint("alchemy toolkit energy") - 1;
        boolean canRepeat = r.uint(0, 1, "alchemy repeat") != 0;
        int count = r.uint(0, MAX_ALCHEMY_SLOTS, "alchemy input count");
        List<AlchemyItem> inputs = new ArrayList<>(count);
        for (int i = 0; i < count; i++) inputs.add(readAlchemyItem(r));
        count = r.uint(0, MAX_ALCHEMY_SLOTS, "alchemy output count");
        List<AlchemyOutput> outputs = new ArrayList<>(count);
        for (int i = 0; i < count; i++) outputs.add(new AlchemyOutput(readAlchemyItem(r), r.uint("alchemy cost")));
        count = r.uint(0, MAX_PROMPT_ITEMS, "alchemy eligible count");
        List<Integer> eligible = new ArrayList<>(count);
        for (int i = 0; i < count; i++) eligible.add(r.uint(1, Integer.MAX_VALUE, "alchemy eligible item ID"));
        return new Alchemy(energy, toolkitEnergy, canRepeat, inputs, outputs, eligible);
    }

    private static void writeAlchemyItem(Writer w, AlchemyItem item) throws IOException {
        w.uint(item.image, 0, MAX_ITEM_IMAGE, "alchemy image");
        w.uint(item.quantity, "alchemy quantity");
        w.string(item.title, MAX_TEXT, "alchemy item title");
        w.string(item.info, MAX_ALCHEMY_INFO, "alchemy item info");
    }

    private static AlchemyItem readAlchemyItem(Reader r) throws IOException {
        return new AlchemyItem(r.uint(0, MAX_ITEM_IMAGE, "alchemy image"), r.uint("alchemy quantity"),
                r.string(MAX_TEXT, "alchemy item title"), r.string(MAX_ALCHEMY_INFO, "alchemy item info"));
    }

    private static void writeMirror(Writer w, Mirror p) throws IOException {
        w.uint(p.revision, 1, Integer.MAX_VALUE, "mirror revision");
        w.uint(p.baseRevision, 0, p.revision - 1, "mirror base revision");
        w.uint(p.depth, 1, Integer.MAX_VALUE, "mirror depth");
        w.uint(p.branch, "mirror branch");
        require(p.segments != null, "Missing mirror segments");
        w.uint(p.segments.size(), 1, MAX_MIRROR_SEGMENTS, "mirror segment count");
        int seen = 0;
        int compressedLeft = MAX_MIRROR_COMPRESSED_BYTES;
        int uncompressedLeft = MAX_MIRROR_UNCOMPRESSED_BYTES;
        for (MirrorSegment segment : p.segments) {
            require(segment != null && segment.data != null, "Missing mirror segment data");
            w.uint(segment.id, 1, MAX_MIRROR_SEGMENTS, "mirror segment ID");
            seen = markMirrorSegment(seen, segment.id);
            w.uint(segment.uncompressedLength, 1, uncompressedLeft, "uncompressed mirror length");
            w.uint(segment.data.length, 1, compressedLeft, "compressed mirror length");
            w.bytes(segment.data, segment.data.length);
            compressedLeft -= segment.data.length;
            uncompressedLeft -= segment.uncompressedLength;
        }
    }

    private static Mirror readMirror(Reader r) throws IOException {
        int revision = r.uint(1, Integer.MAX_VALUE, "mirror revision");
        int baseRevision = r.uint(0, revision - 1, "mirror base revision");
        int depth = r.uint(1, Integer.MAX_VALUE, "mirror depth");
        int branch = r.uint("mirror branch");
        int count = r.uint(1, MAX_MIRROR_SEGMENTS, "mirror segment count");
        r.need(count * 4); // Three length/ID VarInts and at least one payload byte per segment.
        List<MirrorSegment> segments = new ArrayList<>(count);
        int seen = 0;
        int compressedLeft = MAX_MIRROR_COMPRESSED_BYTES;
        int uncompressedLeft = MAX_MIRROR_UNCOMPRESSED_BYTES;
        for (int i = 0; i < count; i++) {
            int id = r.uint(1, MAX_MIRROR_SEGMENTS, "mirror segment ID");
            seen = markMirrorSegment(seen, id);
            int uncompressed = r.uint(1, uncompressedLeft, "uncompressed mirror length");
            int compressed = r.uint(1, compressedLeft, "compressed mirror length");
            segments.add(new MirrorSegment(id, uncompressed, r.bytes(compressed)));
            compressedLeft -= compressed;
            uncompressedLeft -= uncompressed;
        }
        return new Mirror(revision, baseRevision, depth, branch, segments, true);
    }

    private static int markMirrorSegment(int seen, int id) throws IOException {
        int bit = 1 << (id - 1);
        require((seen & bit) == 0, "Duplicate mirror segment ID");
        return seen | bit;
    }

    private static void writeSnapshot(Writer w, Snapshot p) throws IOException {
        w.uint(p.revision, "revision");
        w.uint(p.round, "round");
        w.uint(p.depth, "depth");
        w.uint(p.branch, "branch");
        require(p.mode != null && p.stair != null, "Missing room mode or stair");
        validateMap(p.depth, p.branch, p.stair, p.width, p.height);
        w.octet(p.mode.ordinal());
        w.octet(p.stair.ordinal());
        w.uint(p.width, "width");
        w.uint(p.height, "height");
        w.octet(p.combat ? 1 : 0);
        w.uint(p.remainingMillis, 0, WAIT_ME_MILLIS, "remaining millis");
        int tileCount = tileCount(p.depth, p.width, p.height);
        w.fixedBytes(p.tiles, tileCount, "tiles");
        require(p.entities != null, "Missing entities");
        w.uint(p.entities.size(), 0, MAX_ENTITIES, "entity count");
        for (Entity e : p.entities) {
            require(e != null && e.kind != null, "Missing entity or kind");
            w.uint(e.id, 1, Integer.MAX_VALUE, "entity ID");
            w.octet(e.kind.code);
            w.string(e.name, MAX_NAME, "entity name");
            w.uint(e.cell, 0, cellLimit(e.kind, tileCount), "entity cell");
            w.uint(e.hp, "HP");
            w.uint(e.maxHp, e.hp, Integer.MAX_VALUE, "max HP");
            w.string(e.visual, MAX_ID, "entity visual");
            w.uint(e.image, 0, MAX_ITEM_IMAGE, "entity image");
        }
        require(p.inventory != null, "Missing inventory");
        w.uint(p.inventory.size(), 0, MAX_INVENTORY, "inventory count");
        for (Stack s : p.inventory) {
            require(s != null, "Missing inventory stack");
            w.uint(s.id, 1, Integer.MAX_VALUE, "stack ID");
            w.string(s.name, MAX_NAME, "stack name");
            w.uint(s.quantity, 1, Integer.MAX_VALUE, "stack quantity");
            w.octet(s.equipped ? 1 : 0);
            w.string(s.contentId, MAX_CONTENT_ID, "content ID");
            w.uint(s.image, 0, MAX_ITEM_IMAGE, "stack image");
        }
        w.uint(p.theme, 0, 4, "floor theme");
        require(p.visible != null && p.visible.length == tileCount, "Invalid visibility length");
        validateVisible(p.visible);
        w.bytes(p.visible, tileCount);
        require(p.members != null, "Missing party members");
        w.uint(p.members.size(), 0, MAX_PLAYERS, "party count");
        for (Member member : p.members) writeMember(w, member, p.depth, p.branch, tileCount);
    }

    private static Snapshot readSnapshot(Reader r) throws IOException {
        int revision = r.uint("revision");
        int round = r.uint("round");
        int depth = r.uint("depth");
        int branch = r.uint("branch");
        Mode mode = Mode.CODES[r.uint(0, Mode.CODES.length - 1, "room mode")];
        Stair stair = Stair.CODES[r.uint(0, Stair.CODES.length - 1, "stair")];
        int width = r.uint("width");
        int height = r.uint("height");
        validateMap(depth, branch, stair, width, height);
        boolean combat = r.bool();
        int remainingMillis = r.uint(0, WAIT_ME_MILLIS, "remaining millis");
        int tileCount = tileCount(depth, width, height);
        byte[] tiles = r.bytes(tileCount);
        int entityCount = r.count(MAX_ENTITIES, MIN_ENTITY_BYTES, "entity count");
        List<Entity> entities = new ArrayList<>(entityCount);
        for (int i = 0; i < entityCount; i++) {
            int id = r.uint(1, Integer.MAX_VALUE, "entity ID");
            Kind kind = Kind.fromCode(r.uint("entity kind"));
            String name = r.string(MAX_NAME, "entity name");
            int cell = r.uint(0, cellLimit(kind, tileCount), "entity cell");
            int hp = r.uint("HP");
            int maxHp = r.uint(hp, Integer.MAX_VALUE, "max HP");
            entities.add(new Entity(id, kind, name, cell, hp, maxHp, r.string(MAX_ID, "entity visual"),
                    r.uint(0, MAX_ITEM_IMAGE, "entity image")));
        }
        int stackCount = r.count(MAX_INVENTORY, MIN_STACK_BYTES, "inventory count");
        List<Stack> inventory = new ArrayList<>(stackCount);
        for (int i = 0; i < stackCount; i++) {
            inventory.add(new Stack(r.uint(1, Integer.MAX_VALUE, "stack ID"), r.string(MAX_NAME, "stack name"),
                    r.uint(1, Integer.MAX_VALUE, "stack quantity"), r.bool(), r.string(MAX_CONTENT_ID, "content ID"),
                    r.uint(0, MAX_ITEM_IMAGE, "stack image")));
        }
        int theme = r.uint(0, 4, "floor theme");
        byte[] visible = r.bytes(tileCount);
        validateVisible(visible);
        int memberCount = r.count(MAX_PLAYERS, MIN_MEMBER_BYTES, "party count");
        List<Member> members = new ArrayList<>(memberCount);
        for (int i = 0; i < memberCount; i++) members.add(readMember(r, depth, branch, tileCount));
        return new Snapshot(revision, round, depth, branch, mode, stair, width, height, combat,
                remainingMillis, tiles, entities, inventory, theme, visible, members, true, null);
    }

    private static void writeMember(Writer w, Member m, int depth, int branch, int tiles) throws IOException {
        require(m != null && m.decision != null && m.effects != null, "Missing party member data");
        w.uint(m.id, 1, Integer.MAX_VALUE, "member ID");
        w.string(m.name, MAX_NAME, "member name");
        w.uint(m.depth, "member depth");
        w.uint(m.branch, "member branch");
        int maxCell = memberCellLimit(m.depth, m.branch, depth, branch, tiles);
        range(m.cell, maxCell < 0 ? -1 : 0, maxCell, "member cell");
        w.uint(m.cell + 1, "member cell");
        w.uint(m.hp, "member HP");
        w.uint(m.maxHp, m.hp, Integer.MAX_VALUE, "member max HP");
        w.uint(m.shield, "member shield");
        w.uint(m.level, 0, 30, "member level");
        w.uint(m.exp, "member exp");
        w.uint(m.maxExp, 1, Integer.MAX_VALUE, "member max exp");
        w.uint(m.str, "member STR");
        w.uint(m.heroClass, 0, MODDED_HERO, "member class");
        w.uint(m.subClass, 0, 63, "member subclass");
        w.uint(m.armorTier, 0, 6, "member armor tier");
        w.uint(m.effects.size(), 0, MAX_EFFECTS, "effect count");
        for (Effect effect : m.effects) {
            require(effect != null, "Missing effect");
            w.uint(effect.icon, 0, MAX_EFFECT_ICON, "effect icon");
            w.string(effect.name, MAX_NAME, "effect name");
        }
        w.octet(m.decision.ordinal());
        w.uint(m.waitRounds, 0, WAIT_ME_ROUNDS, "wait rounds");
        w.uint(m.remainingMillis, 0, WAIT_ME_MILLIS, "member remaining millis");
        w.uint(m.color, 0, MAX_PLAYERS - 1, "party color");
        w.octet(m.activity == null ? 0 : m.activity.ordinal());
        w.octet(m.autoActing ? 1 : 0);
        w.octet(m.intent == null ? 0 : m.intent.kind.ordinal() + 1);
        if (m.intent != null) {
            Intent intent = m.intent;
            w.uint(intent.cell + 1, 0, maxCell + 1, "intent cell");
            w.string(intent.detail, MAX_NAME, "intent detail");
            w.uint(intent.turns, 0, MAX_TILES, "intent turns");
            w.uint(intent.route.size(), 0, maxCell < 0 ? 0 : MAX_PREVIEW_STEPS, "intent route size");
            int prior = m.cell;
            for (int cell : intent.route) {
                require(cell != prior, "Repeated intent route cell");
                w.uint(cell, 0, maxCell, "intent route cell");
                prior = cell;
            }
        }
    }

    private static Member readMember(Reader r, int depth, int branch, int tiles) throws IOException {
        int id = r.uint(1, Integer.MAX_VALUE, "member ID");
        String name = r.string(MAX_NAME, "member name");
        int memberDepth = r.uint("member depth");
        int memberBranch = r.uint("member branch");
        int maxCell = memberCellLimit(memberDepth, memberBranch, depth, branch, tiles);
        int cell = r.uint(maxCell < 0 ? 0 : 1, maxCell + 1, "member cell") - 1;
        int hp = r.uint("member HP");
        int maxHp = r.uint(hp, Integer.MAX_VALUE, "member max HP");
        int shield = r.uint("member shield");
        int level = r.uint(0, 30, "member level");
        int exp = r.uint("member exp");
        int maxExp = r.uint(1, Integer.MAX_VALUE, "member max exp");
        int str = r.uint("member STR");
        int heroClass = r.uint(0, MODDED_HERO, "member class");
        int subClass = r.uint(0, 63, "member subclass");
        int armorTier = r.uint(0, 6, "member armor tier");
        int count = r.count(MAX_EFFECTS, MIN_EFFECT_BYTES, "effect count");
        List<Effect> effects = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            effects.add(new Effect(r.uint(0, MAX_EFFECT_ICON, "effect icon"), r.string(MAX_NAME, "effect name")));
        }
        Decision decision = Decision.CODES[r.uint(0, Decision.CODES.length - 1, "member decision")];
        int waitRounds = r.uint(0, WAIT_ME_ROUNDS, "wait rounds");
        int remainingMillis = r.uint(0, WAIT_ME_MILLIS, "member remaining millis");
        int color = r.uint(0, MAX_PLAYERS - 1, "party color");
        Activity activity = Activity.CODES[r.uint(0, Activity.CODES.length - 1, "member activity")];
        boolean autoActing = r.bool();
        int kind = r.uint(0, IntentKind.values().length, "intent kind");
        Intent intent = null;
        if (kind != 0) {
            int destination = r.uint(0, maxCell + 1, "intent cell") - 1;
            String detail = r.string(MAX_NAME, "intent detail");
            int turns = r.uint(0, MAX_TILES, "intent turns");
            int length = r.count(maxCell < 0 ? 0 : MAX_PREVIEW_STEPS, 1, "intent route size");
            List<Integer> route = new ArrayList<>(length);
            int prior = cell;
            for (int i = 0; i < length; i++) {
                int next = r.uint(0, maxCell, "intent route cell");
                require(next != prior, "Repeated intent route cell");
                route.add(next);
                prior = next;
            }
            intent = new Intent(IntentKind.values()[kind - 1], destination, detail, turns, route);
        }
        return new Member(id, name, memberDepth, memberBranch, cell, hp, maxHp, shield, level, exp, maxExp, str,
                heroClass, subClass, armorTier, effects, decision, waitRounds, remainingMillis, color, intent, activity, autoActing);
    }

    private static void writeMemberProfile(Writer w, MemberProfile p) throws IOException {
        require(p != null && p.equipment != null && p.backpack != null && p.effects != null, "Missing member profile");
        w.uint(p.seatId, 1, Integer.MAX_VALUE, "profile seat ID");
        w.string(p.name, MAX_NAME, "profile name");
        w.uint(p.heroClass, 0, MODDED_HERO, "profile class");
        w.uint(p.subClass, 0, 63, "profile subclass");
        w.uint(p.armorTier, 0, 6, "profile armor tier");
        w.uint(p.level, 0, 30, "profile level");
        w.uint(p.exp, "profile exp");
        w.uint(p.maxExp, 1, Integer.MAX_VALUE, "profile max exp");
        w.uint(p.hp, "profile HP");
        w.uint(p.maxHp, p.hp, Integer.MAX_VALUE, "profile max HP");
        w.uint(p.shield, "profile shield");
        w.uint(p.str, "profile STR");
        w.uint(p.baseStr, "profile base STR");
        w.uint(p.gold, "profile gold");
        w.uint(p.depth, 1, Integer.MAX_VALUE, "profile depth");
        w.uint(p.branch, "profile branch");
        w.uint(p.color, 0, MAX_PLAYERS - 1, "profile color");
        w.uint(p.equipment.size(), 0, MAX_PROFILE_EQUIPMENT, "profile equipment count");
        for (ProfileItem item : p.equipment) writeProfileItem(w, item);
        w.uint(p.backpack.size(), 0, MAX_INVENTORY, "profile backpack count");
        for (ProfileItem item : p.backpack) writeProfileItem(w, item);
        w.uint(p.effects.size(), 0, MAX_EFFECTS, "profile effect count");
        for (ProfileEffect effect : p.effects) {
            require(effect != null, "Missing profile effect");
            w.uint(effect.icon, 0, MAX_EFFECT_ICON, "profile effect icon");
            w.string(effect.name, MAX_NAME, "profile effect name");
            w.string(effect.desc, MAX_EFFECT_DESC, "profile effect desc");
        }
    }

    private static MemberProfile readMemberProfile(Reader r) throws IOException {
        int seatId = r.uint(1, Integer.MAX_VALUE, "profile seat ID");
        String name = r.string(MAX_NAME, "profile name");
        int heroClass = r.uint(0, MODDED_HERO, "profile class");
        int subClass = r.uint(0, 63, "profile subclass");
        int armorTier = r.uint(0, 6, "profile armor tier");
        int level = r.uint(0, 30, "profile level");
        int exp = r.uint("profile exp");
        int maxExp = r.uint(1, Integer.MAX_VALUE, "profile max exp");
        int hp = r.uint("profile HP");
        int maxHp = r.uint(hp, Integer.MAX_VALUE, "profile max HP");
        int shield = r.uint("profile shield");
        int str = r.uint("profile STR");
        int baseStr = r.uint("profile base STR");
        int gold = r.uint("profile gold");
        int depth = r.uint(1, Integer.MAX_VALUE, "profile depth");
        int branch = r.uint("profile branch");
        int color = r.uint(0, MAX_PLAYERS - 1, "profile color");
        int eqCount = r.count(MAX_PROFILE_EQUIPMENT, 8, "profile equipment count");
        List<ProfileItem> equipment = new ArrayList<>(eqCount);
        for (int i = 0; i < eqCount; i++) equipment.add(readProfileItem(r));
        int bagCount = r.count(MAX_INVENTORY, 8, "profile backpack count");
        List<ProfileItem> backpack = new ArrayList<>(bagCount);
        for (int i = 0; i < bagCount; i++) backpack.add(readProfileItem(r));
        int effCount = r.count(MAX_EFFECTS, 3, "profile effect count");
        List<ProfileEffect> effects = new ArrayList<>(effCount);
        for (int i = 0; i < effCount; i++) {
            effects.add(new ProfileEffect(r.uint(0, MAX_EFFECT_ICON, "profile effect icon"),
                    r.string(MAX_NAME, "profile effect name"), r.string(MAX_EFFECT_DESC, "profile effect desc")));
        }
        return new MemberProfile(seatId, name, heroClass, subClass, armorTier, level, exp, maxExp,
                hp, maxHp, shield, str, baseStr, gold, depth, branch, color, equipment, backpack, effects);
    }

    private static void writeProfileItem(Writer w, ProfileItem item) throws IOException {
        require(item != null, "Missing profile item");
        w.uint(item.slot, 0, 6, "profile item slot");
        w.string(item.name, MAX_NAME, "profile item name");
        w.uint(item.quantity, 1, Integer.MAX_VALUE, "profile item quantity");
        w.uint(item.image, 0, MAX_ITEM_IMAGE, "profile item image");
        w.string(item.contentId, MAX_CONTENT_ID, "profile item content ID");
        w.uint(item.glowColor, 0, 0xFFFFFF, "profile item glow color");
        int periodCs = Float.isFinite(item.glowPeriod) && item.glowPeriod > 0
                ? Math.min(1000, Math.round(item.glowPeriod * 100f)) : 0;
        w.uint(periodCs, 0, 1000, "profile item glow period");
        w.uint(Math.max(0, Math.min(1024, item.level + 64)), 0, 1024, "profile item level");
        int flags = (item.levelKnown ? 1 : 0) | (item.cursed ? 2 : 0) | (item.cursedKnown ? 4 : 0);
        w.octet(flags);
        w.string(item.info, MAX_PROFILE_INFO, "profile item info");
    }

    private static ProfileItem readProfileItem(Reader r) throws IOException {
        int slot = r.uint(0, 6, "profile item slot");
        String name = r.string(MAX_NAME, "profile item name");
        int quantity = r.uint(1, Integer.MAX_VALUE, "profile item quantity");
        int image = r.uint(0, MAX_ITEM_IMAGE, "profile item image");
        String contentId = r.string(MAX_CONTENT_ID, "profile item content ID");
        int glowColor = r.uint(0, 0xFFFFFF, "profile item glow color");
        float glowPeriod = r.uint(0, 1000, "profile item glow period") / 100f;
        int level = r.uint(0, 1024, "profile item level") - 64;
        int flags = r.uint(0, 7, "profile item flags");
        String info = r.string(MAX_PROFILE_INFO, "profile item info");
        return new ProfileItem(slot, name, quantity, image, contentId, glowColor, glowPeriod,
                level, (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0, info);
    }

    private static int memberCellLimit(int memberDepth, int memberBranch, int depth, int branch, int tiles) {
        return memberDepth == depth && memberBranch == branch ? tiles - 1 : -1;
    }

    private static void validateVisible(byte[] visible) throws IOException {
        for (byte value : visible) require(value == 0 || value == 1, "Invalid tile visibility");
    }

    private static void validateMap(int depth, int branch, Stair stair, int width, int height) throws IOException {
        require(depth != 0 || (branch == 0 && width == 0 && height == 0), "Invalid lobby floor");
        require(depth > 0 || stair == Stair.NONE, "Stair outside a dungeon floor");
    }

    private static int tileCount(int depth, int width, int height) throws IOException {
        if (width == 0 && height == 0 && depth == 0) return 0;
        long cells = (long) width * height;
        require(cells > 0 && cells <= MAX_TILES, "Invalid map dimensions");
        return (int) cells;
    }

    private static int cellLimit(Kind kind, int tiles) throws IOException {
        if (tiles != 0) return tiles - 1;
        require(kind == Kind.PLAYER, "Only players may appear in a lobby");
        return 0;
    }

    private static int chunkLimit(int offset) {
        return Math.min(CHUNK_SIZE, MAX_PACK - offset);
    }

    private static void range(int value, int min, int max, String field) throws IOException {
        if (value < min || value > max) throw new IOException("Out of range: " + field);
    }

    private static void require(boolean condition, String reason) throws IOException {
        if (!condition) throw new IOException(reason);
    }

    private static final class Writer {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private CharsetEncoder encoder;
        private ByteBuffer utf8;

        private void room(int bytes) throws IOException {
            require(bytes <= MAX_FRAME - out.size(), "Frame too large");
        }

        private void octet(int value) throws IOException {
            room(1);
            out.write(value);
        }

        private void uint(int value, String field) throws IOException {
            uint(value, 0, Integer.MAX_VALUE, field);
        }

        private void uint(int value, int min, int max, String field) throws IOException {
            range(value, min, max, field);
            while (value >= 128) {
                octet((value & 0x7f) | 0x80);
                value >>>= 7;
            }
            octet(value);
        }

        private void signedLong(long value) throws IOException {
            room(Long.BYTES);
            for (int shift = 56; shift >= 0; shift -= 8) {
                out.write((int) (value >>> shift));
            }
        }

        private void fixedBytes(byte[] bytes, int length, String field) throws IOException {
            if (bytes == null || bytes.length != length) throw new IOException("Invalid byte length: " + field);
            bytes(bytes, length);
        }

        private void bytes(byte[] bytes, int length) throws IOException {
            room(length);
            out.write(bytes, 0, length);
        }

        private void string(String value, int limit, String field) throws IOException {
            if (value == null || value.length() > limit) throw new IOException("Missing or oversized " + field);
            if (value.isEmpty()) {
                octet(0);
                return;
            }
            if (encoder == null) {
                encoder = StandardCharsets.UTF_8.newEncoder(); // Reports malformed UTF-16 (e.g. a lone surrogate).
            }
            if (utf8 == null || utf8.capacity() < limit) utf8 = ByteBuffer.allocate(limit);
            // Use the pre-Java-9 Buffer signatures on Android.
            ((Buffer) utf8).clear();
            ((Buffer) utf8).limit(limit);
            CoderResult result = encoder.reset().encode(CharBuffer.wrap(value), utf8, true);
            if (result.isUnderflow()) result = encoder.flush(utf8);
            if (result.isError()) result.throwException();
            if (result.isOverflow()) throw new IOException("Oversized " + field);
            int length = utf8.position();
            uint(length, 0, limit, field);
            bytes(utf8.array(), length);
        }
    }

    private static final class Reader {
        private final ByteBuffer in;
        private CharsetDecoder decoder;

        private Reader(byte[] frame) {
            in = ByteBuffer.wrap(frame);
        }

        private void need(int length) throws IOException {
            require(length <= in.remaining(), "Truncated packet");
        }

        private int octet() throws IOException {
            need(1);
            return in.get() & 0xff;
        }

        private int uint(String field) throws IOException {
            return uint(0, Integer.MAX_VALUE, field);
        }

        private int uint(int min, int max, String field) throws IOException {
            int value = 0;
            for (int shift = 0; shift <= 28; shift += 7) {
                int octet = octet();
                // Only three data bits fit in the last group; a continuation bit here is invalid.
                require(shift < 28 || octet <= 7, "VarInt overflow");
                value |= (octet & 0x7f) << shift;
                if (octet < 128) {
                    require(shift == 0 || octet != 0, "Noncanonical VarInt");
                    range(value, min, max, field);
                    return value;
                }
            }
            throw new IOException("Invalid VarInt");
        }

        private int count(int max, int minBytesPerEntry, String field) throws IOException {
            int count = uint(0, max, field);
            need(count * minBytesPerEntry);
            return count;
        }

        private boolean bool() throws IOException {
            int value = octet();
            require(value <= 1, "Noncanonical boolean");
            return value == 1;
        }

        private long signedLong() throws IOException {
            need(Long.BYTES);
            return in.getLong();
        }

        private byte[] bytes(int length) throws IOException {
            need(length);
            byte[] bytes = new byte[length];
            in.get(bytes);
            return bytes;
        }

        private String string(int max, String field) throws IOException {
            int length = uint(0, max, field);
            if (length == 0) return "";
            need(length);
            if (decoder == null) decoder = StandardCharsets.UTF_8.newDecoder(); // Reports malformed UTF-8.
            int oldLimit = in.limit();
            ((Buffer) in).limit(in.position() + length);
            try {
                return decoder.decode(in).toString();
            } finally {
                ((Buffer) in).limit(oldLimit);
            }
        }
    }
}
