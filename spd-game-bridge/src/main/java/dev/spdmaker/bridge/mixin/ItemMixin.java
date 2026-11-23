package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.MissileSprite;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import com.watabou.noosa.Visual;
import com.watabou.utils.Callback;
import dev.spdmaker.bridge.GameEvents;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Item.class, remap = false)
abstract class ItemMixin implements Authority.ItemAccess {
    @Shadow protected static Hero curUser;
    @Shadow protected static Item curItem;

    @Inject(method = "execute(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$sendDefaultAction(Hero hero, CallbackInfo ci) {
        Item item = (Item) (Object) this;
        if (NativePlay.active() && NativePlay.useItem(item, hero, item.defaultAction())) ci.cancel();
    }

    @Override public void authorityExecute(Hero hero, String action) {
        Hero user = curUser;
        Item item = curItem;
        try {
            ((Item) (Object) this).execute(hero, action);
        } finally {
            curUser = user;
            curItem = item;
        }
    }

    // Authority has no render group. Run the original impact callback before unmounting the seat.
    @Redirect(method = "cast", at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/Group;recycle(Ljava/lang/Class;)Lcom/watabou/noosa/Gizmo;"))
    private Gizmo spdBridge$throwSprite(Group parent, Class<? extends Gizmo> type) {
        return Authority.active() ? null : parent.recycle(type);
    }

    @Redirect(method = "cast", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/MissileSprite;reset(Lcom/watabou/noosa/Visual;ILcom/shatteredpixel/shatteredpixeldungeon/items/Item;Lcom/watabou/utils/Callback;)V"))
    private void spdBridge$throwToCell(MissileSprite missile, Visual from, int to, Item item, Callback impact,
                                      Hero user, int ignoredDst) {
        if (Authority.active()) {
            RoomEffects.projectile(user, to, null, item);
            impact.call();
        } else missile.reset(from, to, item, impact);
    }

    @Redirect(method = "cast", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/MissileSprite;reset(Lcom/watabou/noosa/Visual;Lcom/watabou/noosa/Visual;Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;Lcom/watabou/utils/Callback;)V"))
    private void spdBridge$throwToActor(MissileSprite missile, Visual from, Visual to, Item item, Callback impact,
                                       Hero user, int ignoredDst) {
        if (Authority.active()) {
            Char target = to instanceof CharSprite ? ((CharSprite) to).ch : null;
            if (target != null) RoomEffects.projectile(user, target.pos, target, item);
            impact.call();
        } else missile.reset(from, to, item, impact);
    }

    @Redirect(method = "doPickUp(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;I)Z",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/GameScene;pickUp(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;I)V"))
    private void spdBridge$pickedUp(Item item, int cell, Hero hero, int ignoredCell) {
        GameScene.pickUp(item, cell);
        GameEvents.pickedUp(item, hero, cell);
    }
}
