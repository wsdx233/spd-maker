package dev.spdmaker.android;

import android.app.Application;

/** Gives the public component factory an app-private Context after process creation. */
public final class Tier3Application extends Application {
    static Tier3Application application;
    @Override public void onCreate() {
        super.onCreate();
        application = this;
    }
}
