package fr.bloquepub.app;

/** Q32/Q30: short "VPN permanent" recommendation (21f76). Shown only while the protection runs,
 * unless Android confirms always-on (API 29+) or the user hid it. Never recommends the
 * "block connections without VPN" option, which would prevent the 5-minute pause. */
final class AlwaysOnTip {
    static final String DISMISSED = "always_on_tip_dismissed";
    /** alwaysOn: null when Android cannot tell (API 26-28). */
    static boolean show(boolean active, Boolean alwaysOn, boolean dismissed) {
        return active && !dismissed && !Boolean.TRUE.equals(alwaysOn);
    }
    private AlwaysOnTip() {}
}
