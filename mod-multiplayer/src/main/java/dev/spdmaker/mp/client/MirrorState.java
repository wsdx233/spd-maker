package dev.spdmaker.mp.client;

import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.mp.protocol.MirrorGrid;
import dev.spdmaker.mp.protocol.MirrorSections;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.server.LocalMirror;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** The connection's atomic, bounded native baseline. No game objects are deserialized here. */
final class MirrorState {
    private static final int MAX_EFFECT_FRAMES = 8;
    private static final long EFFECT_TTL = TimeUnit.SECONDS.toNanos(2);

    final int revision, depth, branch;
    final int baselineRevision;
    final byte[] effects;
    final Set<String> matchedMods;
    // Indexed by segment ID minus one: owned binary/remote bytes or immutable local JSON.
    private final Object[] sections;
    private final List<EffectFrame> history;
    // Set by the receive lane before handing a remote state to the render lane.
    NativeMirror.Snapshot prepared;

    private MirrorState(int revision, int depth, int branch, int baselineRevision, Object[] sections,
                        byte[] effects, List<EffectFrame> history, Set<String> matchedMods) {
        this.revision = revision;
        this.depth = depth;
        this.branch = branch;
        this.baselineRevision = baselineRevision;
        this.sections = sections;
        this.effects = effects;
        this.history = history;
        this.matchedMods = matchedMods;
    }

    static MirrorState apply(MirrorState current, Wire.Mirror frame) throws IOException {
        return apply(current, frame, Collections.emptySet());
    }

    private static MirrorState apply(MirrorState current, Wire.Mirror frame, Set<String> matchedMods) throws IOException {
        checkLineage(current, frame.revision, frame.baseRevision, frame.depth, frame.branch);
        Object[] replacements = new Object[MirrorSections.FEATURES];
        int remaining = Wire.MAX_MIRROR_UNCOMPRESSED_BYTES;
        for (Wire.MirrorSegment segment : frame.segments) {
            int id = segment.id;
            if (id < MirrorSections.MAP || id > MirrorSections.FEATURES || replacements[id - 1] != null) {
                throw new IOException("Unknown or duplicate native room section");
            }
            if (segment.uncompressedLength > remaining) throw new IOException("Native room replacements too large");
            if (id == RoomEffects.SEGMENT && (frame.baseRevision == 0 || segment.uncompressedLength > RoomEffects.MAX_BYTES)) {
                throw new IOException("Invalid room effect section");
            }
            if (id == MirrorGrid.SEGMENT && segment.uncompressedLength > MirrorGrid.MAX_BYTES) {
                throw new IOException("Native grid too large");
            }
            replacements[id - 1] = segment.inflate();
            remaining -= segment.uncompressedLength;
        }
        return apply(current, frame.revision, frame.baseRevision, frame.depth, frame.branch, replacements, matchedMods);
    }

    static MirrorState prepareRemote(MirrorState current, Wire.Mirror frame, Set<String> matchedMods) throws IOException {
        MirrorState next = apply(current, frame, matchedMods);
        next.prepared = NativeMirror.prepare(next, current == null ? null : current.prepared);
        if (next.effects != null) {
            next.history.get(next.history.size() - 1).decoded = RoomEffects.decodeWire(next.effects, next.prepared.cells());
        }
        return next;
    }

    static MirrorState applyLocal(MirrorState current, LocalMirror frame, Set<String> matchedMods) throws IOException {
        checkLineage(current, frame.revision, frame.baseRevision, frame.depth, frame.branch);
        return apply(current, frame.revision, frame.baseRevision, frame.depth, frame.branch, frame.takeSections(), matchedMods);
    }

    private static void checkLineage(MirrorState current, int revision, int baseRevision, int depth, int branch) throws IOException {
        if (revision <= 0 || baseRevision < 0 || baseRevision >= revision || depth <= 0 || branch < 0
                || current != null && revision <= current.revision) throw new IOException("Invalid native room revision");
        if (baseRevision != 0 && (current == null || baseRevision != current.revision
                || depth != current.depth || branch != current.branch)) throw new IOException("Missing native room baseline");
    }

