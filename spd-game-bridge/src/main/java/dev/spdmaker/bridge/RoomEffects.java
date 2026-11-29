package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroAction;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.effects.Speck;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.*;
import com.shatteredpixel.shatteredpixeldungeon.items.Gold;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.DisintegrationTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.FlashingTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.GrimTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.PoisonDartTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.WornDartTrap;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.watabou.noosa.MovieClip.Animation;
import com.watabou.noosa.particles.Emitter;
import com.watabou.utils.Callback;
import dev.spdmaker.api.Names;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Authority-owned, disposable presentation cues. Never used to update simulation state. */
public final class RoomEffects {
    public static final int SEGMENT = 4;
    public static final int MAX_BYTES = 8192;
    private static final int VERSION = 4;
    private static final int MAX_HP = 1_000_000;
    private static final int MAX_EVENTS = 128;
    private static final int MAX_VIEWERS = 4;
    private static final int MAX_CHECKS = 12;
    private static final int MAX_TEXT = 160;
    private static final int MAX_ITEM_ID = 193; // Same qualified ID limit as the room's weapon assets.
    private static final int MAX_COLOR = 0xFFFFFF;
    private static final int MAX_ICON = 82; // Last defined icon in vanilla FloatingText.
    private static final int VANILLA_ITEM_FRAMES = 512; // Pinned 256 x 512 sheet of 16 x 16 slots.
    private static final float MAX_HEIGHT = 64f, MAX_DURATION = 1.5f;
    private static final int MAX_PARTICLES = 24;
    private static final float MAX_PARTICLE_INTERVAL = 0.3f;
    private static final long MAX_AGE = TimeUnit.SECONDS.toNanos(2);
    private static final float MAX_GLOW_PERIOD = 10f;
    public static final int PICKUP_JOURNAL = 1, PICKUP_HEAP = 2, PICKUP_REVEAL = 4, PICKUP_HIDDEN = 8;
    public static final int DROP_GOLD = 1, DROP_STACKED = 2, DROP_HIDDEN = 4;
    public static final int FALL_REMOVE_HEAP = 1;
    private final IdentityHashMap<Authority.Member, ArrayDeque<Pending>> queues = new IdentityHashMap<>();
    private final IdentityHashMap<Authority.Member, Pickup> pickups = new IdentityHashMap<>();

    public enum Kind {
        // Ordinals are part of the room effect wire format; append new kinds.
        MOVE, ATTACK, OPERATE, ZAP, JUMP, STATUS, FLASH, CHECK, SOUND, LOG, LINE, PROJECTILE, WAND_MISSILE, WAND_BEAM,
        READ, DEATH, PARTICLES, SPLASH, IDENTIFY, LIGHTNING, PICKUP, TRAP, TRAP_SHOT, HEALTH,
        SURPRISE, WOUND, SPELL_ICON, EMO_ICON, RIPPLE, FLARE, CAMERA_SHAKE, SCENE_FLASH,
        DROP, ITEM_FALL, MOB_FALL;
        private static final Kind[] CODES = values();
    }

    public enum BeamStyle {
        // WAND_BEAM style ordinals are append-only too.
        DEATH, LIGHT, HEALTH;
        private static final BeamStyle[] CODES = values();
    }

    public enum LightningStyle {
        // LIGHTNING style ordinals are append-only.
        CROSS, BOLT, STRIKE;
        private static final LightningStyle[] CODES = values();
    }

    public enum TrapShot {
        DART, POISON_DART, GRIM, DISINTEGRATION;
        private static final TrapShot[] CODES = values();
    }

    public enum ParticleOrigin {
        CELL, CELL_CENTER, CELL_BOTTOM, FLOOR, SPRITE, SPRITE_CENTER, SPRITE_BOTTOM;
        private static final ParticleOrigin[] CODES = values();

        boolean sprite() { return ordinal() >= SPRITE.ordinal(); }
    }

    // Factory identity is checked at capture. No caller-supplied class, texture or factory crosses the wire.
    private static final Emitter.Factory[] PARTICLE_FACTORIES = {FlameParticle.FACTORY, ShadowParticle.CURSE,
            ShadowParticle.UP, ElmoParticle.FACTORY, EarthParticle.FACTORY, EnergyParticle.FACTORY,
            PurpleParticle.BURST, RainbowParticle.BURST, SmokeParticle.FACTORY, ShaftParticle.FACTORY,
            LeafParticle.GENERAL, LeafParticle.LEVEL_SPECIFIC, CorrosionParticle.SPLASH, PoisonParticle.SPLASH,
            BloodParticle.BURST, SnowParticle.FACTORY, EarthParticle.SMALL, EarthParticle.FALLING,
            BlastParticle.FACTORY, FlowParticle.FACTORY, SmokeParticle.SPEW,
            PitfallParticle.FACTORY4, PitfallParticle.FACTORY8};
    private static final int FIRST_EXTRA_SPECK = Speck.DISCOVER - Speck.DOWN - 1;
    private static final int SPECK_COUNT = Speck.BLUE_LIGHT - FIRST_EXTRA_SPECK + 1;
    // Append the vault-only spark style after the existing particle factory and Speck codes.
    private static final int SPARKS = PARTICLE_FACTORIES.length + SPECK_COUNT;
    private static final int TRAMPLE_LEAVES = particleCode(LeafParticle.LEVEL_SPECIFIC);

    private static int speckType(int index) {
        return index <= Speck.DOWN ? index : index + FIRST_EXTRA_SPECK;
    }

    private static int particleCode(Emitter.Factory factory) {
        for (int i = 0; i < PARTICLE_FACTORIES.length; i++) if (factory == PARTICLE_FACTORIES[i]) return i;
        for (int i = 0; i < SPECK_COUNT; i++) if (factory == Speck.factory(speckType(i))) return PARTICLE_FACTORIES.length + i;
        return -1;
    }

    public interface SpritePresentation {
        float spdBridge$roomGesture(Kind kind, int target, float rate);
        void spdBridge$roomRead(Animation art);
        float spdBridge$roomDeath(int cell);
        float spdBridge$roomFall(int cell);
        void spdBridge$roomClearDeath();
        void spdBridge$roomMotion(Event cue, float rate, Callback done);
        boolean spdBridge$roomCheckMotion(boolean[] fov);
        float spdBridge$roomMotionRemaining();
        void spdBridge$roomIdle();
        void spdBridge$roomRelink(Char replacement, boolean keepPosition);
    }

    public interface HeroPresentation {
        void spdBridge$roomRead();
    }

