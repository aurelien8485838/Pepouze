package android.app;
import java.util.List;
public class ActivityManager {
    public List<ApplicationExitInfo> exits;
    public String lastPackage; public int lastPid = -1, lastMax = -1, calls;
    public RuntimeException failure;
    public List<ApplicationExitInfo> getHistoricalProcessExitReasons(String pkg, int pid, int maxNum) {
        calls++; lastPackage = pkg; lastPid = pid; lastMax = maxNum;
        if (failure != null) throw failure;
        return exits;
    }
}