    /** Both transports install only bounded, validated replacements, with unchanged sections shared. */
    private static MirrorState apply(MirrorState current, int revision, int baseRevision, int depth, int branch,
                                     Object[] next, Set<String> matchedMods) throws IOException {
        boolean reset = baseRevision == 0;
        if (next == null || next.length != MirrorSections.FEATURES) throw new IOException("Invalid native mirror sections");
        byte[] effects = binary(next[RoomEffects.SEGMENT - 1]);
        if (effects != null && (reset || effects.length == 0 || effects.length > RoomEffects.MAX_BYTES)) {
            throw new IOException("Invalid room effect section");
        }
        byte[] grid = binary(next[MirrorGrid.SEGMENT - 1]);
        if (grid != null) MirrorGrid.validate(grid);
        next[RoomEffects.SEGMENT - 1] = null; // Never retained in the baseline.
        long updated = effects == null ? 0 : effects.length, retained = 0;
        for (int i = 0; i < next.length; i++) {
            if (i == RoomEffects.SEGMENT - 1) continue;
            Object replacement = next[i];
            if (replacement != null) {
                long bytes = size(replacement);
                if (bytes == 0) throw new IOException("Empty native room section");
                updated += bytes;
            } else if (!reset) {
                next[i] = current.sections[i];
            }
            if (next[i] == null) throw new IOException("Incomplete native room state");
            retained += size(next[i]);
        }
        if (updated == 0 || updated > Wire.MAX_MIRROR_UNCOMPRESSED_BYTES || retained > Wire.MAX_MIRROR_UNCOMPRESSED_BYTES) {
            throw new IOException("Invalid native room state size");
        }
        List<EffectFrame> history = reset ? Collections.emptyList() : current.history;
        if (effects != null) {
            long now = System.nanoTime();
            List<EffectFrame> nextHistory = new ArrayList<>(MAX_EFFECT_FRAMES);
            for (int i = Math.max(0, history.size() - MAX_EFFECT_FRAMES + 1); i < history.size(); i++) {
                EffectFrame batch = history.get(i);
                if (now - batch.received < EFFECT_TTL) nextHistory.add(batch);
            }
            nextHistory.add(new EffectFrame(revision, now, effects));
            history = nextHistory;
        }
        return new MirrorState(revision, depth, branch, reset ? revision : current.baselineRevision, next, effects, history,
                matchedMods);
    }

    private static byte[] binary(Object section) throws IOException {
        if (section == null || section instanceof byte[]) return (byte[]) section;
        throw new IOException("Invalid binary native room section");
    }

    private static long size(Object section) throws IOException {
        if (section instanceof LocalMirror.Text) return ((LocalMirror.Text) section).utf8Bytes;
        if (section instanceof byte[]) return ((byte[]) section).length;
        throw new IOException("Invalid native room section type");
    }

    Iterable<EffectFrame> effectsAfter(int consumedRevision) {
        if (history.isEmpty() || history.get(history.size() - 1).revision <= consumedRevision) {
            return Collections.emptyList();
        }
        long now = System.nanoTime();
        List<EffectFrame> batches = new ArrayList<>(history.size());
        for (EffectFrame frame : history) {
            if (frame.revision > consumedRevision && now - frame.received < EFFECT_TTL) batches.add(frame);
        }
        return batches;
    }

    static final class EffectFrame {
        final int revision;
        final long received;
        final byte[] bytes;
        List<RoomEffects.Event> decoded;

        EffectFrame(int revision, long received, byte[] bytes) {
            this.revision = revision;
            this.received = received;
            this.bytes = bytes;
        }

        List<RoomEffects.Event> cues(int cells) throws IOException {
            return decoded != null ? decoded : RoomEffects.decodeWire(bytes, cells);
        }
    }

    byte[] section(int id) { return (byte[]) sections[id - 1]; }

    String text(int id) throws IOException {
        Object section = sections[id - 1];
        return section instanceof LocalMirror.Text ? ((LocalMirror.Text) section).value
                : StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap((byte[]) section)).toString();
    }

    boolean changed(MirrorState previous, int id) {
        return previous == null || sections[id - 1] != previous.sections[id - 1];
    }
}
