package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.levels.CityBossLevel;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import com.watabou.utils.PathFinder;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CityBossLevel.class, remap = false)
abstract class AuthorityCityBossMixin {
    @Shadow @Final private static int bottomDoor;

    @Redirect(method = "seal", at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/Group;add(Lcom/watabou/noosa/Gizmo;)Lcom/watabou/noosa/Gizmo;"))
    private Gizmo spdBridge$skipBossTween(Group parent, Gizmo tween) {
        return Authority.active() ? tween : parent.add(tween);
    }

    @Inject(method = "seal", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;observe()V"), require = 1, allow = 1)
    private void spdBridge$keepPartyInArena(CallbackInfo ci) {
        if (!Authority.active() || Authority.partySize() == 1) return;
        CityBossLevel level = (CityBossLevel) (Object) this;
        int doorRow = bottomDoor / level.width() * level.width();
        boolean routesBuilt = false;
        for (Authority.Member member : Authority.members()) {
            Hero hero = member.hero();
            if (hero == null || !hero.isAlive() || hero.pos < doorRow) continue;
            // The single-player gate has just locked. As in the prison encounter, place
            // stranded living allies from this floor on distinct free tiles inside it.
            if (!routesBuilt) {
                PathFinder.buildDistanceMap(bottomDoor - level.width(), level.passable);
                routesBuilt = true;
            }
            int landing = -1, distance = Integer.MAX_VALUE;
            for (int cell = 0; cell < doorRow; cell++) {
                int next = PathFinder.distance[cell];
                if (next >= distance || !level.passable[cell] || level.pit[cell] || level.invalidHeroPos(cell)
                        || Actor.findChar(cell) != null || level.traps.get(cell) != null) continue;
                landing = cell;
                distance = next;
            }
            if (landing >= 0) {
                hero.interrupt();
                hero.curAction = hero.lastAction = null;
                hero.pos = landing;
            }
        }
    }
}
