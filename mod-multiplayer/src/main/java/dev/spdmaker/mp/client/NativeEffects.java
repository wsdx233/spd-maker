package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.effects.Beam;
import com.shatteredpixel.shatteredpixeldungeon.effects.CellEmitter;
import com.shatteredpixel.shatteredpixeldungeon.effects.FloatingText;
import com.shatteredpixel.shatteredpixeldungeon.effects.Identification;
import com.shatteredpixel.shatteredpixeldungeon.effects.Lightning;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.effects.Speck;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.FlameParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.LeafParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.SparkParticle;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.Dart;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.PoisonDart;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.MissileSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.SentrySprite;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.noosa.Game;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import com.watabou.noosa.particles.Emitter;
import com.watabou.noosa.particles.PixelParticle;
import com.watabou.utils.Callback;
import com.watabou.utils.PointF;
import com.watabou.utils.Random;
import com.shatteredpixel.shatteredpixeldungeon.effects.Surprise;
import com.shatteredpixel.shatteredpixeldungeon.effects.Wound;
import com.shatteredpixel.shatteredpixeldungeon.effects.SpellSprite;
import com.shatteredpixel.shatteredpixeldungeon.effects.Flare;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.RoomVisuals;
import dev.spdmaker.bridge.RoomAudio;
import dev.spdmaker.bridge.RoomProjectile;
import dev.spdmaker.bridge.RoomItemArt;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomEffects.Event;
import dev.spdmaker.bridge.RoomEffects.Kind;
import dev.spdmaker.bridge.RoomEffects.SpritePresentation;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

/** Render-thread timeline. The final snapshot is committed only after its causal cues play. */
final class NativeEffects {
    interface CardEventListener {
        void onAllyPickup(int actorId, Event event);
        void onAllyAttack(int actorId, Event event);
        void onAllyDamage(int actorId, int amount);
    }

    private static final int MAX_REPLAY = 128, MAX_ACTIVE = 128;
    // Keep retirement tombs through the causal frame even if the owned corpse has already gone.
    private final ArrayDeque<Event> events = new ArrayDeque<>();
    private CardEventListener cardListener;

    void setCardListener(CardEventListener listener) { cardListener = listener; }
    private final Set<CharSprite> deadSprites = new HashSet<>();
    private final Map<CharSprite, Float> idleAfter = new HashMap<>();
    private final List<DelayedSound> sounds = new ArrayList<>();
    private final List<Motion> motions = new ArrayList<>();
    private Barrier barrier;
    private final List<Active> active = new ArrayList<>();
    private final Map<Integer, Emitter> vaultLocks = new HashMap<>();
    private int vaultLockStyle = -1;
    private int consumedRevision;
    private boolean[] playbackFov;
    private NativeMirror.Frame itemFrame;
    private final List<Drop> drops = new ArrayList<>();

    void skipThrough(int revision) {
        // Scene changes own destruction of their old render objects.
        consumedRevision = revision;
        events.clear();
        deadSprites.clear();
        idleAfter.clear();
        motions.clear();
        barrier = null;
        playbackFov = null;
        sounds.clear();
        for (Active visual : active) if (visual.terminal()) visual.remove();
        for (Drop drop : drops) drop.remove();
        drops.clear();
        if (itemFrame != null) itemFrame.clearCueHeaps();
        itemFrame = null;
        active.clear();
        vaultLocks.clear();
    }

    void prepare(NativeMirror.Frame frame) throws IOException {
        MirrorState state = frame.state;
        Level level = Dungeon.level;
        playbackFov = null;
        boolean[] next = frame.nextFov();
        // Retain this union even if stepping updates the live fog mid-frame.
        if (level != null && next != null && !Arrays.equals(level.heroFOV, next)) {
            playbackFov = next.clone();
            for (int i = 0; i < next.length; i++) playbackFov[i] |= level.heroFOV[i];
        }
        events.clear();
        if (state.revision <= consumedRevision) return;
        int previous = consumedRevision;
        consumedRevision = state.revision;
        if (!NativePlay.active() || level == null || state.depth != Dungeon.depth || state.branch != Dungeon.branch) return;
        for (MirrorState.EffectFrame section : state.effectsAfter(previous)) {
            for (Event event : section.cues(level.length())) {
                if (events.size() == MAX_REPLAY) events.removeFirst();
                events.addLast(event);
            }
        }
    }

    void committed() {
        playbackFov = null;
        barrier = null;
        itemFrame = null;
        deadSprites.clear();
    }

    /** The corpse outlives the actor's mirror binding and may already have finished before commit. */
    boolean retire(Char old) { return deadSprites.remove(old.sprite); }

    boolean cancelTerminal(CharSprite sprite) {
        if (!deadSprites.remove(sprite)) return false;
        active.removeIf(visual -> {
            if (visual.art != sprite || !visual.terminal()) return false;
            visual.remove();
            return true;
        });
        return true;
    }

    boolean playing() { return !motions.isEmpty() || barrier != null || !events.isEmpty(); }

    boolean canCommit(NativeMirror.Frame frame) {
        return canCommit(frame, false);
    }

    boolean canCommit(NativeMirror.Frame frame, boolean allowHeroRetain) {
        if (!events.isEmpty() || !barrierFinished()) return false;
        // A trailing ally/mob stride can finish as art after its state commits. The local hero
        // only retains its motion across a commit when another actor's queued motion can start
        // in parallel right away; otherwise landing commits cleanly at finishUpdate.
        CharSprite heroSprite = Dungeon.hero == null ? null : Dungeon.hero.sprite;
        for (int i = 0; i < motions.size(); i++) {
            Motion step = motions.get(i);
            if (!allowHeroRetain && step.sprite == heroSprite) return false;
            if (!frame.retainsMotion(step.cue, step.sprite)) return false;
        }
        return true;
    }

