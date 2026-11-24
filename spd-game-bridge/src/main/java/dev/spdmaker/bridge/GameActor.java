package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Barrier;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Bleeding;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Corrosion;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.FlavourBuff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Poison;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTeleportation;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfBlastWave;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.BuffHandle;
import dev.spdmaker.api.world.BuffOptions;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

class GameActor implements ActorHandle {
    final GameWorld world;
    private final Char actor;

    GameActor(GameWorld world, Char actor) {
        this.world = world;
        this.actor = actor;
    }

    Char actor() { world.check(); return actor; }

    /** Some native operations consult Dungeon.hero and must act in that hero's authority route. */
    private Char routedActor() {
        Char ch = actor();
        if (ch instanceof Hero && ch != world.hero) {
            throw new IllegalStateException("This operation requires the contextual hero");
        }
        return ch;
    }

    private Char requireActor(ActorHandle handle) {
        if (!(handle instanceof GameActor)) throw new IllegalArgumentException("Expected an authoritative actor handle");
        GameActor view = (GameActor) handle;
        Char other = view.actor();
        if (view.world.level != world.level || (other != world.hero && Actor.findById(other.id()) != other)) {
            throw new IllegalArgumentException("Actor is not on the current floor");
        }
        return other;
    }

    @Override public int id() { return actor().id(); }
    @Override public String contentId() { return GameWorld.id(actor()); }
    @Override public boolean isHero() { return actor() instanceof Hero; }
    @Override public boolean isAlive() { return actor().isAlive(); }
    @Override public Alignment alignment() { return Alignment.valueOf(actor().alignment.name()); }
    @Override public void setAlignment(Alignment alignment) { actor().alignment = Char.Alignment.valueOf(alignment.name()); }
    @Override public int cell() { return actor().pos; }
    @Override public int hp() { return actor().HP; }
    @Override public int maxHp() { return actor().HT; }
    @Override public int shield() { return actor().shielding(); }
    @Override public void setHp(int hp) {
        Char ch = actor();
        GameWorld.nonnegative(hp, "HP");
        if (!ch.isAlive()) return;
        if (hp == 0) die(null);
        else ch.HP = Math.min(ch.HT, hp);
    }
    @Override public void setMaxHp(int hp) {
        Char ch = actor();
        if (hp < 1) throw new IllegalArgumentException("Maximum HP must be positive");
        ch.HT = hp;
        ch.HP = Math.min(ch.HP, hp);
    }
    @Override public void heal(int amount) {
        Char ch = actor();
        if (GameWorld.nonnegative(amount, "Healing") > 0 && ch.isAlive()) {
            int healed = GameEvents.heal(ch, (int) Math.min(amount, (long) ch.HT - ch.HP));
            ch.HP = (int) Math.min(ch.HT, (long) ch.HP + healed);
        }
    }
    @Override public void damage(int amount, ActorHandle source, String damageType) {
        world.floor();
        Char ch = routedActor();
        if (GameWorld.nonnegative(amount, "Damage") == 0 || !ch.isAlive()) return;
        Object cause = source == null ? new Object() : requireActor(source);
        if (damageType != null) {
            String id = world.resolve(damageType);
            Class<?> type = VanillaIds.type(id, Buff.class);
            if (type == null) type = VanillaIds.type(id, Item.class);
            if (type == null) throw new IllegalArgumentException("Unknown damage type: " + damageType);
            cause = Reflection.newInstance(type);
            if (cause == null) throw new IllegalArgumentException("Damage type cannot be instantiated: " + damageType);
        }
        ch.damage(amount, cause);
    }
    @Override public void addShield(int amount) {
        Char ch = actor();
        if (GameWorld.nonnegative(amount, "Shield") == 0 || !ch.isAlive()) return;
        Barrier barrier = Buff.affect(ch, Barrier.class);
        if (barrier != null && barrier.target == ch)
            barrier.setShield((int) Math.min(Integer.MAX_VALUE, (long) barrier.shielding() + amount));
    }

    private boolean canEnter(Char ch, int cell) {
        Level level = world.level;
        return ch.isAlive() && !Char.hasProp(ch, Char.Property.IMMOVABLE)
                && level.insideMap(cell) && Actor.findChar(cell) == null
                && !level.solid[cell] && (level.passable[cell] || (ch.flying && level.avoid[cell]))
                && (!Char.hasProp(ch, Char.Property.LARGE) || level.openSpace[cell]);
    }
    @Override public boolean moveTo(int cell) {
        world.validateCell(cell);
        Char ch = routedActor();
        int from = ch.pos;
        if (ch.rooted || !world.level.adjacent(from, cell) || !canEnter(ch, cell)) return false;
        ch.move(cell);
        if (ch.pos == cell && ch.isAlive() && ch.sprite != null) ch.sprite.move(from, cell);
        world.observe();
        return ch.pos != from;
    }
    @Override public boolean teleport(int cell) {
        world.validateCell(cell);
        Char ch = routedActor();
        if (!canEnter(ch, cell)) return false;
        if (world.graphical() || Authority.active()) {
            ScrollOfTeleportation.appear(ch, cell);
        } else {
            ch.move(cell, false);
            if (ch.sprite != null) ch.sprite.place(ch.pos);
        }
        world.observe();
        return ch.pos == cell;
    }
    @Override public boolean knockback(int fromCell, int distance) {
        world.validateCell(fromCell);
        Char ch = routedActor();
        if (GameWorld.nonnegative(distance, "Knockback") == 0 || !ch.isAlive() || fromCell == ch.pos
                || ch.rooted || Char.hasProp(ch, Char.Property.IMMOVABLE)) return false;
        Ballistica incoming = new Ballistica(fromCell, ch.pos, Ballistica.WONT_STOP);
        int index = incoming.path.indexOf(ch.pos);
        if (index == -1 || index + 1 >= incoming.path.size()) return false;
        Ballistica outgoing = new Ballistica(ch.pos, incoming.path.get(index + 1), Ballistica.MAGIC_BOLT);
        if (outgoing.dist == 0 || Actor.findChar(outgoing.path.get(1)) != null) return false;
        WandOfBlastWave.throwChar(ch, outgoing, Math.min(world.level.length(), distance), true, true, new Object());
        return true;
    }
    @Override public void spend(float time) {
        Char ch = routedActor();
        GameWorld.nonnegative(time, "Time");
        try { Clock.SPEND.invoke(ch, time); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new IllegalStateException(cause);
        }
    }

