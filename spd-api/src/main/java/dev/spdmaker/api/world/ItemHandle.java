package dev.spdmaker.api.world;

import dev.spdmaker.api.ModState;

public interface ItemHandle {
    enum Kind { WEAPON, MISSILE, ARMOR, POTION, SCROLL, ARTIFACT, WAND, RING, FOOD, RUNESTONE, SPELL, TRINKET, ITEM }
    /** Session-local identity, not a save-file ID. */
    int id();
    String contentId();
    Kind kind();
    String name();
    int quantity();
    void setQuantity(int quantity);
    int level();
    int buffedLevel();
    void upgrade(int amount);
    void degrade(int amount);
    boolean isIdentified();
    void identify();
    boolean isCursed();
    void setCursed(boolean cursed);
    boolean isEquipped();
    String enchantmentId();
    boolean setEnchantment(String id);
    String glyphId();
    boolean setGlyph(String id);
    /** Zero for items which do not support charges. */
    int charge();
    int maxCharge();
    boolean setCharge(int charge);
    /** Zero for items which do not support a cooldown. */
    float cooldown();
    boolean setCooldown(float cooldown);
    /** Instance state of a registered item, or null. */
    ModState state();
}
