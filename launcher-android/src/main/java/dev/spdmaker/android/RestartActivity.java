package dev.spdmaker.android;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.IOException;

/** Private, foreground handoff between two game processes. Not a launcher entry point. */
public final class RestartActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable handoff = this::relaunch;
    private long deadline;

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        main.removeCallbacks(handoff);
        if (focused && !isFinishing()) {
            deadline = SystemClock.uptimeMillis() + 10_000;
            main.post(handoff);
        }
    }

    @Override protected void onPause() {
        main.removeCallbacks(handoff);
        super.onPause();
    }

    private void relaunch() {
        if (!hasWindowFocus() || isFinishing()) return;
        try {
            // The old :game process owns the lease until its runtime has shut down.
            if (new InstanceStore(this).sessionIdle()) {
                startActivity(new Intent(Intent.ACTION_MAIN).setClassName(this, GameLaunch.GAME_ACTIVITY)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                finish();
                return;
            }
            if (SystemClock.uptimeMillis() < deadline) {
                main.postDelayed(handoff, 100);
                return;
            }
        } catch (IOException | RuntimeException error) {
            android.util.Log.e("SPD Maker", "Could not relaunch the game", error);
        }
        GameLaunch.error(this, "Could not restart the game. Open SPD Maker again from the home screen.");
        finish();
    }
}
