package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.cleric.Trinity;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.BodyForm;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.ClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.MindForm;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.SpiritForm;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.watabou.utils.Bundlable;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.TrinityRoomPrompts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = {BodyForm.class, MindForm.class, SpiritForm.class}, remap = false)
abstract class AuthorityTrinityFormPromptMixin {
    @Inject(method = "onCast", at = @At(value = "NEW", target =
            "(Lcom/shatteredpixel/shatteredpixeldungeon/items/artifacts/HolyTome;Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/spells/ClericSpell;)Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/abilities/cleric/Trinity$WndItemtypeSelect;"),
            cancellable = true)
    private void spdBridge$chooseFormEffect(HolyTome tome, Hero hero, CallbackInfo ci) {
        if (!Authority.active()) return;
        TrinityRoomPrompts.open(tome, hero, (ClericSpell) (Object) this);
        ci.cancel();
    }
}

@Mixin(value = Trinity.class, remap = false)
abstract class AuthorityTrinityImbueMixin implements TrinityRoomPrompts.Imbues {
    @Shadow private Bundlable bodyForm;
    @Shadow private Bundlable mindForm;
    @Shadow private Bundlable spiritForm;

    @Override public void roomImbue(ClericSpell spell, Bundlable effect) {
        if (spell == BodyForm.INSTANCE) bodyForm = effect;
        else if (spell == MindForm.INSTANCE) mindForm = effect;
        else if (spell == SpiritForm.INSTANCE) spiritForm = effect;
        else throw new IllegalArgumentException("Not a Trinity form spell");
    }
}