    boolean hasIndependentMotion(MirrorState later, int afterRevision, int heroActorId) {
        Level level = Dungeon.level;
        if (later == null || level == null || later.revision <= afterRevision
                || later.depth != Dungeon.depth || later.branch != Dungeon.branch) return false;
        for (MirrorState.EffectFrame section : later.effectsAfter(afterRevision)) {
            List<Event> cues;
            try {
                cues = section.cues(level.length());
            } catch (java.io.IOException ignored) {
                return false;
            }
            for (Event event : cues) {
                if (orderedBoundary(event)) return false;
                if (RoomEffects.motion(event.kind) && event.actor != 0 && event.actor != heroActorId) {
                    return true;
                }
            }
        }
        return false;
    }

    float heroMoveRemaining() {
        if (!barrierFinished() || !events.isEmpty()) return Float.POSITIVE_INFINITY;
        if (Dungeon.hero == null || Dungeon.hero.sprite == null) return 0f;
        Event cue = motion(Dungeon.hero.sprite);
        if (cue == null) return 0f;
        if (cue.kind != Kind.MOVE) return Float.POSITIVE_INFINITY;
        return ((SpritePresentation) Dungeon.hero.sprite).spdBridge$roomMotionRemaining();
    }

    boolean heroMoving() {
        return Dungeon.hero != null && Dungeon.hero.sprite != null && motion(Dungeon.hero.sprite) != null;
    }

    boolean heroWalking() {
        if (Dungeon.hero == null || Dungeon.hero.sprite == null) return false;
        Event cue = motion(Dungeon.hero.sprite);
        return cue != null && cue.kind == Kind.MOVE;
    }

    boolean loneWalk() {
        return events.isEmpty() && barrier == null && heroWalking();
    }

    private boolean barrierFinished() {
        return barrier == null || barrier.done || Game.timeTotal >= barrier.deadline;
    }

    boolean readyToReplay() {
        return !heroMoving() && barrierFinished();
    }

    Event motion(CharSprite sprite) {
        for (int i = 0; i < motions.size(); i++) {
            Motion step = motions.get(i);
            if (step.sprite == sprite) return step.cue;
        }
        return null;
    }

    private boolean moving(int actor, CharSprite sprite) {
        for (int i = 0; i < motions.size(); i++) {
            Motion step = motions.get(i);
            if (step.cue.actor == actor || step.sprite == sprite) return true;
        }
        return false;
    }

    private boolean movingTo(int cell) {
        for (int i = 0; i < motions.size(); i++) {
            if (motions.get(i).cue.to == cell) return true;
        }
        return false;
    }

    private boolean blockedByMotion(Event event, Char actor) {
        CharSprite sprite = actor == null ? null : actor.sprite;
        for (int i = 0; i < motions.size(); i++) {
            Motion step = motions.get(i);
            if (step.cue.actor == event.actor || (sprite != null && step.sprite == sprite)) return true;
            if (event.from == step.cue.from || event.from == step.cue.to
                    || event.to == step.cue.from || event.to == step.cue.to) return true;
            if (event.kind == Kind.TRAP_SHOT && event.value == step.cue.actor) return true;
            if (event.kind == Kind.LIGHTNING && event.lightningStyle() == RoomEffects.LightningStyle.STRIKE
                    && event.value == step.cue.actor) return true;
        }
        return false;
    }

    private void checkMotions(IntFunction<Char> actors, Level level) {
        // Checking FOV can synchronously finish the step and remove its slot.
        for (int i = motions.size() - 1; i >= 0; i--) {
            Motion step = motions.get(i);
            CharSprite sprite = step.sprite;
            Char actor = actors.apply(step.cue.actor);
            if (!linkedSprite(actor) || actor.sprite != sprite || !sprite.alive || !sprite.visible || concealed(actor)) {
                motions.remove(i);
                if (actor != null && actor.sprite == sprite && concealed(actor)) sprite.visible = false;
                // Detaching or hiding art doesn't necessarily stop its sibling tweener.
                if (level != null) sprite.place(sprite.ch == null ? step.cue.to : sprite.ch.pos);
            } else if (!((SpritePresentation) sprite).spdBridge$roomCheckMotion(fov(level))) {
                if (actor != Dungeon.hero && !areaVisible(step.cue, level)) sprite.visible = false;
                // place/kill can cancel a tween without dispatching its completion callback.
                motions.remove(step);
            }
        }
    }

    void replay(NativeMirror.Frame frame, NativePlay.SceneAccess scene, float rate) throws IOException {
        if (FrameTrace.sampling()) {
            FrameTrace.set(FrameTrace.Value.REPLAY_RATE_X1000, Math.round(rate * 1000f));
        }
        long start = FrameTrace.begin();
        try {
            replayCues(frame, scene, rate);
        } finally {
            FrameTrace.end(FrameTrace.Phase.EFFECT_REPLAY, start);
        }
    }

