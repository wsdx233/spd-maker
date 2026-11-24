package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.RatSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.BossHealthBar;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Visual;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import dev.spdmaker.api.MobSpec;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.SpriteSpec;
import dev.spdmaker.api.world.ActionContext;

import java.util.List;
import java.util.Set;

/** Shared enemy proxy. Unavailable definitions leave a non-attacking monster in place. */
public final class RegisteredMob extends Mob implements ContentBundles.Content {
    private static final String SPAWNED = "spd_mob_spawned", PHASE = "spd_mob_phase", LOCK = "spd_mob_lock";
    private String id;
    private MobSpec spec;
    private String roomName, roomDescription;
    private SpriteSpec roomSprite;
    private Bundle unbound;
    private boolean spawned, ownsLock, dying, resolvingZap, bossEngaged;
    private int phase, damageDepth;
    private boolean deathPending;
    private final ContentScriptState script = new ContentScriptState();

    public RegisteredMob() {
        spriteClass = RatSprite.class;
        HT = HP = 1;
        EXP = 0;
    }

    public RegisteredMob(MobSpec spec) {
        this();
        id = spec.id;
        bind(spec);
        HT = HP = spec.health;
    }

    private void bind(MobSpec spec) {
        this.spec = spec;
        properties.clear();
        immunities.clear();
        resistances.clear();
        defenseSkill = spec == null ? 0 : spec.defense;
        EXP = spec == null ? 0 : spec.exp;
        if (spec == null) return;
        maxLvl = spec.maxLevel;
        baseSpeed = spec.speed;
        viewDistance = spec.viewDistance;
        flying = spec.flying;
        for (MobSpec.Property tag : spec.properties) properties.add(Property.valueOf(tag.name()));
        bindEffects(spec.immunities, immunities);
        bindEffects(spec.resistances, resistances);
    }

    private void bindEffects(List<String> ids, Set<Class> effects) {
        for (String effect : ids) {
            Class<?> type = VanillaIds.type(qualified(effect), Object.class);
            if (type != null) effects.add(type);
        }
    }

    private String namespace() { return id.substring(0, id.indexOf(':')); }
    private String qualified(String entry) { return entry.indexOf(':') >= 0 ? entry : namespace() + ':' + entry; }

    public boolean immuneTo(String effectId) { return spec != null && containsEffect(spec.immunities, effectId); }
    public float resistanceTo(String effectId) { return spec != null && containsEffect(spec.resistances, effectId) ? 0.5f : 1f; }
    private boolean containsEffect(List<String> entries, String effectId) {
        for (String entry : entries) if (qualified(entry).equals(effectId)) return true;
        return false;
    }

    @Override public String contentId() { return id; }
    @Override public ModState state() { return script; }
    @Override public int attackSkill(Char target) { return spec == null ? 0 : spec.accuracy; }
    @Override public float attackDelay() { return super.attackDelay() * (spec == null ? 1 : spec.attackDelay); }
    @Override public int drRoll() {
        int natural = spec == null ? 0 : spec.minDr == spec.maxDr ? spec.minDr : Random.NormalIntRange(spec.minDr, spec.maxDr);
        return (int) Math.min(Integer.MAX_VALUE, (long) super.drRoll() + natural);
    }
    @Override public int damageRoll() {
        return spec == null ? 0 : script.damage("mob", id, Random.NormalIntRange(spec.minDamage, spec.maxDamage));
    }
    @Override public CharSprite sprite() {
        if (roomName != null) return RegisteredSprites.createMirror(roomSprite, super::sprite);
        return spec == null || spec.sprite == null ? super.sprite() : RegisteredSprites.create(spec.sprite, id, super::sprite);
    }

    @Override protected boolean getCloser(int target) { return !properties.contains(Property.IMMOVABLE) && super.getCloser(target); }
    @Override protected boolean getFurther(int target) { return !properties.contains(Property.IMMOVABLE) && super.getFurther(target); }
    @Override public String name() {
        if (roomName != null) return roomName;
        return id == null ? "Missing monster" : ModRuntime.text(id + ".name", Messages.lang().code());
    }
    @Override public String description() {
        if (roomDescription != null) return roomDescription;
        return spec == null ? "This monster's mod is not installed." : ModRuntime.text(id + ".desc", Messages.lang().code());
    }

    private MobSpec callbacks() {
        // Live callback definitions can change without altering an existing mob's base stats.
        return spec == null || id == null || MirrorBundles.active() != null || NativePlay.active() ? null : ModRuntime.mob(id);
    }

    private ActionContext context() { return GameWorld.context(namespace(), this, script); }

