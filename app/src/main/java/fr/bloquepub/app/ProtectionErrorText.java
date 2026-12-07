package fr.bloquepub.app;

/** User-facing text for each closed protection error: one short sentence and the useful action. */
final class ProtectionErrorText {
    static int message(ProtectionError.Code code) {
        if (code == null) throw new IllegalArgumentException();
        switch (code) {
            case START_FAILED: return R.string.ui_error_start_failed;
            case INTERRUPTED: return R.string.ui_error_interrupted;
            case AUTO_START_UNAVAILABLE: return R.string.ui_error_auto_start;
            case RESUME_UNAVAILABLE: return R.string.ui_error_resume;
            case CHOICE_NOT_SAVED: return R.string.ui_error_choice_not_saved;
            case VPN_REVOKED: return R.string.ui_vpn_conflict;
            default: return R.string.ui_error_unknown;
        }
    }
    /** Home incident detail: the specific cause, or the generic guidance when unknown. */
    static int incident(ProtectionError.Code code) {
        return code == null || code == ProtectionError.Code.UNKNOWN ? R.string.brand_error_detail : message(code);
    }
    private ProtectionErrorText() {}
}
