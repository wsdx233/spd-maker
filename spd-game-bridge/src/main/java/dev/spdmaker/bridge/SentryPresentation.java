package dev.spdmaker.bridge;

/** Mirrors the native Sentry's charge animation without replaying its audio locally. */
public interface SentryPresentation {
    void spdBridge$roomCharge(boolean charging);
}
