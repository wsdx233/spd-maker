package dev.spdmaker.mp.server;

import com.watabou.utils.Bundle;
import com.watabou.utils.FileUtils;
import dev.spdmaker.mp.protocol.Wire;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/** Multi-slot local persistence for host-owned multiplayer expeditions. */
public final class MultiplayerSave {
    public static final String DIR = "mp_saves";
    public static final int FORMAT_VERSION = 1;
    private static final String EXT = ".dat";
    private static final Pattern SAFE_ID = Pattern.compile("[a-zA-Z0-9_-]{1,64}");

    private MultiplayerSave() { }

    public static final class Summary {
        public final String id;
        public final String name;
        public final String gameVersion;
        public final long savedAt;
        public final Wire.Mode mode;
        public final DungeonWorld.CombatMode combatMode;
        public final int hostSeatId;
        public final int maxDepth;
        public final Map<String, String> requiredMods;
        public final List<Wire.VacantSeat> seats;

        public Summary(String id, String name, String gameVersion, long savedAt, Wire.Mode mode,
                       DungeonWorld.CombatMode combatMode, int hostSeatId, int maxDepth,
                       Map<String, String> requiredMods, List<Wire.VacantSeat> seats) {
            this.id = id;
            this.name = name;
            this.gameVersion = gameVersion;
            this.savedAt = savedAt;
            this.mode = mode;
            this.combatMode = combatMode;
            this.hostSeatId = hostSeatId;
            this.maxDepth = maxDepth;
            this.requiredMods = Collections.unmodifiableMap(new LinkedHashMap<>(requiredMods));
            this.seats = Collections.unmodifiableList(new ArrayList<>(seats));
        }
    }

    public static final class Loaded {
        public final Summary summary;
        final Bundle world;

        Loaded(Summary summary, Bundle world) {
            this.summary = summary;
            this.world = world;
        }
    }

