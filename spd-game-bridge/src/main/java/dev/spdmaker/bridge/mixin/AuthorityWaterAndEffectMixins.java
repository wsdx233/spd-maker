package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.WaterOfAwareness;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.effects.BlobEmitter;
import com.shatteredpixel.shatteredpixeldungeon.effects.Enchanting;
import com.shatteredpixel.shatteredpixeldungeon.effects.Transmuting;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Level.class, remap = false)
abstract class AuthorityWellDropMixin {
    // AuthorityGameMixin hides the foreground GameScene, so Level.drop never presses a well
    // after placing the heap. Enter the same native press path here, only for the live floor.
    @Inject(method = "drop", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/ShatteredPixelDungeon;scene()Lcom/watabou/noosa/Scene;"), require = 1)
    private void spdBridge$pressWellInRoom(Item item, int cell, CallbackInfoReturnable<Heap> cir) {
        if (Authority.active() && (Object) this == Dungeon.level && Dungeon.level.map[cell] == Terrain.WELL) {
            Dungeon.level.pressCell(cell);
        }
    }
}

@Mixin(value = WaterOfAwareness.class, remap = false)
abstract class AuthorityWaterOfAwarenessMixin {
    // Authority blobs never attach a BlobEmitter; skip the visual Identification particle without touching emitter.
    @Redirect(method = {"affectHero", "affectItem"}, at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/effects/BlobEmitter;parent:Lcom/watabou/noosa/Group;"), require = 2, allow = 2)
    private Group spdBridge$wellParent(BlobEmitter emitter) {
        return Authority.active() ? null : emitter.parent;
    }

    @Redirect(method = {"affectHero", "affectItem"}, at = @At(value = "INVOKE", target =
            "Lcom/watabou/noosa/Group;add(Lcom/watabou/noosa/Gizmo;)Lcom/watabou/noosa/Gizmo;"), require = 2, allow = 2)
    private Gizmo spdBridge$skipWellIdentification(Group parent, Gizmo effect) {
        return Authority.active() ? effect : parent.add(effect);
    }
}

@Mixin(value = Enchanting.class, remap = false)
abstract class AuthorityEnchantingMixin {
    // Authority sprites have no scene parent and cannot allocate GL ItemSprite textures (breaks Cleric HolyWeapon/HolyWard).
    @Inject(method = "show(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)V",
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipAuthorityEnchanting(Char ch, Item item, CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }
}

@Mixin(value = Transmuting.class, remap = false)
abstract class AuthorityTransmutingMixin {
    @Inject(method = "show(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)V",
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipAuthorityItemTransmuting(Char ch, Item oldItem, Item newItem, CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "show(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;)V",
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipAuthorityTalentTransmuting(Char ch, Talent oldTalent, Talent newTalent, CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }
}
