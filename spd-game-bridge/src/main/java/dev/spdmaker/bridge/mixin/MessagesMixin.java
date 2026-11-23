package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import dev.spdmaker.bridge.AssetMessages;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Messages.class, remap = false)
abstract class MessagesMixin {
    @Shadow private static String[] prop_files;

    @Shadow
    private static String getFromBundle(String key) {
        throw new AssertionError();
    }

    @Redirect(method = "get(Ljava/lang/Class;Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/messages/Messages;getFromBundle(Ljava/lang/String;)Ljava/lang/String;"))
    private static String spdBridge$message(String key) {
        String override = AssetMessages.find(key, Messages.lang(), prop_files);
        return override != null ? override : getFromBundle(key);
    }
}
