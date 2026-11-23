package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.journal.Document;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;

/** Keep vanilla visibleEnemies/autoAim, without the discovery or turn side effects. */
@Mixin(value = Hero.class, remap = false)
abstract class NativeHeroVisibleMobsMixin {
    @Redirect(method = "checkVisibleMobs()V", at = @At(value = "INVOKE", target =
            "Ljava/util/HashSet;toArray([Ljava/lang/Object;)[Ljava/lang/Object;"))
    private Object[] spdBridge$projectedVisibleMobs(HashSet<Mob> mobs, Object[] array) {
        if (!NativePlay.roomRender()) return mobs.toArray(array);
        ArrayList<Mob> visible = new ArrayList<>(mobs.size());
        for (Mob mob : mobs) if (NativePlay.validTarget(mob)) visible.add(mob);
        return visible.toArray(array);
    }

    @Redirect(method = "checkVisibleMobs()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Mob;landmark()Lcom/shatteredpixel/shatteredpixeldungeon/journal/Notes$Landmark;"),
            require = 2, allow = 2)
    private Notes.Landmark spdBridge$noMobDiscovery(Mob mob) {
        return NativePlay.roomRender() ? null : mob.landmark();
    }

    @Redirect(method = "checkVisibleMobs()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/journal/Document;isPageRead(Ljava/lang/String;)Z"))
    private boolean spdBridge$noGuideDiscovery(Document document, String page) {
        return NativePlay.roomRender() || document.isPageRead(page);
    }

    @Redirect(method = "checkVisibleMobs()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;observe()V"))
    private void spdBridge$noLocalObserve() {
        if (!NativePlay.roomRender()) Dungeon.observe();
    }

    @Redirect(method = "checkVisibleMobs()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;interrupt()V"))
    private void spdBridge$noLocalInterrupt(Hero hero) {
        if (!NativePlay.roomRender()) hero.interrupt();
    }

    @Redirect(method = "checkVisibleMobs()V", at = @At(value = "INVOKE", target =
            "Ljava/util/HashMap;values()Ljava/util/Collection;"))
    private Collection<Blob> spdBridge$skipBlobDiscovery(HashMap<Class<? extends Blob>, Blob> blobs) {
        return NativePlay.roomRender() ? Collections.emptyList() : blobs.values();
    }
}
