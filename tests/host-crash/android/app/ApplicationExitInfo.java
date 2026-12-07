package android.app;
/** Host double: only the members the adapter may use, plus forbidden ones to detect misuse. */
public final class ApplicationExitInfo {
    public static final int REASON_CRASH = 4, REASON_CRASH_NATIVE = 5;
    public static int forbiddenCalls;
    private final long time; private final int reason;
    public ApplicationExitInfo(long time, int reason) { this.time = time; this.reason = reason; }
    public long getTimestamp() { return time; }
    public int getReason() { return reason; }
    public String getDescription() { forbiddenCalls++; return "secret"; }
    public String getProcessName() { forbiddenCalls++; return "secret"; }
    public java.io.InputStream getTraceInputStream() { forbiddenCalls++; return null; }
}
