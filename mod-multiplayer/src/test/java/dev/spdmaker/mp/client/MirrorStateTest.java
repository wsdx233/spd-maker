package dev.spdmaker.mp.client;

import dev.spdmaker.mp.protocol.MirrorGrid;
import dev.spdmaker.mp.protocol.MirrorSections;
import dev.spdmaker.mp.protocol.Wire;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import org.junit.Test;
import static org.junit.Assert.*;

public final class MirrorStateTest {
    private static Wire.MirrorSegment section(int id, byte[] payload) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) { gzip.write(payload); }
        return new Wire.MirrorSegment(id, payload.length, bytes.toByteArray());
    }

    private static Wire.Mirror frame(int revision, int base, Wire.MirrorSegment... sections) {
        return new Wire.Mirror(revision, base, 1, 0, Arrays.asList(sections));
    }

    private static List<Wire.MirrorSegment> full() throws IOException {
        byte[] empty = "{}".getBytes(StandardCharsets.UTF_8);
        return List.of(section(MirrorSections.MAP, "{\"width\":3,\"height\":4}".getBytes(StandardCharsets.UTF_8)),
                section(MirrorSections.ENTITIES, empty), section(MirrorSections.HERO, empty),
                section(MirrorGrid.SEGMENT, MirrorGrid.create(3, 4)), section(MirrorSections.INVENTORY, empty),
                section(MirrorSections.JOURNAL, empty), section(MirrorSections.HEAPS, empty),
                section(MirrorSections.FEATURES, empty));
    }

    private static MirrorState baseline() throws IOException {
        return MirrorState.apply(null, new Wire.Mirror(7, 0, 1, 0, full()));
    }

    @Test public void gridOnlyDeltaPreservesJsonButCannotInitializeOrReplay() throws IOException {
        MirrorState first = baseline();
        byte[] fog = MirrorGrid.create(3, 4);
        MirrorGrid.put(fog, 11, 255, false, true, false);
        Wire.MirrorSegment grid = section(MirrorGrid.SEGMENT, fog);
        Wire.Mirror delta = frame(9, 7, grid);
        MirrorState second = MirrorState.apply(first, delta);
        assertTrue(second.changed(first, MirrorGrid.SEGMENT));
        for (Wire.MirrorSegment section : full()) {
            if (section.id != MirrorGrid.SEGMENT) assertFalse(second.changed(first, section.id));
        }
        assertEquals(255, MirrorGrid.terrain(second.section(MirrorGrid.SEGMENT), 11));
        assertEquals(MirrorGrid.MAPPED, MirrorGrid.flags(second.section(MirrorGrid.SEGMENT), 11));
        assertEquals(0, MirrorGrid.flags(first.section(MirrorGrid.SEGMENT), 11));
        assertThrows(IOException.class, () -> MirrorState.apply(null, frame(1, 0, grid)));
        assertThrows(IOException.class, () -> MirrorState.apply(null, delta));
        assertThrows(IOException.class, () -> MirrorState.apply(second, delta));
        assertThrows(IOException.class, () -> MirrorState.apply(second, frame(10, 7, grid)));
        assertThrows(IOException.class, () -> MirrorState.apply(second, new Wire.Mirror(10, 9, 2, 0, List.of(grid))));
    }

    @Test public void fullSnapshotCannotInheritGridOrColdSections() throws IOException {
        MirrorState first = baseline();
        for (int id : List.of(MirrorGrid.SEGMENT, MirrorSections.INVENTORY, MirrorSections.JOURNAL,
                MirrorSections.HEAPS, MirrorSections.FEATURES)) {
            List<Wire.MirrorSegment> incomplete = new ArrayList<>(full());
            incomplete.removeIf(segment -> segment.id == id);
            assertThrows(IOException.class, () -> MirrorState.apply(first, new Wire.Mirror(8, 0, 1, 0, incomplete)));
        }
    }

    @Test public void independentColdDeltasShareTheRetainedByteBudget() throws IOException {
        MirrorState first = baseline();
        byte[] half = new byte[Wire.MAX_MIRROR_UNCOMPRESSED_BYTES / 2];
        MirrorState second = MirrorState.apply(first, frame(8, 7, section(MirrorSections.INVENTORY, half)));
        assertTrue(second.changed(first, MirrorSections.INVENTORY));
        for (Wire.MirrorSegment section : full()) {
            if (section.id != MirrorSections.INVENTORY) assertSame(first.section(section.id), second.section(section.id));
        }
        Wire.Mirror oversized = frame(9, 8, section(MirrorSections.FEATURES, half));
        assertThrows(IOException.class, () -> MirrorState.apply(second, oversized));
    }

    @Test public void malformedGridPayloads() throws IOException {
        byte[] valid = MirrorGrid.create(3, 4);
        byte[] reserved = valid.clone(), invalidWidth = valid.clone();
        reserved[reserved.length - 1] = 8;
        invalidWidth[1] = 0;
        MirrorState first = baseline();
        for (byte[] bad : List.of(new byte[3], invalidWidth, Arrays.copyOf(valid, valid.length - 1),
                Arrays.copyOf(valid, valid.length + 1), reserved)) {
            Wire.Mirror patch = frame(8, 7, section(MirrorGrid.SEGMENT, bad));
            assertThrows(IOException.class, () -> MirrorState.apply(first, patch));
        }
    }
}
