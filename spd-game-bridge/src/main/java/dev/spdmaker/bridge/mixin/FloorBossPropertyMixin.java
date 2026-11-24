package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import dev.spdmaker.bridge.RegisteredLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashSet;

@Mixin(value = Char.class, remap = false)
abstract class FloorBossPropertyMixin {
    @Inject(method = "properties()Ljava/util/HashSet;", at = @At("RETURN"))
    private void spdBridge$registeredBossProperty(CallbackInfoReturnable<HashSet<Char.Property>> cir) {
        Object character = this;
        if (character instanceof Mob && Dungeon.level instanceof RegisteredLevel
                && ((RegisteredLevel) Dungeon.level).isBoss((Mob) character)) {
            cir.getReturnValue().add(Char.Property.BOSS);
        }
    }
}
