package dev.spdmaker.api.item;

import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.ItemHandle;

/** Common declaration for an enchantment or glyph. */
public abstract class AffixSpec {
    public enum Rarity { COMMON, UNCOMMON, RARE, CURSE }

    @FunctionalInterface public interface Proc {
        int apply(ActionContext context, ActorHandle attacker, ActorHandle defender, ItemHandle equipment, int damage);
    }

    public final Rarity rarity;
    public final String name, description;
    public final int glowColor, weight;
    public final float procBase, procPerLevel;
    public final Proc onProc;

    protected AffixSpec(Builder<?> b) {
        rarity = java.util.Objects.requireNonNull(b.rarity);
        name = b.name;
        description = b.description;
        glowColor = b.glowColor;
        weight = b.weight;
        procBase = b.procBase;
        procPerLevel = b.procPerLevel;
        onProc = b.onProc;
        if (weight < 0 || glowColor < 0 || glowColor > 0xffffff || !Float.isFinite(procBase) || !Float.isFinite(procPerLevel)) {
            throw new IllegalArgumentException("Invalid affix weight, color, or proc chance");
        }
    }

    public abstract static class Builder<B extends Builder<B>> {
        private Rarity rarity = Rarity.COMMON;
        private String name, description;
        private int glowColor = 0xffffff, weight = 1;
        private float procBase = 1f, procPerLevel;
        private Proc onProc;

        protected abstract B self();
        public B rarity(Rarity value) { rarity = value; return self(); }
        public B name(String value) { name = value; return self(); }
        public B description(String value) { description = value; return self(); }
        public B glowColor(int value) { glowColor = value; return self(); }
        public B weight(int value) { weight = value; return self(); }
        public B procChance(float base, float perLevel) { procBase = base; procPerLevel = perLevel; return self(); }
        public B onProc(Proc value) { onProc = value; return self(); }
    }
}
