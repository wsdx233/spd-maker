package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.ArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfMetamorphosis;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.TalentButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.TalentIcon;
import com.shatteredpixel.shatteredpixeldungeon.ui.TalentsPane;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndInfoArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndInfoSubclass;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndInfoTalent;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.Image;
import com.watabou.noosa.ui.Component;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.hero.ArmorAbilitySpec;
import dev.spdmaker.bridge.HeroProgression;
import dev.spdmaker.bridge.HeroSkillTag;
import dev.spdmaker.bridge.HeroTalents;
import dev.spdmaker.bridge.TalentSlotBindings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.LinkedHashMap;

@Mixin(value = Talent.class, remap = false)
abstract class HeroTalentMixin {
    @Inject(method = "initClassTalents(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$classTalents(Hero hero, CallbackInfo ci) {
        HeroTalents.initClass(hero);
        ci.cancel();
    }

    @Inject(method = "initSubclassTalents(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$subclassTalents(Hero hero, CallbackInfo ci) {
        HeroTalents.initSubclass(hero);
        ci.cancel();
    }

    @Inject(method = "initArmorTalents(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$armorTalents(Hero hero, CallbackInfo ci) {
        HeroTalents.initArmor(hero);
        ci.cancel();
    }

    @Inject(method = "title()Ljava/lang/String;", at = @At("HEAD"), cancellable = true)
    private void spdBridge$title(CallbackInfoReturnable<String> cir) {
        Talent talent = (Talent) (Object) this;
        if (TalentSlotBindings.isSlot(talent)) cir.setReturnValue(HeroTalents.title(HeroTalents.displayId(talent)));
    }

    @Inject(method = "desc(Z)Ljava/lang/String;", at = @At("HEAD"), cancellable = true)
    private void spdBridge$description(boolean metamorphed, CallbackInfoReturnable<String> cir) {
        Talent talent = (Talent) (Object) this;
        if (TalentSlotBindings.isSlot(talent)) cir.setReturnValue(HeroTalents.description(HeroTalents.displayId(talent)));
    }

    @Inject(method = "maxPoints()I", at = @At("HEAD"), cancellable = true)
    private void spdBridge$maxPoints(CallbackInfoReturnable<Integer> cir) {
        Talent talent = (Talent) (Object) this;
        if (!TalentSlotBindings.isSlot(talent)) return;
        TalentSlotBindings bindings = HeroTalents.previewBindings();
        if (bindings == null && Dungeon.hero != null) bindings = HeroTalents.bindings(Dungeon.hero);
        cir.setReturnValue(HeroTalents.maxPoints(bindings, talent));
    }

    @Inject(method = "icon()I", at = @At("HEAD"), cancellable = true)
    private void spdBridge$icon(CallbackInfoReturnable<Integer> cir) {
        Talent talent = (Talent) (Object) this;
        if (TalentSlotBindings.isSlot(talent)) cir.setReturnValue(HeroTalents.icon(talent));
    }