    private void replayCues(NativeMirror.Frame frame, NativePlay.SceneAccess scene, float rate) throws IOException {
        Level level = Dungeon.level;
        IntFunction<Char> actors = frame::actor;
        checkMotions(actors, level);
        if (!barrierFinished()) return;
        barrier = null;
        while (!events.isEmpty() && barrier == null) {
            Event event = events.getFirst();
            boolean motion = RoomEffects.motion(event.kind);
            Char actor = event.actor == 0 ? null : actors.apply(event.actor);
            if (!motions.isEmpty()) {
                boolean blocked;
                if (motion) {
                    blocked = moving(event.actor, actor == null ? null : actor.sprite) || movingTo(event.to);
                } else if (event.kind == Kind.EMO_ICON) {
                    // Mob.act updates its own notice icon before stepping. An idle mob's
                    // icon is independent of other actors' strides, not of its own stride.
                    blocked = moving(event.actor, actor == null ? null : actor.sprite);
                } else if (event.kind == Kind.LOG || event.kind == Kind.LINE || event.kind == Kind.SOUND
                        || event.kind == Kind.CHECK || independentGroundCue(event)
                        || (event.kind == Kind.HEALTH && actor != null && event.value >= actor.HP)) {
                    blocked = false;
                } else {
                    // Ordered combat/world cues wait for any actor or tile currently in motion,
                    // while remaining free to run alongside unrelated actors' strides.
                    blocked = blockedByMotion(event, actor);
                }
                if (blocked) {
                    launchParallelMotions(frame, scene, actors, level, rate);
                    return;
                }
            }
            events.removeFirst();
            if (event.kind == Kind.LOG) {
                GLog.i(RoomMessages.notice(event.text));
                continue;
            }
            if (event.kind == Kind.LINE) {
                GLog.newLine();
                continue;
            }
            if (event.kind == Kind.SOUND) {
                if (event.delay == 0) playSound(event);
                else if (sounds.size() < MAX_ACTIVE) sounds.add(new DelayedSound(event, Game.timeTotal + event.delay));
                continue;
            }
            if (motion) {
                startMotion(event, actor, frame, scene, level, rate);
                continue;
            }
            if (!areaVisible(event, level)) continue;
            if (actor != null && hidden(actor, level)) continue;
            CharSprite sprite = spriteAt(actor, event.from, level);
            if (RoomEffects.terminal(event.kind)) {
                if (sprite != null && !deadSprites.contains(sprite)) replayTerminal(event, actor, sprite);
                continue;
            }
            if (sprite == null && !RoomEffects.cellPlayback(event.kind) && event.kind != Kind.CHECK) continue;
            switch (event.kind) {
                case ATTACK: case OPERATE: case ZAP: {
                    float length = ((SpritePresentation) sprite).spdBridge$roomGesture(event.kind, event.to, rate);
                    if (length > 0 && event.kind != Kind.OPERATE && event.kind != Kind.ZAP) {
                        barrier = new Barrier(Game.timeTotal + length);
                    }
                    if (cardListener != null && (event.kind == Kind.ATTACK || event.kind == Kind.ZAP)
                            && actor instanceof Hero && actor != Dungeon.hero && event.actor > 0) {
                        cardListener.onAllyAttack(event.actor, event);
                    }
                    break;
                }
                case READ:
                    if (sprite instanceof RoomEffects.HeroPresentation) ((RoomEffects.HeroPresentation) sprite).spdBridge$roomRead();
                    break;
                case HEALTH:
                    if (actor != null) {
                        int prevHp = actor.HP;
                        int nextHp = Math.min(actor.HT, event.value);
                        actor.HP = nextHp;
                        if (cardListener != null && actor instanceof Hero && actor != Dungeon.hero
                                && event.actor > 0 && nextHp < prevHp) {
                            cardListener.onAllyDamage(event.actor, prevHp - nextHp);
                        }
                    }
                    break;
                case IDENTIFY:
                    if (active.size() < MAX_ACTIVE) {
                        Identification art = new Identification(sprite.center().offset(0, -16));
                        sprite.parent.add(art);
                        active.add(new Active(event, art, null, 2f));
                    }
                    break;
                case STATUS:
                    if (sprite != null) sprite.showStatusWithIcon(event.value, event.text, event.icon);
                    else {
                        PointF cell = DungeonTilemap.raisedTileCenterToWorld(event.from);
                        FloatingText.show(cell.x, cell.y, event.from, event.text, event.value, event.icon, true);
                    }
                    break;
                case FLASH:
                    sprite.flash();
                    break;
                case CHECK:
                    if (actor == Dungeon.hero) GameScene.checkedCell(event.to, event.from);
                    break;
                case PROJECTILE:
                    if (active.size() < MAX_ACTIVE) replayProjectile(event, sprite, rate);
                    if (cardListener != null && actor instanceof Hero && actor != Dungeon.hero && event.actor > 0) {
                        cardListener.onAllyAttack(event.actor, event);
                    }
                    break;
                case WAND_MISSILE: case WAND_BEAM:
                    if (active.size() < MAX_ACTIVE) replayWandCast(event, sprite, level, rate);
                    if (cardListener != null && actor instanceof Hero && actor != Dungeon.hero && event.actor > 0) {
                        cardListener.onAllyAttack(event.actor, event);
                    }
                    break;
                case LIGHTNING:
                    if (active.size() < MAX_ACTIVE) replayLightning(event, sprite, actors, level);
                    break;
                case SURPRISE: case WOUND: case SPELL_ICON: case EMO_ICON: case RIPPLE: case FLARE:
                case CAMERA_SHAKE: case SCENE_FLASH:
                    replayNative(event, sprite, actor);
                    break;
                case PARTICLES: case SPLASH:
                    if (active.size() < MAX_ACTIVE) replayParticles(event, sprite);
                    break;
                case PICKUP:
                    replayPickup(event, actor, actor == null ? null : spriteAt(actor, actor.pos, level), frame, scene);
                    break;
                case DROP:
                    replayDrop(event, frame, scene);
                    break;
                case ITEM_FALL:
                    if ((event.icon & RoomEffects.FALL_REMOVE_HEAP) != 0) {
                        stageHeap(event.to, null, false, false, false, frame, scene);
                    }
                    if (active.size() < MAX_ACTIVE) replayItemFall(event);
                    break;
                case TRAP:
                    if (active.size() < MAX_ACTIVE) replayTrap(event);
                    break;
                case TRAP_SHOT:
                    if (active.size() < MAX_ACTIVE) replayTrapShot(event, actors, level, rate);
                    break;
                default:
                    break;
            }
        }
    }