    private void lifecycle(String name, MobSpec.Lifecycle effect) {
        if (effect == null) return;
        try {
            ActionContext ctx = context();
            effect.run(ctx, ctx.actor());
        } catch (RuntimeException error) { report(name, error); }
    }

    private void combat(String name, MobSpec.Combat effect, Char target) {
        if (effect == null) return;
        try {
            ActionContext ctx = context();
            effect.run(ctx, ctx.actor(), GameWorld.actor(target));
        } catch (RuntimeException error) { report(name, error); }
    }

    private void report(String hook, RuntimeException error) {
        ShatteredPixelDungeon.reportException(new IllegalStateException(id + " " + hook, error));
    }

    private void spawned() {
        if (spawned || spec == null || Dungeon.level == null || !Dungeon.level.mobs.contains(this)) return;
        spawned = true;
        MobSpec current = callbacks();
        if (current != null) lifecycle("on_spawn", current.onSpawn);
    }

    @Override protected boolean act() {
        if (spec == null || MirrorBundles.active() != null || NativePlay.active()) {
            spend(Actor.TICK);
            return true;
        }
        spawned();
        if (!isAlive()) return true;
        engageBoss();
        MobSpec current = callbacks();
        if (current != null) lifecycle("on_turn", current.onTurn);
        return !isAlive() || super.act();
    }

    private boolean canZap(Char target) {
        Level level = Dungeon.level;
        return spec.ranged != null && !level.adjacent(pos, target.pos)
                && level.distance(pos, target.pos) <= spec.ranged.range
                && new Ballistica(pos, target.pos, Ballistica.PROJECTILE).collisionPos == target.pos;
    }

    @Override protected boolean canAttack(Char enemy) {
        if (spec == null || !(super.canAttack(enemy) || canZap(enemy))) return false;
        MobSpec current = callbacks();
        if (current == null || current.canAttack == null) return true;
        try {
            ActionContext ctx = context();
            return current.canAttack.test(ctx, ctx.actor(), GameWorld.actor(enemy));
        } catch (RuntimeException error) {
            report("can_attack", error);
            return false;
        }
    }

    @Override public boolean attack(Char enemy, float dmgMulti, float dmgBonus, float accMulti) {
        boolean hit = super.attack(enemy, dmgMulti, dmgBonus, accMulti);
        if (!resolvingZap && enemy != null) {
            MobSpec current = callbacks();
            if (current != null) combat("on_attack", current.onAttack, enemy);
        }
        return hit;
    }

    @Override protected boolean doAttack(Char enemy) {
        if (!canZap(enemy)) {
            if (sprite != null && enemy.sprite != null) return super.doAttack(enemy);
            attack(enemy);
            Invisibility.dispel(this);
            spend(attackDelay());
            return true;
        }
        if (Authority.active()) {
            if (spec.ranged.vfx != MobSpec.Vfx.NONE) RoomEffects.zap(this, enemy.pos);
        } else if (sprite != null && sprite.parent != null && enemy.sprite != null && (sprite.visible || enemy.sprite.visible)) {
            sprite.attack(enemy.pos, () -> {
                sprite.idle();
                if (spec.ranged.vfx == MobSpec.Vfx.NONE || sprite.parent == null) {
                    finishZap(enemy);
                } else {
                    int vfx = missileType(spec.ranged.vfx);
                    if (spec.ranged.color == null) {
                        MagicMissile.boltFromChar(sprite.parent, vfx, sprite, enemy.pos, () -> finishZap(enemy));
                    } else {
                        TintedMissile missile = (TintedMissile) sprite.parent.recycle(TintedMissile.class);
                        missile.color = spec.ranged.color;
                        missile.reset(vfx, sprite, enemy.sprite, () -> finishZap(enemy));
                    }
                }
            });
            return false;
        }
        resolveZap(enemy);
        return true;
    }

    private void finishZap(Char enemy) {
        resolveZap(enemy);
        next();
    }

    private void resolveZap(Char enemy) {
        if (!isAlive()) return;
        resolvingZap = true;
        try {
            if (enemy.isAlive()) attack(enemy);
        } finally { resolvingZap = false; }
        MobSpec current = callbacks();
        if (current != null) combat("on_zap", current.onZap, enemy);
        Invisibility.dispel(this);
        spend(attackDelay());
    }

    private static int missileType(MobSpec.Vfx vfx) {
        switch (vfx) {
            case FIRE: return MagicMissile.FIRE;
            case FROST: return MagicMissile.FROST;
            case SHADOW: return MagicMissile.SHADOW;
            default: return MagicMissile.MAGIC_MISSILE;
        }
    }

    public static final class TintedMissile extends MagicMissile {
        int color;
        @Override public void draw() {
            for (Gizmo particle : members) if (particle instanceof Visual) ((Visual) particle).hardlight(color);
            super.draw();
        }
    }

