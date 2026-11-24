package dev.spdmaker.bridge;

import com.watabou.utils.Bundle;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;

import static org.junit.Assert.*;

public class ModProgressTest {
    @Test public void runSnapshotRoundTripsMoreThanThirtyTwoIdsAndSurvivesAbsentMods() throws IOException {
        Set<String> expected = new LinkedHashSet<>();
        for (int i = 0; i < 80; i++) expected.add("example:challenge_" + i);
        ModDataComponent initial = new ModDataComponent();
        initial.snapshotChallenges(ModProgress.ids(expected.toArray(new String[0])));
        Bundle save = new Bundle();
        save.put("challenges", 7);
        initial.store(save);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertTrue(Bundle.write(save, bytes, false));

        ModDataComponent loaded = new ModDataComponent();
        Bundle read = Bundle.read(new ByteArrayInputStream(bytes.toByteArray()));
        loaded.restore(read);
        assertEquals(expected, loaded.challenges());
        assertEquals(7, read.getInt("challenges"));
        assertThrows(UnsupportedOperationException.class, () -> loaded.challenges().clear());
        loaded.restore(new Bundle());
        assertTrue(loaded.challenges().isEmpty());
    }

    @Test public void ignoresMalformedIdsAndDeduplicatesProgress() {
        assertEquals(Set.of("example:challenge"), ModProgress.ids(new String[]{
                "example:challenge", "example:challenge", "Example:challenge", "challenge", null
        }));
    }
}
