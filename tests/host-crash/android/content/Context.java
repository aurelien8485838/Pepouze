package android.content;
import android.app.ActivityManager;
public class Context {
    public final ActivityManager am; public final String pkg;
    public Context(ActivityManager am, String pkg) { this.am = am; this.pkg = pkg; }
    public String getPackageName() { return pkg; }
    @SuppressWarnings("unchecked")
    public <T> T getSystemService(Class<T> type) { return type == ActivityManager.class ? (T) am : null; }
}
