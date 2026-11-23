package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.journal.Bestiary;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.ModJournal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Mob.class, remap = false)
abstract class MobCatalogMixin {
    @Redirect(method = "destroy()V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/journal/Bestiary;setSeen(Ljava/lang/Class;)V"))
    private void spdBridge$discoverMob(Class<?> type) {
        Bestiary.setSeen(type);
        String id = ContentBundles.id(this);
        if (id != null) ModJournal.discover("mob", id);
    }
}