    @Override public void damage(int amount, Object cause) {
        if (dying || !isAlive() || amount < 0) return;
        spawned();
        if (!isAlive()) return;
        engageBoss();
        int before = HP;
        damageDepth++;
        try {
            super.damage(amount, cause);
            int taken = before - Math.max(HP, 0);
            float ratio = (float) HP / HT;
            MobSpec current = callbacks();
            if (current != null && current.onDamageTaken != null && taken > 0) {
                try {
                    ActionContext ctx = context();
                    current.onDamageTaken.run(ctx, ctx.actor(), taken);
                } catch (RuntimeException error) { report("on_damage_taken", error); }
            }
            if (current != null && !dying && taken > 0) enterPhases(current, ratio);
        } finally {
            damageDepth--;
            if (damageDepth == 0 && deathPending) notifyDeath();
        }
    }

    private void enterPhases(MobSpec current, float ratio) {
        // The hit may cross several thresholds; healing in a callback does not undo them.
        while (isAlive() && phase < current.bossPhases.size() && ratio <= current.bossPhases.get(phase).hpRatio) {
            lifecycle("boss_phases.on_enter", current.bossPhases.get(phase++).onEnter);
        }
    }

    private boolean boss() { return spec != null && alignment == Alignment.ENEMY && spec.properties.contains(MobSpec.Property.BOSS); }

    private void engageBoss() {
        Level floor = Dungeon.level;
        if (!boss() || bossEngaged || floor == null || !floor.mobs.contains(this) || Dungeon.hero == null
                || floor instanceof RegisteredLevel && ((RegisteredLevel) floor).isBoss(this)
                || NativePlay.active() || MirrorBundles.active() != null) return;
        bossEngaged = true;
        if (!floor.locked) {
            floor.seal();
            ownsLock = true;
        }
        BossHealthBar.assignBoss(this);
    }

    @Override public void die(Object cause) {
        if (dying) return;
        spawned();
        if (dying) return;
        dying = true;
        super.die(cause);
        if (damageDepth == 0) notifyDeath();
        else deathPending = true;
    }

    private void notifyDeath() {
        deathPending = false;
        MobSpec current = callbacks();
        if (current != null) lifecycle("on_death", current.onDeath);
    }

    @Override public void destroy() {
        super.destroy();
        if (!ownsLock) return;
        ownsLock = false;
        for (Mob mob : Dungeon.level.mobs) {
            if (mob instanceof RegisteredMob) {
                RegisteredMob other = (RegisteredMob) mob;
                if (other.isAlive() && other.boss() && (other.bossEngaged || other.ownsLock)) {
                    other.ownsLock = true;
                    BossHealthBar.assignBoss(other);
                    return;
                }
            }
        }
        Dungeon.level.unseal();
    }

    @Override public void rollToDropLoot() {
        super.rollToDropLoot();
        if (spec == null || !MobLoot.authoritative()) return;
        for (String item : spec.guaranteedLoot) MobLoot.drop(this, qualified(item));
        if (!MobLoot.canRoll(this)) return;
        for (MobSpec.Loot entry : spec.loot) MobLoot.roll(this, qualified(entry.itemId), entry.chance);
        MobLoot.registered(this, id);
    }

    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        ContentBundles.store(bundle, "mob", id, unbound);
        if (MirrorBundles.capturing()) {
            if (id != null) {
                ContentBundles.roomPresentation(bundle, name(), description());
                MirrorBundles.storeSprite(bundle, id, spec == null ? roomSprite : spec.sprite);
            }
        } else {
            bundle.put(SPAWNED, spawned);
            bundle.put(PHASE, phase);
            bundle.put(LOCK, ownsLock);
            script.store(bundle);
        }
    }

    @Override public void restoreFromBundle(Bundle bundle) {
        id = ContentBundles.readId(bundle);
        if (MirrorBundles.active() != null) {
            bind(null);
            unbound = null;
            roomName = bundle.getString(ContentBundles.ROOM_NAME);
            roomDescription = bundle.getString(ContentBundles.ROOM_DESCRIPTION);
            roomSprite = MirrorBundles.readSprite(bundle);
            super.restoreFromBundle(bundle);
            state = PASSIVE;
            return;
        }
        roomName = roomDescription = null;
        roomSprite = null;
        bind(id == null ? null : ModRuntime.mob(id));
        unbound = spec == null ? bundle : null;
        super.restoreFromBundle(bundle);
        spawned = !bundle.contains(SPAWNED) || bundle.getBoolean(SPAWNED);
        phase = Math.max(0, bundle.getInt(PHASE));
        ownsLock = bundle.getBoolean(LOCK);
        script.restore(bundle);
    }
}
