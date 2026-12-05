package fr.bloquepub.app;

import java.util.LinkedHashSet;
import java.util.Set;

/** Observations only: permission grants do not establish use or malicious intent. */
final class AppPermissionCheck {
    private static final String[] NAMES = {"CAMERA", "RECORD_AUDIO", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "READ_CONTACTS", "READ_SMS", "READ_CALL_LOG"};
    private static final String[] LABELS = {"Caméra", "Microphone", "Localisation précise", "Localisation approximative", "Localisation en arrière-plan", "Contacts", "SMS", "Journal d’appels"};
    static final class Observation {
        final boolean known;
        final int granted, notGranted;
        final String detail;
        private Observation(boolean known, int granted, int notGranted, String detail) {
            this.known = known; this.granted = granted; this.notGranted = notGranted; this.detail = detail;
        }
    }
    static Observation unknown() { return new Observation(false, 0, 0, "Permissions non vérifiables."); }
    private static Observation empty() { return new Observation(true, 0, 0, "Aucune permission ciblée déclarée."); }
    static String describe(String[] names, int[] flags, int grantedMask) { return inspect(names, flags, grantedMask).detail; }
    static Observation inspect(String[] names, int[] flags, int grantedMask) {
        if (names == null && (flags == null || flags.length == 0)) return empty();
        if (names == null || flags == null || names.length != flags.length || grantedMask == 0) return unknown();
        Set<String> granted = new LinkedHashSet<>(), notGranted = new LinkedHashSet<>();
        for (int i = 0; i < NAMES.length; i++) {
            boolean yes = false, no = false;
            for (int j = 0; j < names.length; j++) if (("android.permission." + NAMES[i]).equals(names[j])) {
                if ((flags[j] & grantedMask) != 0) yes = true; else no = true;
            }
            if (yes && no) return unknown();
            if (yes) granted.add(LABELS[i]); else if (no) notGranted.add(LABELS[i]);
        }
        if (granted.isEmpty() && notGranted.isEmpty()) return empty();
        return new Observation(true, granted.size(), notGranted.size(), "Accordées selon Android : " + (granted.isEmpty() ? "aucune ciblée" : String.join(", ", granted))
                + "\nDemandées mais non accordées : " + (notGranted.isEmpty() ? "aucune ciblée" : String.join(", ", notGranted)));
    }
    /** Counts only; no package identifiers or permission-level details retained. */
    static final class Summary {
        private int total, unknown, withGrants, granted, notGranted;
        void add(Observation observation) {
            total++;
            if (observation == null || !observation.known) { unknown++; return; }
            if (observation.granted > 0) withGrants++;
            granted += observation.granted; notGranted += observation.notGranted;
        }
        String report(boolean partial) {
            return "Pépouz' — bilan agrégé des permissions (format 1)\n" + describe(partial) + "\n";
        }
        String describe(boolean partial) {
            return "Périmètre : applications visibles via le lanceur uniquement, inventaire non exhaustif. "
                    + (partial ? "Collecte partielle. " : "") + "\nApplications observées : " + total
                    + "\nApplications aux permissions non vérifiables : " + unknown
                    + "\nApplications avec au moins une permission ciblée accordée : " + withGrants
                    + "\nAutorisations ciblées accordées (total) : " + granted
                    + "\nAutorisations ciblées demandées mais non accordées (total) : " + notGranted
                    + "\nCes observations ne prouvent ni utilisation ni infection.";
        }
    }
}
