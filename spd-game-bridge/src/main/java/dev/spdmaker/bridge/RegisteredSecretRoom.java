package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.secret.SecretRoom;
import com.watabou.utils.Bundle;
import com.watabou.utils.Point;
import dev.spdmaker.api.level.RoomSpec;

/** Fixed native secret room proxy with the normal hidden entrance. */
public final class RegisteredSecretRoom extends SecretRoom implements RoomGeneration.Proxy {
    private RoomGeneration.Candidate content;

    public RegisteredSecretRoom() { }
    RegisteredSecretRoom(RoomGeneration.Candidate content) { this.content = content; }

    @Override public RoomGeneration.Candidate roomContent() { return content; }
    @Override public int minWidth() { return content == null ? super.minWidth() : content.minWidth(super.minWidth()); }
    @Override public int maxWidth() { return content == null ? super.maxWidth() : content.maxWidth(super.maxWidth()); }
    @Override public int minHeight() { return content == null ? super.minHeight() : content.minHeight(super.minHeight()); }
    @Override public int maxHeight() { return content == null ? super.maxHeight() : content.maxHeight(super.maxHeight()); }

    @Override public void paint(Level level) { RoomGeneration.paintBase(level, this, Door.Type.HIDDEN); }
    @Override public boolean canPlaceWater(Point point) { return false; }
    @Override public boolean canPlaceGrass(Point point) { return false; }
    @Override public boolean canPlaceTrap(Point point) { return false; }

    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        ContentBundles.store(bundle, "room_secret", contentId(), null);
    }

    @Override public void restoreFromBundle(Bundle bundle) {
        super.restoreFromBundle(bundle);
        content = RoomGeneration.Candidate.restore(bundle, RoomSpec.Kind.SECRET);
    }
}