    public static final class Event {
        public final Kind kind;
        // PROJECTILE and wand FX use value for art; a LIGHTNING strike uses it for its visible target ID.
        public final int actor, from, to, value, icon;
        public final float first, second;
        public final float delay;
        public final String text;
        // Only a heap pickup can include the exact next top as it was at the removal.
        public final ItemAppearance reveal;

        private Event(Kind kind, int actor, int from, int to, int value, int icon, float first, float second, String text) {
            this(kind, actor, from, to, value, icon, first, second, text, 0, null);
        }

        private Event(Kind kind, int actor, int from, int to, int value, int icon, float first, float second,
                      String text, float delay) {
            this(kind, actor, from, to, value, icon, first, second, text, delay, null);
        }

        private Event(Kind kind, int actor, int from, int to, int value, int icon, float first, float second,
                      String text, float delay, ItemAppearance reveal) {
            this.kind = kind;
            this.actor = actor;
            this.from = from;
            this.to = to;
            this.value = value;
            this.icon = icon;
            this.first = first;
            this.second = second;
            this.text = text;
            this.delay = delay;
            this.reveal = reveal;
        }

        /** Optional qualified room-asset key; empty for the native atlas. */
        public String itemId() { return itemCue(kind) ? text : ""; }

        public BeamStyle beamStyle() { return BeamStyle.CODES[value]; }

        public LightningStyle lightningStyle() { return LightningStyle.CODES[icon]; }

        public TrapShot trapShot() { return TrapShot.CODES[icon]; }

        public ParticleOrigin particleOrigin() { return ParticleOrigin.CODES[icon]; }
        public int particleCount() { return value >>> 24; }

        public Emitter.Factory particleFactory() {
            int style = value & 0xFFFFFF;
            if (style == SPARKS) return SparkParticle.FACTORY;
            return style < PARTICLE_FACTORIES.length ? PARTICLE_FACTORIES[style]
                    : Speck.factory(speckType(style - PARTICLE_FACTORIES.length));
        }
    }

    /** Literal atlas/room texture data; no item class, identity or gameplay state. */
    public static final class ItemAppearance {
        public final int image;
        public final String id;
        public final int color;
        public final float period;

        private ItemAppearance(int image, String id, int color, float period) {
            this.image = image;
            this.id = id;
            this.color = color;
            this.period = period;
        }
    }

    private static final class Pending {
        final Level level;
        final int depth, branch;
        final long capturedAt;
        final Char source, target;
        final Event event;
        final boolean motionSeen;
        final RoomAudio.Cue sound;

        Pending(Level level, Char source, Char target, Event event, boolean motionSeen) {
            this(level, source, target, event, null, motionSeen);
        }

        Pending(Level level, Char source, Char target, Event event, RoomAudio.Cue sound) {
            this(level, source, target, event, sound, false);
        }

        private Pending(Level level, Char source, Char target, Event event, RoomAudio.Cue sound, boolean motionSeen) {
            this.level = level;
            depth = Dungeon.depth;
            branch = Dungeon.branch;
            capturedAt = System.nanoTime();
            this.source = source;
            this.target = target;
            this.event = event;
            this.motionSeen = motionSeen;
            this.sound = sound;
        }

        boolean current(Level dungeon, long now) {
            return level == dungeon && depth == Dungeon.depth && branch == Dungeon.branch && now - capturedAt < MAX_AGE;
        }
    }

    public static void move(Char actor, int from, int to) {
        if (Authority.effects() != null && actor != null) action(Kind.MOVE, actor, from, to, moveSpeed(actor), 0);
    }

    private static float moveSpeed(Char actor) {
        float speed = actor.speed();
        return Float.isFinite(speed) ? Math.max(.25f, Math.min(speed, 4f)) : 1f;
    }

    /** Use the retained cue's takeoff speed, not the movement modifiers at its destination. */
    public float strideSpeed(Authority.Member viewer, int from, int to) {
        ArrayDeque<Pending> queue = queues.get(viewer);
        if (queue != null) {
            for (java.util.Iterator<Pending> it = queue.descendingIterator(); it.hasNext();) {
                Pending pending = it.next();
                Event cue = pending.event;
                if (pending.level == Dungeon.level && pending.source == viewer.hero()
                        && cue.kind == Kind.MOVE && cue.from == from && cue.to == to) return cue.first;
            }
        }
        return moveSpeed(viewer.hero());
    }
    public static void attack(Char actor, int to) { gesture(Kind.ATTACK, actor, to); }
    public static void operate(Char actor, int to) { gesture(Kind.OPERATE, actor, to); }
    public static void zap(Char actor, int to) { gesture(Kind.ZAP, actor, to); }

    public static void read(Char actor) { if (actor != null) gesture(Kind.READ, actor, actor.pos); }
    public static void identify(Char actor) { if (actor != null) gesture(Kind.IDENTIFY, actor, actor.pos); }

    /** The native pickup UI has no hero argument; authority routes it under the collecting member. */
    public static void pickup(Item item, int cell, boolean journal) {
        RoomEffects room = Authority.effects();
        Authority.Member member = Authority.currentMember();
        Level level = Dungeon.level;
        if (room == null || member == null || member.hero() == null || member.hero() != Dungeon.hero
                || level == null || !cell(cell, level.length())) return;
        ItemAppearance art = appearance(item);
        if (art == null) return;
        room.capture(Kind.PICKUP, member.hero(), null, cell, cell, art.image, journal ? PICKUP_JOURNAL : 0,
                art.color, art.period, art.id, true);
        Pickup previous = room.pickups.remove(member);
        if (previous != null && previous.removed && previous.matches(level, cell, item)) {
            room.captureHeapPickup(member, previous);
        } else {
            Heap heap = level.heaps.get(cell);
            if (loose(heap) && heap.peek() == item && room.pickups.size() < MAX_VIEWERS) {
                // Scene.pickUp also serves synthetic rewards. Wait for an actual pop.
                room.pickups.put(member, new Pickup(level, cell, item, art, false, null, false));
            }
        }
    }

