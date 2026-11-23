package dev.spdmaker.bridge;

import com.badlogic.gdx.Gdx;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.watabou.noosa.audio.Sample;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.Vfs;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Filters authority sample calls before any audio or source information reaches a mirror. */
public final class RoomAudio {
    public static final int MAX_ASSET_LENGTH = 256;
    private static final float MAX_VOLUME = 4f, MIN_PITCH = 0.25f, MAX_PITCH = 4f, MAX_DELAY = 5f;
    private static final int HEARING_RADIUS = 3;
    private static final Set<String> VANILLA = new HashSet<>(Arrays.asList(Assets.Sounds.all));
    private static final Set<String> PRIVATE = Set.of(Assets.Sounds.CLICK, Assets.Sounds.BADGE, Assets.Sounds.SECRET,
            Assets.Sounds.HEALTH_WARN, Assets.Sounds.HEALTH_CRITICAL, Assets.Sounds.LEVELUP, Assets.Sounds.DEATH,
            Assets.Sounds.MASTERY);
    private static final Set<String> LOUD = Set.of(Assets.Sounds.ALERT, Assets.Sounds.BLAST, Assets.Sounds.ROCKS);
    private static final ThreadLocal<Actor> TURN = new ThreadLocal<>();

    private RoomAudio() { }

    /** Actor.next() clears vanilla's current actor even while synchronous effects are still running. */
    public static void beginTurn(Actor actor) { TURN.set(actor); }
    static Actor turnActor() { return TURN.get(); }
    public static void endTurn() { TURN.remove(); }

    public static void capture(Object asset, float left, float right, float pitch, float delay) {
        if (Authority.effects() == null || Dungeon.level == null) return;
        Actor actor = TURN.get();
        Authority.Member member = Authority.currentMember();
        Char source;
        if (Assets.Sounds.HEALTH_WARN.equals(asset) || Assets.Sounds.HEALTH_CRITICAL.equals(asset)
                || Assets.Sounds.DEATH.equals(asset)) {
            // AuthorityHeroMixin routes Hero.damage under the victim, not the attacking actor.
            source = member == null ? null : member.hero();
        } else if (actor instanceof Char) {
            source = (Char) actor;
        } else if (actor instanceof Buff) {
            source = ((Buff) actor).target;
        } else if (actor == null && member != null && Dungeon.hero == member.hero()) {
            // A member's synchronous prompt callback does not run an Actor turn.
            source = member.hero();
        } else {
            // Do not substitute the routed hero for unknown actors (such as offscreen blobs).
            source = null;
        }
        capture(source, asset, left, right, pitch, delay);
    }

    public static void capture(Char source, Object asset, float left, float right, float pitch, float delay) {
        if (source == null || Authority.effects() == null) return;
        Authority.Member owner = null;
        for (Authority.Member member : Authority.members()) {
            if (member.hero() == source) {
                owner = member;
                break;
            }
        }
        Level level = Dungeon.level;
        if (level == null || owner == null && !level.mobs.contains(source)) return;
        capture(source, owner, source.pos, asset, left, right, pitch, delay);
    }

    /** For native call sites where the emitter is the cell itself (e.g. a trap). */
    public static void captureAt(int cell, Object asset, float left, float right, float pitch, float delay) {
        capture(null, null, cell, asset, left, right, pitch, delay);
    }

    private static void capture(Char source, Authority.Member owner, int cell, Object asset,
                                float left, float right, float pitch, float delay) {
        Level level = Dungeon.level;
        if (Authority.effects() == null || level == null || cell < 0 || cell >= level.length() || !(asset instanceof String)) return;
        String path = (String) asset;
        boolean privateSound = PRIVATE.contains(path);
        if (privateSound && owner == null || !Float.isFinite(delay)) return;
        // Vanilla treats a nonpositive delay as a direct play, rather than scheduling it.
        delay = Math.max(0f, delay);
        if (valid(path, left, right, pitch, delay)) {
            RoomEffects.captureSample(new Cue(path, left, right, pitch, delay, cell, source, owner, privateSound));
        }
    }

    /** Capture and playback require an exact match in the vanilla inventory or an existing VFS asset. */
    public static boolean valid(String asset, float left, float right, float pitch, float delay) {
        return validWire(asset, left, right, pitch, delay) && known(asset);
    }

    /** Validate the packet without requiring optional mod assets to be installed on this peer. */
    public static boolean validWire(String asset, float left, float right, float pitch, float delay) {
        if (!(left >= 0 && left <= MAX_VOLUME && right >= 0 && right <= MAX_VOLUME
                && pitch >= MIN_PITCH && pitch <= MAX_PITCH && delay >= 0 && delay <= MAX_DELAY)
                || asset == null || asset.isEmpty() || asset.length() > MAX_ASSET_LENGTH) return false;
        if (VANILLA.contains(asset)) return true;
        if (!asset.endsWith(".mp3") && !asset.endsWith(".ogg") && !asset.endsWith(".wav")) return false;
        int colon = asset.indexOf(':');
        return colon < 0 ? Names.isResourcePath(asset)
                : Names.isModId(asset.substring(0, colon)) && Names.isResourcePath(asset.substring(colon + 1));
    }

    private static boolean known(String asset) {
        if (VANILLA.contains(asset)) return true;
        try {
            // Vfs.resolve checks the namespace and path syntax, but not whether a namespaced file exists.
            Vfs.Resource resource = Vfs.resolve(asset);
            if (resource == null) return false;
            try (InputStream input = resource.open()) {
                return input != null;
            }
        } catch (IOException | RuntimeException invalid) {
            return false;
        }
    }

    static final class Cue {
        final String asset;
        final float left, right, pitch, delay;
        private final int cell;
        private final Char source;
        private final Authority.Member owner;
        private final boolean privateSound;

        Cue(String asset, float left, float right, float pitch, float delay, int cell, Char source,
            Authority.Member owner, boolean privateSound) {
            this.asset = asset;
            this.left = left;
            this.right = right;
            this.pitch = pitch;
            this.delay = delay;
            this.cell = cell;
            this.source = source;
            this.owner = owner;
            this.privateSound = privateSound;
        }

        /** Called both at capture and at publication, always while the same floor is mounted. */
        boolean audible(Authority.Member viewer, Level level) {
            Char listener = viewer.hero();
            if (listener == null) return false;
            if (viewer == owner && listener == source) return true;
            if (privateSound || !listener.isAlive()) return false;
            if (source != null && (source.invisible > 0 || RoomVisuals.hiddenMimic(source))) return false;
            boolean[] fov = viewer.fov();
            if (fov == null || fov.length != level.length()) return false;
            // Only loud, centered vanilla sounds may reach nearby listeners outside visible cells.
            return fov[cell] || left == right && LOUD.contains(asset) && listener.pos >= 0 && listener.pos < fov.length
                    && level.distance(listener.pos, cell) <= HEARING_RADIUS;
        }
    }

    /** Room playback is called by the render consumer after any scene-local delay has expired. */
    public static void play(String asset, float left, float right, float pitch) {
        if (!Authority.active() && Gdx.audio != null && Sample.INSTANCE.isEnabled() && valid(asset, left, right, pitch, 0f)) {
            ((Playback) (Object) Sample.INSTANCE).spdBridge$playRoomSample(asset, left, right, pitch, !VANILLA.contains(asset));
        }
    }

    public interface Playback {
        void spdBridge$playRoomSample(String asset, float left, float right, float pitch, boolean load);
    }
}
