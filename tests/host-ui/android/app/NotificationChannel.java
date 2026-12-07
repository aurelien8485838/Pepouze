package android.app;
public final class NotificationChannel {
    public final String id; public final CharSequence name; public final int importance;
    public boolean soundSet, vibration = true, lights = true; public Object sound = "default";
    public NotificationChannel(String id, CharSequence name, int importance) { this.id = id; this.name = name; this.importance = importance; }
    public void setSound(android.net.Uri uri, android.media.AudioAttributes a) { soundSet = true; sound = uri; }
    public void enableVibration(boolean v) { vibration = v; }
    public void enableLights(boolean l) { lights = l; }
}
