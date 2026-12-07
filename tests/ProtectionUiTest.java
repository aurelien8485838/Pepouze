package fr.bloquepub.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import java.util.HashSet;
import java.util.Set;

/** 21f75 host tests (minimal doubles, not the Android SDK): closed protection-error vocabulary
 * with legacy mapping (Q60) and silent notification channels with migration (Q74). */
public final class ProtectionUiTest {
    static int checks;
    static void check(boolean b) { checks++; if (!b) throw new AssertionError("check " + checks); }
    static boolean threw(Runnable r) { try { r.run(); return false; } catch (IllegalArgumentException e) { return true; } }

    public static void main(String[] args) {
        // Closed vocabulary: round trip, no free text, unknown values never interpreted.
        Set<Integer> messages = new HashSet<>();
        for (ProtectionError.Code c : ProtectionError.Code.values()) {
            String stored = ProtectionError.encode(c);
            check(stored.equals("code:" + c.name()) && ProtectionError.decode(stored) == c);
            messages.add(ProtectionErrorText.message(c));
        }
        check(messages.size() == ProtectionError.Code.values().length);
        check(ProtectionError.decode(null) == null && ProtectionError.decode("") == null);
        check(ProtectionError.decode("code:BOGUS") == ProtectionError.Code.UNKNOWN);
        check(ProtectionError.decode("code:") == ProtectionError.Code.UNKNOWN);
        check(ProtectionError.decode("code:start_failed") == ProtectionError.Code.UNKNOWN);
        check(threw(() -> ProtectionError.encode(null)) && threw(() -> ProtectionErrorText.message(null)));
        // Legacy values written by 21f73 and earlier.
        check(ProtectionError.decode("Démarrage automatique indisponible") == ProtectionError.Code.AUTO_START_UNAVAILABLE);
        check(ProtectionError.decode("Reprise automatique indisponible") == ProtectionError.Code.RESUME_UNAVAILABLE);
        check(ProtectionError.decode("Choix de protection non enregistré") == ProtectionError.Code.CHOICE_NOT_SAVED);
        check(ProtectionError.decode("Tunnel interrompu") == ProtectionError.Code.INTERRUPTED);
        check(ProtectionError.decode("Écriture du tunnel interrompue") == ProtectionError.Code.INTERRUPTED);
        // Exception class names stored by earlier versions are never shown again.
        for (String legacy : new String[]{"IllegalStateException", "SecurityException", "NullPointerException", "x"})
            check(ProtectionError.decode(legacy) == ProtectionError.Code.UNKNOWN);
        check(ProtectionErrorText.message(ProtectionError.Code.UNKNOWN) == R.string.ui_error_unknown);
        check(ProtectionErrorText.message(ProtectionError.Code.START_FAILED) == R.string.ui_error_start_failed);
        check(ProtectionError.KEY.equals("vpn_error"));

        // Silent channels, legacy sounding channel deleted, idempotent.
        NotificationManager nm = new NotificationManager();
        Context c = new Context(nm);
        Notifications.channels(c);
        NotificationChannel vpn = nm.created.get("vpn"), updates = nm.created.get("updates_silent");
        NotificationChannel alerts = nm.created.get("alerts");
        check(vpn != null && updates != null && alerts != null && nm.created.size() == 3);
        for (NotificationChannel ch : new NotificationChannel[]{vpn, updates, alerts})
            check(ch.soundSet && ch.sound == null && !ch.vibration && !ch.lights);
        check(vpn.importance == NotificationManager.IMPORTANCE_LOW && updates.importance == NotificationManager.IMPORTANCE_DEFAULT);
        check(nm.deleted.contains("updates") && !nm.created.containsKey("updates"));
        Notifications.channels(c);
        check(nm.created.size() == 3);
        // A platform failure deleting the legacy channel does not prevent channel creation.
        NotificationManager failing = new NotificationManager();
        failing.deleteFailure = new SecurityException("simulated");
        Notifications.channels(new Context(failing));
        check(failing.created.containsKey("updates_silent") && failing.created.get("updates_silent").sound == null);
        // Update notification uses the silent channel, same id; clearing removes it.
        Notifications.update(c);
        check(nm.posted.get(2) != null && nm.posted.get(2).channel.equals("updates_silent"));
        Notifications.clearUpdate(c);
        check(!nm.posted.containsKey(2));
        // Q19/Q72 alert policy: only stops needing the user, silent channel, single id, cleared on run.
        for (ProtectionError.Code code : ProtectionError.Code.values()) {
            boolean expected = code != ProtectionError.Code.CHOICE_NOT_SAVED && code != ProtectionError.Code.UNKNOWN;
            check(AlertPolicy.notify(code) == expected);
            NotificationManager m = new NotificationManager();
            Notifications.protectionStopped(new Context(m), code);
            check(m.posted.containsKey(AlertPolicy.NOTIFICATION_ID) == expected && m.posted.size() == (expected ? 1 : 0));
            if (expected) check(m.posted.get(AlertPolicy.NOTIFICATION_ID).channel.equals("alerts"));
        }
        check(!AlertPolicy.notify(null) && AlertPolicy.NOTIFICATION_ID != 1 && AlertPolicy.NOTIFICATION_ID != 2);
        Notifications.protectionStopped(c, ProtectionError.Code.VPN_REVOKED);
        check(nm.posted.containsKey(3));
        Notifications.clearProtectionStopped(c);
        check(!nm.posted.containsKey(3));
        NotificationManager broken = new NotificationManager(); broken.deleteFailure = new IllegalStateException();
        Notifications.protectionStopped(new Context(broken), ProtectionError.Code.INTERRUPTED); // never throws
        // Incident detail: specific cause, generic guidance only when unknown.
        check(ProtectionErrorText.incident(null) == R.string.brand_error_detail && ProtectionErrorText.incident(ProtectionError.Code.UNKNOWN) == R.string.brand_error_detail);
        check(ProtectionErrorText.incident(ProtectionError.Code.VPN_REVOKED) == R.string.ui_vpn_conflict);
        // Q32: always-on tip only while active, unless confirmed by Android or hidden.
        for (boolean active : new boolean[]{false, true})
            for (Boolean on : new Boolean[]{null, false, true})
                for (boolean hidden : new boolean[]{false, true})
                    check(AlwaysOnTip.show(active, on, hidden) == (active && !hidden && !Boolean.TRUE.equals(on)));
        // Q26: strict Private DNS (provider name set) is a bypass from Android 9; automatic mode is not.
        check(PrivateDnsCheck.bypass(28, "dns.example") && PrivateDnsCheck.bypass(35, "x"));
        check(!PrivateDnsCheck.bypass(27, "dns.example") && !PrivateDnsCheck.bypass(30, null));
        check(!PrivateDnsCheck.bypass(30, "") && !PrivateDnsCheck.bypass(30, "  "));
        // Q36: battery help only for a real restriction, on Android 9+, when protection is wanted.
        for (int sdk = 26; sdk <= 36; sdk++)
            for (boolean restricted : new boolean[]{false, true})
                for (boolean requested : new boolean[]{false, true})
                    check(BatteryHelp.show(sdk, restricted, requested) == (sdk >= 28 && restricted && requested));
        System.out.println("Protection UI: " + checks + " assertions OK");
    }
}
