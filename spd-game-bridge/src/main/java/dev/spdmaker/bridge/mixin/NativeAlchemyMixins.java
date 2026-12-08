package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.TrinketCatalyst;
import com.shatteredpixel.shatteredpixeldungeon.journal.Document;
import com.shatteredpixel.shatteredpixeldungeon.journal.Journal;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.ui.IconButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.ItemSlot;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndJournal;
import com.watabou.noosa.Game;
import com.watabou.noosa.Image;
import com.watabou.noosa.ui.Component;
import dev.spdmaker.bridge.ModJournal;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomAlchemy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Mixin(value = AlchemyScene.class, remap = false)
abstract class NativeAlchemySceneMixin implements NativePlay.AlchemyAccess {
    @Shadow private IconButton cancel, repeat, energyAdd;
    @Shadow private Image energyIcon;
    @Shadow private WndJournal.AlchemyTab alchGuide;
    @Shadow private RenderedTextBlock energyLeft;
    @Shadow private static int centerW;

    @Unique private final List<NativePlay.AlchemyItemSlot> spdBridge$inputs = new ArrayList<>(3);
    @Unique private final List<NativePlay.AlchemyItemSlot> spdBridge$outputs = new ArrayList<>(3);
    @Unique private final List<NativePlay.AlchemyCombine> spdBridge$combines = new ArrayList<>(3);
    @Unique private int spdBridge$inputCount;

    @Override public void roomInput(NativePlay.AlchemyItemSlot input) { spdBridge$inputs.add(input); }
    @Override public void roomOutput(NativePlay.AlchemyItemSlot output) { spdBridge$outputs.add(output); }
    @Override public void roomCombine(NativePlay.AlchemyCombine button) { spdBridge$combines.add(button); }

    @Override public void roomInputClicked(NativePlay.AlchemyItemSlot input) {
        int index = spdBridge$inputs.indexOf(input);
        if (index >= 0) NativePlay.controller().alchemyAction(index < spdBridge$inputCount
                ? RoomAlchemy.REMOVE + index : RoomAlchemy.PICK);
    }

    @Override public void roomWorkbench(List<Item> inputs, List<Item> outputs, List<Integer> costs,
                                        int energy, int toolkitEnergy, boolean canRepeat, boolean choosing) {
        spdBridge$inputCount = inputs.size();
        for (int i = 0; i < spdBridge$inputs.size(); i++) {
            spdBridge$inputs.get(i).item(i < inputs.size() ? inputs.get(i) : null);
        }
        cancel.enable(choosing && !inputs.isEmpty());
        repeat.enable(choosing && canRepeat);
        energyAdd.enable(choosing);
        String text = Messages.get(AlchemyScene.class, "energy") + " " + energy;
        if (toolkitEnergy >= 0) text += "+" + toolkitEnergy;
        energyLeft.text(text);
        energyLeft.setPos(centerW - energyLeft.width()/2, energyLeft.top());
        ((ItemSprite) energyIcon).frame(toolkitEnergy >= 0 ? ItemSpriteSheet.ARTIFACT_TOOLKIT : ItemSpriteSheet.ENERGY);
        energyIcon.x = energyLeft.left() - energyIcon.width();
        energyIcon.y = energyLeft.top() - (energyIcon.height() - energyLeft.height())/2;
        PixelScene.align(energyIcon);
        energyAdd.setPos(energyLeft.right(), energyAdd.top());
        PixelScene.align(energyAdd);

        Component first = (Component) spdBridge$inputs.get(0);
        Component middle = (Component) spdBridge$inputs.get(1);
        Component last = (Component) spdBridge$inputs.get(2);
        float gap = outputs.size() == 2 ? 6 : 2;
        float top = outputs.isEmpty() ? middle.top() : first.top()
                + (last.bottom() - first.top() - outputs.size() * first.height() - (outputs.size() - 1) * gap) / 2;
        for (int i = 0; i < spdBridge$outputs.size(); i++) {
            NativePlay.AlchemyItemSlot slot = spdBridge$outputs.get(i);
            NativePlay.AlchemyCombine combine = spdBridge$combines.get(i);
            Component output = (Component) slot, button = (Component) combine;
            boolean offered = i < outputs.size();
            slot.item(offered ? outputs.get(i) : null);
            output.visible = button.visible = offered || i == 0;
            if (output.visible) {
                output.setRect(((Component) spdBridge$outputs.get(0)).left(), top, first.width(), first.height());
                button.setRect(((Component) spdBridge$combines.get(0)).left(), top + 5, 30,
                        outputs.isEmpty() ? first.height() - 10 : 20);
                top += first.height() + gap;
            }
            int cost = offered ? costs.get(i) : 0;
            combine.enable(choosing && offered && cost <= (long) energy + Math.max(0, toolkitEnergy), cost);
        }
        if (alchGuide != null && choosing) alchGuide.updateList();
    }