    /** Match the UI call on either side of the real pop (hero pickup vs. shop purchase). */
    public static void heapPickup(Heap heap, Item item) {
        RoomEffects room = Authority.effects();
        Authority.Member member = Authority.currentMember();
        Level level = Dungeon.level;
        if (room == null || member == null || member.hero() == null || member.hero() != Dungeon.hero
                || level == null || !cell(heap.pos, level.length()) || !loose(heap) || item == null) return;
        Pickup previous = room.pickups.remove(member);
        boolean matched = previous != null && !previous.removed && previous.matches(level, heap.pos, item);
        ItemAppearance art = matched ? previous.art : appearance(item);
        if (art == null) return;
        ItemAppearance reveal = heap.isEmpty() ? null : heapAppearance(heap);
        if (reveal == null && !heap.isEmpty()) reveal = atlas(ItemSpriteSheet.SOMETHING);
        Pickup pop = new Pickup(level, heap.pos, item, art, true, reveal, heap.hidden);
        if (matched || member.hero().pos == heap.pos && member.hero().curAction instanceof HeroAction.PickUp) {
            room.captureHeapPickup(member, pop);
        } else if (heap.type == Heap.Type.FOR_SALE && room.pickups.size() < MAX_VIEWERS) {
            room.pickups.put(member, pop);
        }
    }

    private void captureHeapPickup(Authority.Member member, Pickup pickup) {
        int flags = PICKUP_HEAP;
        if (pickup.reveal != null) flags |= PICKUP_REVEAL | (pickup.hidden ? PICKUP_HIDDEN : 0);
        ItemAppearance art = pickup.art;
        capture(Kind.PICKUP, member.hero(), null, pickup.cell, pickup.cell, art.image, flags, art.color, art.period,
                art.id, false, pickup.reveal);
    }

    private static final class Pickup {
        final Level level;
        final int cell;
        final Item item;
        final ItemAppearance art, reveal;
        final boolean removed, hidden;
        final long capturedAt = System.nanoTime();

        Pickup(Level level, int cell, Item item, ItemAppearance art, boolean removed, ItemAppearance reveal, boolean hidden) {
            this.level = level;
            this.cell = cell;
            this.item = item;
            this.art = art;
            this.removed = removed;
            this.reveal = reveal;
            this.hidden = hidden;
        }

        boolean matches(Level level, int cell, Item item) {
            return this.level == level && this.cell == cell && this.item == item && System.nanoTime() - capturedAt < MAX_AGE;
        }
    }

    /** A linked floor heap bounces using the top that is visible now, not a later snapshot. */
    public static void drop(Heap heap, int from) {
        RoomEffects room = Authority.effects();
        Level level = Dungeon.level;
        if (room == null || !validHeap(heap, level) || level.heaps.get(heap.pos) != heap || !cell(from, level.length())) return;
        ItemAppearance art = heapAppearance(heap);
        if (art == null) return;
        int flags = (heap.size() > 1 ? DROP_STACKED : 0) | (heap.hidden ? DROP_HIDDEN : 0);
        if (heap.peek() instanceof Gold && goldDropFrame(art.image) && art.id.isEmpty() && art.period == 0) flags |= DROP_GOLD;
        room.capture(Kind.DROP, null, null, from, heap.pos, art.image, flags, art.color, art.period, art.id, false);
    }

    /** GameScene.discard creates the native spin/shrink visual even for a non-resident heap. */
    public static void itemFall(Heap heap) {
        RoomEffects room = Authority.effects();
        Level level = Dungeon.level;
        if (room == null || !validHeap(heap, level)) return;
        ItemAppearance art = heapAppearance(heap);
        if (art != null) room.capture(Kind.ITEM_FALL, null, null, heap.pos, heap.pos, art.image,
                level.heaps.get(heap.pos) == heap ? FALL_REMOVE_HEAP : 0, art.color, art.period, art.id, false);
    }

    private static boolean validHeap(Heap heap, Level level) {
        return heap != null && level != null && cell(heap.pos, level.length()) && !heap.isEmpty();
    }

    private static boolean loose(Heap heap) {
        return heap != null && (heap.type == Heap.Type.HEAP || heap.type == Heap.Type.FOR_SALE);
    }

    private static ItemAppearance heapAppearance(Heap heap) {
        switch (heap.type) {
            case HEAP: case FOR_SALE: return appearance(heap.peek());
            case CHEST: return atlas(ItemSpriteSheet.CHEST);
            case LOCKED_CHEST: return atlas(ItemSpriteSheet.LOCKED_CHEST);
            case CRYSTAL_CHEST: return atlas(ItemSpriteSheet.CRYSTAL_CHEST);
            case TOMB: return atlas(ItemSpriteSheet.TOMB);
            case SKELETON: return atlas(ItemSpriteSheet.BONES);
            case REMAINS: return atlas(ItemSpriteSheet.REMAINS);
            default: return atlas(0);
        }
    }

    private static boolean goldDropFrame(int image) {
        return image == ItemSpriteSheet.GOLD || image == ItemSpriteSheet.CHEST || image == ItemSpriteSheet.LOCKED_CHEST
                || image == ItemSpriteSheet.CRYSTAL_CHEST || image == ItemSpriteSheet.TOMB
                || image == ItemSpriteSheet.BONES || image == ItemSpriteSheet.REMAINS;
    }

    private static ItemAppearance atlas(int image) { return new ItemAppearance(image, "", 0, 0); }

    /** A trap is a cell event, even when the actor that pressed it is invisible or has already left. */
    public static void trap(Trap trap) {
        RoomEffects room = Authority.effects();
        if (room != null && trap.active) {
            room.capture(Kind.TRAP, null, null, trap.pos, trap.pos,
                    trap instanceof FlashingTrap ? 1 : 0, 0, 0, 0, "", false);
            RoomAudio.captureAt(trap.pos, Assets.Sounds.TRAP, 1, 1, 1, 0);
        }
    }

    /** Capture the native attack's actual target before the headless impact damages or removes it. */
    public static void trapShot(Trap trap, Char target) {
        RoomEffects room = Authority.effects();
        if (room == null) return;
        TrapShot style;
        if (trap instanceof PoisonDartTrap) style = TrapShot.POISON_DART;
        else if (trap instanceof WornDartTrap) style = TrapShot.DART;
        else if (trap instanceof GrimTrap) style = TrapShot.GRIM;
        else if (trap instanceof DisintegrationTrap) style = TrapShot.DISINTEGRATION;
        else return;
        room.capture(Kind.TRAP_SHOT, null, target, trap.pos, target.pos, target.id(), style.ordinal(), 0, 0, "", false);
    }

    public static void death(Char actor) { terminal(Kind.DEATH, actor); }
    public static void fall(Char actor) { terminal(Kind.MOB_FALL, actor); }

