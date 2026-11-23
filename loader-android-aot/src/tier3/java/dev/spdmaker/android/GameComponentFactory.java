package dev.spdmaker.android;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import androidx.core.app.CoreComponentFactory;
import java.io.IOException;

/** Only the game Activity is created from DEX outside the base APK. */
public final class GameComponentFactory extends CoreComponentFactory {
    @Override public Activity instantiateActivity(ClassLoader loader, String name, Intent intent)
            throws ClassNotFoundException, IllegalAccessException, InstantiationException {
        if (!GameLaunch.GAME_ACTIVITY.equals(name)) return super.instantiateActivity(loader, name, intent);
        Tier3Runtime.Selection selection = null;
        try {
            Tier3Application app = Tier3Application.application;
            if (app == null) throw new IOException("Game process context is unavailable.");
            selection = Tier3Runtime.select(app, loader);
            Activity game = super.instantiateActivity(selection.loader, name, intent);
            if (game.getClass().getClassLoader() != selection.loader) throw new IOException("The game class was not defined by the selected runtime.");
            Tier3Runtime.commit(selection);
            return game;
        } catch (IOException | RuntimeException | ReflectiveOperationException | LinkageError error) {
            if (selection != null) try { Tier3Runtime.abandoned(selection); } catch (IOException close) { error.addSuppressed(close); }
            Log.e("SPD-Tier3", "Cannot open the selected game runtime", error);
            return new LaunchFailure(error instanceof IOException ? error.getMessage() : "Cannot load the game runtime. Reopen the app and try again.");
        }
    }

    private static final class LaunchFailure extends Activity {
        private final String message;
        LaunchFailure(String message) { this.message = message; }
        @Override protected void onCreate(Bundle state) {
            super.onCreate(null);
            GameLaunch.error(this, message);
            finish();
        }
    }
}