    private static final class Clock {
        static final Method SPEND;
        static {
            try {
                SPEND = Char.class.getDeclaredMethod("spend", float.class);
                SPEND.setAccessible(true);
            } catch (NoSuchMethodException e) { throw new IllegalStateException("Missing native character clock", e); }
        }
    }
    @Override public void die(ActorHandle source) {
        Char ch = routedActor();
        if (!ch.isAlive()) return;
        Object cause = source == null ? new Object() : requireActor(source);
        ch.HP = 0;
        ch.die(cause);
    }

    @Override public BuffHandle applyBuff(String buffId, BuffOptions options) {
        Char ch = actor();
        if (!ch.isAlive()) return null;
        Objects.requireNonNull(options, "options");
        String id = world.resolve(buffId);
        Class<? extends Buff> type = VanillaIds.type(id, Buff.class);
        if (type == null) {
            RegisteredBuff buff = RegisteredBuff.apply(ch, id, options);
            return buff == null ? null : world.viewBuff(buff);
        }
        if (options.stacks != null || options.state != null) return null;
        if (FlavourBuff.class.isAssignableFrom(type)) {
            if (options.power != null) return null;
            float duration = options.duration == null ? 1f : options.duration;
            return attached(ch, Buff.prolong(ch, type.asSubclass(FlavourBuff.class), duration));
        }
        float duration = options.duration == null ? 5f : options.duration;
        float power = options.power == null ? 1f : options.power;
        if (type == Burning.class) {
            Burning buff = Buff.affect(ch, Burning.class);
            if (buff != null) buff.reignite(ch, duration);
            return attached(ch, buff);
        }
        if (type == Poison.class) {
            Poison buff = Buff.affect(ch, Poison.class);
            if (buff != null) buff.set(duration);
            return attached(ch, buff);
        }
        if (type == Bleeding.class) {
            if (options.duration != null) return null;
            Bleeding buff = Buff.affect(ch, Bleeding.class);
            if (buff != null) buff.set(power);
            return attached(ch, buff);
        }
        if (type == Corrosion.class) {
            Corrosion buff = Buff.affect(ch, Corrosion.class);
            if (buff != null) buff.set(duration, Math.max(1, Math.round(power)));
            return attached(ch, buff);
        }
        if (type == Barrier.class) {
            if (options.duration != null) return null;
            Barrier buff = Buff.affect(ch, Barrier.class);
            if (buff != null) buff.setShield(Math.max(1, Math.round(power)));
            return attached(ch, buff);
        }
        return options.duration == null && options.power == null ? attached(ch, Buff.affect(ch, type)) : null;
    }

    private BuffHandle attached(Char ch, Buff buff) {
        return buff != null && buff.target == ch && ch.buffs().contains(buff) ? world.viewBuff(buff) : null;
    }
    @Override public boolean hasBuff(String buffId) { return buff(buffId) != null; }
    @Override public BuffHandle buff(String buffId) {
        String id = world.resolve(buffId);
        for (Buff buff : actor().buffs()) if (id.equals(GameWorld.id(buff))) return world.viewBuff(buff);
        return null;
    }
    @Override public boolean removeBuff(String buffId) {
        BuffHandle buff = buff(buffId);
        if (buff == null) return false;
        buff.detach();
        return true;
    }
    @Override public List<BuffHandle> buffs() {
        List<BuffHandle> handles = new ArrayList<>();
        for (Buff buff : actor().buffs()) handles.add(world.viewBuff(buff));
        return List.copyOf(handles);
    }
    @Override public boolean canSee(int cell) {
        world.validateCell(cell);
        Char ch = actor();
        if (ch == world.hero) return world.inFov(cell);
        boolean[] visible = new boolean[world.level.length()];
        world.level.updateFieldOfView(ch, visible);
        return visible[cell];
    }
    @Override public boolean canSee(ActorHandle target) {
        Char other = requireActor(target);
        return other.invisible == 0 && canSee(other.pos);
    }
    @Override public ModState state() { return world.state(actor()); }
}
