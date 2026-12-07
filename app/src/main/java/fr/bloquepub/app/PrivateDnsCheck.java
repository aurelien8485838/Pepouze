package fr.bloquepub.app;

/** Q26 (21f76): Android "Private DNS" in strict mode (a provider name is set) sends DNS queries
 * over an encrypted channel to that provider, outside the local filter. Opportunistic mode
 * ("Automatic") has no provider name and falls back to the local DNS. Detected from Android 9. */
final class PrivateDnsCheck {
    static boolean bypass(int sdk, String strictProviderName) {
        return sdk >= 28 && strictProviderName != null && !strictProviderName.trim().isEmpty();
    }
    private PrivateDnsCheck() {}
}
