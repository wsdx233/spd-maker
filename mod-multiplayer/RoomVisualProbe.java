package dev.spdmaker.mp.server;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Barrier;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.effects.Flare;
import com.shatteredpixel.shatteredpixeldungeon.effects.SpellSprite;
import com.shatteredpixel.shatteredpixeldungeon.effects.Surprise;
import com.shatteredpixel.shatteredpixeldungeon.effects.Wound;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.watabou.noosa.Camera;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomAudio;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomEffects.Event;
import dev.spdmaker.bridge.RoomEffects.Kind;
import dev.spdmaker.bridge.RoomVisuals;
import dev.spdmaker.bridge.RoomVisuals.Emotion;
import dev.spdmaker.mp.protocol.Wire;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.stream.Collectors;

/** Runs inside the existing no-GL late-floor fixture, with the native mixins installed. */
final class RoomVisualProbe {
    private RoomVisualProbe() { }

    static void run() throws Exception {
        try (DungeonWorld world = new DungeonWorld(List.of(new DungeonWorld.Seat(1, "Visual owner", 0),
                new DungeonWorld.Seat(2, "Observer", 1)), 1, Wire.Mode.SPLIT)) {
            Field field = DungeonWorld.class.getDeclaredField("authority");
            field.setAccessible(true);
            Authority authority = (Authority) field.get(world);
            LevelWorldContext floor = world.currentFloor(1);
            DungeonWorld.Player owner = floor.members.stream().filter(m -> m.seat.id == 1).findFirst().orElseThrow();
            DungeonWorld.Player observer = floor.members.stream().filter(m -> m.seat.id == 2).findFirst().orElseThrow();
            try (Authority.Scope entered = authority.enter();
                 Authority.Scope mounted = floor.mount(authority, (Authority.ActorAccess) owner.hero, true);
                 Authority.Scope routed = authority.route(owner)) {
                checkCues(owner, observer);
                checkBuffs(owner);
            }
        }
        System.out.println("PASS native visuals: headless overloads, actor/cell FX, visibility, private viewport, wire bounds and buff states");
    }

