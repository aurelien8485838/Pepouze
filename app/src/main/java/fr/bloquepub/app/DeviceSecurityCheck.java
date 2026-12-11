package fr.bloquepub.app;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.function.Supplier;

/** Voluntary local observations, not an infection scan or a security certification. */
final class DeviceSecurityCheck {
    enum State { OBSERVED, REVIEW, UNKNOWN }
    static final class Finding {
        final State state; final String detail;
        Finding(State state, String detail) { this.state = state; this.detail = detail; }
    }
    static <T> T observe(Supplier<T> source) {
        try { return source.get(); } catch (RuntimeException e) { return null; }
    }
    static Finding lock(Boolean secure) {
        if (secure == null) return new Finding(State.UNKNOWN, "Verrouillage sécurisé non vérifiable.");
        return secure ? new Finding(State.OBSERVED, "Code, schéma ou mot de passe configuré pour cet utilisateur.")
                : new Finding(State.REVIEW, "Aucun verrouillage sécurisé détecté. Configurez un code ou un mot de passe.");
    }
    static Finding patch(String date, LocalDate today) {
        if (date == null || today == null || !date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return unknownPatch();
        LocalDate patch = observe(() -> LocalDate.parse(date));
        if (patch == null || patch.getYear() < 2015 || patch.isAfter(today)) return unknownPatch();
        long age = ChronoUnit.DAYS.between(patch, today);
        return new Finding(age > 90 ? State.REVIEW : State.OBSERVED,
                "Correctif déclaré : " + patch + " (" + age + " j). " +
                (age > 90 ? "Recherchez les mises à jour disponibles. " : "") +
                "Date indicative, sans preuve de couverture des vulnérabilités.");
    }
    // Android DevicePolicyManager.ENCRYPTION_STATUS_* public values.
    static Finding encryption(Integer status) {
        if (status == null) return new Finding(State.UNKNOWN, "État du chiffrement non vérifiable.");
        switch (status) {
            case 0: return new Finding(State.REVIEW, "Chiffrement déclaré non pris en charge. Vérifiez les paramètres de sécurité.");
            case 1: return new Finding(State.REVIEW, "Chiffrement déclaré inactif. Vérifiez les paramètres de sécurité.");
            case 2: return new Finding(State.REVIEW, "Activation du chiffrement signalée. Vérifiez son achèvement.");
            case 3: return new Finding(State.OBSERVED, "Chiffrement déclaré actif, sans précision sur la protection de la clé.");
            case 4: return new Finding(State.REVIEW, "Chiffrement déclaré actif, mais clé non protégée par les identifiants utilisateur. Vérifiez le verrouillage.");
            case 5: return new Finding(State.OBSERVED, "Chiffrement déclaré actif avec clé liée à l’utilisateur ou au profil.");
            default: return new Finding(State.UNKNOWN, "État du chiffrement non reconnu.");
        }
    }
    static Finding administrators(Boolean present) {
        if (present == null) return new Finding(State.UNKNOWN, "Administrateurs non vérifiables. Consultez les paramètres Android.");
        return present ? new Finding(State.REVIEW, "Au moins un administrateur actif signalé. Vérifiez son rôle ; une gestion professionnelle peut être légitime.")
                : new Finding(State.OBSERVED, "Aucun administrateur actif signalé pour cet utilisateur. Ce constat ne couvre pas tous les profils.");
    }
    static Finding accessibility(Integer enabled) {
        if (enabled == null || enabled < 0)
            return new Finding(State.UNKNOWN, "Services d’accessibilité non vérifiables. Consultez les paramètres Android.");
        if (enabled == 0)
            return new Finding(State.OBSERVED, "Aucun service d’accessibilité activé signalé pour cet utilisateur.");
        return new Finding(State.REVIEW, enabled + " service(s) d’accessibilité activé(s). Vérifiez que vous les reconnaissez. "
                + "Ces services peuvent être indispensables aux personnes en situation de handicap ; ne les désactivez pas sans raison.");
    }
    static Finding usbDebugging(Integer setting) {
        if (setting == null || (setting != 0 && setting != 1))
            return new Finding(State.UNKNOWN, "État du débogage USB non vérifiable.");
        return setting == 1
                ? new Finding(State.REVIEW, "Débogage USB signalé activé. Désactivez-le si vous n’en avez pas besoin.")
                : new Finding(State.OBSERVED, "Débogage USB signalé désactivé.");
    }
    private static String line(String label, Finding finding) {
        String state = finding.state == State.OBSERVED ? "Observé" : finding.state == State.REVIEW ? "À vérifier" : "Indéterminé";
        return label + " — " + state + " : " + finding.detail;
    }
    static String report(Boolean secure, String date, LocalDate today, Integer encryptionStatus, Boolean administratorsPresent) {
        return report(secure,date,today,encryptionStatus,administratorsPresent,null,null);
    }
    static String report(Boolean secure, String date, LocalDate today, Integer encryptionStatus,
                         Boolean administratorsPresent, Integer accessibilityCount, Integer usbDebuggingState) {
        return "Pépouz' — bilan de sécurité Android (format 2)\n"
                + "Observations locales — pas une analyse antivirus.\n\n"
                + line("Verrouillage", lock(secure)) + "\n\n"
                + line("Correctifs", patch(date, today)) + "\n\n"
                + line("Chiffrement", encryption(encryptionStatus)) + "\n\n"
                + line("Administration", administrators(administratorsPresent)) + "\n\n"
                + line("Accessibilité", accessibility(accessibilityCount)) + "\n\n"
                + line("Débogage USB", usbDebugging(usbDebuggingState))
                + "\n\nContrôles manuels : vérifiez les applications autorisées à installer des APK, les superpositions, les administrateurs et les applications par défaut dans les paramètres Android."
                + "\n\nAucun de ces indices ne prouve une infection. Périmètre limité aux informations accessibles au moment de la collecte.\n";
    }
    private static Finding unknownPatch() { return new Finding(State.UNKNOWN, "Date du correctif ou horloge non exploitable. Vérifiez les mises à jour dans Android."); }
}
