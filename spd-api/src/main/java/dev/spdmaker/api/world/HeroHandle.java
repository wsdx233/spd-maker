package dev.spdmaker.api.world;

import dev.spdmaker.api.ModData;
import java.util.List;

public interface HeroHandle extends ActorHandle {
    String heroId();
    String subClassId();
    String armorAbilityId();
    int level();
    int exp();
    void gainExp(int amount);
    int strength();
    int effectiveStrength();
    void bonusStrength(int delta);
    int gold();
    void addGold(int amount);
    int energy();
    void addEnergy(int amount);
    float hunger();
    void satisfyHunger(float amount);
    ItemHandle weapon();
    ItemHandle armor();
    ItemHandle artifact();
    ItemHandle misc();
    ItemHandle ring();
    List<ItemHandle> items();
    ItemHandle findItem(String contentId);
    ItemHandle giveItem(String itemId, ItemOptions options);
    default ItemHandle giveItem(String itemId) { return giveItem(itemId, ItemOptions.DEFAULT); }
    boolean removeItem(ItemHandle item, int count);
    boolean identify(ItemHandle item);
    int talentPoints(String talentId);
    default boolean hasTalent(String talentId) { return talentPoints(talentId) > 0; }
    void spendAndNext(float time);
    void interrupt();
    ModData data();
}