    private static void checkCues(DungeonWorld.Player owner, DungeonWorld.Player observer) throws IOException {
        RoomEffects room = Authority.effects();
        room.drain(owner);
        room.drain(observer);
        int source = owner.hero.pos;
        int cells = Dungeon.level.length();
        int cell = 0;
        while (cell < cells && (!Dungeon.level.passable[cell] || Actor.findChar(cell) != null)) cell++;
        check(cell < cells, "fixture has no unoccupied floor cell");
        owner.fov()[source] = owner.fov()[cell] = true;
        observer.fov()[source] = observer.fov()[cell] = true;

        Surprise.hit(owner.hero); // delegates to the explicit angle overload
        Wound.hit(cell, 405f);
        SpellSprite.show(owner.hero, SpellSprite.CHARGE, 1f, .5f, 0f);
        owner.hero.sprite.showAlert();
        owner.hero.sprite.showAlert(); // the same icon is already active
        owner.hero.sprite.hideLost();  // cannot clear a different icon
        owner.hero.sprite.hideAlert();
        owner.hero.sprite.showLost();
        owner.hero.sprite.hideEmo();
        check(GameScene.ripple(cell) == null, "headless ripple allocated a scene visual");
        new Flare(6, 32).color(0xFF4CD2, false).show(owner.hero.sprite, 2f);
        new Flare(5, 16).show(null, DungeonTilemap.tileCenterToWorld(cell), 1f);
        PixelScene.shake(2, .5f);
        GameScene.flash(0x80FFFF40);
        SpellSprite.show(owner.hero, 99);
        Surprise.hit(-1);
        Wound.hit(cell, Float.NaN);
        PixelScene.shake(4, Float.POSITIVE_INFINITY);
        new Flare(5, 16).show(owner.hero.sprite, 0); // persistent aura is not a transient flare

        List<Event> own = visuals(room.drain(owner), cells);
        List<Event> other = visuals(room.drain(observer), cells);
        check(own.size() == 12 && other.size() == 10, "invalid, duplicate, dropped or misrouted visual event");
        check(own.get(0).kind == Kind.SURPRISE && own.get(0).actor == owner.hero.id() && own.get(0).first == 0,
                "wrong character Surprise cue");
        check(own.get(1).kind == Kind.WOUND && own.get(1).actor == 0 && own.get(1).from == cell && own.get(1).first == 45,
                "wrong cell Wound cue");
        check(own.get(2).kind == Kind.SPELL_ICON && own.get(2).value == 0xFF8000 && own.get(2).icon == SpellSprite.CHARGE,
                "wrong SpellSprite style or RGB");
        check(own.get(3).value == Emotion.ALERT.ordinal() && own.get(4).value == Emotion.HIDE_ALERT.ordinal()
                && own.get(5).value == Emotion.LOST.ordinal() && own.get(6).value == Emotion.HIDE_LOST.ordinal(),
                "wrong emotion transitions");
        check(own.get(7).kind == Kind.RIPPLE && own.get(7).from == cell, "wrong ripple cell");
        Event flare = own.get(8);
        check(flare.kind == Kind.FLARE && flare.value == (6 << 24 | 0xFF4CD2) && flare.icon == 360
                && flare.first == 32 && flare.second == 2, "wrong attached flare style");
        check(own.get(9).kind == Kind.FLARE && own.get(9).actor == 0 && own.get(9).from == cell, "wrong cell flare");
        check(own.get(10).kind == Kind.CAMERA_SHAKE && own.get(11).kind == Kind.SCENE_FLASH
                && own.get(11).value == 0x80FFFF40 && own.get(11).icon == 1, "wrong private viewport effects");

        Camera oldMain = Camera.main;
        try {
            Camera.main = new Camera(0, 0, 16, 16, 1);
            Camera.main.shake(1, .25f);
        } finally {
            Camera.main = oldMain;
        }
        List<Event> directShake = visuals(room.drain(owner), cells);
        check(directShake.size() == 1 && directShake.get(0).kind == Kind.CAMERA_SHAKE
                && visuals(room.drain(observer), cells).isEmpty(), "direct main-camera shake was not private");

        Wound.hit(source);
        List<Event> occupiedCell = visuals(room.drain(observer), cells);
        check(occupiedCell.size() == 1 && occupiedCell.get(0).kind == Kind.WOUND && occupiedCell.get(0).actor == 0
                && occupiedCell.get(0).from == source, "occupied cell wound became a sprite-attached cue");
        room.drain(owner);

        observer.hero.invisible = 1;
        RoomAudio.beginTurn(observer.hero);
        try {
            PixelScene.shake(2, .5f);
        } finally {
            RoomAudio.endTurn();
            observer.hero.invisible = 0;
        }
        check(visuals(room.drain(owner), cells).isEmpty(), "concealed automatic turn shook the routed camera");

        Surprise.hit(owner.hero);
        GameScene.ripple(cell);
        observer.fov()[cell] = false; // re-check visibility after capture
        owner.hero.invisible = 1;
        Wound.hit(source); // a cell overload must not reveal its concealed occupant
        check(visuals(room.drain(observer), cells).isEmpty(), "visual cue leaked an unseen cell or invisible actor");
        owner.hero.invisible = 0;
        check(visuals(room.drain(owner), cells).size() == 3, "owner did not receive visible cues");

        // Malform just one numeric field in a one-event section. Offsets are the fixed cue wire layout.
        Surprise.hit(owner.hero);
        byte[] invalid = room.drain(owner);
        check(visuals(invalid, cells).size() == 1, "wire fixture was not a single Surprise event");
        ByteBuffer.wrap(invalid).putFloat(21, Float.NaN);
        try {
            RoomEffects.decode(invalid, cells);
            throw new AssertionError("non-finite wire angle was accepted");
        } catch (IOException expected) {
            // The complete section must be rejected before any visual is created.
        }
    }

    private static void checkBuffs(DungeonWorld.Player owner) {
        int before = RoomVisuals.buffStates(owner.hero);
        Buff.affect(owner.hero, Barrier.class).setShield(9);
        int shielded = RoomVisuals.buffStates(owner.hero);
        check(shielded != before && (shielded & ~RoomVisuals.BUFF_STATE_MASK) == 0, "shield not mirrored");
        owner.hero.resting = true;
        check(RoomVisuals.buffStates(owner.hero) != shielded, "sleep/resting not mirrored");
        owner.hero.invisible = 1;
        check(RoomVisuals.buffStates(owner.hero) == 0, "hidden ally states leaked");
        owner.hero.invisible = 0;
        owner.hero.resting = false;
        Buff.detach(owner.hero, Barrier.class);
        check(RoomVisuals.buffStates(owner.hero) == before, "detached buff remained in snapshot");
    }

    private static List<Event> visuals(byte[] events, int cells) throws IOException {
        return RoomEffects.decode(events, cells).stream().filter(e -> e.kind.ordinal() >= Kind.SURPRISE.ordinal())
                .collect(Collectors.toList());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
