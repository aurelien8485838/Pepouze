package fr.bloquepub.app;

import android.content.Context;
import android.os.Build;
import java.io.IOException;

/** 21f81: Android access to the single CrashReportService. Off the UI thread only. */
final class CrashReportAndroid {
    private static CrashReportService instance;
    static boolean available() { return CrashReportService.available(Build.VERSION.SDK_INT, CrashReportService.RECIPIENT); }
    static synchronized CrashReportService get(Context c) throws IOException {
        if (!available()) return null;
        if (instance == null) {
            Context app = c.getApplicationContext();
            instance = new CrashReportService(app.getNoBackupFilesDir().toPath(), new AndroidCrashHistory(app),
                    new CrashReportTransport(CrashReportService.RECIPIENT), BuildConfig.VERSION_CODE, CrashReportService.RECIPIENT);
        }
        return instance;
    }
    /** Called by the refresh job worker; returns immediately while unavailable. */
    static void maintain(Context c) {
        try { CrashReportService s = get(c); if (s != null) s.maintain(System.currentTimeMillis()); }
        catch (IOException | RuntimeException ignored) { /* nothing sent; retried at next maintenance */ }
    }
    private CrashReportAndroid() {}
}
