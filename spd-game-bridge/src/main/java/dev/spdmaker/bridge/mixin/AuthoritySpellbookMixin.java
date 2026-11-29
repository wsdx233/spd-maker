package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Blindness;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfIdentify;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfMagicMapping;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRemoveCurse;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ExoticScroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfDivination;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import com.watabou.utils.Random;
import com.watabou.utils.Reflection;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomPrompts;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import java.util.ArrayList;

@Mixin(value = UnstableSpellbook.class, remap = false)
abstract class AuthoritySpellbookMixin extends Artifact {
    @Shadow @Final private ArrayList<Class> scrolls;

    @Shadow private void checkForArtifactProc(Hero hero, Scroll scroll) { throw new AssertionError(); }

    @Inject(method = "doReadEffect", at = @At("HEAD"), cancellable = true)
    private void spdBridge$read(Hero hero, CallbackInfo ci) {
        if (!Authority.active()) return;
        ci.cancel();
        if (!RoomPrompts.capturingSpellbookRead()) {
            Authority.requirePresentation("Reading the spellbook requires an active room action");
            return;
        }

        // Match vanilla's default-table draw and rejection sampling. Retain this exact roll in the choice.
        charge--;
        Scroll roll;
        do {
            roll = (Scroll) Generator.randomUsingDefaults(Generator.Category.SCROLL);
        } while (roll == null || roll instanceof ScrollOfTransmutation
                || (roll instanceof ScrollOfIdentify || roll instanceof ScrollOfRemoveCurse
                    || roll instanceof ScrollOfMagicMapping) && Random.Int(2) == 0);

        Class<? extends ExoticScroll> empowered = ExoticScroll.regToExo.get(roll.getClass());
        if (charge <= 0 || scrolls.contains(roll.getClass()) || empowered == null) {
            spdBridge$resolve(hero, roll);
            return;
        }

        UnstableSpellbook book = (UnstableSpellbook) (Object) this;
        Level floor = Dungeon.level;
        Scroll regular = roll;
        // Expiry/disconnect can drop the request without mounting its seat. The first charge is
        // already spent, and no vanilla ExploitHandler actor is installed or left to run later.
        updateQuickslot();
        RoomPrompts.options(hero, book, Messages.get(book, "prompt"), Messages.get(book, "read_empowered"),
                new String[]{regular.trueName(), Messages.get(empowered, "name")}, choice -> {
                    if (Dungeon.hero != hero || Dungeon.level != floor || !hero.isAlive()
                            || !isEquipped(hero) || cursed || hero.paralysed > 0
                            || hero.buff(Blindness.class) != null || hero.buff(MagicImmune.class) != null) {
                        Authority.requirePresentation("The spellbook can no longer be read");
                        return;
                    }
                    // The room closes options on Back; resolve the recorded regular roll, not a new draw.
                    if (choice == null || choice == 0) {
                        spdBridge$resolve(hero, regular);
                    } else if (charge > 0 && !scrolls.contains(regular.getClass())) {
                        charge--;
                        spdBridge$resolve(hero, Reflection.newInstance(empowered));
                    } else {
                        Authority.requirePresentation("The empowered scroll is no longer available");
                    }
                });
    }

    @Unique
    private void spdBridge$resolve(Hero hero, Scroll scroll) {
        try {
            scroll.anonymize();
            scroll.talentChance = 0;
            RoomPrompts.useGeneratedInscription(hero, scroll, () -> {
                checkForArtifactProc(hero, scroll);
                scroll.doRead();
                Talent.onArtifactUsed(hero);
            });
        } finally {
            updateQuickslot();
        }
    }
}

@Mixin(value = ScrollOfDivination.class, remap = false)
abstract class AuthoritySpellbookDivinationMixin extends ExoticScroll {
    @Inject(method = "doRead", at = @At(value = "NEW", target =
            "com/shatteredpixel/shatteredpixeldungeon/items/scrolls/exotic/ScrollOfDivination$WndDivination"),
            cancellable = true, require = 1, allow = 1, locals = LocalCapture.CAPTURE_FAILHARD)
    private void spdBridge$publishDiscoveries(CallbackInfo ci, java.util.HashSet<?> potions,
                                              java.util.HashSet<?> scrolls, java.util.HashSet<?> rings,
                                              int total, ArrayList<Item> discovered) {
        if (!Authority.active()) return;
        RoomPrompts.divination(curUser, this, discovered);
        readAnimation();
        identify();
        ci.cancel();
    }
}

@Mixin(value = {ScrollOfIdentify.class, ScrollOfDivination.class}, remap = false)
abstract class AuthorityScrollIdentificationFxMixin {
    @Redirect(method = {"onItemSelected", "doRead"}, at = @At(value = "INVOKE", target =
            "Lcom/watabou/noosa/Group;add(Lcom/watabou/noosa/Gizmo;)Lcom/watabou/noosa/Gizmo;"), require = 1, allow = 1)
    private Gizmo spdBridge$skipDetachedIdentificationVisual(Group group, Gizmo effect) {
        if (!Authority.active()) return group.add(effect);
        RoomEffects.identify(Dungeon.hero);
        return effect;
    }
}
