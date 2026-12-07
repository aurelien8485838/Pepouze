package fr.bloquepub.app;

/** Q36: battery help only for a real, detectable restriction (21f75). Android 9+ exposes the
 * user's "restricted" background setting without any permission; it can stop the protection.
 * Battery optimization alone is not shown: it does not stop a running foreground VPN service.
 * Manufacturer-specific killers are not detectable reliably and are never guessed. */
final class BatteryHelp {
    static boolean show(int sdk, boolean backgroundRestricted, boolean protectionRequested) {
        return sdk >= 28 && backgroundRestricted && protectionRequested;
    }
    private BatteryHelp() {}
}