    @Inject(method = "onTalentUpgraded", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$upgrade(Hero hero, Talent talent, CallbackInfo ci) {
        if (TalentSlotBindings.isSlot(talent)) {
            HeroTalents.upgraded(hero, talent);
            ci.cancel();
        } else {
            HeroSkillTag.invalidate();
        }
    }

    @Inject(method = "storeTalentsInBundle", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$store(Bundle bundle, Hero hero, CallbackInfo ci) {
        HeroTalents.store(bundle, hero);
        ci.cancel();
    }

    @Inject(method = "restoreTalentsFromBundle", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$restore(Bundle bundle, Hero hero, CallbackInfo ci) {
        if (HeroTalents.restore(bundle, hero)) ci.cancel();
    }
}

@Mixin(value = TalentIcon.class, remap = false)
abstract class HeroTalentIconMixin extends Image {
    @Inject(method = "<init>(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;)V", at = @At("RETURN"))
    private void spdBridge$texture(Talent talent, CallbackInfo ci) {
        String path = HeroTalents.iconPath(talent);
        if (path == null) return;
        try {
            com.watabou.gltextures.SmartTexture art = TextureCache.get(path);
            if (art != null && art.width == 16 && art.height == 16) {
                texture(art);
                frame(0, 0, 16, 16);
            }
        } catch (RuntimeException ex) {
            ShatteredPixelDungeon.reportException(ex);
        }
    }
}

@Mixin(value = TalentButton.class, remap = false)
abstract class HeroTalentButtonMixin {
    @Unique private TalentSlotBindings spdBridge$preview;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void spdBridge$rememberPreview(int tier, Talent talent, int points, TalentButton.Mode mode, CallbackInfo ci) {
        spdBridge$preview = HeroTalents.previewBindings();
    }

    @Redirect(method = "layout", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;maxPoints()I"))
    private int spdBridge$layoutPoints(Talent talent) {
        return spdBridge$preview == null ? talent.maxPoints() : HeroTalents.maxPoints(spdBridge$preview, talent);
    }

    @Redirect(method = "hoverText", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;title()Ljava/lang/String;"))
    private String spdBridge$hover(Talent talent) {
        if (spdBridge$preview == null) return talent.title();
        try (HeroTalents.Scope ignored = HeroTalents.preview(spdBridge$preview)) { return talent.title(); }
    }

    @Redirect(method = "onClick", at = @At(value = "NEW", target = "(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;ILcom/shatteredpixel/shatteredpixeldungeon/windows/WndInfoTalent$TalentButtonCallback;)Lcom/shatteredpixel/shatteredpixeldungeon/windows/WndInfoTalent;"))
    private WndInfoTalent spdBridge$details(Talent talent, int points, WndInfoTalent.TalentButtonCallback callback) {
        if (spdBridge$preview == null) return new WndInfoTalent(talent, points, callback);
        try (HeroTalents.Scope ignored = HeroTalents.preview(spdBridge$preview)) { return new WndInfoTalent(talent, points, callback); }
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.windows.WndHeroInfo$TalentInfoTab", remap = false)
abstract class HeroTalentInfoTabMixin {
    @Unique private TalentSlotBindings spdBridge$preview;

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;initClassTalents(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;Ljava/util/ArrayList;)V"))
    private void spdBridge$init(HeroClass cls, ArrayList<LinkedHashMap<Talent, Integer>> talents) {
        spdBridge$preview = HeroTalents.previewClass(cls, talents);
    }

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "(Lcom/shatteredpixel/shatteredpixeldungeon/ui/TalentButton$Mode;Ljava/util/ArrayList;)Lcom/shatteredpixel/shatteredpixeldungeon/ui/TalentsPane;"))
    private TalentsPane spdBridge$pane(TalentButton.Mode mode, ArrayList<LinkedHashMap<Talent, Integer>> talents) {
        try (HeroTalents.Scope ignored = HeroTalents.preview(spdBridge$preview)) { return new TalentsPane(mode, talents); }
    }
}

@Mixin(value = WndInfoSubclass.class, remap = false)
abstract class HeroTalentSubclassInfoMixin {
    @Unique private TalentSlotBindings spdBridge$preview;

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;initClassTalents(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;Ljava/util/ArrayList;)V"))
    private void spdBridge$init(HeroClass cls, ArrayList<LinkedHashMap<Talent, Integer>> talents) {
        spdBridge$preview = HeroTalents.previewClass(cls, talents);
    }

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;initSubclassTalents(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroSubClass;Ljava/util/ArrayList;)V"))
    private void spdBridge$nativeSubclass(com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass subclass,
                                          ArrayList<LinkedHashMap<Talent, Integer>> talents) {
        ArrayList<LinkedHashMap<Talent, Integer>> nativeTalents = new ArrayList<>();
        Talent.initSubclassTalents(subclass, nativeTalents);
        HeroTalents.appendNativeTier(talents, nativeTalents, 2);
    }

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "(Ljava/util/LinkedHashMap;ILcom/shatteredpixel/shatteredpixeldungeon/ui/TalentButton$Mode;)Lcom/shatteredpixel/shatteredpixeldungeon/ui/TalentsPane$TalentTierPane;"))
    private TalentsPane.TalentTierPane spdBridge$pane(LinkedHashMap<Talent, Integer> talents, int tier, TalentButton.Mode mode) {
        try (HeroTalents.Scope ignored = HeroTalents.preview(spdBridge$preview)) { return new TalentsPane.TalentTierPane(talents, tier, mode); }
    }
}

@Mixin(value = WndInfoArmorAbility.class, remap = false)
abstract class HeroTalentArmorInfoMixin {
    @Unique private TalentSlotBindings spdBridge$preview;

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;initArmorTalents(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/abilities/ArmorAbility;Ljava/util/ArrayList;)V"))
    private void spdBridge$init(ArmorAbility ability, ArrayList<LinkedHashMap<Talent, Integer>> talents) {
        ArmorAbilitySpec spec = ModRuntime.armorAbility(HeroProgression.abilityId(ability));
        if (spec == null) Talent.initArmorTalents(ability, talents);
        else spdBridge$preview = HeroTalents.previewArmor(spec, talents);
    }

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "(Ljava/util/LinkedHashMap;ILcom/shatteredpixel/shatteredpixeldungeon/ui/TalentButton$Mode;)Lcom/shatteredpixel/shatteredpixeldungeon/ui/TalentsPane$TalentTierPane;"))
    private TalentsPane.TalentTierPane spdBridge$pane(LinkedHashMap<Talent, Integer> talents, int tier, TalentButton.Mode mode) {
        try (HeroTalents.Scope ignored = HeroTalents.preview(spdBridge$preview)) { return new TalentsPane.TalentTierPane(talents, tier, mode); }
    }
}

@Mixin(value = ScrollOfMetamorphosis.WndMetamorphChoose.class, remap = false)
abstract class HeroTalentMetamorphChooseMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;initClassTalents(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;Ljava/util/ArrayList;Ljava/util/LinkedHashMap;)V"))
    private void spdBridge$choose(HeroClass cls, ArrayList<LinkedHashMap<Talent, Integer>> talents, LinkedHashMap<Talent, Talent> replacements) {
        HeroTalents.metamorphChoose(Dungeon.hero, talents);
    }
}

