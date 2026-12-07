package android.app;
import java.util.*;
public class NotificationManager {
    public static final int IMPORTANCE_LOW = 2, IMPORTANCE_DEFAULT = 3;
    public final Map<String, NotificationChannel> created = new LinkedHashMap<>();
    public final List<String> deleted = new ArrayList<>();
    public final Map<Integer, Notification> posted = new HashMap<>();
    public RuntimeException deleteFailure;
    public void createNotificationChannel(NotificationChannel c) { created.put(c.id, c); }
    public void deleteNotificationChannel(String id) { if (deleteFailure != null) throw deleteFailure; deleted.add(id); created.remove(id); }
    public void notify(int id, Notification n) { posted.put(id, n); }
    public void cancel(int id) { posted.remove(id); }
}