    private static void terminal(Kind kind, Char actor) {
        RoomEffects room = Authority.effects();
        Level level = Dungeon.level;
        if (room != null && actor != null && actor.id() > 0 && level != null && cell(actor.pos, level.length())) {
            room.capture(kind, actor, null, actor.pos, actor.pos, 0, 0, 0, 0, "", false);
        }
    }

    public static boolean terminal(Kind kind) { return kind == Kind.DEATH || kind == Kind.MOB_FALL; }

    public static void health(Char actor) {
        RoomEffects room = Authority.effects();
        if (room != null && actor != null) room.capture(Kind.HEALTH, actor, null, actor.pos, actor.pos,
                Math.min(1_000_000, Math.max(0, actor.HP)), 0, 0, 0, "", false);
    }

    static void visual(Kind kind, Char actor, Char visibilityTarget, int cell, int value, int icon, float first, float second) {
        RoomEffects room = Authority.effects();
        if (room != null && RoomVisuals.valid(kind, actor == null ? 0 : actor.id(), value, icon, first, second)) {
            room.capture(kind, actor, visibilityTarget, cell, cell, value, icon, first, second, "",
                    kind == Kind.CAMERA_SHAKE || kind == Kind.SCENE_FLASH);
        }
    }

    public static void splash(Char actor, int color, int count) {
        RoomEffects room = Authority.effects();
        if (room != null && actor != null && count > 0) room.capture(Kind.SPLASH, actor, null, actor.pos,
                actor.pos, color, Math.min(count, MAX_PARTICLES), 0, 0, "", false);
    }

    public static void splash(int cell, int color, int count) {
        RoomEffects room = Authority.effects();
        Level level = Dungeon.level;
        if (room != null && level != null && cell(cell, level.length()) && count > 0) {
            room.capture(Kind.SPLASH, null, null, cell, cell, color, Math.min(count, MAX_PARTICLES), 0, 0, "", false);
        }
    }

    /** A headless emitter captures only bounded bursts, never simulates or retains particle state. */
    public static Emitter emitter(Char actor, int cell, ParticleOrigin origin) {
        RoomEffects room = Authority.effects();
        if (room == null || origin.sprite() && actor == null) return Authority.emitter();
        return new Emitter() {
            @Override public void startDelayed(Factory factory, float interval, int count, float delay) {
                if (Authority.effects() != room || count <= 0 || !Float.isFinite(interval) || interval < 0
                        || !Float.isFinite(delay) || delay < 0) return;
                int style = particleCode(factory);
                if (style < 0) return;
                int at = actor == null ? cell : actor.pos;
                Char source = actor == null ? Actor.findChar(at) : actor;
                // PARTICLES packs its bounded count in the high byte of the style field.
                int packedStyle = style | Math.min(count, MAX_PARTICLES) << 24;
                room.capture(Kind.PARTICLES, source, null, at, at, packedStyle, origin.ordinal(),
                        Math.min(interval, MAX_PARTICLE_INTERVAL), Math.min(delay, MAX_PARTICLE_INTERVAL),
                        "", false);
            }
        };
    }

    /** Unlike general cell emitters, trampled foliage belongs to the ground, not its occupant. */
    public static void trampleLeaves(int cell) {
        RoomEffects room = Authority.effects();
        if (room != null) room.capture(Kind.PARTICLES, null, null, cell, cell,
                TRAMPLE_LEAVES | 4 << 24, ParticleOrigin.CELL.ordinal(), 0, 0, "", false);
    }

    public static void jump(Char actor, int from, int to, float height, float duration) {
        if (!Float.isFinite(height) || !Float.isFinite(duration) || height < 0 || duration <= 0) return;
        action(Kind.JUMP, actor, from, to, Math.min(height, MAX_HEIGHT), Math.min(duration, MAX_DURATION));
    }

    private static void action(Kind kind, Char actor, int from, int to, float first, float second) {
        RoomEffects room = Authority.effects();
        Level level = Dungeon.level;
        if (room == null || actor == null || level == null || from == to
                || !cell(from, level.length()) || !cell(to, level.length()) || (actor.pos != from && actor.pos != to)) return;
        room.capture(kind, actor, null, from, to, Math.min(MAX_HP, Math.max(0, actor.HP)), 0, first, second, "", false);
    }

    private static void gesture(Kind kind, Char actor, int to) {
        RoomEffects room = Authority.effects();
        if (room == null || actor == null || Dungeon.level == null || !cell(to, Dungeon.level.length())) return;
        room.capture(kind, actor, Actor.findChar(to), actor.pos, to, 0, 0, 0, 0, "", false);
    }

    /** Capture native atlas or registered room art before Item.cast resolves its impact. */
    public static void projectile(Char source, int to, Char target, Item item) {
        if (source != null) projectile(source, source.pos, to, target, item);
    }

    public static void projectile(Char source, int from, int to, Char target, Item item) {
        RoomEffects room = Authority.effects();
        Level level = Dungeon.level;
        if (room == null || level == null || from == to || !cell(from, level.length()) || !cell(to, level.length())) return;
        ItemAppearance art = appearance(item);
        if (art == null) return;
        room.capture(Kind.PROJECTILE, source, target, from, to, art.image, RoomProjectile.profile(item, source),
                art.color, art.period, art.id, false);
    }

    /** ScorpioSprite.ScorpioShot is a non-static inner class; emit its profile without allocating a sprite. */
    public static void scorpioShot(Char source, int to, Char target) {
        RoomEffects room = Authority.effects();
        Level level = Dungeon.level;
        if (room == null || level == null || source == null || source.pos == to
                || !cell(source.pos, level.length()) || !cell(to, level.length())) return;
        room.capture(Kind.PROJECTILE, source, target, source.pos, to, ItemSpriteSheet.FISHING_SPEAR,
                RoomProjectile.SCORPIO, 0, 0, "", false);
    }

    private static boolean itemCue(Kind kind) {
        return kind == Kind.PICKUP || kind == Kind.PROJECTILE || kind == Kind.DROP || kind == Kind.ITEM_FALL;
    }

    private static ItemAppearance appearance(Item item) {
        String id = itemId(item);
        if (id == null) return null;
        int image = id.isEmpty() ? item.image() : ItemSpriteSheet.SOMETHING;
        if (!vanillaItemImage(image)) return null;
        ItemSprite.Glowing glow = item.glowing();
        float period = glow != null && glow.period > 0 && Float.isFinite(glow.period) ? Math.min(MAX_GLOW_PERIOD, glow.period) : 0;
        return new ItemAppearance(image, id, period > 0 ? glow.color & MAX_COLOR : 0, period);
    }

