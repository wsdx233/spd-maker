package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.watabou.utils.Bundlable;
import com.watabou.utils.Bundle;
import com.watabou.utils.FileUtils;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.GameEvents;
import dev.spdmaker.bridge.HeroActions;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.MirrorBundles;
import dev.spdmaker.bridge.ModDataComponent;
import dev.spdmaker.bridge.ModProgress;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;

@Mixin(value = Dungeon.class, remap = false)
abstract class DungeonMixin {

    @Redirect(method = "init()V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/SPDSettings;challenges()I"))
    private static int spdBridge$readChallenges() {
        return Authority.active() ? 0 : SPDSettings.challenges();
    }

    @Inject(method = "switchLevel", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;observe()V"))
    private static void spdBridge$mountHero(Level level, int pos, CallbackInfo ci) {
        var spec = HeroArchetypes.spec(Dungeon.hero);
        if (spec != null && spec.stats.viewDistance != 8 && Dungeon.hero.viewDistance == level.viewDistance) {
            Dungeon.hero.viewDistance = Math.max(1, Math.round(level.viewDistance * spec.stats.viewDistance / 8f));
        }
        HeroActions.init(Dungeon.hero);
    }

    @Inject(method = {"saveAll()V", "saveGame(I)V", "saveLevel(I)V", "deleteGame(IZ)V",
            "win(Ljava/lang/Object;)V", "fail(Ljava/lang/Object;)V"}, at = @At("HEAD"), cancellable = true)
    private static void spdBridge$noAuthoritySaves(CallbackInfo ci) {
        if (Authority.active() || NativePlay.active()) ci.cancel();
    }

    @Inject(method = "observe(I)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$keepAuthoritativeVision(int distance, CallbackInfo ci) {
        // Buff attachment (e.g. Light) can call observe during a native Bundle restore.
        if (MirrorBundles.active() != null || NativePlay.active() && !Authority.active()) ci.cancel();
    }

    @Redirect(method = "init()V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;initHero(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;)V"))
    private static void spdBridge$started(HeroClass heroClass, Hero hero) {
        ModDataComponent data = ModDataComponent.beginDungeon();
        ModProgress.beginRun(data);
        heroClass.initHero(hero);
        GameEvents.dungeonReady(false, data);
    }

    @Redirect(method = "saveGame(I)V", at = @At(value = "INVOKE",
            target = "Lcom/watabou/utils/FileUtils;bundleToFile(Ljava/lang/String;Lcom/watabou/utils/Bundle;)V"))
    private static void spdBridge$saveData(String filename, Bundle bundle) throws IOException {
        ModDataComponent data = ModDataComponent.dungeon();
        if (data != null) data.store(bundle);
        FileUtils.bundleToFile(filename, bundle);
    }

    @Redirect(method = "loadGame(IZ)V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/Generator;restoreFromBundle(Lcom/watabou/utils/Bundle;)V"))
    private static void spdBridge$loaded(Bundle bundle) {
        Generator.restoreFromBundle(bundle);
        ModDataComponent data = ModDataComponent.beginDungeon();
        data.restore(bundle);
        GameEvents.dungeonReady(true, data);
    }

    @Redirect(method = "loadLevel(I)Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;", at = @At(value = "INVOKE",
            target = "Lcom/watabou/utils/Bundle;get(Ljava/lang/String;)Lcom/watabou/utils/Bundlable;"))
    private static Bundlable spdBridge$loadedLevel(Bundle bundle, String key) {
        Level level = (Level) bundle.get(key);
        if (level != null) GameEvents.levelReady(level, true);
        return level;
    }
}
