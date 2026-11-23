package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.levels.PrisonBossLevel;
import com.shatteredpixel.shatteredpixeldungeon.ui.TargetHealthIndicator;
import com.watabou.noosa.Camera;
import com.watabou.utils.PathFinder;
import com.watabou.utils.PointF;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PrisonBossLevel.class, remap = false)
abstract class AuthorityPrisonBossMixin {
    @Redirect(method = "progress", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/ui/TargetHealthIndicator;target(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)V"))
    private void spdBridge$clearTarget(TargetHealthIndicator indicator, Char target) {
        if (!Authority.active()) indicator.target(target);
    }

    @Redirect(method = "progress", at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/Camera;snapTo(Lcom/watabou/utils/PointF;)V"))
    private void spdBridge$snapCamera(Camera camera, PointF position) {
        if (!Authority.active()) camera.snapTo(position);
    }

    // The solo fight seals and then replaces sections of the floor around one hero.
    // Keep other occupants in that hero's connected walkable area after each change.
    @Inject(method = "progress", at = @At("RETURN"))
    private void spdBridge$keepPartyInEncounter(CallbackInfo ci) {
        if (!Authority.active()) return;
        PrisonBossLevel level = (PrisonBossLevel) (Object) this;
        Hero lead = Dungeon.hero;
        int anchor = lead.pos;
        if (!level.passable[anchor] || level.pit[anchor]) {
            int nearest = -1;
            int distance = Integer.MAX_VALUE;
            for (int i = 0; i < level.length(); i++) {
                if (!level.passable[i] || level.pit[i] || Actor.findChar(i) != null || level.traps.get(i) != null) continue;
                int next = level.distance(anchor, i);
                if (next < distance) {
                    nearest = i;
                    distance = next;
                }
            }
            if (nearest == -1) return;
            lead.pos = anchor = nearest;
        }
        PathFinder.buildDistanceMap(anchor, level.passable);
        for (Authority.Member member : Authority.members()) {
            Hero hero = member.hero();
            if (!hero.isAlive() || hero == lead || (hero.pos != anchor && !level.pit[hero.pos]
                    && PathFinder.distance[hero.pos] < Integer.MAX_VALUE && Actor.findChar(hero.pos) == hero)) continue;
            int nearest = -1;
            int distance = Integer.MAX_VALUE;
            for (int i = 0; i < level.length(); i++) {
                int next = PathFinder.distance[i];
                if (next < distance && !level.pit[i] && Actor.findChar(i) == null && level.traps.get(i) == null) {
                    nearest = i;
                    distance = next;
                }
            }
            if (nearest != -1) {
                hero.interrupt();
                hero.curAction = hero.lastAction = null;
                hero.pos = nearest;
            }
        }
    }
}
