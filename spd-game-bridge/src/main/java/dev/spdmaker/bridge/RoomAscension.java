package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.AscensionChallenge;

public final class RoomAscension {
    public interface Access {
        void authorityOnLevelSwitch(boolean prepareFloor);
    }

    private RoomAscension() { }

    /** Advance one hero using vanilla, preparing the shared floor only for its first ascender. */
    public static void levelSwitch(AscensionChallenge curse, boolean prepareFloor) {
        ((Access) curse).authorityOnLevelSwitch(prepareFloor);
    }
}
