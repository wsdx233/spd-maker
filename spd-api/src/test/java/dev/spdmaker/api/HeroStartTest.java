package dev.spdmaker.api;

import dev.spdmaker.api.world.ItemOptions;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class HeroStartTest {
    @Test public void oldGrantSamAcceptsDefaultOptionsButNeverDropsOverrides() {
        List<String> received = new ArrayList<>();
        HeroStart.Grant oldGrant = received::add;
        HeroStart listener = grant -> grant.accept("example:sword");
        listener.onStart(oldGrant);
        oldGrant.accept("example:axe", ItemOptions.DEFAULT);
        assertThrows(UnsupportedOperationException.class,
                () -> oldGrant.accept("example:axe", new ItemOptions(2, 0, null, null, -1)));
        assertEquals(java.util.Arrays.asList("example:sword", "example:axe"), received);
    }

    @Test public void rejectsInvalidQuantityAndQuickslotSentinel() {
        assertThrows(IllegalArgumentException.class, () -> new ItemOptions(0, 0, null, null, -1));
        assertThrows(IllegalArgumentException.class, () -> new ItemOptions(1, 0, null, null, -2));
    }
}
