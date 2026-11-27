package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.watabou.utils.SparseArray;
import java.util.HashSet;
import java.util.function.Predicate;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.GameEvents;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomAudio;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Actor.class, remap = false)
abstract class ActorMixin implements Authority.ActorAccess, NativePlay.MotionTime {
    @Shadow protected abstract boolean act();
    @Shadow protected int actPriority;
    @Shadow private float time;
    @Shadow private static float now;
    @Shadow private static Actor current;
    @Shadow private static HashSet<Actor> all;
    @Shadow private static HashSet<Char> chars;
    @Shadow private static SparseArray<Actor> ids;
    @Shadow private static int nextID;
    @Shadow private int id;

    @Override public void roomTime(float value) { time = value; }
    @Override public int authorityPriority() { return actPriority; }
    @Override public float authorityTime() { return time; }
    @Override public void authorityShiftTime(float delta) {
        if (time == Float.MAX_VALUE || !Float.isFinite(time)) return;
        time += delta;
        float nearest = Math.round(time);
        if (Math.abs(time - nearest) < 1e-4f) time = nearest;
    }
    @Override public void authoritySetNow(float value) { now = value; }
    @Override public int authorityNextId() { return nextID; }
    @Override public Actor authorityNextNonHero(float horizon) {
        return authorityNextMatching(horizon, candidate -> !(candidate instanceof Hero));
    }
    @Override public Actor authorityNextMatching(float horizon, Predicate<Actor> filter) {
        Actor selected = null;
        float earliest = horizon;
        int priority = Integer.MIN_VALUE;
        for (Actor candidate : all) {
            if (!filter.test(candidate)) continue;
            Authority.ActorAccess entry = (Authority.ActorAccess) candidate;
            float time = entry.authorityTime();
            if (time == Float.MAX_VALUE || !(time < horizon)) continue;
            int nextPriority = entry.authorityPriority();
            if (time < earliest || time == earliest && (selected == null || nextPriority > priority
                    || nextPriority == priority && candidate.id() < selected.id())) {
                earliest = time;
                priority = nextPriority;
                selected = candidate;
            }
        }
        return selected;
    }
    @Override public void authorityShiftMatching(float delta, Predicate<Actor> filter) {
        if (delta == 0f) return;
        for (Actor candidate : all) {
            if (filter.test(candidate)) ((Authority.ActorAccess) candidate).authorityShiftTime(delta);
        }
    }
    @Override public void authoritySwapActors(Authority.ActorState state) {
        if (current != null) throw new IllegalStateException("Cannot switch floors during an actor turn");
        HashSet<Actor> previousAll = all;
        HashSet<Char> previousChars = chars;
        SparseArray<Actor> previousIds = ids;
        int previousNextId = nextID;
        float previousNow = now;
        all = state.all;
        chars = state.chars;
        ids = state.ids;
        nextID = state.nextId;
        now = state.now;
        state.all = previousAll;
        state.chars = previousChars;
        state.ids = previousIds;
        state.nextId = previousNextId;
        state.now = previousNow;
    }

    // Unlike Actor.remove(), transferring a hero must not call its death/removal hooks.
    @Override public void authorityUnregister() {
        Actor actor = (Actor) (Object) this;
        if (all.remove(actor)) {
            chars.remove(actor);
            if (id > 0) ids.remove(id);
        }
    }

    @Override public void authorityBegin() {
        now = time;
        current = (Actor) (Object) this;
        RoomAudio.beginTurn(current);
    }

    @Override public void authorityEnd() {
        RoomAudio.endTurn();
        current = null;
    }
    @Override public boolean authorityAct() {
        GameEvents.turn((Actor) (Object) this);
        boolean advanced = false;
        boolean completed = false;
        try {
            advanced = act();
            completed = true;
        } finally {
            Authority.finishActorLaunches(completed);
        }
        return advanced;
    }

    @Redirect(method = "process()V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Actor;act()Z"))
    private static boolean spdBridge$actorTurn(Actor actor) {
        GameEvents.turn(actor);
        return ((ActorMixin) (Object) actor).act();
    }

    @Redirect(method = "process()V", at = @At(value = "INVOKE", target = "Ljava/lang/Object;wait()V", ordinal = 1))
    private static void spdBridge$waitForNextTurn(Object monitor) throws InterruptedException {
        // Vanilla can consume the shutdown interrupt immediately before reaching this wait.
        if (Actor.keepActorThreadAlive) monitor.wait();
    }
}
