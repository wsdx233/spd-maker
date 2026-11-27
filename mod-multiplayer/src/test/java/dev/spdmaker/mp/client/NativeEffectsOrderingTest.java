package dev.spdmaker.mp.client;

import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomEffects.Event;
import dev.spdmaker.bridge.RoomEffects.Kind;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.Assert.*;

public final class NativeEffectsOrderingTest {
    private static final int CELLS = 64;

    @Test public void independentWalksAreNotBlockedByNonCombatCues() throws IOException {
        Event moveA1 = event(Kind.MOVE, 1, 10, 11, 20, 0, 1f, 0f, "");
        Event moveA2 = event(Kind.MOVE, 1, 11, 12, 20, 0, 1f, 0f, "");
        Event moveB = event(Kind.MOVE, 2, 20, 21, 20, 0, 1f, 0f, "");
        Event moveBIntoA = event(Kind.MOVE, 2, 20, 11, 20, 0, 1f, 0f, "");
        Event statusA = event(Kind.STATUS, 1, 11, 11, 0xFFFFFF, -1, 0f, 0f, "Hungry");
        Event healthA = event(Kind.HEALTH, 1, 11, 11, 20, 0, 0f, 0f, "");

        assertFalse(NativeEffects.orderedBoundary(moveA1));
        assertFalse(NativeEffects.orderedBoundary(statusA));
        assertFalse(NativeEffects.orderedBoundary(healthA));

        assertFalse(NativeEffects.conflictsWithSkipped(moveB, List.of(moveA2, statusA, healthA)));
        assertTrue(NativeEffects.conflictsWithSkipped(moveA2, List.of(moveA1)));
        assertTrue(NativeEffects.conflictsWithSkipped(moveBIntoA, List.of(moveA2)));
    }

    @Test public void attacksAndWorldMutationsActAsStrictOrderBoundaries() throws IOException {
        Event attackA = event(Kind.ATTACK, 1, 11, 12, 0, 0, 0f, 0f, "");
        Event zapA = event(Kind.ZAP, 1, 11, 12, 0, 0, 0f, 0f, "");
        Event deathMob = event(Kind.DEATH, 9, 12, 12, 0, 0, 0f, 0f, "");
        Event trap = event(Kind.TRAP, 0, 12, 12, 0, 0, 0f, 0f, "");

        assertTrue(NativeEffects.orderedBoundary(attackA));
        assertTrue(NativeEffects.orderedBoundary(zapA));
        assertTrue(NativeEffects.orderedBoundary(deathMob));
        assertTrue(NativeEffects.orderedBoundary(trap));
    }

    private static Event event(Kind kind, int actor, int from, int to, int value, int icon,
                               float first, float second, String text) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(out)) {
            data.writeByte(4);
            data.writeByte(1);
            data.writeByte(kind.ordinal());
            data.writeInt(actor);
            data.writeInt(from);
            data.writeInt(to);
            data.writeInt(value);
            data.writeShort(icon);
            data.writeFloat(first);
            data.writeFloat(second);
            data.writeUTF(text);
        }
        return RoomEffects.decodeWire(out.toByteArray(), CELLS).get(0);
    }
}
