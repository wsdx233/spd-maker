package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.Chasm;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Char.class, remap = false)
abstract class RoomCharEffectsMixin implements NativePlay.MotionOrigin {
    @Shadow protected int previousPos;

    @Override public void roomPreviousPos(int cell) { previousPos = cell; }

    @Redirect(method = "interact", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;hasTalent(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;)Z"),
            require = 1, allow = 1)
    private boolean spdBridge$warpOnlyNonPlayerAllies(Hero hero, Talent talent) {
        // The native walk-swap respects both characters' movement restrictions and costs a turn.
        return !Authority.roomTeammates(hero, (Char) (Object) this) && hero.hasTalent(talent);
    }

    // Unattached authority sprites take this branch; the normal moving branch is captured by CharSprite.
    @Inject(method = "moveSprite(II)Z", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;place(I)V"))
    private void spdBridge$snapMovement(int from, int to, CallbackInfoReturnable<Boolean> cir) {
        RoomEffects.move((Char) (Object) this, from, to);
    }

    @Inject(method = "damage(ILjava/lang/Object;)V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;showStatusWithIcon(ILjava/lang/String;I[Ljava/lang/Object;)V"))
    private void spdBridge$captureImpactHealth(int damage, Object cause, CallbackInfo ci) {
        RoomEffects.health((Char) (Object) this);
    }

    @Inject(method = "die(Ljava/lang/Object;)V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;destroy()V"))
    private void spdBridge$captureDeath(Object cause, CallbackInfo ci) {
        if (!Authority.active()) return;
        Char actor = (Char) (Object) this;
        Level level = Dungeon.level;
        // Authority's Chasm.mobFall already goes through die(Chasm.class). Char.die also
        // drops non-flying mobs killed over chasm by a different source; send just the fall.
        if (actor instanceof Mob && (cause == Chasm.class || !actor.flying && level != null
                && actor.pos >= 0 && actor.pos < level.length() && level.map[actor.pos] == Terrain.CHASM)) {
            RoomEffects.fall(actor);
        } else if (cause != Chasm.class) {
            RoomEffects.death(actor);
        }
    }
}