    private void startMotion(Event event, Char actor, NativeMirror.Frame frame, NativePlay.SceneAccess scene,
                             Level level, float rate) throws IOException {
        if (!(actor == Dungeon.hero && actor != null) && !areaVisible(event, level)) return;
        if (actor != null && concealed(actor)) return;
        actor = frame.beginMotion(event, scene);
        if (!linkedSprite(actor) || !actor.sprite.alive || concealed(actor)) return;
        CharSprite sprite = actor.sprite;
        int oldPos = actor.pos;
        actor.pos = event.to;
        NativePlay.updateProjectedCell(actor, oldPos);
        sprite.visible = true;
        idleAfter.remove(sprite);
        Motion step = new Motion(event, sprite);
        motions.add(step); // install first: teleporting sprites can finish inline
        ((SpritePresentation) sprite).spdBridge$roomMotion(event, rate, step);
        if (actor == Dungeon.hero) FrameTrace.add(FrameTrace.Value.LOCAL_MOTIONS, 1);
    }

    private void launchParallelMotions(NativeMirror.Frame frame, NativePlay.SceneAccess scene,
                                       IntFunction<Char> actors, Level level, float rate) throws IOException {
        List<Event> skipped = new ArrayList<>();
        for (Iterator<Event> it = events.iterator(); it.hasNext();) {
            Event candidate = it.next();
            if (orderedBoundary(candidate)) break;
            if (!RoomEffects.motion(candidate.kind)) {
                skipped.add(candidate);
                continue;
            }
            Char actor = candidate.actor == 0 ? null : actors.apply(candidate.actor);
            if (moving(candidate.actor, actor == null ? null : actor.sprite)
                    || movingTo(candidate.to)
                    || conflictsWithSkipped(candidate, skipped)) {
                skipped.add(candidate);
                continue;
            }
            it.remove();
            startMotion(candidate, actor, frame, scene, level, rate);
        }
    }

    static boolean orderedBoundary(Event event) {
        return !(RoomEffects.motion(event.kind) || event.kind == Kind.LOG || event.kind == Kind.LINE
                || event.kind == Kind.SOUND || event.kind == Kind.CHECK || event.kind == Kind.EMO_ICON
                || event.kind == Kind.HEALTH || event.kind == Kind.STATUS || event.kind == Kind.SPELL_ICON
                || independentGroundCue(event));
    }

    static boolean conflictsWithSkipped(Event motion, List<Event> skipped) {
        for (int i = 0; i < skipped.size(); i++) {
            Event prior = skipped.get(i);
            if (prior.kind == Kind.LOG || prior.kind == Kind.LINE || prior.kind == Kind.SOUND
                    || prior.kind == Kind.CHECK) continue;
            if (prior.actor != 0 && prior.actor == motion.actor) return true;
            if (prior.from == motion.from || prior.from == motion.to
                    || prior.to == motion.from || prior.to == motion.to) return true;
        }
        return false;
    }

    private static boolean independentGroundCue(Event event) {
        if (event.kind == Kind.RIPPLE) return true;
        if (event.kind != Kind.PARTICLES || event.actor != 0) return false;
        // An unowned cell burst can still be an impact. Only the vanilla foliage factories are independent.
        switch (event.particleOrigin()) {
            case CELL: case CELL_CENTER: case CELL_BOTTOM: case FLOOR:
                Emitter.Factory factory = event.particleFactory();
                return factory == LeafParticle.GENERAL || factory == LeafParticle.LEVEL_SPECIFIC;
            default:
                return false;
        }
    }

    private static void playSound(Event event) {
        RoomAudio.play(event.text, event.first, event.second, Float.intBitsToFloat(event.value));
    }

    private void replayNative(Event event, CharSprite sprite, Char actor) {
        if (event.actor != 0 && sprite == null && !(actor != null && deadSprites.contains(actor.sprite)
                && (event.kind == Kind.SURPRISE || event.kind == Kind.WOUND))) return;
        switch (event.kind) {
            case SURPRISE:
                if (sprite == null) Surprise.hit(event.from, event.first); else Surprise.hit(actor, event.first);
                break;
            case WOUND:
                if (sprite == null) Wound.hit(event.from, event.first); else Wound.hit(actor, event.first);
                break;
            case SPELL_ICON:
                SpellSprite.show(actor, event.icon, ((event.value >>> 16) & 255) / 255f,
                        ((event.value >>> 8) & 255) / 255f, (event.value & 255) / 255f);
                break;
            case EMO_ICON: RoomVisuals.Emotion.fromCode(event.value).replay(sprite); break;
            case RIPPLE: GameScene.ripple(event.from); break;
            case FLARE: {
                Flare flare = RoomVisuals.flare(event);
                if (sprite != null) flare.show(sprite, event.second);
                else {
                    Group parent = particleGroup(false);
                    if (parent != null) flare.show(parent, DungeonTilemap.tileCenterToWorld(event.from), event.second);
                }
                break;
            }
            case CAMERA_SHAKE: if (actor == Dungeon.hero) PixelScene.shake(event.first, event.second); break;
            case SCENE_FLASH: if (actor == Dungeon.hero) GameScene.flash(event.value, event.icon != 0); break;
            default: break;
        }
    }

    void update(IntFunction<Char> actors, boolean queuedFrame) {
        long start = FrameTrace.begin();
        try {
            updateActiveEffects(actors, queuedFrame);
        } finally {
            FrameTrace.end(FrameTrace.Phase.EFFECT_REPLAY, start);
        }
    }

