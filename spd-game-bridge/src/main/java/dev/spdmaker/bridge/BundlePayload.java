package dev.spdmaker.bridge;

import com.watabou.utils.Bundle;
import com.watabou.utils.Bundlable;
import dev.spdmaker.api.SpriteSpec;
import org.json.JSONObject;

/** Implemented by the woven Bundle; not part of the mod API. */
public interface BundlePayload {
    JSONObject spdBridge$payload();

    interface Mirror extends BundlePayload {
        Bundle spdBridge$wrap(JSONObject record);
        Bundlable spdBridge$get();
        SpriteSpec spdBridge$readSprite();
        MirrorBundles.BuffArt spdBridge$readBuffArt();
    }
}
