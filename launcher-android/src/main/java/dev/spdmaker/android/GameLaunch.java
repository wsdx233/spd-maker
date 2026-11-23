package dev.spdmaker.android;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;
import java.io.IOException;

/** Launch selection is app-private; the exported activity never consumes incoming extras. */
public final class GameLaunch {
    static final String GAME_ACTIVITY = "dev.spdmaker.android.GameActivity";
    // Retain the previous dashboard's selection on upgrade.
    private static final String PREFS = "spd.dashboard", SELECTED = "selected";

    private GameLaunch() { }

    public static String selected(Context context, InstanceStore store) throws IOException {
        String id = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(SELECTED, "default");
        try { InstanceStore.checkId(id); }
        catch (IllegalArgumentException invalid) { return "default"; }
        return store.root(id).isDirectory() ? id : "default";
    }

    public static void restart(Activity activity, String id) throws IOException {
        if (!activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(SELECTED, id).commit()) {
            throw new IOException("Could not save the selected instance.");
        }
        // Start a private foreground handoff before the old process finishes.
        activity.startActivity(new Intent(activity, RestartActivity.class));
        activity.finish();
    }

    public static void error(Context context, String message) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show();
    }
}
