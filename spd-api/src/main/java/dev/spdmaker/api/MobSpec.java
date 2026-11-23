package dev.spdmaker.api;

/** Stats for a registered enemy with the base dungeon mob AI and rat animation set. */
public final class MobSpec {
    public final String id;
    public final int health;
    public final int accuracy;
    public final int defense;
    public final int minDamage;
    public final int maxDamage;

    MobSpec(String id, int health, int accuracy, int defense, int minDamage, int maxDamage) {
        this.id = id;
        this.health = health;
        this.accuracy = accuracy;
        this.defense = defense;
        this.minDamage = minDamage;
        this.maxDamage = maxDamage;
    }
}