    private void updateActiveEffects(IntFunction<Char> actors, boolean queuedFrame) {
        Level level = Dungeon.level;
        if (!queuedFrame && !motions.isEmpty()) checkMotions(actors, level);
        drops.removeIf(drop -> {
            if (drop.landed) {
                if (drop.frame == null) drop.remove(); // Otherwise keep the landed overlay until commit.
                return true;
            }
            if (drop.sprite.parent != null && drop.sprite.alive && Game.timeTotal < drop.deadline
                    && areaVisible(drop.event, level)) return false;
            drop.remove();
            return true;
        });
        sounds.removeIf(sound -> {
            if (Game.timeTotal < sound.at) return false;
            playSound(sound.event);
            return true;
        });
        idleAfter.entrySet().removeIf(entry -> {
            CharSprite sprite = entry.getKey();
            if (sprite.parent == null || !sprite.alive) return true;
            if (queuedFrame || Game.timeTotal < entry.getValue()) return false;
            ((SpritePresentation) sprite).spdBridge$roomIdle();
            return true;
        });
        for (Iterator<Active> it = active.iterator(); it.hasNext();) {
            Active visual = it.next();
            if (visual.terminal()) {
                CharSprite corpse = (CharSprite) visual.art;
                if (corpse.parent == null || !corpse.alive || !corpse.isVisible() || Game.timeTotal >= visual.deadline
                        || !areaVisible(visual.event, level) || corpse.ch != null && hidden(corpse.ch, level)) {
                    visual.remove();
                    it.remove();
                }
                continue;
            }
            if (visual.art.parent == null) {
                if (visual.event.kind == Kind.LIGHTNING || visual.event.kind == Kind.ITEM_FALL) visual.art.destroy();
                it.remove();
                continue;
            }
            Char source = visual.event.actor == 0 ? null : actors.apply(visual.event.actor);
            if (!visual.art.alive || Game.timeTotal >= visual.deadline || !areaVisible(visual.event, level)
                    || source != null && hidden(source, level) || hiddenTarget(visual.event, actors, level)) {
                visual.remove();
                it.remove();
            }
        }
    }

    private void replayTerminal(Event event, Char actor, CharSprite sprite) {
        actor.HP = 0;
        NativePlay.updateProjectedCell(actor, event.from);
        idleAfter.remove(sprite);
        if (actor == Dungeon.hero && event.kind == Kind.DEATH) {
            // Vanilla keeps the local hero sprite attached in its fallen pose; destroying it hides the hero after revival.
            sprite.place(event.from);
            sprite.die();
            return;
        }
        if (active.size() >= MAX_ACTIVE || deadSprites.size() >= MAX_ACTIVE) return;
        SpritePresentation presentation = (SpritePresentation) sprite;
        float lifetime = event.kind == Kind.MOB_FALL ? presentation.spdBridge$roomFall(event.from)
                : presentation.spdBridge$roomDeath(event.from);
        if (Float.isFinite(lifetime) && lifetime > 0) {
            deadSprites.add(sprite);
            // Give the sprite's strict frame-boundary completion one render tick before forcing cleanup.
            active.add(new Active(event, sprite, null, Math.min(lifetime + .25f, 16f)));
        } else presentation.spdBridge$roomClearDeath();
    }

    private void replayPickup(Event event, Char actor, CharSprite sprite, NativeMirror.Frame frame, NativePlay.SceneAccess scene) {
        if (!(actor instanceof Hero)) return;
        if ((event.icon & RoomEffects.PICKUP_HEAP) == 0) {
            if (actor == Dungeon.hero) {
                Item art = new RoomItemArt(event);
                if ((event.icon & RoomEffects.PICKUP_JOURNAL) != 0) GameScene.pickUpJournal(art, event.from);
                else GameScene.pickUp(art, event.from);
            }
            return;
        }
        if (actor == Dungeon.hero || sprite != null) {
            RoomItemArt reveal = event.reveal == null ? null : new RoomItemArt(event.reveal);
            stageHeap(event.from, reveal, (event.icon & RoomEffects.PICKUP_HIDDEN) != 0, false, false, frame, scene);
        }
        if (actor != Dungeon.hero && sprite != null && active.size() < MAX_ACTIVE) {
            // Teammates get world art, never a flight into this viewport's bag or journal.
            LiftedItem art = new LiftedItem(new RoomItemArt(event), sprite.center(), event.from);
            GameScene.effect(art);
            if (art.parent != null) active.add(new Active(event, art, null, .35f));
            else art.destroy();
        }
        if (cardListener != null && actor != Dungeon.hero && event.actor > 0) {
            cardListener.onAllyPickup(event.actor, event);
        }
    }

    private Heap stageHeap(int cell, RoomItemArt art, boolean hidden, boolean stacked, boolean gold,
                           NativeMirror.Frame frame, NativePlay.SceneAccess scene) {
        for (Drop drop : drops) if (drop.event.to == cell) drop.hide();
        itemFrame = frame;
        return frame.cueHeap(cell, art, hidden, stacked, gold, scene);
    }

    private void replayDrop(Event event, NativeMirror.Frame frame, NativePlay.SceneAccess scene) {
        Heap heap = stageHeap(event.to, new RoomItemArt(event), (event.icon & RoomEffects.DROP_HIDDEN) != 0,
                (event.icon & RoomEffects.DROP_STACKED) != 0, (event.icon & RoomEffects.DROP_GOLD) != 0, frame, scene);
        if (heap.sprite == null || heap.sprite.parent == null || drops.size() >= MAX_ACTIVE) return;
        Drop drop = new Drop(event, heap.sprite, frame);
        drops.add(drop);
        ((RoomItemArt.SpritePresentation) heap.sprite).spdBridge$roomDrop(event.from, () -> drop.landed = true);
    }

