package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.ClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.InventoryClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.TargetedClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.ClericRoomPrompts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = HolyTome.class, remap = false)
abstract class AuthorityHolyTomePromptMixin {
    @Inject(method = "execute(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;Ljava/lang/String;)V",
            at = @At(value = "NEW", target = "(Lcom/shatteredpixel/shatteredpixeldungeon/items/artifacts/HolyTome;Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;Z)Lcom/shatteredpixel/shatteredpixeldungeon/windows/WndClericSpells;"),
            cancellable = true)
    private void spdBridge$openSpellMenu(Hero hero, String action, CallbackInfo ci) {
        if (!Authority.active()) return;
        ClericRoomPrompts.open((HolyTome) (Object) this, hero);
        ci.cancel();
    }
}

@Mixin(value = TargetedClericSpell.class, remap = false)
abstract class AuthorityTargetedClericSpellPromptMixin {
    @Redirect(method = "onCast", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/GameScene;selectCell(Lcom/shatteredpixel/shatteredpixeldungeon/scenes/CellSelector$Listener;)V"))
    private void spdBridge$guardCellSelection(CellSelector.Listener selector, HolyTome tome, Hero hero) {
        GameScene.selectCell(Authority.active()
                ? ClericRoomPrompts.guardCell(tome, hero, (ClericSpell) (Object) this, selector) : selector);
    }
}

@Mixin(value = InventoryClericSpell.class, remap = false)
abstract class AuthorityInventoryClericSpellPromptMixin {
    @Redirect(method = "onCast", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/GameScene;selectItem(Lcom/shatteredpixel/shatteredpixeldungeon/windows/WndBag$ItemSelector;)Lcom/shatteredpixel/shatteredpixeldungeon/windows/WndBag;"))
    private WndBag spdBridge$guardItemSelection(WndBag.ItemSelector selector, HolyTome tome, Hero hero) {
        return GameScene.selectItem(Authority.active()
                ? ClericRoomPrompts.guardItem(tome, hero, (ClericSpell) (Object) this, selector) : selector);
    }
}
