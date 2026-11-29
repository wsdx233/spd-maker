package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Elemental;
import com.shatteredpixel.shatteredpixeldungeon.effects.Lightning;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Shocking;
import com.watabou.utils.BArray;
import com.watabou.utils.PathFinder;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;

@Mixin(value = Shocking.class, remap = false)
abstract class AuthorityShockingMixin {
    @Inject(method = "arc", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$prepareChain(Char attacker, Char defender, int range, ArrayList<Char> affected,
                                               ArrayList<Lightning.Arc> arcs, CallbackInfo ci) {
        if (!Authority.active()) return;
        spdBridge$chain(attacker, defender, range, affected, BArray.not(Dungeon.level.solid, null));
        ci.cancel();
    }

    @Unique
    private static void spdBridge$chain(Char attacker, Char defender, int range, ArrayList<Char> affected, boolean[] open) {
        RoomEffects.lightningSparks(defender, defender.pos, 3);
        RoomEffects.flash(defender);
        // Match the native collect-then-recurse order without textured arcs or visual RNG.
        PathFinder.buildDistanceMap(defender.pos, open, range);
        int first = affected.size();
        for (int cell = 0; cell < PathFinder.distance.length; cell++) {
            if (PathFinder.distance[cell] == Integer.MAX_VALUE) continue;
            Char hit = Actor.findChar(cell);
            if (hit != null && hit != attacker && !affected.contains(hit)) affected.add(hit);
        }
        int end = affected.size();
        for (int i = first; i < end; i++) {
            Char hit = affected.get(i);
            if (hit != defender) RoomEffects.lightningStrike(defender, hit);
            spdBridge$chain(attacker, hit, Dungeon.level.water[hit.pos] && !hit.flying ? 2 : 1, affected, open);
        }
    }

    @Inject(method = "proc", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/effects/Lightning"),
            cancellable = true, require = 1, allow = 1)
    private void spdBridge$publishChain(Weapon weapon, Char attacker, Char defender, int damage,
                                       CallbackInfoReturnable<Integer> cir) {
        if (!Authority.active()) return;
        RoomEffects.sample(attacker, Assets.Sounds.LIGHTNING, 1f, 1f);
        cir.setReturnValue(damage);
    }
}

@Mixin(value = Elemental.ShockElemental.class, remap = false)
abstract class AuthorityShockElementalMixin {
    @Inject(method = "meleeProc", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/effects/Lightning"),
            cancellable = true, require = 1, allow = 1)
    private void spdBridge$publishChain(Char enemy, int damage, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.sample((Char) (Object) this, Assets.Sounds.LIGHTNING, 1f, 1f);
        ci.cancel();
    }
}
