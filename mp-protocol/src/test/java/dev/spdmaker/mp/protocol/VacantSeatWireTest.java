package dev.spdmaker.mp.protocol;

import org.junit.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.Assert.*;

public class VacantSeatWireTest {
    @Test public void seatOfferAndClaimRoundTripAndValidate() throws IOException {
        Wire.VacantSeat first = new Wire.VacantSeat(1, "Alice", 0, 2, 5, 32, 40, 3, 0, 0, true);
        Wire.VacantSeat second = new Wire.VacantSeat(2, "Bob", 1, 1, 4, 0, 35, 3, 1, 2, false);
        Wire.SeatOffer offer = new Wire.SeatOffer(List.of(first, second));

        Wire.SeatOffer decoded = (Wire.SeatOffer) Wire.decode(Wire.encode(offer));
        assertEquals(2, decoded.seats.size());
        assertEquals(1, decoded.seats.get(0).id);
        assertEquals("Alice", decoded.seats.get(0).name);
        assertEquals(0, decoded.seats.get(0).heroClass);
        assertEquals(2, decoded.seats.get(0).armorTier);
        assertEquals(5, decoded.seats.get(0).level);
        assertEquals(32, decoded.seats.get(0).hp);
        assertEquals(40, decoded.seats.get(0).maxHp);
        assertEquals(3, decoded.seats.get(0).depth);
        assertEquals(0, decoded.seats.get(0).branch);
        assertEquals(0, decoded.seats.get(0).color);
        assertTrue(decoded.seats.get(0).alive);

        assertEquals(2, decoded.seats.get(1).id);
        assertEquals("Bob", decoded.seats.get(1).name);
        assertEquals(1, decoded.seats.get(1).branch);
        assertFalse(decoded.seats.get(1).alive);

        Wire.ClaimSeat claim = (Wire.ClaimSeat) Wire.decode(Wire.encode(new Wire.ClaimSeat(2)));
        assertEquals(2, claim.seatId);

        assertThrows(IOException.class, () -> Wire.encode(new Wire.SeatOffer(List.of())));
        assertThrows(IOException.class, () -> Wire.encode(new Wire.SeatOffer(List.of(first, first))));
        assertThrows(IOException.class, () -> Wire.encode(new Wire.ClaimSeat(0)));
        assertThrows(IOException.class, () -> Wire.encode(new Wire.SeatOffer(List.of(
                new Wire.VacantSeat(1, "Bad", 0, 0, 1, 50, 40, 1, 0, 0, true)))));
    }
}
