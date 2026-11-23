package dev.spdmaker.bridge.mixin;

import com.watabou.utils.Bundlable;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import dev.spdmaker.bridge.BundlePayload;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.MirrorBundles;
import org.json.JSONObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Bundle.class, remap = false)
abstract class BundleMixin implements BundlePayload {
    @Shadow private JSONObject data;

    @Override
    public JSONObject spdBridge$payload() {
        return data;
    }

    @Redirect(method = "get()Lcom/watabou/utils/Bundlable;", at = @At(value = "INVOKE",
            target = "Lcom/watabou/utils/Reflection;forName(Ljava/lang/String;)Ljava/lang/Class;"))
    private Class<?> spdBridge$resolve(String vanillaName) {
        MirrorBundles mirror = MirrorBundles.active();
        if (mirror != null) return mirror.objectType((Bundle) (Object) this);
        return ContentBundles.resolve((Bundle) (Object) this, vanillaName);
    }

    @Redirect(method = "get()Lcom/watabou/utils/Bundlable;", at = @At(value = "INVOKE",
            target = "Lcom/watabou/utils/Reflection;newInstance(Ljava/lang/Class;)Ljava/lang/Object;"))
    private Object spdBridge$create(Class<?> type) {
        return ContentBundles.create(type);
    }

    @Redirect(method = {"getClass(Ljava/lang/String;)Ljava/lang/Class;", "getClassArray(Ljava/lang/String;)[Ljava/lang/Class;"},
            at = @At(value = "INVOKE", target = "Lcom/watabou/utils/Reflection;forName(Ljava/lang/String;)Ljava/lang/Class;"))
    private Class<?> spdBridge$resolveReference(String name) {
        MirrorBundles mirror = MirrorBundles.active();
        return mirror == null ? Reflection.forName(name) : mirror.reference((Bundle) (Object) this, name);
    }

    @Inject(method = "get()Lcom/watabou/utils/Bundlable;", at = @At("HEAD"), cancellable = true)
    private void spdBridge$useCachedMirrorObject(CallbackInfoReturnable<Bundlable> cir) {
        MirrorBundles mirror = MirrorBundles.active();
        if (mirror != null && data != null && mirror.object(data) != null) cir.setReturnValue(mirror.object(data));
    }

    @Inject(method = "get()Lcom/watabou/utils/Bundlable;", at = @At("RETURN"))
    private void spdBridge$recordMirrorObject(CallbackInfoReturnable<Bundlable> cir) {
        MirrorBundles mirror = MirrorBundles.active();
        if (mirror != null && data != null && cir.getReturnValue() != null) mirror.remember(data, cir.getReturnValue());
    }
}
