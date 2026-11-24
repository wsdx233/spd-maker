package dev.spdmaker.bridge.mixin;

import com.watabou.utils.Bundlable;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.SpriteSpec;
import dev.spdmaker.bridge.BundlePayload;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.MirrorBundles;
import org.json.JSONObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Bundle.class, remap = false)
abstract class BundleMixin implements BundlePayload.Mirror {
    @Shadow private JSONObject data;
    @Unique private MirrorBundles.View spdBridge$view;

    @Invoker("<init>") private static Bundle spdBridge$newBundle(JSONObject data) { throw new AssertionError(); }
    @Override @Invoker("get") public abstract Bundlable spdBridge$get();

    @Override public Bundle spdBridge$wrap(JSONObject root) {
        return spdBridge$child(root, new MirrorBundles.View(root));
    }

    @Unique private static Bundle spdBridge$child(JSONObject data, MirrorBundles.View view) {
        Bundle child = spdBridge$newBundle(data);
        ((BundleMixin) (Object) child).spdBridge$view = view;
        return child;
    }

    // All nested Bundle readers (including collections) inherit the same ownership boundary.
    @Redirect(method = {"getBundle(Ljava/lang/String;)Lcom/watabou/utils/Bundle;",
            "getBundleArray(Ljava/lang/String;)[Lcom/watabou/utils/Bundle;", "getCollection"},
            at = @At(value = "NEW", target = "(Lorg/json/JSONObject;)Lcom/watabou/utils/Bundle;"), require = 3, allow = 3)
    private Bundle spdBridge$wrapChild(JSONObject child) {
        return spdBridge$child(child, child == null ? null : spdBridge$view);
    }

    @Unique private JSONObject spdBridge$read() {
        return spdBridge$view == null ? data : spdBridge$view.read(data);
    }

    @Unique private JSONObject spdBridge$identity() {
        return spdBridge$view == null ? data : spdBridge$view.identity(data);
    }

    // The original node remains the validation/cache key even after another wrapper detaches
    // the graph. Do not call the mutable-payload accessor for ordinary Bundle reads.
    @Redirect(method = {"get()Lcom/watabou/utils/Bundlable;", "isNull", "contains", "toString", "getKeys",
            "getBoolean", "getInt", "getLong", "getFloat", "getString", "getEnum", "getClassArray",
            "getIntArray", "getLongArray", "getFloatArray", "getBooleanArray", "getStringArray", "getBundle",
            "getBundleArray(Ljava/lang/String;)[Lcom/watabou/utils/Bundle;", "getCollection"},
            at = @At(value = "FIELD", target = "Lcom/watabou/utils/Bundle;data:Lorg/json/JSONObject;"), require = 20, allow = 20)
    private JSONObject spdBridge$readData(Bundle owner) {
        return ((BundleMixin) (Object) owner).spdBridge$read();
    }

    @Redirect(method = "write(Lcom/watabou/utils/Bundle;Ljava/io/OutputStream;Z)Z",
            at = @At(value = "FIELD", target = "Lcom/watabou/utils/Bundle;data:Lorg/json/JSONObject;"))
    private static JSONObject spdBridge$serializeData(Bundle owner) {
        return ((BundleMixin) (Object) owner).spdBridge$read();
    }

    // put(String, Bundle) can leak its source's backing map into an ordinary writable Bundle:
    // treating both field reads as writable is intentional.
    @Redirect(method = {"put*", "remove"},
            at = @At(value = "FIELD", target = "Lcom/watabou/utils/Bundle;data:Lorg/json/JSONObject;"), require = 20, allow = 20)
    private JSONObject spdBridge$writableData(Bundle owner) {
        return ((BundleMixin) (Object) owner).spdBridge$payload();
    }

    @Override
    public JSONObject spdBridge$payload() {
        return spdBridge$view == null ? data : spdBridge$view.writable(data);
    }

    @Override public SpriteSpec spdBridge$readSprite() {
        Object value = spdBridge$read().opt(MirrorBundles.ROOM_SPRITE);
        return value == null ? null : MirrorBundles.sprite(value);
    }

    @Override public MirrorBundles.BuffArt spdBridge$readBuffArt() {
        return MirrorBundles.buffArt(spdBridge$read().opt(MirrorBundles.ROOM_BUFF_ART));
    }

    @Redirect(method = "get()Lcom/watabou/utils/Bundlable;", at = @At(value = "INVOKE",
            target = "Lcom/watabou/utils/Reflection;forName(Ljava/lang/String;)Ljava/lang/Class;"))
    private Class<?> spdBridge$resolve(String vanillaName) {
        MirrorBundles mirror = MirrorBundles.active();
        if (mirror != null) return spdBridge$read().has("__className") ? mirror.objectType(spdBridge$identity()) : null;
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
        if (spdBridge$view != null) spdBridge$view.checkScope();
        return mirror == null ? Reflection.forName(name) : mirror.reference(spdBridge$identity(), name);
    }

    @Inject(method = "get()Lcom/watabou/utils/Bundlable;", at = @At("HEAD"), cancellable = true)
    private void spdBridge$useCachedMirrorObject(CallbackInfoReturnable<Bundlable> cir) {
        if (spdBridge$view != null) spdBridge$view.checkScope();
        MirrorBundles mirror = MirrorBundles.active();
        Bundlable cached = mirror == null ? null : mirror.object(spdBridge$identity());
        if (cached != null) cir.setReturnValue(cached);
    }

    @Inject(method = "get()Lcom/watabou/utils/Bundlable;", at = @At("RETURN"))
    private void spdBridge$recordMirrorObject(CallbackInfoReturnable<Bundlable> cir) {
        MirrorBundles mirror = MirrorBundles.active();
        if (mirror != null && cir.getReturnValue() != null) mirror.remember(spdBridge$identity(), cir.getReturnValue());
    }
}
