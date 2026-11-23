package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Barrier;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Chill;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Corruption;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Doom;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Frost;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Healing;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invulnerability;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Levitation;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Light;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.SoulMark;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.TimeStasis;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.cleric.AscendedForm;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.cleric.PowerOfMany;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.DivineIntervention;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.GuidingLight;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mimic;
import com.shatteredpixel.shatteredpixeldungeon.effects.Flare;
import com.shatteredpixel.shatteredpixeldungeon.effects.SpellSprite;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TimekeepersHourglass;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.watabou.utils.PointF;
import dev.spdmaker.bridge.RoomEffects.Event;
import dev.spdmaker.bridge.RoomEffects.Kind;

/** Bounded native visual cues; only numeric parameters and fixed vanilla art cross the wire. */
public final class RoomVisuals {
    private static final int RGB = 0xFFFFFF;
    private static final int MAX_RAYS = 16, MAX_SPIN = 720;
    private static final float MAX_RADIUS = 64f, MAX_FLARE_DURATION = 4f;
    private static final float MAX_SHAKE = 8f, MAX_SHAKE_DURATION = 2f;

    // Visible teammates carry presentation flags, never their private buff bundles.
    private static final int BURNING = 1, LEVITATING = 1 << 1, PARALYSED = 1 << 2, FROZEN = 1 << 3,
            ILLUMINATED = 1 << 4, CHILLED = 1 << 5, DARKENED = 1 << 6, MARKED = 1 << 7, HEALING = 1 << 8,
            SHIELDED = 1 << 9, GLOWING = 1 << 10, INVULNERABLE = 1 << 11, RESTING = 1 << 12;
    public static final int BUFF_STATE_MASK = (RESTING << 1) - 1;
    private static final CharSprite.State[] BUFF_STATES = {
            CharSprite.State.BURNING, CharSprite.State.LEVITATING, CharSprite.State.PARALYSED, CharSprite.State.FROZEN,
            CharSprite.State.ILLUMINATED, CharSprite.State.CHILLED, CharSprite.State.DARKENED, CharSprite.State.MARKED,
            CharSprite.State.HEALING, CharSprite.State.SHIELDED, CharSprite.State.GLOWING
    };

    public static boolean hiddenMimic(Char actor) {
        return actor instanceof Mimic && actor.alignment == Char.Alignment.NEUTRAL && ((Mimic) actor).stealthy();
    }

    public static int buffStates(Hero hero) {
        if (!hero.isAlive() || hero.invisible > 0) return 0;
        int bits = hero.resting ? RESTING : 0;
        for (Buff buff : hero.buffs()) {
            if (buff instanceof Burning) bits |= BURNING;
            else if (buff instanceof Levitation) bits |= LEVITATING;
            else if (buff instanceof Paralysis || buff instanceof TimeStasis || buff instanceof TimekeepersHourglass.timeStasis) {
                bits |= PARALYSED;
            } else if (buff instanceof Frost) bits |= FROZEN | PARALYSED;
            else if (buff instanceof Light || buff instanceof GuidingLight.Illuminated) bits |= ILLUMINATED;
            else if (buff instanceof Chill) bits |= CHILLED;
            else if (buff instanceof Corruption || buff instanceof Doom) bits |= DARKENED;
            else if (buff instanceof SoulMark) bits |= MARKED;
            else if (buff instanceof Healing) bits |= HEALING;
            else if (buff instanceof Barrier || buff instanceof Blocking.BlockBuff || buff instanceof DivineIntervention.DivineShield) {
                bits |= SHIELDED;
            } else if (buff instanceof AscendedForm.AscendBuff || buff instanceof PowerOfMany.PowerBuff) bits |= GLOWING;
            else if (buff instanceof Invulnerability) bits |= INVULNERABLE;
        }
        return bits;
    }

