package android.app;
import android.content.*;
public final class PendingIntent {
    public static final int FLAG_IMMUTABLE = 1 << 26, FLAG_UPDATE_CURRENT = 1 << 27;
    public static PendingIntent getActivity(Context c, int code, Intent i, int flags) { return new PendingIntent(); }
}
