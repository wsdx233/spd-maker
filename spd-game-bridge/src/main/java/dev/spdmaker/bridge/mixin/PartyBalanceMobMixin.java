package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.watabou.utils.Bundle;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Mob.class, remap = false)
abstract class PartyBalanceMobMixin implements PartyBalance.Health {
    @Unique private static final String SPD_BRIDGE_HEALTH_SCALE = "spd_party_health_scale";
    @Unique private int spdBridge$healthScale = 1;

    @Override public int partyHealthScale() { return spdBridge$healthScale; }
    @Override public void partyHealthScale(int scale) { spdBridge$healthScale = scale; }

    @Inject(method = "storeInBundle", at = @At("RETURN"))
    private void spdBridge$storeHealthScale(Bundle bundle, CallbackInfo ci) {
        if (spdBridge$healthScale > 1) bundle.put(SPD_BRIDGE_HEALTH_SCALE, spdBridge$healthScale);
    }

    @Inject(method = "restoreFromBundle", at = @At("RETURN"))
    private void spdBridge$restoreHealthScale(Bundle bundle, CallbackInfo ci) {
        spdBridge$healthScale = Math.max(1, bundle.getInt(SPD_BRIDGE_HEALTH_SCALE));
    }

    @Redirect(method = "rollToDropLoot", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Mob;lootChance()F"))
    private float spdBridge$scaleEffectiveLootChance(Mob mob) {
        // Evaluate the virtual method first: ring bonuses and mob-specific scarcity still apply.
        return PartyBalance.lootChance(mob);
    }
}
