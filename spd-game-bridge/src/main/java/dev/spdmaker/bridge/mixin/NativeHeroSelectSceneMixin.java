package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.HeroSelectScene;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndKeyBindings;
import com.watabou.utils.DeviceCompat;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.HeroSelection;
import dev.spdmaker.bridge.NativeHeroSelect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = HeroSelectScene.class, remap = false)
abstract class NativeHeroSelectSceneMixin implements HeroSelection.Picker {
    @Invoker("setSelectedHero") protected abstract void spdBridge$setSelectedHero(HeroClass cls);

    @Override public void spdBridge$selectCustomHero(String id) {
        HeroArchetypes.select(id);
        spdBridge$setSelectedHero(HeroArchetypes.slot());
    }

    // PC patches the enum call for custom archetypes before applying mixins.
    @Group(name = "roomHeroClasses", min = 1, max = 1)
    @Redirect(method = "create()V", at = @At(value = "INVOKE", target =
            "Ldev/spdmaker/bridge/HeroArchetypes;selectable()[Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;"), require = 0)
    private HeroClass[] spdBridge$roomClassesPatched() {
        return HeroArchetypes.selectable();
    }

    @Group(name = "roomHeroClasses", min = 1, max = 1)
    @Redirect(method = "create()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;values()[Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;"), require = 0)
    private HeroClass[] spdBridge$roomClassesVanilla() {
        return NativeHeroSelect.active() ? HeroArchetypes.selectable() : HeroClass.values();
    }

    @Redirect(method = {"create()V", "update()V"}, at = @At(value = "FIELD", opcode = 178, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/GamesInProgress;selectedClass:Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;"))
    private HeroClass spdBridge$readSelection() {
        return NativeHeroSelect.selectedClass();
    }

    @Redirect(method = "setSelectedHero", at = @At(value = "FIELD", opcode = 179, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/GamesInProgress;selectedClass:Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;"))
    private void spdBridge$setSelection(HeroClass heroClass) {
        if (!NativeHeroSelect.active() && !HeroArchetypes.isSlot(heroClass)) HeroArchetypes.clearSelection();
        NativeHeroSelect.select(heroClass);
    }

    @Redirect(method = "setSelectedHero", at = @At(value = "FIELD", opcode = 179, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/GamesInProgress;randomizedClass:Z"))
    private void spdBridge$soloRandomizedClass(boolean randomized) {
        if (!NativeHeroSelect.active()) GamesInProgress.randomizedClass = randomized;
    }

    @Redirect(method = "create()V", at = @At(value = "FIELD", opcode = 179, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;hero:Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;"))
    private void spdBridge$soloHero(Hero hero) {
        if (!NativeHeroSelect.active()) Dungeon.hero = hero;
    }

    // Bypass the entire solo challenge/seed reset block, not just its preference writes.
    @Redirect(method = "create()V", at = @At(value = "INVOKE", target = "Lcom/watabou/utils/DeviceCompat;isDebug()Z"))
    private boolean spdBridge$skipSoloOptionsReset() {
        return NativeHeroSelect.active() || DeviceCompat.isDebug();
    }

    @Redirect(method = "create()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/SPDSettings;victoryNagged()Z"))
    private boolean spdBridge$skipVictoryNag() {
        return NativeHeroSelect.active() || SPDSettings.victoryNagged();
    }

    @Redirect(method = "update()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/SPDSettings;intro(Z)V"))
    private void spdBridge$soloIntroWrite(boolean intro) {
        if (!NativeHeroSelect.active()) SPDSettings.intro(intro);
    }

    // Keep the back control available and attach the hidden options button for normal scene disposal.
    @Redirect(method = {"create()V", "update()V"}, at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/SPDSettings;intro()Z"))
    private boolean spdBridge$roomBackAvailable() {
        return !NativeHeroSelect.active() && SPDSettings.intro();
    }

    @Redirect(method = "setSelectedHero", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/SPDSettings;intro()Z"))
    private boolean spdBridge$hideSoloOptions() {
        return NativeHeroSelect.active() || SPDSettings.intro();
    }

    @Redirect(method = "create()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/messages/Messages;titleCase(Ljava/lang/String;)Ljava/lang/String;"))
    private String spdBridge$confirmLabel(String start) {
        return Messages.titleCase(NativeHeroSelect.active() ? Messages.get(WndKeyBindings.class, "confirm") : start);
    }

    @Inject(method = "onBackPressed()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$roomBack(CallbackInfo ci) {
        if (NativeHeroSelect.active()) {
            NativeHeroSelect.finish(false);
            ci.cancel();
        }
    }
}