    @Inject(method = "create", at = @At("HEAD"))
    private void spdBridge$releaseDungeonSprite(CallbackInfo ci) {
        // The GameScene destroyed this sprite. Inventory refreshes during alchemy are viewless.
        if (NativePlay.alchemyActive()) Dungeon.hero.sprite = null;
    }

    @Inject(method = "update", at = @At("HEAD"))
    private void spdBridge$tick(CallbackInfo ci) {
        if (NativePlay.alchemyActive()) NativePlay.controller().updateAlchemy((AlchemyScene) (Object) this);
    }

    @Inject(method = "onBackPressed", at = @At("HEAD"), cancellable = true)
    private void spdBridge$exit(CallbackInfo ci) {
        if (!NativePlay.alchemyActive()) return;
        NativePlay.controller().alchemyAction(0);
        ci.cancel();
    }

    @Inject(method = "combine", at = @At("HEAD"), cancellable = true)
    private void spdBridge$craft(int slot, CallbackInfo ci) {
        if (!NativePlay.alchemyActive()) return;
        NativePlay.controller().alchemyAction(RoomAlchemy.CRAFT + slot);
        ci.cancel();
    }

    @Inject(method = "populate", at = @At("HEAD"), cancellable = true)
    private void spdBridge$guide(ArrayList<Item> ingredients, Belongings inventory, CallbackInfo ci) {
        if (!NativePlay.alchemyActive()) return;
        NativePlay.controller().alchemyPopulate(ingredients);
        ci.cancel();
    }

    @Inject(method = {"clearSlots", "updateState", "createEnergy", "onPause"}, at = @At("HEAD"), cancellable = true)
    private void spdBridge$keepMirrorReadOnly(CallbackInfo ci) {
        if (NativePlay.alchemyActive()) ci.cancel();
    }

    @Inject(method = "showIdentify", at = @At("HEAD"), cancellable = true)
    private void spdBridge$neverIdentifyLocally(Item item, CallbackInfo ci) {
        if (NativePlay.alchemyActive()) ci.cancel();
    }

