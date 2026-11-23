package dev.spdmaker.bridge.mixin;

import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import dev.spdmaker.bridge.ui.MenuAccess;
import java.util.ArrayList;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = Group.class, remap = false)
abstract class HudGroupAccessor implements MenuAccess.Children {
    @Shadow protected ArrayList<Gizmo> members;
    @Unique @Override public List<Gizmo> spdBridge$members() { return members; }
}
