package dev.spdmaker.bridge;

import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModData;
import dev.spdmaker.api.Names;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import org.json.JSONObject;

/** The nested Bundle is retained even if its owning mods are not present. */
public final class ModDataComponent implements ModData {
    private static final String KEY = "spd_bridge.mod_data";
    private static final String IDENTIFIED = "spd_bridge.identified";
    private static final String GENERATED_ARTIFACTS = "spd_bridge.generated_artifacts";
    private static final String GENERATED_ROOMS = "spd_bridge.generated_rooms";
    private static final String CHALLENGES = "spd_bridge.challenges";
    private Bundle data;
    private Bundle identification;
    private Bundle generatedArtifacts;
    private Bundle generatedRooms;
    private Set<String> challenges = Collections.emptySet();
    private static volatile ModDataComponent soloDungeon;

    public static ModDataComponent dungeon() {
        ModDataComponent room = Authority.dungeonModData();
        return room == null ? soloDungeon : room;
    }

    public static ModDataComponent beginDungeon() {
        ModDataComponent room = Authority.dungeonModData();
        if (room != null) return room;
        return soloDungeon = new ModDataComponent();
    }

    public void restore(Bundle parent) {
        data = parent.contains(KEY) ? parent.getBundle(KEY) : null;
        if (data != null && data.isNull()) data = null;
        identification = parent.contains(IDENTIFIED) ? parent.getBundle(IDENTIFIED) : null;
        if (identification != null && identification.isNull()) identification = null;
        generatedArtifacts = parent.contains(GENERATED_ARTIFACTS) ? parent.getBundle(GENERATED_ARTIFACTS) : null;
        if (generatedArtifacts != null && generatedArtifacts.isNull()) generatedArtifacts = null;
        generatedRooms = parent.contains(GENERATED_ROOMS) ? parent.getBundle(GENERATED_ROOMS) : null;
        if (generatedRooms != null && generatedRooms.isNull()) generatedRooms = null;
        challenges = readChallenges(parent);
    }

    public void store(Bundle parent) {
        if (MirrorBundles.capturing()) return;
        if (data != null && ((BundlePayload) data).spdBridge$payload().length() != 0) parent.put(KEY, data);
        if (identification != null) parent.put(IDENTIFIED, identification);
        if (generatedArtifacts != null) parent.put(GENERATED_ARTIFACTS, generatedArtifacts);
        if (generatedRooms != null) parent.put(GENERATED_ROOMS, generatedRooms);
        if (!challenges.isEmpty()) parent.put(CHALLENGES, challenges.toArray(new String[0]));
    }

    static Set<String> readChallenges(Bundle parent) {
        return parent.contains(CHALLENGES) ? ModProgress.ids(parent.getStringArray(CHALLENGES)) : Collections.emptySet();
    }

    Set<String> challenges() { return challenges; }

    void snapshotChallenges(Set<String> snapshot) { challenges = snapshot; }

    boolean identified(String id) {
        return identification != null && identification.getBoolean(id);
    }

    void identify(String id) {
        if (identification == null) identification = new Bundle();
        identification.put(id, true);
    }

    boolean artifactGenerated(String id) {
        return generatedArtifacts != null && generatedArtifacts.getBoolean(id);
    }

    void markArtifactGenerated(String id) {
        requireKey(id);
        if (generatedArtifacts == null) generatedArtifacts = new Bundle();
        generatedArtifacts.put(id, true);
    }

    boolean roomGenerated(String id) {
        return generatedRooms != null && generatedRooms.getBoolean(id);
    }

    void markRoomGenerated(String id) {
        requireKey(id);
        if (generatedRooms == null) generatedRooms = new Bundle();
        generatedRooms.put(id, true);
    }

    @Override public String get(String key) {
        requireKey(key);
        if (data == null) return null;
        Object value = ((BundlePayload) data).spdBridge$payload().opt(key);
        return value instanceof String ? (String) value : null;
    }

    @Override public void put(String key, String value) {
        requireKey(key);
        Objects.requireNonNull(value, "value");
        if (data == null) data = new Bundle();
        data.put(key, value);
    }

    @Override public boolean remove(String key) {
        requireKey(key);
        return data != null && data.remove(key);
    }

    @Override public Set<String> keys() {
        if (data == null) return Collections.emptySet();
        JSONObject json = ((BundlePayload) data).spdBridge$payload();
        Set<String> result = new LinkedHashSet<>();
        for (Iterator<String> iterator = json.keys(); iterator.hasNext();) {
            String key = iterator.next();
            if (Names.isQualifiedId(key) && json.opt(key) instanceof String) result.add(key);
        }
        return Collections.unmodifiableSet(result);
    }

    private static void requireKey(String key) {
        if (!Names.isQualifiedId(key)) throw new IllegalArgumentException("Invalid mod data key: " + key);
    }

    /** Implemented by Hero and Level via their bridge mixins. */
    public interface Holder {
        ModDataComponent spdBridge$modData();
    }
}
