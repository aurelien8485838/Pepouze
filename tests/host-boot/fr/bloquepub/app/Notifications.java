package fr.bloquepub.app;
import android.content.Context;
/** Host double: records alert requests from BootReceiver. */
final class Notifications {
    static int alerts; static ProtectionError.Code last;
    static void protectionStopped(Context c, ProtectionError.Code code) { alerts++; last = code; }
}