    void beforeHeapCommit() {
        for (Drop drop : drops) drop.release();
    }

    void afterHeapCommit() {
        for (Drop drop : drops) drop.attachConfirmed();
    }

    private void replayItemFall(Event event) {
        Heap art = new Heap();
        art.pos = event.to;
        art.seen = true;
        art.items.add(new RoomItemArt(event));
        GameScene.discard(art);
        if (art.sprite != null && art.sprite.parent != null) {
            art.sprite.drop();
            active.add(new Active(event, art.sprite, null, 1.2f));
        }
    }

    private void replayProjectile(Event event, CharSprite source, float rate) {
        PointF start = source == null ? DungeonTilemap.raisedTileCenterToWorld(event.from) : source.center();
        Char target = com.shatteredpixel.shatteredpixeldungeon.actors.Actor.findChar(event.to);
        PointF end = target != null && target.sprite != null ? target.sprite.center() : DungeonTilemap.raisedTileCenterToWorld(event.to);
        replayProjectile(event, start, end, rate);
    }

    private void replayProjectile(Event event, PointF start, PointF end, float rate) {
        if (PointF.distance(start, end) <= .01f) return;
        MissileSprite projectile = new MissileSprite();
        GameScene.effect(projectile);
        if (projectile.parent == null) {
            projectile.destroy();
            return;
        }

        // MissileSprite adds its tweener to its parent. Own both so FOV or expiry can cancel the whole flight.
        FlightGroup flight = new FlightGroup();
        projectile.parent.add(flight);
        flight.add(projectile);
        Item art;
        if (event.kind == Kind.TRAP_SHOT) {
            art = event.trapShot() == RoomEffects.TrapShot.DART ? new Dart() : new PoisonDart();
        } else art = RoomProjectile.art(event);
        Barrier flightEnd = new Barrier(Game.timeTotal + 1.25f);
        barrier = flightEnd;
        projectile.reset(start, end, art, () -> flightEnd.done = true);
        if (event.kind == Kind.PROJECTILE && event.itemId().isEmpty() && event.second > 0) {
            projectile.view(event.value, new com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite.Glowing((int) event.first, event.second));
        }
        for (Gizmo member : flight.children()) {
            if (member instanceof com.watabou.noosa.tweeners.PosTweener) {
                com.watabou.noosa.tweeners.PosTweener tween = (com.watabou.noosa.tweeners.PosTweener) member;
                tween.interval *= RoomProjectile.durationScale(event, art, Dungeon.hero) / rate;
                if (event.kind == Kind.TRAP_SHOT && event.from == event.to) {
                    tween.interval = Math.max(tween.interval, 0.12f / rate);
                }
                flightEnd.deadline = Game.timeTotal + tween.interval + .1f;
            }
        }
        active.add(new Active(event, projectile, flight, flightEnd.deadline - Game.timeTotal + .25f));
    }

    private void replayWandCast(Event event, CharSprite sprite, Level level, float rate) {
        PointF start = sprite == null ? DungeonTilemap.raisedTileCenterToWorld(event.from) : sprite.destinationCenter();
        PointF end = DungeonTilemap.raisedTileCenterToWorld(event.to);
        if (event.kind == Kind.WAND_MISSILE) {
            // A caster can disappear after the impact. The captured cells are enough to render its bolt.
            Group parent = particleGroup(false);
            if (parent == null) return;
            MagicMissile missile = new MagicMissile();
            parent.add(missile);
            Barrier flight = new Barrier(Game.timeTotal + 1.5f);
            barrier = flight;
            missile.reset(event.value, start, end, () -> flight.done = true);
            int distance = level.distance(event.from, event.to);
            if (event.value == MagicMissile.WARD && distance > 10) missile.setSpeed(distance * 20f * rate);
            else if (rate > 1) missile.setSpeed(200f * rate); // MagicMissile's native default
            active.add(new Active(event, missile, null, 16f));
        } else {
            // Do not call SentrySprite.zap(): that would run onZapComplete on the projection.
            if (event.beamStyle() == RoomEffects.BeamStyle.DEATH && sprite instanceof SentrySprite.Red) {
                sprite.flash();
                sprite.emitter().burst(MagicMissile.WardParticle.UP, 2);
                start = sprite.center();
                CharSprite target = spriteAt(com.shatteredpixel.shatteredpixeldungeon.actors.Actor.findChar(event.to),
                        event.to, level);
                if (target != null) end = target.center();
            }
            Beam beam;
            switch (event.beamStyle()) {
                case DEATH: beam = new Beam.DeathRay(start, end); break;
                case LIGHT: beam = new Beam.LightRay(start, end); break;
                case HEALTH: beam = new Beam.HealthRay(start, end); break;
                default: throw new AssertionError(event.beamStyle());
            }
            GameScene.effect(beam);
            if (beam.parent != null) active.add(new Active(event, beam, null, 2f));
        }
    }

    private void replayLightning(Event event, CharSprite sprite, IntFunction<Char> actors, Level level) {
        Group parent = sprite == null ? particleGroup(false) : sprite.parent;
        if (parent == null) return;
        PointF start;
        PointF end = DungeonTilemap.tileCenterToWorld(event.to);
        switch (event.lightningStyle()) {
            case CROSS:
                start = DungeonTilemap.tileCenterToWorld(event.from);
                break;
            case STRIKE:
                Char target = actors.apply(event.value);
                if (target != null && hidden(target, level)) return;
                CharSprite targetSprite = spriteAt(target, event.to, level);
                end = targetSprite == null ? DungeonTilemap.raisedTileCenterToWorld(event.to)
                        : targetSprite.destinationCenter();
                // fall through to the same sprite-origin bolt as the boss's aimed attack
            case BOLT:
                start = sprite == null ? DungeonTilemap.raisedTileCenterToWorld(event.from) : sprite.destinationCenter();
                break;
            default: throw new AssertionError(event.lightningStyle());
        }
        Lightning arc = new Lightning(start, end, null);
        parent.addToFront(arc);
        active.add(new Active(event, arc, null, 0.4f));
    }

