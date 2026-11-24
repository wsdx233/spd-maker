package dev.spdmaker.mp.protocol;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import org.junit.Test;
import static org.junit.Assert.*;

public final class MirrorGridWireTest {
    private static Wire.MirrorSegment gzip(byte[] plain) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream member = new GZIPOutputStream(bytes)) { member.write(plain); }
        return new Wire.MirrorSegment(MirrorGrid.SEGMENT, plain.length, bytes.toByteArray());
    }

    @Test public void maximumGridSurvivesWireFraming() throws IOException {
        byte[] grid = MirrorGrid.create(128, 128);
        for (int i = 0; i < MirrorGrid.MAX_CELLS; i++) {
            boolean visible = (i & 7) == 0;
            MirrorGrid.put(grid, i, visible ? 1 : 255, visible, !visible, visible);
        }
        Wire.Mirror frame = (Wire.Mirror) Wire.decode(Wire.encode(new Wire.Mirror(10, 9, 2, 0, List.of(gzip(grid)))));
        Wire.MirrorSegment segment = frame.segments.get(0);
        assertEquals(MirrorGrid.SEGMENT, segment.id);
        byte[] retained = segment.inflate();
        MirrorGrid.validate(retained);
        assertArrayEquals(grid, retained);
        assertEquals(1, MirrorGrid.terrain(retained, 0));
        assertEquals(MirrorGrid.FOV | MirrorGrid.VISITED, MirrorGrid.flags(retained, 0));
        assertEquals(255, MirrorGrid.terrain(retained, 16383));
        assertEquals(MirrorGrid.MAPPED, MirrorGrid.flags(retained, 16383));
    }

    @Test public void outOfBudgetOrTruncatedGridsAreRejected() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> MirrorGrid.create(129, 128));
        byte[] overBudget = new byte[4 + 2 * 129 * 128];
        overBudget[1] = (byte) 129;
        overBudget[3] = (byte) 128;
        assertThrows(IOException.class, () -> MirrorGrid.validate(overBudget));
        Wire.MirrorSegment segment = gzip(MirrorGrid.create(3, 4));
        byte[] truncated = Arrays.copyOf(segment.data, segment.data.length - 1);
        assertThrows(IOException.class, () -> new Wire.MirrorSegment(segment.id, segment.uncompressedLength, truncated).inflate());
    }
}
