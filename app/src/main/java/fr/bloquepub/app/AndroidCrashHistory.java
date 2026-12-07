package fr.bloquepub.app;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;
import java.io.IOException;
import java.util.List;

/** Android 11+ (API 30) system exit history for this package (21f74 candidate).
 * Reads only the numeric reason and the timestamp: never a trace, description, process name,
 * memory figure or user data. No crash handler, no disk or network work on a crashing thread.
 * Android 8 to 10 (API 26-29) has no such source: the opt-in must not be offered there.
 * Not registered with Android until a qualified recipient exists. */
final class AndroidCrashHistory implements CrashRecovery.History {
    private final Context app;
    AndroidCrashHistory(Context app) {
        if (app == null) throw new IllegalArgumentException();
        this.app = app;
    }
    static boolean supported() { return Build.VERSION.SDK_INT >= 30; }

    @Override public CrashExitWindow.Exit[] read() throws IOException {
        if (!supported()) throw new IOException("Exit history unavailable");
        try {
            ActivityManager manager = app.getSystemService(ActivityManager.class);
            if (manager == null) throw new IOException("Exit history unavailable");
            // pid 0: every process of this package; bounded, newest first.
            List<ApplicationExitInfo> exits = manager.getHistoricalProcessExitReasons(app.getPackageName(), 0, CrashExitWindow.LIMIT);
            if (exits == null || exits.size() > CrashExitWindow.LIMIT) throw new IOException("Exit history unavailable");
            CrashExitWindow.Exit[] result = new CrashExitWindow.Exit[exits.size()];
            for (int i = 0; i < result.length; i++) {
                ApplicationExitInfo exit = exits.get(i);
                if (exit == null) throw new IOException("Exit history unavailable");
                result[i] = new CrashExitWindow.Exit(exit.getTimestamp(), exit.getReason());
            }
            return result;
        } catch (RuntimeException e) {
            // SecurityException or platform failure: ambiguous history, nothing is transmitted.
            throw new IOException("Exit history unavailable");
        }
    }
}
