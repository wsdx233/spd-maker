package dev.spdmaker.api;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class MobSpecTest {
    @Test public void preservesLegacyDefaultsAndCopiesIdWithoutDiscardingOptions() {
        MobSpec legacy = new MobSpec("test:rat", 4, 3, 2, 1, 2);
        assertEquals(4, legacy.health);
        assertEquals(1, legacy.exp);
        assertEquals(29, legacy.maxLevel);
        assertNull(legacy.sprite);
        assertSame(legacy, legacy.withId("test:rat"));

        MobSpec.Phase first = new MobSpec.Phase(0.75f, (ctx, self) -> { });
        MobSpec.Phase second = new MobSpec.Phase(0.25f, (ctx, self) -> { });
        MobSpec.Builder builder = MobSpec.builder(50, 8, 3, 2, 6)
                .bossPhase(second).bossPhase(first).guaranteedLoot("vanilla:gold");
        MobSpec built = builder.build();
        builder.guaranteedLoot("vanilla:dagger");
        MobSpec named = built.withId("test:boss");
        assertEquals("test:boss", named.id);
        assertNull(built.id);
        assertTrue(named.properties.contains(MobSpec.Property.BOSS));
        assertEquals(1, named.guaranteedLoot.size());
        assertSame(first, named.bossPhases.get(0));
        assertSame(second, named.bossPhases.get(1));
        assertThrows(UnsupportedOperationException.class, () -> named.bossPhases.clear());
    }

    @Test public void spriteFramesDoNotAliasCallerArrays() {
        int[] frames = {0, 1, 0, 2};
        SpriteSpec sprite = new SpriteSpec("textures/mobs/wisp.png", 16, 16, 8, frames, null, null, null);
        frames[0] = 50;
        sprite.run()[1] = 40;
        assertArrayEquals(new int[]{0, 1, 0, 2}, sprite.idle());
        assertArrayEquals(sprite.idle(), sprite.run());
        assertThrows(IllegalArgumentException.class, () -> new SpriteSpec("../wisp.png", 16, 16, 8, null, null, null, null));
    }
}
