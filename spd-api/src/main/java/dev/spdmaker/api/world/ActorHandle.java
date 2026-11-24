package dev.spdmaker.api.world;

import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModState;
import java.util.List;

/** Scoped handle to an authoritative character. Keep its actor ID rather than the handle. */
public interface ActorHandle extends Events.Actor {
    enum Alignment { ALLY, ENEMY, NEUTRAL }
    boolean isAlive();
    Alignment alignment();
    void setAlignment(Alignment alignment);
    int hp();
    int maxHp();
    @Override default int health() { return hp(); }
    @Override default int maxHealth() { return maxHp(); }
    int shield();
    void setHp(int hp);
    void setMaxHp(int hp);
    void heal(int amount);
    /** A null type uses the source character, or untyped damage if the source is also null. */
    void damage(int amount, ActorHandle source, String damageType);
    default void damage(int amount, ActorHandle source) { damage(amount, source, null); }
    void addShield(int amount);
    boolean moveTo(int cell);
    boolean teleport(int cell);
    boolean knockback(int fromCell, int distance);
    void spend(float time);
    void die(ActorHandle source);
    BuffHandle applyBuff(String buffId, BuffOptions options);
    @Override default boolean applyBuff(String buffId) { return applyBuff(buffId, BuffOptions.DEFAULT) != null; }
    boolean hasBuff(String buffId);
    BuffHandle buff(String buffId);
    boolean removeBuff(String buffId);
    List<BuffHandle> buffs();
    boolean canSee(int cell);
    boolean canSee(ActorHandle actor);
    /** Instance state of a registered actor, or null when the actor has no mod state. */
    ModState state();
}