    public static String newSaveId() {
        return "mp_" + System.currentTimeMillis() + "_"
                + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x10000));
    }

    public static boolean validSaveId(String id) {
        return id != null && SAFE_ID.matcher(id).matches();
    }

    private static String path(String id) {
        return DIR + "/" + id + EXT;
    }

    public static List<Summary> list() {
        if (!FileUtils.dirExists(DIR)) return Collections.emptyList();
        List<Summary> result = new ArrayList<>();
        for (String file : FileUtils.filesInDir(DIR)) {
            if (!file.endsWith(EXT)) continue;
            String id = file.substring(0, file.length() - EXT.length());
            if (!validSaveId(id)) continue;
            try {
                Bundle root = FileUtils.bundleFromFile(path(id));
                Summary summary = readSummary(root, id);
                if (summary != null) result.add(summary);
            } catch (IOException | RuntimeException ignored) {
                // Skip unreadable or incompatible files rather than breaking the save list.
            }
        }
        result.sort(Comparator.comparingLong((Summary s) -> s.savedAt).reversed());
        return result;
    }

    public static Loaded load(String saveId) throws IOException {
        if (!validSaveId(saveId)) throw new IOException("Invalid multiplayer save ID");
        Bundle root = FileUtils.bundleFromFile(path(saveId));
        Summary summary = readSummary(root, saveId);
        if (summary == null) throw new IOException("Unsupported or corrupted multiplayer save");
        Bundle world = root.getBundle("world");
        if (world == null || world.isNull()) throw new IOException("Missing world data in multiplayer save");
        return new Loaded(summary, world);
    }

    public static void save(Summary summary, Bundle world) throws IOException {
        if (summary == null || !validSaveId(summary.id) || world == null) {
            throw new IOException("Invalid multiplayer save data");
        }
        Bundle root = new Bundle();
        root.put("format", FORMAT_VERSION);
        root.put("saveId", summary.id);
        root.put("saveName", summary.name);
        root.put("gameVersion", summary.gameVersion);
        root.put("savedAt", summary.savedAt);
        root.put("mode", summary.mode.name());
        root.put("combatMode", summary.combatMode.name());
        root.put("hostSeatId", summary.hostSeatId);
        root.put("maxDepth", summary.maxDepth);

        String[] modKeys = new String[summary.requiredMods.size()];
        String[] modDigests = new String[summary.requiredMods.size()];
        int modIndex = 0;
        for (Map.Entry<String, String> entry : summary.requiredMods.entrySet()) {
            modKeys[modIndex] = entry.getKey();
            modDigests[modIndex] = entry.getValue();
            modIndex++;
        }
        root.put("modKeys", modKeys);
        root.put("modDigests", modDigests);

        root.put("seatCount", summary.seats.size());
        for (int i = 0; i < summary.seats.size(); i++) {
            Wire.VacantSeat seat = summary.seats.get(i);
            Bundle sb = new Bundle();
            sb.put("id", seat.id);
            sb.put("name", seat.name);
            sb.put("heroClass", seat.heroClass);
            sb.put("armorTier", seat.armorTier);
            sb.put("level", seat.level);
            sb.put("hp", seat.hp);
            sb.put("maxHp", seat.maxHp);
            sb.put("depth", seat.depth);
            sb.put("branch", seat.branch);
            sb.put("color", seat.color);
            sb.put("alive", seat.alive);
            root.put("seat_" + i, sb);
        }
        root.put("world", world);
        FileUtils.bundleToFile(path(summary.id), root);
    }

    public static boolean delete(String saveId) {
        return validSaveId(saveId) && FileUtils.deleteFile(path(saveId));
    }

    private static Summary readSummary(Bundle root, String fallbackId) {
        if (root == null || root.isNull() || root.getInt("format") != FORMAT_VERSION) return null;
        String id = root.getString("saveId");
        if (!validSaveId(id)) id = fallbackId;
        String name = root.getString("saveName");
        if (name == null || name.isEmpty()) name = id;
        String gameVersion = root.getString("gameVersion");
        long savedAt = root.getLong("savedAt");
        Wire.Mode mode;
        DungeonWorld.CombatMode combatMode;
        try {
            mode = Wire.Mode.valueOf(root.getString("mode"));
            combatMode = DungeonWorld.CombatMode.valueOf(root.getString("combatMode"));
        } catch (IllegalArgumentException e) {
            return null;
        }
        int hostSeatId = root.getInt("hostSeatId");
        int maxDepth = Math.max(1, root.getInt("maxDepth"));

        Map<String, String> mods = new LinkedHashMap<>();
        String[] modKeys = root.getStringArray("modKeys");
        String[] modDigests = root.getStringArray("modDigests");
        if (modKeys != null && modDigests != null && modKeys.length == modDigests.length) {
            for (int i = 0; i < modKeys.length; i++) {
                if (modKeys[i] != null && modDigests[i] != null) mods.put(modKeys[i], modDigests[i]);
            }
        }

        int seatCount = root.getInt("seatCount");
        if (seatCount < 1 || seatCount > Wire.MAX_PLAYERS) return null;
        List<Wire.VacantSeat> seats = new ArrayList<>(seatCount);
        for (int i = 0; i < seatCount; i++) {
            Bundle sb = root.getBundle("seat_" + i);
            if (sb == null || sb.isNull()) return null;
            int seatId = sb.getInt("id");
            if (seatId <= 0) return null;
            int hp = Math.max(0, sb.getInt("hp"));
            int maxHp = Math.max(hp, sb.getInt("maxHp"));
            seats.add(new Wire.VacantSeat(
                    seatId,
                    sb.getString("name"),
                    Math.max(0, Math.min(Wire.MODDED_HERO, sb.getInt("heroClass"))),
                    Math.max(0, Math.min(6, sb.getInt("armorTier"))),
                    Math.max(0, Math.min(30, sb.getInt("level"))),
                    hp, maxHp,
                    Math.max(1, sb.getInt("depth")),
                    Math.max(0, sb.getInt("branch")),
                    Math.max(0, Math.min(Wire.MAX_PLAYERS - 1, sb.getInt("color"))),
                    sb.getBoolean("alive")
            ));
        }
        return new Summary(id, name, gameVersion == null ? "" : gameVersion, savedAt, mode, combatMode,
                hostSeatId, maxDepth, mods, seats);
    }
}
