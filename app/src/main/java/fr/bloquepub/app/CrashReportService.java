package fr.bloquepub.app;

import java.io.IOException;
import java.nio.file.Path;

/** 21f81 (AR-4): crash-report owner, one instance per process. Durable window file, consent
 * scope bound to schema + recipient + retention policy, Android 11+ history. Inactive while no
 * qualified recipient exists: the option is then never shown and nothing is read or sent. */
final class CrashReportService {
    /** Qualified recipient (gesture G4). Null: no option, no history read, no transfer. */
    static final String RECIPIENT = null;
    static final int SCHEMA = 1, RETENTION_POLICY = 1; // 29 days (AR-4); any change requires a new consent
    private final CrashRecovery recovery;

    CrashReportService(Path directory, CrashRecovery.History history, CrashReports.Transport transport, int versionCode, String recipient) {
        CrashWindowFile file = new CrashWindowFile(directory.resolve("crash_window_v1"));
        file.cleanTemps();
        recovery = new CrashRecovery(file, history, transport, versionCode, CrashRecovery.scopeOf(SCHEMA, recipient, RETENTION_POLICY));
    }
    static boolean available(int sdk, String recipient) { return recipient != null && AndroidHistoryGate.supported(sdk); }
    /** Explicit confirmation from the advanced screen only. */
    boolean enable(long now) { return recovery.confirm(now, false); }
    boolean disable() { return recovery.revoke(); }
    /** UI-facing state; FAULT means a storage failure, never a confirmed withdrawal. */
    enum Consent { ON, OFF, FAULT }
    Consent status(long now) {
        recovery.resume(now);
        CrashRecovery.Status s = recovery.status();
        return s == CrashRecovery.Status.ON ? Consent.ON : s == CrashRecovery.Status.OFF ? Consent.OFF : Consent.FAULT;
    }
    /** Maintenance: never creates a consent; at most one consumed aggregate per run. */
    CrashRecovery.Result maintain(long now) {
        if (!recovery.resume(now)) return CrashRecovery.Result.DISABLED;
        return recovery.recover(now);
    }
    /** Same rule as AndroidCrashHistory.supported(), without Android types. */
    static final class AndroidHistoryGate { static boolean supported(int sdk) { return sdk >= 30; } private AndroidHistoryGate() {} }
}