    /** Null rejects unsupported items; an empty key selects the native atlas. */
    private static String itemId(Item item) {
        if (item instanceof ContentBundles.Content) {
            String id = ContentBundles.id(item);
            if (!validItemId(id)) return null;
            if (item instanceof ItemArtVisibility && !((ItemArtVisibility) item).showRegisteredArt()) return "";
            return vanillaItemImage(item.image()) && item.image() != ItemSpriteSheet.SOMETHING ? "" : id;
        }
        return item != null && item.getClass().getName().startsWith("com.shatteredpixel.shatteredpixeldungeon.") ? "" : null;
    }

    private static boolean validItemId(String id) {
        return id != null && id.length() <= MAX_ITEM_ID && Names.isQualifiedId(id);
    }

    private static boolean validItemArt(int image, String id) {
        return id.isEmpty() ? vanillaItemImage(image) : image == ItemSpriteSheet.SOMETHING && validItemId(id);
    }

    private static boolean validItemGlow(float color, float period) {
        return color >= 0 && color <= MAX_COLOR && color == (int) color && period >= 0 && period <= MAX_GLOW_PERIOD
                && (period > 0 || color == 0);
    }

    public static boolean vanillaItemImage(int image) {
        return image >= 0 && image < VANILLA_ITEM_FRAMES && ItemSpriteSheet.film.get(image) != null;
    }

    /** Capture the native missile's origin and collision cell before running the impact. */
    public static void wandMissile(Char source, int from, int to, int style) {
        if (vanillaWandMissile(style)) wandCast(Kind.WAND_MISSILE, source, from, to, style);
    }

    /** Capture the actual rendered beam endpoint (which may be short of the collision cell). */
    public static void wandBeam(Char source, int from, int to, BeamStyle style) {
        wandCast(Kind.WAND_BEAM, source, from, to, style.ordinal());
    }

    public static void lightningBolt(Char source, int collision) {
        RoomEffects room = Authority.effects();
        if (room != null) room.capture(Kind.LIGHTNING, source, null, source.pos, collision,
                0, LightningStyle.BOLT.ordinal(), 0, 0, "", false);
    }

    public static void lightningCross(int from, int to) {
        RoomEffects room = Authority.effects();
        if (room != null) room.capture(Kind.LIGHTNING, null, null, from, to,
                0, LightningStyle.CROSS.ordinal(), 0, 0, "", false);
    }

    public static void lightningStrike(Char source, Char target) {
        RoomEffects room = Authority.effects();
        if (room != null) room.capture(Kind.LIGHTNING, source, target, source.pos, target.pos,
                target.id(), LightningStyle.STRIKE.ordinal(), 0, 0, "", false);
    }

    public static void lightningSparks(Char source, int at, int count) {
        RoomEffects room = Authority.effects();
        if (room == null || count <= 0) return;
        ParticleOrigin origin = source == null ? ParticleOrigin.CELL : ParticleOrigin.SPRITE_CENTER;
        Char occupant = source == null && Dungeon.level != null && cell(at, Dungeon.level.length())
                ? Actor.findChar(at) : source;
        room.capture(Kind.PARTICLES, occupant, null, at, at, SPARKS | Math.min(count, MAX_PARTICLES) << 24,
                origin.ordinal(), 0, 0, "", false);
    }

    private static void wandCast(Kind kind, Char source, int from, int to, int style) {
        RoomEffects room = Authority.effects();
        Level level = Dungeon.level;
        if (room == null || level == null || source == null || source.pos != from || !cell(from, level.length())
                || from == to || !cell(to, level.length())) return;
        room.capture(kind, source, Actor.findChar(to), from, to, style, 0, 0, 0, "", false);
    }

    private static boolean vanillaWandMissile(int style) {
        switch (style) {
            case MagicMissile.MAGIC_MISSILE: case MagicMissile.FORCE: case MagicMissile.CORROSION:
            case MagicMissile.SHADOW: case MagicMissile.FROST: case MagicMissile.EARTH: case MagicMissile.WARD:
            case MagicMissile.LIGHT_MISSILE: case MagicMissile.FIRE: case MagicMissile.ELMO:
            case MagicMissile.SHAMAN_RED: case MagicMissile.SHAMAN_BLUE: case MagicMissile.SHAMAN_PURPLE:
            case MagicMissile.SHAMAN_ELMO:
                return true;
            default:
                return false;
        }
    }

    public static boolean motion(Kind kind) { return kind == Kind.MOVE || kind == Kind.JUMP; }

    public static boolean visualCue(Kind kind) { return kind.ordinal() >= Kind.SURPRISE.ordinal() && kind.ordinal() <= Kind.SCENE_FLASH.ordinal(); }

    public static boolean cellPlayback(Kind kind) {
        switch (kind) {
            case STATUS: case SPLASH: case PARTICLES: case PROJECTILE: case WAND_MISSILE: case WAND_BEAM: case LIGHTNING:
            case PICKUP: case DROP: case ITEM_FALL: case TRAP: case TRAP_SHOT: case HEALTH:
            case SURPRISE: case WOUND: case RIPPLE: case FLARE: case CAMERA_SHAKE: case SCENE_FLASH:
                return true;
            default: return false;
        }
    }

    public static void status(Char actor, int color, String text, int icon, Object... args) {
        RoomEffects room = Authority.effects();
        if (room == null || actor == null || text == null) return;
        room.capture(Kind.STATUS, actor, null, actor.pos, actor.pos, color & MAX_COLOR,
                icon >= 0 && icon <= MAX_ICON ? icon : -1, 0, 0, text(text, args), false);
    }

    public static void flash(Char actor) {
        RoomEffects room = Authority.effects();
        if (room == null || actor == null) return;
        room.capture(Kind.FLASH, actor, null, actor.pos, actor.pos, 0, 0, 0, 0, "", false);
    }

    /** Only call this from Hero.search; the same scene function also serves invisible enemies. */
    public static void checkedCell(Char actor, int cell, int origin) {
        RoomEffects room = Authority.effects();
        if (room == null || actor == null) return;
        room.capture(Kind.CHECK, actor, null, origin, cell, 0, 0, 0, 0, "", true);
    }

    public static void sample(Char actor, Object asset, float volume, float pitch) {
        RoomAudio.capture(actor, asset, volume, volume, pitch, 0);
    }