    @Redirect(method = "create", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/items/trinkets/TrinketCatalyst;hasRolledTrinkets()Z"))
    private boolean spdBridge$authorityTrinkets(TrinketCatalyst item) {
        return !NativePlay.alchemyActive() && item.hasRolledTrinkets();
    }

    @Redirect(method = {"create", "destroy"}, at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;saveAll()V"))
    private void spdBridge$skipSoloSave() throws IOException {
        if (!NativePlay.alchemyActive()) Dungeon.saveAll();
    }

    @Redirect(method = {"create", "destroy"}, at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Badges;saveGlobal()V"))
    private void spdBridge$skipSoloBadges() { if (!NativePlay.alchemyActive()) Badges.saveGlobal(); }

    @Redirect(method = {"create", "destroy"}, at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/journal/Journal;saveGlobal()V"))
    private void spdBridge$skipSoloJournal() { if (!NativePlay.alchemyActive()) Journal.saveGlobal(); }
}

@Mixin(value = GameScene.class, remap = false)
abstract class NativeAlchemyGameExitMixin {
    @Redirect(method = "destroy", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Badges;saveGlobal()V"))
    private void spdBridge$skipSoloBadges() { if (!NativePlay.alchemyActive()) Badges.saveGlobal(); }

    @Redirect(method = "destroy", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/journal/Journal;saveGlobal()V"))
    private void spdBridge$skipSoloJournal() { if (!NativePlay.alchemyActive()) Journal.saveGlobal(); }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene$InputButton", remap = false)
abstract class NativeAlchemyInputMixin implements NativePlay.AlchemyItemSlot {
    @Inject(method = "createChildren", at = @At("RETURN"))
    private void spdBridge$register(CallbackInfo ci) {
        if (NativePlay.alchemyActive()) ((NativePlay.AlchemyAccess) Game.scene()).roomInput(this);
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene$OutputSlot", remap = false)
abstract class NativeAlchemyOutputMixin implements NativePlay.AlchemyItemSlot {
    @Inject(method = "createChildren", at = @At("RETURN"))
    private void spdBridge$register(CallbackInfo ci) {
        if (NativePlay.alchemyActive()) ((NativePlay.AlchemyAccess) Game.scene()).roomOutput(this);
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene$CombineButton", remap = false)
abstract class NativeAlchemyCombineMixin implements NativePlay.AlchemyCombine {
    @Inject(method = "createChildren", at = @At("RETURN"))
    private void spdBridge$register(CallbackInfo ci) {
        if (NativePlay.alchemyActive()) ((NativePlay.AlchemyAccess) Game.scene()).roomCombine(this);
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene$InputButton$1", remap = false)
abstract class NativeAlchemyInputClickMixin {
    @Inject(method = "onClick", at = @At("HEAD"), cancellable = true)
    private void spdBridge$choose(CallbackInfo ci) {
        if (!NativePlay.alchemyActive()) return;
        NativePlay.AlchemyItemSlot slot = (NativePlay.AlchemyItemSlot) ((ItemSlot) (Object) this).parent;
        ((NativePlay.AlchemyAccess) Game.scene()).roomInputClicked(slot);
        ci.cancel();
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene$1", remap = false)
abstract class NativeAlchemyExitMixin {
    @Inject(method = "onClick", at = @At("HEAD"), cancellable = true)
    private void spdBridge$exit(CallbackInfo ci) {
        if (!NativePlay.alchemyActive()) return;
        NativePlay.controller().alchemyAction(0);
        ci.cancel();
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene$2", remap = false)
abstract class NativeAlchemyInventoryMixin {
    @Inject(method = "onClick", at = @At("HEAD"), cancellable = true)
    private void spdBridge$pick(CallbackInfo ci) {
        if (!NativePlay.alchemyActive()) return;
        NativePlay.controller().alchemyAction(RoomAlchemy.PICK);
        ci.cancel();
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene$3", remap = false)
abstract class NativeAlchemyClearMixin {
    @Inject(method = "onClick", at = @At("HEAD"), cancellable = true)
    private void spdBridge$clear(CallbackInfo ci) {
        if (!NativePlay.alchemyActive()) return;
        NativePlay.controller().alchemyAction(RoomAlchemy.CLEAR);
        ci.cancel();
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene$4", remap = false)
abstract class NativeAlchemyRepeatMixin {
    @Inject(method = "onClick", at = @At("HEAD"), cancellable = true)
    private void spdBridge$repeat(CallbackInfo ci) {
        if (!NativePlay.alchemyActive()) return;
        NativePlay.controller().alchemyAction(RoomAlchemy.REPEAT);
        ci.cancel();
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene$5", remap = false)
abstract class NativeAlchemyEnergyMixin {
    @Inject(method = "onClick", at = @At("HEAD"), cancellable = true)
    private void spdBridge$energize(CallbackInfo ci) {
        if (!NativePlay.alchemyActive()) return;
        NativePlay.controller().alchemyAction(RoomAlchemy.ENERGIZE);
        ci.cancel();
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.windows.WndJournal$AlchemyTab", remap = false)
abstract class NativeAlchemyGuideMixin {
    @Shadow public static int currentPageIdx;

    @Inject(method = "updateList", at = @At("HEAD"))
    private void spdBridge$openModGuide(CallbackInfo ci) {
        if (ModJournal.recipeOnlyPage(ModJournal.RECIPE_GUIDE_PAGE)
                && (currentPageIdx < 0 || !Document.ALCHEMY_GUIDE.isPageFound(currentPageIdx))) {
            currentPageIdx = ModJournal.RECIPE_GUIDE_PAGE;
        }
    }

    @Redirect(method = "updateList", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/journal/Document;pageTitle(I)Ljava/lang/String;"))
    private String spdBridge$modGuideTitle(Document document, int page) {
        return ModJournal.recipeOnlyPage(page) ? "Mod recipes" : document.pageTitle(page);
    }

    @Redirect(method = "updateList", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/journal/Document;pageBody(I)Ljava/lang/String;"))
    private String spdBridge$modGuideBody(Document document, int page) {
        return ModJournal.recipeOnlyPage(page) ? "" : document.pageBody(page);
    }

    @Redirect(method = {"createChildren", "updateList"}, at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/journal/Document;isPageFound(I)Z"))
    private boolean spdBridge$showRoomGuide(Document document, int page) {
        // Rooms don't read or progress the solo journal; the reference guide is available in full.
        return NativePlay.alchemyActive() || document.isPageFound(page) || ModJournal.hasRecipeGuide(page);
    }

    @Redirect(method = "updateList", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/journal/Document;readPage(I)Z"))
    private boolean spdBridge$skipReadMarker(Document document, int page) {
        return !NativePlay.alchemyActive() && !ModJournal.recipeOnlyPage(page) && document.readPage(page);
    }
}
