package fr.bloquepub.app;

/** Closed vocabulary of protection errors kept in the local "vpn_error" preference (21f75).
 * Never stores an exception name or message, a domain, an address or free text. Values written
 * by earlier versions map conservatively; anything unrecognized is shown as a generic error. */
final class ProtectionError {
    enum Code { START_FAILED, INTERRUPTED, AUTO_START_UNAVAILABLE, RESUME_UNAVAILABLE, CHOICE_NOT_SAVED, VPN_REVOKED, UNKNOWN }
    static final String KEY = "vpn_error";
    private static final String PREFIX = "code:";

    static String encode(Code code) {
        if (code == null) throw new IllegalArgumentException();
        return PREFIX + code.name();
    }

    /** Null means no error. */
    static Code decode(String stored) {
        if (stored == null || stored.isEmpty()) return null;
        if (stored.startsWith(PREFIX)) {
            String name = stored.substring(PREFIX.length());
            for (Code c : Code.values()) if (c.name().equals(name)) return c;
            return Code.UNKNOWN;
        }
        // Free-text values of earlier versions (French messages or exception class names).
        switch (stored) {
            case "Démarrage automatique indisponible": return Code.AUTO_START_UNAVAILABLE;
            case "Reprise automatique indisponible": return Code.RESUME_UNAVAILABLE;
            case "Choix de protection non enregistré": return Code.CHOICE_NOT_SAVED;
            case "Tunnel interrompu": case "Écriture du tunnel interrompue": return Code.INTERRUPTED;
            default: return Code.UNKNOWN;
        }
    }

    private ProtectionError() {}
}
