package fr.bloquepub.app;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Compiled against minimal host doubles, not the Android SDK: checks adapter logic only. */
public final class AndroidCrashHistoryTest {
    static int checks;
    static void check(boolean b) { checks++; if (!b) throw new AssertionError("check " + checks); }
    static boolean fails(AndroidCrashHistory h) { try { h.read(); return false; } catch (IOException e) { return true; } }
    public static void main(String[] args) throws Exception {
        ActivityManager am = new ActivityManager();
        Context ctx = new Context(am, "fr.bloquepub.app.experimental");
        AndroidCrashHistory h = new AndroidCrashHistory(ctx);
        try { new AndroidCrashHistory(null); check(false); } catch (IllegalArgumentException expected) { check(true); }

        // API 26-29: unsupported, the system is never queried.
        for (int api = 26; api <= 29; api++) {
            Build.VERSION.SDK_INT = api;
            check(!AndroidCrashHistory.supported() && fails(h));
        }
        check(am.calls == 0);

        // API 30+: own package, all processes, bounded request; reason and timestamp only.
        Build.VERSION.SDK_INT = 30;
        check(AndroidCrashHistory.supported());
        am.exits = Arrays.asList(new ApplicationExitInfo(300, ApplicationExitInfo.REASON_CRASH),
                new ApplicationExitInfo(200, ApplicationExitInfo.REASON_CRASH_NATIVE), new ApplicationExitInfo(100, 10));
        CrashExitWindow.Exit[] e = h.read();
        check(am.lastPackage.equals("fr.bloquepub.app.experimental") && am.lastPid == 0 && am.lastMax == CrashExitWindow.LIMIT);
        check(e.length == 3 && e[0].time == 300 && e[0].reason == CrashExitWindow.JAVA && e[1].reason == CrashExitWindow.NATIVE && e[2].reason == 10);
        check(ApplicationExitInfo.forbiddenCalls == 0);
        // Constants agree with the platform values used by the classifier.
        check(ApplicationExitInfo.REASON_CRASH == CrashExitWindow.JAVA && ApplicationExitInfo.REASON_CRASH_NATIVE == CrashExitWindow.NATIVE);
        Build.VERSION.SDK_INT = 35;
        am.exits = new ArrayList<>();
        check(h.read().length == 0);

        // Failures are ambiguous history, never an empty (consumable) one.
        am.exits = null; check(fails(h));
        List<ApplicationExitInfo> big = new ArrayList<>();
        for (int i = 0; i <= CrashExitWindow.LIMIT; i++) big.add(new ApplicationExitInfo(1000 - i, 4));
        am.exits = big; check(fails(h));
        am.exits = Arrays.asList(new ApplicationExitInfo(10, 4), null); check(fails(h));
        am.exits = Arrays.asList(new ApplicationExitInfo(10, 4));
        am.failure = new SecurityException("denied"); check(fails(h));
        am.failure = new IllegalStateException("binder"); check(fails(h));
        am.failure = null;
        check(!fails(new AndroidCrashHistory(ctx)));
        check(fails(new AndroidCrashHistory(new Context(null, "x"))));

        // End to end with the classifier and the recovery policy (durable file, qualified scope).
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("pepouz-crash-android");
        CrashWindowFile file = new CrashWindowFile(dir.resolve("crash_window_v1"));
        final String[] sent = {null};
        CrashReports.Transport t = p -> sent[0] = new String(p, java.nio.charset.StandardCharsets.US_ASCII);
        long scope = CrashRecovery.scopeOf(1, "candidate", 1);
        CrashRecovery r = new CrashRecovery(file, h, t, 35, scope);
        check(r.confirm(1000, false));
        am.exits = Arrays.asList(new ApplicationExitInfo(1500, 4), new ApplicationExitInfo(1400, 4),
                new ApplicationExitInfo(1300, 5), new ApplicationExitInfo(900, 5));
        check(new CrashRecovery(file, h, t, 35, scope).resume(2000));
        CrashRecovery r2 = new CrashRecovery(file, h, t, 35, scope);
        check(r2.resume(2000) && r2.recover(2000) == CrashRecovery.Result.SENT);
        check(sent[0].equals("{\"schema\":1,\"versionCode\":35,\"java\":2,\"native\":1}") && CrashReportTransport.valid(sent[0].getBytes()));
        check(ApplicationExitInfo.forbiddenCalls == 0);
        java.nio.file.Files.delete(dir.resolve("crash_window_v1")); java.nio.file.Files.delete(dir);
        System.out.println("Android crash history: " + checks + " assertions OK");
    }
}