    public static void applyBuffStates(CharSprite sprite, int before, int after) {
        int changed = before ^ after;
        for (int i = 0; i < BUFF_STATES.length; i++) {
            int bit = 1 << i;
            if ((changed & bit) == 0) continue;
            if ((after & bit) != 0) sprite.add(BUFF_STATES[i]);
            else sprite.remove(BUFF_STATES[i]);
        }
        if ((changed & INVULNERABLE) != 0) {
            if ((after & INVULNERABLE) != 0) sprite.aura(0xFFFF00, 5);
            else sprite.clearAura();
        }
        if ((changed & RESTING) != 0 && sprite.ch instanceof Hero) {
            // Peer HeroSprite.update reads this to preserve vanilla sleep-icon precedence.
            ((Hero) sprite.ch).resting = (after & RESTING) != 0;
        }
    }

    private RoomVisuals() { }

    public enum Emotion {
        // These ordinals are part of the wire format.
        ALERT, SLEEP, LOST, INVESTIGATE, HIDE_ALERT, HIDE_SLEEP, HIDE_LOST, HIDE_INVESTIGATE;
        private static final Emotion[] CODES = values();

        public static Emotion fromCode(int code) { return CODES[code]; }

        public void replay(CharSprite sprite) {
            switch (this) {
                case ALERT: sprite.showAlert(); break;
                case SLEEP: sprite.showSleep(); break;
                case LOST: sprite.showLost(); break;
                case INVESTIGATE: sprite.showInvestigate(); break;
                case HIDE_ALERT: sprite.hideAlert(); break;
                case HIDE_SLEEP: sprite.hideSleep(); break;
                case HIDE_LOST: sprite.hideLost(); break;
                case HIDE_INVESTIGATE: sprite.hideInvestigate(); break;
            }
        }
    }

    public static void hit(Kind kind, Char actor, float angle) {
        if (actor != null) emit(kind, actor, actor.pos, 0, 0, normalizeAngle(angle), 0);
    }

    public static void hit(Kind kind, int cell, float angle) {
        cellCue(kind, cell, 0, 0, normalizeAngle(angle), 0);
    }

    private static float normalizeAngle(float angle) {
        return Float.isFinite(angle) ? angle % 360f : angle;
    }

    public static void spell(Char actor, int frame, float r, float g, float b) {
        if (actor != null && channel(r) && channel(g) && channel(b)) {
            emit(Kind.SPELL_ICON, actor, actor.pos, rgb(r, g, b), frame, 0, 0);
        }
    }

    public static void emotion(Char actor, Emotion emotion) {
        if (actor != null) emit(Kind.EMO_ICON, actor, actor.pos, emotion.ordinal(), 0, 0, 0);
    }

    public static void ripple(int cell) { cellCue(Kind.RIPPLE, cell, 0, 0, 0, 0); }

    public static void flare(Char actor, int rays, float radius, float duration, float spin,
                             boolean lightMode, float r, float g, float b) {
        if (actor != null) flare(actor, null, actor.pos, rays, radius, duration, spin, lightMode, r, g, b);
    }

    public static void flare(int cell, int rays, float radius, float duration, float spin,
                             boolean lightMode, float r, float g, float b) {
        if (Authority.effects() == null || !validCell(cell)) return;
        flare(null, Actor.findChar(cell), cell, rays, radius, duration, spin, lightMode, r, g, b);
    }

    private static void flare(Char actor, Char visibilityTarget, int cell, int rays, float radius, float duration,
                              float spin, boolean lightMode, float r, float g, float b) {
        // An indefinite flare is a sprite state (e.g. an aura), not a disposable cue.
        if (rays <= 0 || rays > MAX_RAYS || !range(spin, -MAX_SPIN, MAX_SPIN)
                || !channel(r) || !channel(g) || !channel(b)) return;
        int style = rays << 24 | rgb(r, g, b);
        int motion = Math.round(spin) << 1 | (lightMode ? 1 : 0);
        if (validCell(cell)) RoomEffects.visual(Kind.FLARE, actor, visibilityTarget, cell, style, motion, radius, duration);
    }

    public static Flare flare(Event event) {
        Flare flare = new Flare(event.value >>> 24, event.first).color(event.value & RGB, (event.icon & 1) != 0);
        flare.angularSpeed = event.icon >> 1;
        return flare;
    }