    private boolean hiddenTarget(Event event, IntFunction<Char> actors, Level level) {
        if (event.kind != Kind.TRAP_SHOT
                && (event.kind != Kind.LIGHTNING || event.lightningStyle() != RoomEffects.LightningStyle.STRIKE)) return false;
        Char target = actors.apply(event.value);
        return target != null && hidden(target, level);
    }

    void syncVaultLocks(int[] locks) {
        int style = locks.length == 0 ? -1 : locks[0];
        for (Iterator<Map.Entry<Integer, Emitter>> it = vaultLocks.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Integer, Emitter> entry = it.next();
            Emitter emitter = entry.getValue();
            if (emitter.parent != null && style == vaultLockStyle
                    && (locks.length >= 2 && entry.getKey() == locks[1] || locks.length == 3 && entry.getKey() == locks[2])) {
                continue;
            }
            if (emitter.parent != null) {
                emitter.killAndErase();
                emitter.destroy();
            }
            it.remove();
        }
        vaultLockStyle = style;
        if (style < 0) return;
        Emitter.Factory factory = style == 2 ? SparkParticle.STATIC : style == 1
                ? MagicMissile.MagicParticle.FACTORY : FlameParticle.FACTORY;
        for (int i = 1; i < locks.length; i++) {
            int cell = locks[i];
            if (vaultLocks.containsKey(cell)) continue;
            Group parent = particleGroup(false);
            if (parent == null) return;
            Emitter emitter = new RoomEmitter();
            parent.add(emitter);
            PointF p = DungeonTilemap.tileToWorld(cell);
            float size = DungeonTilemap.SIZE;
            emitter.pos(p.x, p.y, size, size);
            emitter.pour(factory, 0.1f);
            vaultLocks.put(cell, emitter);
        }
    }

    private void replayTrap(Event event) {
        if (event.value == 1) {
            GameScene.flash(0x80FFFFFF);
        }
    }

    private void replayTrapShot(Event event, IntFunction<Char> actors, Level level, float rate) {
        Char target = actors.apply(event.value);
        if (target != null && hidden(target, level)) return;
        CharSprite sprite = spriteAt(target, event.to, level);
        PointF start = DungeonTilemap.tileCenterToWorld(event.from);
        PointF end = sprite == null ? DungeonTilemap.raisedTileCenterToWorld(event.to) : sprite.destinationCenter();
        switch (event.trapShot()) {
            case DART: case POISON_DART:
                PointF dartStart = event.from == event.to
                        ? new PointF(end.x, end.y + DungeonTilemap.SIZE * 0.65f)
                        : DungeonTilemap.raisedTileCenterToWorld(event.from);
                replayProjectile(event, dartStart, end, rate);
                break;
            case GRIM:
                if (PointF.distance(start, end) == 0) return;
                Group parent = particleGroup(false);
                if (parent == null) return;
                MagicMissile missile = new MagicMissile();
                parent.add(missile);
                Barrier flight = new Barrier(Game.timeTotal + 1.5f);
                barrier = flight;
                missile.reset(MagicMissile.SHADOW, start, end, () -> flight.done = true);
                if (rate > 1) missile.setSpeed(200f * rate);
                active.add(new Active(event, missile, null, 2f));
                break;
            case DISINTEGRATION:
                Beam beam = new Beam.DeathRay(start, end);
                GameScene.effect(beam);
                if (beam.parent != null) active.add(new Active(event, beam, null, 2f));
                break;
        }
    }

    private void replayParticles(Event event, CharSprite sprite) {
        Group parent = particleGroup(event.kind == Kind.PARTICLES && event.particleOrigin() == RoomEffects.ParticleOrigin.FLOOR);
        if (parent == null) return;
        Emitter emitter = new RoomEmitter();
        parent.add(emitter);
        PointF origin = DungeonTilemap.tileToWorld(event.from);
        float tile = DungeonTilemap.SIZE;
        PointF center = sprite == null ? DungeonTilemap.raisedTileCenterToWorld(event.from) : sprite.destinationCenter();
        if (event.kind == Kind.SPLASH) {
            emitter.pos(center);
            // The vanilla splash particle, without putting wire-supplied colors in Splash's global factory cache.
            emitter.burst(new Emitter.Factory() {
                @Override public void emit(Emitter owner, int index, float x, float y) {
                    PixelParticle p = (PixelParticle) owner.recycle(PixelParticle.Shrinking.class);
                    p.reset(x, y, event.value, 4, Random.Float(0.5f, 1f));
                    p.speed.polar(Random.Float(-PointF.PI, 0), Random.Float(40, 80));
                    p.acc.set(0, 100);
                }
            }, event.icon);
        } else {
            switch (event.particleOrigin()) {
                case FLOOR:
                case CELL: emitter.pos(origin.x, origin.y, tile, tile); break;
                case CELL_CENTER: emitter.pos(origin.x + tile / 2, origin.y + tile / 2); break;
                case CELL_BOTTOM: emitter.pos(origin.x, origin.y + tile, tile, 0); break;
                case SPRITE: {
                    float width = sprite == null ? tile : sprite.width();
                    float height = sprite == null ? tile : sprite.height();
                    emitter.pos(center.x - width / 2, center.y - height / 2, width, height);
                    break;
                }
                case SPRITE_CENTER: emitter.pos(center); break;
                case SPRITE_BOTTOM: {
                    float width = sprite == null ? tile : sprite.width();
                    float height = sprite == null ? tile : sprite.height();
                    emitter.pos(center.x - width / 2, center.y + height / 2, width, 0);
                    break;
                }
            }
            emitter.startDelayed(event.particleFactory(), event.first, event.particleCount(), event.second);
        }
        active.add(new Active(event, emitter, null, 12f));
    }

