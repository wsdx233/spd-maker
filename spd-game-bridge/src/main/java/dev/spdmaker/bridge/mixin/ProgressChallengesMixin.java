package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Challenges;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.CheckBox;
import com.shatteredpixel.shatteredpixeldungeon.ui.IconButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndChallenges;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTitledMessage;
import com.watabou.noosa.Game;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.ui.Component;
import dev.spdmaker.api.ChallengeSpec;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.ModProgress;
import dev.spdmaker.bridge.ui.ProgressUi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Mixin(WndChallenges.class)
abstract class ProgressChallengesMixin extends Window {
    @Shadow private ArrayList<CheckBox> boxes;
    @Unique private Map<String, CheckBox> spdBridge$custom;
    @Unique private ScrollPane spdBridge$pane;

    @Inject(method = "<init>(IZ)V", at = @At("RETURN"))
    private void spdBridge$append(int checked, boolean editable, CallbackInfo ci) {
        Map<String, ChallengeSpec> specs = ModRuntime.challenges();
        if (specs.isEmpty()) return;
        Set<String> selected = ModProgress.displayedChallenges(editable, Game.scene() instanceof GameScene);
        Component rows = new Component();
        ArrayList<CheckBox> all = new ArrayList<>(boxes);
        ArrayList<Runnable> details = new ArrayList<>();
        int titleHeight = 16;
        int rowWidth = width - 3;
        int boxWidth = rowWidth - 16;
        for (Gizmo member : new ArrayList<>(members)) {
            if (member instanceof CheckBox || member instanceof IconButton) {
                remove(member);
                // Reuse vanilla checkboxes so the vanilla settings write remains unchanged.
                if (member instanceof CheckBox) rows.add(member);
                else member.destroy();
            }
        }
        for (String key : Challenges.NAME_IDS) {
            String name = Messages.titleCase(Messages.get(Challenges.class, key));
            details.add(() -> Game.scene().add(new WndTitledMessage(Icons.INFO.get(), name,
                    Messages.get(Challenges.class, key + "_desc"))));
        }
        spdBridge$custom = new LinkedHashMap<>();
        for (Map.Entry<String, ChallengeSpec> entry : specs.entrySet()) {
            String id = entry.getKey();
            ChallengeSpec spec = entry.getValue();
            CheckBox box = new CheckBox(ProgressUi.shortName(spec.name));
            box.checked(selected.contains(id));
            rows.add(box);
            all.add(box);
            spdBridge$custom.put(id, box);
            details.add(() -> Game.scene().add(new WndTitledMessage(ProgressUi.fitIcon(ModProgress.icon(id,
                    spec.icon, Icons.CHALLENGE_COLOR.get()), 16), spec.name, spec.desc)));
        }
        for (int i = 0; i < all.size(); i++) {
            CheckBox box = all.get(i);
            box.active = false;
            box.setRect(0, 17 * i, boxWidth, 16);
            IconButton info = new IconButton(Icons.INFO.get());
            info.active = false;
            info.setRect(boxWidth, 17 * i, 16, 16);
            rows.add(info);
        }
        rows.setSize(rowWidth, 17 * all.size() - 1);
        int viewport = Math.min((int) rows.height(), Math.max(17, PixelScene.uiCamera.height - titleHeight - 24));
        resize(width, titleHeight + viewport);
        spdBridge$pane = ProgressUi.challengeRows(rows, all, details, editable, boxWidth, rowWidth);
        add(spdBridge$pane);
        spdBridge$pane.setRect(0, titleHeight, rowWidth + 3, viewport);
    }

    @Override public void offset(int x, int y) {
        super.offset(x, y);
        if (spdBridge$pane != null) spdBridge$pane.setPos(spdBridge$pane.left(), spdBridge$pane.top());
    }

    @Inject(method = "onBackPressed()V", at = @At("HEAD"))
    private void spdBridge$writeSettings(CallbackInfo ci) {
        if (!editable || spdBridge$custom == null) return;
        Map<String, Boolean> changes = new LinkedHashMap<>();
        spdBridge$custom.forEach((id, box) -> changes.put(id, box.checked()));
        ModProgress.selectChallenges(changes);
    }

    @Shadow private boolean editable;
}