    public static int worldCell(PointF point) {
        Level level = Dungeon.level;
        if (point == null || level == null || !Float.isFinite(point.x) || !Float.isFinite(point.y)
                || point.x < 0 || point.y < 0 || point.x >= (float) level.width() * DungeonTilemap.SIZE
                || point.y >= (float) level.height() * DungeonTilemap.SIZE) return -1;
        return DungeonTilemap.worldToTile(point.x, point.y, level.width());
    }

    /** A viewport cue is private to the routed seat, not a floor-wide event. */
    public static void shake(float magnitude, float duration) {
        Authority.Member member = Authority.currentMember();
        Char hero = member == null ? null : member.hero();
        if (hero == null || Dungeon.level == null) return;
        Actor turn = RoomAudio.turnActor();
        // Automatic turns can run under a nearby hero who did not see their source.
        Char source = turn == null ? hero
                : turn instanceof Char ? (Char) turn : turn instanceof Buff ? ((Buff) turn).target : null;
        if (source != null && validCell(hero.pos)) {
            RoomEffects.visual(Kind.CAMERA_SHAKE, hero, source == hero ? null : source, hero.pos, 0, 0,
                    magnitude, duration);
        }
    }

    public static void flash(int color, boolean lightMode) {
        Authority.Member member = Authority.currentMember();
        Char hero = member == null ? null : member.hero();
        if (hero != null) emit(Kind.SCENE_FLASH, hero, hero.pos, color, lightMode ? 1 : 0, 0, 0);
    }

    private static void cellCue(Kind kind, int cell, int value, int icon, float first, float second) {
        if (Authority.effects() == null || !validCell(cell)) return;
        // Remain tile-centered even when occupied, but don't advertise a concealed resident.
        RoomEffects.visual(kind, null, Actor.findChar(cell), cell, value, icon, first, second);
    }

    private static void emit(Kind kind, Char actor, int cell, int value, int icon, float first, float second) {
        if (validCell(cell)) RoomEffects.visual(kind, actor, null, cell, value, icon, first, second);
    }

    private static boolean validCell(int cell) {
        return Dungeon.level != null && cell >= 0 && cell < Dungeon.level.length();
    }

    private static int rgb(float r, float g, float b) {
        return Math.round(r * 255f) << 16 | Math.round(g * 255f) << 8 | Math.round(b * 255f);
    }

    private static boolean channel(float channel) { return range(channel, 0, 1); }
    private static boolean range(float value, float min, float max) { return value >= min && value <= max; }

    /** Also applied to untrusted incoming cue parameters before creating any vanilla effect. */
    static boolean valid(Kind kind, int actor, int value, int icon, float first, float second) {
        if (actor < 0) return false;
        switch (kind) {
            case SURPRISE: case WOUND:
                return value == 0 && icon == 0 && first > -360f && first < 360f && second == 0;
            case SPELL_ICON:
                return actor > 0 && value >= 0 && value <= RGB && icon >= SpellSprite.FOOD && icon <= SpellSprite.PURITY
                        && first == 0 && second == 0;
            case EMO_ICON:
                return actor > 0 && value >= 0 && value < Emotion.CODES.length && icon == 0 && first == 0 && second == 0;
            case RIPPLE:
                return value == 0 && icon == 0 && first == 0 && second == 0;
            case FLARE:
                int rays = value >>> 24;
                int spin = icon >> 1;
                return rays > 0 && rays <= MAX_RAYS && spin >= -MAX_SPIN && spin <= MAX_SPIN
                        && first > 0 && first <= MAX_RADIUS && second > 0 && second <= MAX_FLARE_DURATION;
            case CAMERA_SHAKE:
                return actor > 0 && value == 0 && icon == 0 && first > 0 && first <= MAX_SHAKE
                        && second > 0 && second <= MAX_SHAKE_DURATION;
            case SCENE_FLASH:
                return actor > 0 && (icon == 0 || icon == 1) && first == 0 && second == 0;
            default:
                return false;
        }
    }
}
