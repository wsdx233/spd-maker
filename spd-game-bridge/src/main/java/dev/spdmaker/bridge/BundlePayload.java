package dev.spdmaker.bridge;

import org.json.JSONObject;

/** Implemented by the woven Bundle; not part of the mod API. */
public interface BundlePayload {
    JSONObject spdBridge$payload();
}
