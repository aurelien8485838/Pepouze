package fr.bloquepub.app;

/** Q19/Q72/Q73 alert policy (21f76). Blocking is always silent: no notification per blocked
 * domain, threat or advertisement. One silent notification only when the protection stopped
 * without the user and needs an action from them; removed as soon as the protection runs.
 * Choices made with the app open are confirmed on screen, not by a notification. */
final class AlertPolicy {
    static final int NOTIFICATION_ID = 3;
    static boolean notify(ProtectionError.Code code) {
        if (code == null) return false;
        switch (code) {
            case VPN_REVOKED: case INTERRUPTED: case START_FAILED:
            case AUTO_START_UNAVAILABLE: case RESUME_UNAVAILABLE: return true;
            default: return false; // CHOICE_NOT_SAVED: app open, toast; UNKNOWN: never guessed.
        }
    }
    private AlertPolicy() {}
}
