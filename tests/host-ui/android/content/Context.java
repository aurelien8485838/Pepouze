package android.content;
public class Context {
    public final android.app.NotificationManager nm;
    public Context(android.app.NotificationManager nm) { this.nm = nm; }
    public String getString(int id) { return "s" + id; }
    @SuppressWarnings("unchecked") public <T> T getSystemService(Class<T> k) { return k == android.app.NotificationManager.class ? (T) nm : null; }
}
