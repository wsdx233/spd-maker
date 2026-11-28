package dev.spdmaker.mp.protocol;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public final class PartyDisplayWireTest {

    @Test public void roundTripActivityInspectProfileAndNewCommands() throws Exception {
        Wire.SetActivity setAct = (Wire.SetActivity) Wire.decode(Wire.encode(new Wire.SetActivity(Wire.Activity.BAG)));
        assertEquals(Wire.Activity.BAG, setAct.activity);

        Wire.InspectMember inspect = (Wire.InspectMember) Wire.decode(Wire.encode(new Wire.InspectMember(2)));
        assertEquals(2, inspect.seatId);

        Wire.ProfileItem eq = new Wire.ProfileItem(0, "Longsword +2", 1, 12, "", 0x44AAFF, 1.25f,
                2, true, false, true, "A reliable blade.");
        Wire.ProfileItem cursedBag = new Wire.ProfileItem(6, "Cursed Ring", 1, 30, "", 0, 0f,
                -1, true, true, true, "Feels cold.");
        Wire.ProfileEffect eff = new Wire.ProfileEffect(5, "Haste", "Moves faster.");
        Wire.MemberProfile profile = new Wire.MemberProfile(2, "Alice", 1, 2, 3, 7, 14, 40,
                32, 45, 8, 14, 13, 250, 4, 0, 1, List.of(eq), List.of(cursedBag), List.of(eff));
        Wire.MemberProfile decoded = (Wire.MemberProfile) Wire.decode(Wire.encode(profile));
        assertEquals(2, decoded.seatId);
        assertEquals("Alice", decoded.name);
        assertEquals(14, decoded.exp);
        assertEquals(40, decoded.maxExp);
        assertEquals(8, decoded.shield);
        assertEquals(14, decoded.str);
        assertEquals(13, decoded.baseStr);
        assertEquals(250, decoded.gold);
        assertEquals(1, decoded.equipment.size());
        assertEquals("Longsword +2", decoded.equipment.get(0).name);
        assertEquals(2, decoded.equipment.get(0).level);
        assertEquals(1.25f, decoded.equipment.get(0).glowPeriod, 0.02f);
        assertEquals(1, decoded.backpack.size());
        assertEquals(-1, decoded.backpack.get(0).level);
        assertTrue(decoded.backpack.get(0).cursed);
        assertEquals(1, decoded.effects.size());
        assertEquals("Moves faster.", decoded.effects.get(0).desc);

        // New action commands
        Wire.Action cancel = (Wire.Action) Wire.decode(Wire.encode(new Wire.Action(3, 1, 0, Wire.Command.CANCEL, 0)));
        assertEquals(Wire.Command.CANCEL, cancel.command);
        Wire.Action follow = (Wire.Action) Wire.decode(Wire.encode(new Wire.Action(3, 1, 0, Wire.Command.FOLLOW, 2)));
        assertEquals(Wire.Command.FOLLOW, follow.command);
        assertEquals(2, follow.target);
        Wire.Action gotoCell = (Wire.Action) Wire.decode(Wire.encode(new Wire.Action(3, 1, 0, Wire.Command.GOTO_CELL, 42)));
        assertEquals(Wire.Command.GOTO_CELL, gotoCell.command);
        assertEquals(42, gotoCell.target);
        Wire.Action swap = (Wire.Action) Wire.decode(Wire.encode(new Wire.Action(3, 1, 0, Wire.Command.SWAP, 2)));
        assertEquals(Wire.Command.SWAP, swap.command);
        assertEquals(2, swap.target);

        // Member extended fields in snapshot
        Wire.Member member = new Wire.Member(1, "Host", 1, 0, 5, 18, 20, 4, 3, 12, 20, 12, 0, 1, 2,
                List.of(new Wire.Effect(3, "Bless")), Wire.Decision.THINKING, 0, 4200, 0, null,
                Wire.Activity.HERO, true);
        Wire.Snapshot snap = new Wire.Snapshot(1, 1, 1, 0, Wire.Mode.GROUP, Wire.Stair.NONE, 4, 4, true, 4200,
                new byte[16], List.of(), List.of(), 0, new byte[16], List.of(member));
        Wire.Snapshot ds = (Wire.Snapshot) Wire.decode(Wire.encode(snap));
        Wire.Member dm = ds.members.get(0);
        assertEquals(4, dm.shield);
        assertEquals(12, dm.exp);
        assertEquals(20, dm.maxExp);
        assertEquals(12, dm.str);
        assertEquals(1, dm.subClass);
        assertEquals(4200, dm.remainingMillis);
        assertEquals(Wire.Activity.HERO, dm.activity);
        assertTrue(dm.autoActing);

        // Gift quantity prompt round-trip
        Wire.Prompt qtyPrompt = new Wire.Prompt(7, Wire.PromptKind.GIFT_QUANTITY, 42);
        Wire.Prompt decodedQty = (Wire.Prompt) Wire.decode(Wire.encode(qtyPrompt));
        assertEquals(7, decodedQty.id);
        assertEquals(Wire.PromptKind.GIFT_QUANTITY, decodedQty.kind);
        assertEquals(42, decodedQty.sourceId);
    }
}
