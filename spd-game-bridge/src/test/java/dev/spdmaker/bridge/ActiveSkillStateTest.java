package dev.spdmaker.bridge;

import com.watabou.utils.Bundle;
import dev.spdmaker.api.meta.ActiveSkillSpec;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.Assert.*;

public class ActiveSkillStateTest {
    private static final String SKILL = "test:skill";

    @Test public void recoversOneChargePerIntervalWithoutRestartingTheTimer() {
        var state = new ActiveSkillState();
        var skill = skill(3, 5);
        assertEquals(3, state.status(SKILL, skill, 9).charges);
        assertTrue(state.spend(SKILL, skill, 10));
        assertTrue(state.spend(SKILL, skill, 12));
        assertTrue(state.spend(SKILL, skill, 13));
        assertFalse(state.spend(SKILL, skill, 14));
        assertEquals(15, state.status(SKILL, skill, 14).next, 0);
        assertEquals(1, state.status(SKILL, skill, 15).charges);
        assertEquals(2, state.status(SKILL, skill, 20).charges);
        assertTrue(state.spend(SKILL, skill, 20));
        assertEquals(1, state.status(SKILL, skill, 21).charges);
        assertEquals(25, state.status(SKILL, skill, 21).next, 0);
        assertEquals(3, state.status(SKILL, skill, 30).charges);
    }

    @Test public void restoresADepletedSkillFromAHeroBundle() throws IOException {
        var state = new ActiveSkillState();
        var skill = skill(2, 5);
        assertTrue(state.spend(SKILL, skill, 50.5f));
        assertTrue(state.spend(SKILL, skill, 51.5f));
        assertTrue(state.spend("test:other", skill, 52.5f));

        Bundle hero = new Bundle();
        state.store(hero);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertTrue(Bundle.write(hero, bytes, false));
        var restored = new ActiveSkillState();
        restored.restore(Bundle.read(new ByteArrayInputStream(bytes.toByteArray())));
        assertEquals(0, restored.status(SKILL, skill, 52.5f).charges);
        assertEquals(55.5f, restored.status(SKILL, skill, 52.5f).next, 0);
        assertEquals(1, restored.status("test:other", skill, 52.5f).charges);
        assertEquals(1, restored.status(SKILL, skill, 55.5f).charges);
        assertEquals(2, restored.status(SKILL, skill, 60.5f).charges);
        restored.restore(new Bundle());
        assertEquals(2, restored.status(SKILL, skill, 52.5f).charges);
    }

    @Test public void zeroCooldownNeverDepletesCharges() {
        var state = new ActiveSkillState();
        var skill = skill(1, 0);
        assertTrue(state.spend(SKILL, skill, 50));
        assertTrue(state.spend(SKILL, skill, 50));
        assertEquals(1, state.status(SKILL, skill, 50).charges);
    }

    private static ActiveSkillSpec skill(int charges, int cooldown) {
        return new ActiveSkillSpec.Builder().charges(charges).cooldown(cooldown)
                .onCast((ctx, hero, target, points) -> { }).build();
    }
}
