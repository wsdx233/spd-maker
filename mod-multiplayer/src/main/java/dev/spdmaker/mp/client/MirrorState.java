package dev.spdmaker.mp.client;

import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.mp.protocol.Wire;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** The connection's atomic, bounded native baseline. No game objects are deserialized here. */
final class MirrorState {
    static final int MAP = 1, ENTITIES = 2, HERO = 3;
    private static final int MAX_EFFECT_FRAMES = 8;
    private static final long EFFECT_TTL = TimeUnit.SECONDS.toNanos(2);

    final int revision, depth, branch;
    final byte[] effects;
    private final byte[][] sections;
    private final List<EffectFrame> history;

    private MirrorState(Wire.Mirror frame, byte[][] sections, byte[] effects, List<EffectFrame> history) {
        revision = frame.revision;
        depth = frame.depth;
        branch = frame.branch;
        this.sections = sections;
        this.effects = effects;
        this.history = history;
    }

    static MirrorState apply(MirrorState current, Wire.Mirror frame) throws IOException {
        boolean reset = frame.baseRevision == 0;
        if (current != null && frame.revision <= current.revision) throw new IOException("Stale native room state");
        if (!reset && (current == null || frame.baseRevision != current.revision
                || frame.depth != current.depth || frame.branch != current.branch)) {
            throw new IOException("Missing native room baseline");
        }
        byte[][] next = reset ? new byte[HERO][] : current.sections.clone();
        byte[] effects = null;
        for (Wire.MirrorSegment segment : frame.segments) {
            if (segment.id == RoomEffects.SEGMENT) {
                if (reset || segment.uncompressedLength > RoomEffects.MAX_BYTES) throw new IOException("Invalid room effect section");
                effects = segment.inflate();
                continue;
            }
            if (segment.id < MAP || segment.id > HERO) throw new IOException("Unknown native room section");
            next[segment.id - 1] = segment.inflate();
        }
        int size = 0;
        for (byte[] section : next) {
            if (section == null) throw new IOException("Incomplete native room state");
            size += section.length;
        }
        if (size > Wire.MAX_MIRROR_UNCOMPRESSED_BYTES) throw new IOException("Native room state too large");
        List<EffectFrame> history = reset ? Collections.emptyList() : current.history;
        if (effects != null) {
            long now = System.nanoTime();
            List<EffectFrame> nextHistory = new ArrayList<>(MAX_EFFECT_FRAMES);
            for (int i = Math.max(0, history.size() - MAX_EFFECT_FRAMES + 1); i < history.size(); i++) {
                EffectFrame batch = history.get(i);
                if (now - batch.received < EFFECT_TTL) nextHistory.add(batch);
            }
            nextHistory.add(new EffectFrame(frame.revision, now, effects));
            history = nextHistory;
        }
        return new MirrorState(frame, next, effects, history);
    }

    Iterable<byte[]> effectsAfter(int consumedRevision) {
        if (history.isEmpty() || history.get(history.size() - 1).revision <= consumedRevision) {
            return Collections.emptyList();
        }
        long now = System.nanoTime();
        List<byte[]> batches = new ArrayList<>(history.size());
        for (EffectFrame frame : history) {
            if (frame.revision > consumedRevision && now - frame.received < EFFECT_TTL) batches.add(frame.bytes);
        }
        return batches;
    }

    private static final class EffectFrame {
        final int revision;
        final long received;
        final byte[] bytes;

        EffectFrame(int revision, long received, byte[] bytes) {
            this.revision = revision;
            this.received = received;
            this.bytes = bytes;
        }
    }

    byte[] section(int id) { return sections[id - 1]; }

    boolean changed(MirrorState previous, int id) {
        return previous == null || section(id) != previous.section(id);
    }
}
