package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.LockedFloor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.GameEvents;
import dev.spdmaker.bridge.GamePools;
import dev.spdmaker.bridge.ModDataComponent;
import dev.spdmaker.bridge.NpcPopulation;
import dev.spdmaker.bridge.RoomGeneration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Level.class, remap = false)
abstract class LevelMixin implements ModDataComponent.Holder {
    @Unique private ModDataComponent spdBridge$data;

    @Inject(method = {"seal()V", "unseal()V"}, at = @At("RETURN"))
    private void spdBridge$partyLock(CallbackInfo ci) {
        if (!Authority.active()) return;
        Level level = (Level) (Object) this;
        for (Authority.Member member : Authority.members()) {
            Hero hero = member.hero();
            if (hero == null || !hero.isAlive() || hero == Dungeon.hero) continue;
            try (Authority.Scope scope = Authority.routeMember(member)) {
                if (level.locked) Buff.affect(hero, LockedFloor.class);
                else Buff.detach(hero, LockedFloor.class);
            }
        }
    }

    @Override public ModDataComponent spdBridge$modData() {
        if (spdBridge$data == null) spdBridge$data = new ModDataComponent();
        return spdBridge$data;
    }

    @Redirect(method = "updateFieldOfView", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/mechanics/ShadowCaster;castShadow(III[Z[ZI)V"),
            require = 1, allow = 1)
    private void spdBridge$castRoomSight(int x, int y, int width, boolean[] visible, boolean[] blocking, int radius) {
        Authority.castSight((Level) (Object) this, x, y, width, visible, blocking, radius);
    }

    @Redirect(method = "createMob()Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Mob;", at = @At(value = "INVOKE",
            target = "Lcom/watabou/utils/Reflection;newInstance(Ljava/lang/Class;)Ljava/lang/Object;"))
    private Object spdBridge$rollMob(Class<?> vanillaType) {
        return GamePools.mob(vanillaType);
    }

    @Inject(method = "create()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;buildFlagMaps()V"))
    private void spdBridge$commitGeneratedRooms(CallbackInfo ci) {
        RoomGeneration.commit((Level) (Object) this);
    }

    @Redirect(method = "create()V", at = @At(value = "INVOKE", target = "Lcom/watabou/utils/Random;popGenerator()V"))
    private void spdBridge$created() {
        try {
            Level level = (Level) (Object) this;
            NpcPopulation.populate(level);
            GameEvents.levelReady(level, false);
        } finally {
            Random.popGenerator();
        }
    }

    @Redirect(method = "storeInBundle(Lcom/watabou/utils/Bundle;)V", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lcom/watabou/utils/Bundle;put(Ljava/lang/String;I)V"))
    private void spdBridge$storeData(Bundle bundle, String key, int version) {
        if (spdBridge$data != null) spdBridge$data.store(bundle);
        bundle.put(key, version);
    }

    @Redirect(method = "restoreFromBundle(Lcom/watabou/utils/Bundle;)V", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lcom/watabou/utils/Bundle;getInt(Ljava/lang/String;)I"))
    private int spdBridge$restoreData(Bundle bundle, String key) {
        spdBridge$modData().restore(bundle);
        return bundle.getInt(key);
    }
}
