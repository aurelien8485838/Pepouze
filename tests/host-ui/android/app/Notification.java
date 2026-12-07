package android.app;
import android.content.Context;
public final class Notification {
    public final String channel;
    Notification(String channel) { this.channel = channel; }
    public abstract static class Style {}
    public static final class BigTextStyle extends Style { public BigTextStyle bigText(CharSequence t) { return this; } }
    public static final class Builder {
        private final String channel;
        public Builder(Context c, String channel) { this.channel = channel; }
        public Builder setSmallIcon(int i) { return this; }
        public Builder setContentTitle(CharSequence t) { return this; }
        public Builder setContentText(CharSequence t) { return this; }
        public Builder setStyle(Style s) { return this; }
        public Builder setContentIntent(PendingIntent p) { return this; }
        public Builder setAutoCancel(boolean b) { return this; }
        public Notification build() { return new Notification(channel); }
    }
}