    private static Group particleGroup(boolean floor) {
        Emitter pool = floor ? GameScene.floorEmitter() : GameScene.emitter();
        if (pool == null) return null;
        pool.kill();
        return pool.parent;
    }

    private CharSprite spriteAt(Char actor, int cell, Level level) {
        return linkedSprite(actor) && actor.pos == cell && !hidden(actor, level) && actor.sprite.isVisible()
                ? actor.sprite : null;
    }

    private static boolean linkedSprite(Char actor) {
        return actor != null && actor.sprite != null && actor.sprite.ch == actor && actor.sprite.parent != null;
    }

    private static boolean concealed(Char actor) {
        return actor != Dungeon.hero && (actor.invisible > 0 || RoomVisuals.hiddenMimic(actor));
    }

    private boolean[] fov(Level level) {
        return playbackFov != null ? playbackFov : level == null ? null : level.heroFOV;
    }

    private boolean hidden(Char actor, Level level) {
        if (actor == Dungeon.hero) return false;
        boolean[] fov = fov(level);
        return fov == null || actor.pos < 0 || actor.pos >= fov.length || !fov[actor.pos] || concealed(actor);
    }

    private boolean areaVisible(Event event, Level level) {
        return level != null && RoomEffects.areaVisible(event.kind, fov(level), level, event.from, event.to);
    }

    private static final class Drop {
        final Event event;
        final ItemSprite sprite;
        final float deadline = Game.timeTotal + .75f;
        NativeMirror.Frame frame;
        ItemSprite confirmed;
        boolean landed, superseded;

        Drop(Event event, ItemSprite sprite, NativeMirror.Frame frame) {
            this.event = event;
            this.sprite = sprite;
            this.frame = frame;
        }

        void hide() {
            release();
            superseded = true;
            // Keep the native landing effects, but this sprite no longer represents the heap top.
            suppress(sprite, true);
        }

        void release() {
            if (frame != null) {
                frame.takeCueHeap(event.to, sprite);
                frame = null;
            }
            if (confirmed != null) {
                suppress(confirmed, false);
                confirmed = null;
            }
        }

        void attachConfirmed() {
            if (landed || superseded || Dungeon.level == null) return;
            Heap heap = Dungeon.level.heaps.get(event.to);
            ItemSprite target = heap == null ? null : heap.sprite;
            if (target != null && target.parent != null && heap.hidden == sprite.heap.hidden
                    && ((RoomItemArt.SpritePresentation) sprite).spdBridge$roomMatchesArt(target)) {
                confirmed = target;
                suppress(confirmed, true);
            } else {
                // A later, uncued mutation may have changed the top; keep only the native landing effects.
                hide();
            }
        }

        void remove() {
            release();
            sprite.killAndErase();
            sprite.destroy();
        }

        private static void suppress(ItemSprite sprite, boolean value) {
            ((RoomItemArt.SpritePresentation) sprite).spdBridge$roomSuppressHeap(value);
        }
    }

    private static final class LiftedItem extends ItemSprite {
        private static final float DURATION = .28f;
        private final PointF destination;
        private final float startX, startY;
        private float elapsed;

        LiftedItem(Item art, PointF destination, int cell) {
            super(art);
            place(cell);
            originToCenter();
            startX = x;
            startY = y;
            this.destination = destination.offset(-width() / 2, -height() / 2);
        }

        @Override public synchronized void update() {
            super.update();
            float p = Math.min(1f, (elapsed += Game.elapsed) / DURATION);
            x = startX + (destination.x - startX) * p;
            y = startY + (destination.y - startY) * p - 24f * p * (1f - p);
            scale.set(1f - p);
            if (p >= 1f) kill();
        }
    }

    // Separate from the vanilla pool; a dead room-owned emitter must not be recycled before we remove it.
    private static final class RoomEmitter extends Emitter { }

    private static final class FlightGroup extends Group {
        List<Gizmo> children() { return members; }
    }

    private final class Motion implements Callback {
        final Event cue;
        final CharSprite sprite;

        Motion(Event cue, CharSprite sprite) { this.cue = cue; this.sprite = sprite; }

        @Override public void call() {
            if (motions.remove(this)) idleAfter.put(sprite, Game.timeTotal + .085f);
        }
    }

    private static final class Barrier {
        float deadline;
        boolean done;
        Barrier(float deadline) { this.deadline = deadline; }
    }

    private static final class DelayedSound {
        final Event event;
        final float at;
        DelayedSound(Event event, float at) { this.event = event; this.at = at; }
    }

    private static final class Active {
        final Event event;
        final Gizmo art;
        final Group flight;
        final float deadline;

        Active(Event event, Gizmo art, Group flight, float lifetime) {
            this.event = event;
            this.art = art;
            this.flight = flight;
            this.deadline = Game.timeTotal + lifetime;
        }

        boolean terminal() { return RoomEffects.terminal(event.kind); }

        void remove() {
            if (terminal()) ((SpritePresentation) art).spdBridge$roomClearDeath();
            art.killAndErase();
            art.destroy();
            if (flight != null) {
                flight.killAndErase();
                flight.destroy();
            }
        }
    }
}