@Mixin(value = ScrollOfMetamorphosis.WndMetamorphReplace.class, remap = false)
abstract class HeroTalentMetamorphReplaceMixin {
    @Redirect(method = "<init>(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;I)V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;initClassTalents(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;Ljava/util/ArrayList;)V"))
    private void spdBridge$skipEnumCandidates(HeroClass cls, ArrayList<LinkedHashMap<Talent, Integer>> talents) {
        for (int i = 0; i < Talent.MAX_TALENT_TIERS; i++) talents.add(new LinkedHashMap<>());
    }

    @Inject(method = "setup", at = @At("HEAD"))
    private void spdBridge$options(Talent replacing, int tier, LinkedHashMap<Talent, Integer> options, CallbackInfo ci) {
        if (options.isEmpty()) HeroTalents.metamorphOptions(Dungeon.hero, replacing, tier, options);
    }
}

@Mixin(value = ScrollOfMetamorphosis.class, remap = false)
abstract class HeroTalentMetamorphMixin {
    @Inject(method = "onMetamorph", at = @At("HEAD"))
    private static void spdBridge$replaced(Talent oldTalent, Talent newTalent, CallbackInfo ci) {
        HeroTalents.metamorphed(Dungeon.hero, oldTalent, newTalent);
    }
}

@Mixin(value = TalentsPane.TalentTierPane.class, remap = false)
abstract class HeroTalentTierPaneMixin extends Component {
    @Shadow public RenderedTextBlock title;
    @Shadow private ArrayList<TalentButton> buttons;

    @Inject(method = "layout", at = @At("HEAD"), cancellable = true)
    private void spdBridge$emptyTier(CallbackInfo ci) {
        if (buttons == null || buttons.isEmpty()) {
            if (title != null) {
                title.setPos(x + (width - title.width()) / 2f, y);
                height = title.height();
            }
            ci.cancel();
        }
    }

    @Inject(method = "layout", at = @At("RETURN"))
    private void spdBridge$wrap(CallbackInfo ci) {
        int columns = Math.max(1, (int) (width / TalentButton.WIDTH));
        if (buttons.size() <= columns) return;
        float top = title.bottom() + 4;
        for (int start = 0; start < buttons.size(); start += columns) {
            int count = Math.min(columns, buttons.size() - start);
            float gap = (width - count * TalentButton.WIDTH) / (count + 1);
            for (int col = 0; col < count; col++) {
                TalentButton button = buttons.get(start + col);
                button.setPos(x + gap + col * (TalentButton.WIDTH + gap), top);
                PixelScene.align(button);
            }
            top += TalentButton.HEIGHT + 2;
        }
        height = buttons.get(buttons.size() - 1).bottom() - y;
    }

    // Vanilla's “spend all” loop assumes this tier has enough upgradeable slots.
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;talentPointsAvailable(I)I"))
    private int spdBridge$randomCapacity(Hero hero, int tier, LinkedHashMap<Talent, Integer> talents,
                                        int paneTier, TalentButton.Mode mode) {
        int available = hero.talentPointsAvailable(tier);
        if (available <= 0) return available;
        int room = 0;
        TalentSlotBindings bindings = HeroTalents.bindings(hero);
        for (Talent talent : talents.keySet()) {
            room += Math.max(0, HeroTalents.maxPoints(bindings, talent) - hero.pointsInTalent(talent));
        }
        return room >= available ? available : 0;
    }
}