    static void captureSample(RoomAudio.Cue cue) {
        RoomEffects room = Authority.effects();
        Level level = Dungeon.level;
        if (room == null || level == null) return;
        Event event = new Event(Kind.SOUND, 0, -1, -1, Float.floatToIntBits(cue.pitch), 0,
                cue.left, cue.right, cue.asset, cue.delay);
        Pending pending = new Pending(level, null, null, event, cue);
        for (Authority.Member viewer : Authority.members()) {
            if (cue.audible(viewer, level)) room.append(viewer, pending);
        }
    }

    /** Pass GLog's severity-prefixed text, before the vanilla dispatch. */
    public static void log(String text, Object... args) {
        RoomEffects room = Authority.effects();
        if (room == null || Authority.currentMember() == null || text == null) return;
        room.capture(Kind.LOG, null, null, -1, -1, 0, 0, 0, 0, text(text, args), true);
    }

    public static void logLine() {
        RoomEffects room = Authority.effects();
        if (room == null || Authority.currentMember() == null) return;
        room.capture(Kind.LINE, null, null, -1, -1, 0, 0, 0, 0, "", true);
    }

    private static String text(String text, Object... args) {
        if (args.length != 0) text = Messages.format(text, args);
        int end = Math.min(text.length(), MAX_TEXT);
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end).replace('\r', ' ').replace('\n', ' ').replace('\0', ' ');
    }

    private void capture(Kind kind, Char source, Char target, int from, int to, int value, int icon,
                         float first, float second, String text, boolean privateEvent) {
        capture(kind, source, target, from, to, value, icon, first, second, text, privateEvent, null);
    }

    private void capture(Kind kind, Char source, Char target, int from, int to, int value, int icon,
                         float first, float second, String text, boolean privateEvent, ItemAppearance reveal) {
        Level level = Dungeon.level;
        if (level == null || ((kind == Kind.LOG || kind == Kind.STATUS) && text.isEmpty())
                || (kind == Kind.LIGHTNING && from == to)) return;
        // Vanilla swap briefly puts both actors at the same cell before the first move.
        boolean resident = source != null && resident(source, level)
                && (motion(kind) ? Actor.findById(source.id()) == source : Actor.findChar(source.pos) == source);
        Authority.Member recipient = privateEvent ? Authority.currentMember() : null;
        if (privateEvent && (recipient == null || (source != null && recipient.hero() != source))) return;
        boolean moving = motion(kind);
        Pending pending = null, seenMotion = null;
        for (Authority.Member viewer : Authority.members()) {
            if (viewer.hero() == null || (privateEvent && recipient != viewer)) continue;
            if (source != null) {
                if (concealed(source, viewer) || !moving && !shown(source.pos, viewer.fov())) continue;
                if (!resident && !(cellPlayback(kind) && deathSeen(viewer, source, level))) continue;
            }
            boolean seen = kind == Kind.LOG || kind == Kind.LINE || areaVisible(kind, viewer.fov(), level, from, to);
            if (!moving && !seen) continue;
            if (target != null && !eligible(target, viewer, level)) continue;
            // Retain old sight for motion leaving FOV; defer unknown endpoints until the final FOV is available.
            if (moving && (source == viewer.hero() || seen)) {
                if (seenMotion == null) seenMotion = new Pending(level, source, target,
                        new Event(kind, source.id(), from, to, value, icon, first, second, text), true);
                append(viewer, seenMotion);
            } else {
                if (pending == null) pending = new Pending(level, source, target,
                        new Event(kind, source == null ? 0 : source.id(), from, to, value, icon, first, second, text, 0, reveal), false);
                append(viewer, pending);
            }
        }
    }

    private boolean deathSeen(Authority.Member viewer, Char source, Level level) {
        ArrayDeque<Pending> queue = queues.get(viewer);
        if (queue == null) return false;
        long now = System.nanoTime();
        for (Pending pending : queue) {
            if (pending.source == source && terminal(pending.event.kind) && pending.event.from == source.pos
                    && pending.current(level, now)) return true;
        }
        return false;
    }

    private void append(Authority.Member viewer, Pending pending) {
        if (!queues.containsKey(viewer) && queues.size() == MAX_VIEWERS) return;
        ArrayDeque<Pending> queue = queues.computeIfAbsent(viewer, ignored -> new ArrayDeque<>());
        while (!queue.isEmpty() && !queue.peekFirst().current(pending.level, pending.capturedAt)) queue.removeFirst();
        if (pending.event.kind == Kind.CHECK) {
            if (queue.size() >= MAX_EVENTS) return;
            int checks = 0;
            for (Pending other : queue) if (other.event.kind == Kind.CHECK && ++checks == MAX_CHECKS) return;
        }
        if (queue.size() == MAX_EVENTS) queue.removeFirst();
        queue.addLast(pending);
    }

    boolean hasPending(Authority.Member viewer) { return queues.containsKey(viewer); }

    public byte[] drain(Authority.Member viewer) {
        Batch batch = drainBatch(viewer);
        return batch == null ? null : batch.encode();
    }

    /** Consume while the viewer's floor is mounted and its final FOV is current. Null means no section. */
    public Batch drainBatch(Authority.Member viewer) {
        pickups.remove(viewer);
        ArrayDeque<Pending> queue = queues.remove(viewer);
        if (queue == null || Authority.effects() != this || Dungeon.level == null || !onFloor(viewer)) return null;
        long now = System.nanoTime();
        Level level = Dungeon.level;
        boolean[] fov = viewer.fov();
        // Select the newest complete cues within the byte budget, and emit in capture order.
        ArrayDeque<Event> selected = new ArrayDeque<>();
        int bytes = 2;
        for (java.util.Iterator<Pending> iter = queue.descendingIterator(); iter.hasNext();) {
            Pending pending = iter.next();
            Event event = pending.event;
            if (!pending.current(level, now)) continue;
            if (pending.sound != null) {
                if (!pending.sound.audible(viewer, level)) continue;
            } else if (motion(event.kind)) {
                if (pending.source != viewer.hero() && (concealed(pending.source, viewer)
                        || !pending.motionSeen && !areaVisible(event.kind, fov, level, event.from, event.to))) continue;
            } else if (event.kind != Kind.LOG && event.kind != Kind.LINE && !areaVisible(event.kind, fov, level, event.from, event.to)) continue;
            if (pending.source != null && !motion(event.kind)) {
                if (concealed(pending.source, viewer)) continue;
                boolean active = registered(pending.source);
                if (terminal(event.kind)) {
                    if (active && resident(pending.source, level)) continue;
                } else if (cellPlayback(event.kind) || event.kind == Kind.ATTACK
                        || event.kind == Kind.OPERATE || event.kind == Kind.ZAP) {
                    // The actor can die after performing this step. Its captured cells are still visible.
                    if (active && !eligible(pending.source, viewer, level)) continue;
                } else if (!eligible(pending.source, viewer, level)) continue;
            }
            if (pending.target != null && (concealed(pending.target, viewer)
                    || registered(pending.target) && !eligible(pending.target, viewer, level))) continue;
            int cost = 29 + (event.kind == Kind.SOUND ? 4 : 0) + event.text.length() * (itemCue(event.kind) ? 1 : 3);
            if (event.reveal != null) cost += 12 + event.reveal.id.length();
            if (bytes + cost > MAX_BYTES) continue;
            bytes += cost;
            selected.addFirst(event);
        }
        return selected.isEmpty() ? null : new Batch(selected, bytes);
    }

    public static final class Batch {
        private final ArrayDeque<Event> events;
        private final int capacity;

        private Batch(ArrayDeque<Event> events, int capacity) {
            this.events = events;
            this.capacity = capacity;
        }

        public boolean hasMotion(int actor, int from, int to) {
            for (Event cue : events) {
                if (motion(cue.kind) && cue.actor == actor && cue.from == from && cue.to == to) return true;
            }
            return false;
        }

        public byte[] encode() { return RoomEffects.encode(events, capacity); }
    }

    private static boolean onFloor(Authority.Member viewer) {
        for (Authority.Member member : Authority.members()) if (member == viewer) return true;
        return false;
    }

    private static boolean resident(Char actor, Level level) {
        if (actor instanceof Mob) return level.mobs.contains(actor);
        for (Authority.Member member : Authority.members()) if (member.hero() == actor) return true;
        return false;
    }

    private static boolean concealed(Char actor, Authority.Member viewer) {
        return actor != viewer.hero() && (actor.invisible > 0 || RoomVisuals.hiddenMimic(actor));
    }

    // Membership is observational. Native isAlive() can spend time or emit another cue (Brute enrage).
    private static boolean registered(Char actor) { return Actor.findById(actor.id()) == actor; }

    private static boolean eligible(Char actor, Authority.Member viewer, Level level) {
        return resident(actor, level) && (actor == viewer.hero() || registered(actor)) && !concealed(actor, viewer)
                && shown(actor.pos, viewer.fov());
    }

    /** Motion may cross the fog boundary; other cues keep the stricter visibility checks. */
    public static boolean areaVisible(Kind kind, boolean[] fov, Level level, int from, int to) {
        if (fov == null || fov.length != level.length()) return false;
        if (motion(kind)) return shown(from, fov) || shown(to, fov);
        if (!shown(from, fov) || !shown(to, fov)) return false;
        if (kind != Kind.PROJECTILE && kind != Kind.DROP
                && kind != Kind.WAND_MISSILE && kind != Kind.WAND_BEAM && kind != Kind.LIGHTNING
                && kind != Kind.TRAP_SHOT) return true;
        int width = level.width();
        int x = from % width, y = from / width, tx = to % width, ty = to / width;
        int dx = Math.abs(tx - x), dy = -Math.abs(ty - y);
        int sx = x < tx ? 1 : -1, sy = y < ty ? 1 : -1, error = dx + dy;
        while (x != tx || y != ty) {
            int twice = error * 2;
            if (twice >= dy) { error += dy; x += sx; }
            if (twice <= dx) { error += dx; y += sy; }
            if (!fov[y * width + x]) return false;
        }
        return true;
    }

    private static boolean shown(int cell, boolean[] fov) { return fov != null && cell(cell, fov.length) && fov[cell]; }
    private static boolean cell(int cell, int cells) { return cell >= 0 && cell < cells; }

    private static byte[] encode(ArrayDeque<Event> events, int capacity) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(capacity);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(VERSION);
            out.writeByte(events.size());
            for (Event e : events) {
                out.writeByte(e.kind.ordinal());
                out.writeInt(e.actor);
                out.writeInt(e.from);
                out.writeInt(e.to);
                out.writeInt(e.value);
                out.writeShort(e.icon);
                out.writeFloat(e.first);
                out.writeFloat(e.second);
                if (e.kind == Kind.SOUND) out.writeFloat(e.delay);
                out.writeUTF(e.text);
                if (e.reveal != null) {
                    out.writeShort(e.reveal.image);
                    out.writeInt(e.reveal.color);
                    out.writeFloat(e.reveal.period);
                    out.writeUTF(e.reveal.id);
                }
            }
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        return bytes.toByteArray();
    }

    /** Decode the full section before replay; malformed data cannot partially produce effects. */
    public static List<Event> decode(byte[] data, int cells) throws IOException {
        List<Event> events = decodeWire(data, cells);
        if (!events.isEmpty()) events.removeIf(e -> e.kind == Kind.SOUND
                && !RoomAudio.valid(e.text, e.first, e.second, Float.intBitsToFloat(e.value), e.delay));
        return events;
    }

    /** Detached decode; asset lookup belongs to the render lane when a sound is played. */
    public static List<Event> decodeWire(byte[] data, int cells) throws IOException {
        if (data == null) return Collections.emptyList();
        if (data.length < 2 || data.length > MAX_BYTES) throw malformed();
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            if (in.readUnsignedByte() != VERSION) throw malformed();
            int count = in.readUnsignedByte();
            if (count < 1 || count > MAX_EVENTS || data.length < 2 + 29 * count) throw malformed();
            List<Event> events = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int code = in.readUnsignedByte();
                if (code >= Kind.CODES.length) throw malformed();
                Kind kind = Kind.CODES[code];
                int actor = in.readInt(), from = in.readInt(), to = in.readInt(), value = in.readInt();
                int icon = in.readShort();
                float first = in.readFloat(), second = in.readFloat();
                float delay = kind == Kind.SOUND ? in.readFloat() : 0;
                int textBytes = itemCue(kind) ? MAX_ITEM_ID : (kind == Kind.SOUND ? RoomAudio.MAX_ASSET_LENGTH : MAX_TEXT) * 3;
                String text = readText(in, textBytes);
                ItemAppearance reveal = kind == Kind.PICKUP && (icon & PICKUP_REVEAL) != 0 ? readAppearance(in) : null;
                Event e = new Event(kind, actor, from, to, value, icon, first, second, text, delay, reveal);
                if (!valid(e, cells)) throw malformed();
                events.add(e);
            }
            if (in.read() != -1) throw malformed();
            return events;
        }
    }

    private static ItemAppearance readAppearance(DataInputStream in) throws IOException {
        int image = in.readUnsignedShort(), color = in.readInt();
        float period = in.readFloat();
        return new ItemAppearance(image, readText(in, MAX_ITEM_ID), color, period);
    }

    private static String readText(DataInputStream in, int maxBytes) throws IOException {
        in.mark(2);
        if (in.readUnsignedShort() > maxBytes) throw malformed();
        in.reset();
        return in.readUTF();
    }

    private static boolean valid(Event e, int cells) {
        if (e.kind == Kind.SOUND) return e.actor == 0 && e.from == -1 && e.to == -1 && e.icon == 0
                && RoomAudio.validWire(e.text, e.first, e.second, Float.intBitsToFloat(e.value), e.delay);
        if (visualCue(e.kind)) {
            return e.actor >= 0 && e.from == e.to && cell(e.from, cells) && e.text.isEmpty()
                    && RoomVisuals.valid(e.kind, e.actor, e.value, e.icon, e.first, e.second);
        }
        boolean log = e.kind == Kind.LOG || e.kind == Kind.LINE;
        boolean optionalActor = e.kind == Kind.PARTICLES || e.kind == Kind.LIGHTNING || e.kind == Kind.SPLASH;
        boolean cellOnly = e.kind == Kind.TRAP || e.kind == Kind.TRAP_SHOT || e.kind == Kind.DROP || e.kind == Kind.ITEM_FALL;
        if (log ? e.actor != 0 || e.from != -1 || e.to != -1
                : (cellOnly ? e.actor != 0 : optionalActor ? e.actor < 0 : e.actor <= 0)
                    || !cell(e.from, cells) || !cell(e.to, cells)) return false;
        if (e.kind == Kind.STATUS || e.kind == Kind.LOG) {
            if (e.text.isEmpty() || e.text.length() > MAX_TEXT || !e.text.equals(text(e.text))) return false;
        } else if (!itemCue(e.kind) && !e.text.isEmpty()) return false;
        if (e.kind == Kind.JUMP) {
            return e.from != e.to && e.first >= 0 && e.first <= MAX_HEIGHT && e.second > 0 && e.second <= MAX_DURATION
                    && e.icon == 0 && e.value >= 0 && e.value <= MAX_HP;
        }
        if (e.kind == Kind.MOVE) return e.from != e.to && e.first >= .25f && e.first <= 4f
                && e.second == 0 && e.icon == 0 && e.value >= 0 && e.value <= MAX_HP;
        if (e.kind == Kind.HEALTH) return e.from == e.to && e.value >= 0 && e.value <= MAX_HP
                && e.icon == 0 && e.first == 0 && e.second == 0;
        if (e.kind == Kind.PROJECTILE) return e.from != e.to && validItemArt(e.value, e.text)
                && RoomProjectile.valid(e.icon, e.first, e.second, !e.text.isEmpty());
        if (itemCue(e.kind)) {
            if (!validItemArt(e.value, e.text) || !validItemGlow(e.first, e.second)) return false;
            if (e.kind == Kind.DROP) return (e.icon & ~(DROP_GOLD | DROP_STACKED | DROP_HIDDEN)) == 0
                    && ((e.icon & DROP_GOLD) == 0 || goldDropFrame(e.value) && e.text.isEmpty() && e.second == 0);
            if (e.kind == Kind.ITEM_FALL) return e.from == e.to && (e.icon == 0 || e.icon == FALL_REMOVE_HEAP);
            if (e.from != e.to || (e.icon & ~(PICKUP_JOURNAL | PICKUP_HEAP | PICKUP_REVEAL | PICKUP_HIDDEN)) != 0) return false;
            if ((e.icon & (PICKUP_HEAP | PICKUP_JOURNAL)) == (PICKUP_HEAP | PICKUP_JOURNAL)) return false;
            if (e.reveal == null) return (e.icon & (PICKUP_REVEAL | PICKUP_HIDDEN)) == 0;
            return (e.icon & (PICKUP_HEAP | PICKUP_REVEAL)) == (PICKUP_HEAP | PICKUP_REVEAL)
                    && validItemArt(e.reveal.image, e.reveal.id) && validItemGlow(e.reveal.color, e.reveal.period);
        }
        if (e.kind == Kind.PARTICLES) {
            int style = e.value & 0xFFFFFF;
            int count = e.value >>> 24;
            return e.from == e.to && style <= SPARKS && count >= 1 && count <= MAX_PARTICLES
                    && e.icon >= 0 && e.icon < ParticleOrigin.CODES.length && (!e.particleOrigin().sprite() || e.actor > 0)
                    && e.first >= 0 && e.first <= MAX_PARTICLE_INTERVAL && e.second >= 0 && e.second <= MAX_PARTICLE_INTERVAL;
        }
        if (e.first != 0 || e.second != 0) return false;
        if (e.kind == Kind.TRAP) return e.from == e.to && e.icon == 0 && e.value >= 0 && e.value <= 1;
        if (e.kind == Kind.TRAP_SHOT) return e.value > 0 && e.icon >= 0 && e.icon < TrapShot.CODES.length;
        if (e.kind == Kind.LIGHTNING) {
            if (e.from == e.to || e.icon < 0 || e.icon >= LightningStyle.CODES.length) return false;
            switch (e.lightningStyle()) {
                case CROSS: return e.actor == 0 && e.value == 0;
                case BOLT: return e.actor > 0 && e.value == 0;
                case STRIKE: return e.actor > 0 && e.value > 0 && e.actor != e.value;
            }
        }
        if (e.kind == Kind.SPLASH) return e.from == e.to && e.icon >= 1 && e.icon <= MAX_PARTICLES;
        if (e.kind == Kind.STATUS) return e.from == e.to && e.value >= 0 && e.value <= MAX_COLOR && e.icon >= -1 && e.icon <= MAX_ICON;
        if (e.kind == Kind.WAND_MISSILE) return e.from != e.to && e.icon == 0 && vanillaWandMissile(e.value);
        if (e.kind == Kind.WAND_BEAM) return e.from != e.to && e.icon == 0 && e.value >= 0 && e.value < BeamStyle.CODES.length;
        return e.value == 0 && e.icon == 0 && (e.kind != Kind.MOVE || e.from != e.to)
                && (e.kind != Kind.FLASH && !terminal(e.kind) && e.kind != Kind.READ && e.kind != Kind.IDENTIFY
                    || e.from == e.to);
    }

    private static IOException malformed() { return new IOException("Invalid room effects section"); }
}
