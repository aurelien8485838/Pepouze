package fr.bloquepub.app;

/** Candidate admission policy only. No DNS I/O, no runtime activation. */
final class H4Admission {
    // Build-reviewed evidence only. Keep the candidate off until BOTH providers,
    // policy and Android routing are qualified; no remote or preference override.
    static final boolean APPROVED_ROUTE = false;
    private H4Admission() {}
    static Resolver.Upstream tunnelUpstream(boolean securityRequested, boolean exceptionsPresent)
            throws java.io.IOException {
        if (!APPROVED_ROUTE || !securityRequested) return Net::resolve;
        // An approved route must not silently downgrade when exceptions change.
        if (exceptionsPresent) return q->{throw new java.io.IOException("Exceptions DNS incompatibles");};
        return Net.protectiveUpstream(evaluateV12(true,false,true,true,true,true));
    }
    enum Outcome {
        DISABLED_BY_CHOICE, EXCEPTIONS_INCOMPATIBLE, NOT_QUALIFIED,
        NO_QUALIFIED_ROUTE, ELIGIBLE_FOR_REVIEW
    }
    /** Global exception guard: a hidden upstream alias can be blocked before
     * local inspection. Never bypass an upstream refusal per domain. */
    static Outcome evaluate(boolean securityEnabled, boolean exceptionsPresent,
                            boolean policyQualified, boolean primaryQualified,
                            boolean independentBackupQualified) {
        if (!securityEnabled) return Outcome.DISABLED_BY_CHOICE;
        if (exceptionsPresent) return Outcome.EXCEPTIONS_INCOMPATIBLE;
        if (!policyQualified) return Outcome.NOT_QUALIFIED;
        if (!primaryQualified || !independentBackupQualified) return Outcome.NO_QUALIFIED_ROUTE;
        return Outcome.ELIGIBLE_FOR_REVIEW;
    }

    /** V1.2 corrected by PO: both independent secure providers are mandatory,
     * and routing must be qualified against silent unfiltered fallback.
     * Eligibility for review only, never runtime activation. */
    static Outcome evaluateV12(boolean securityEnabled, boolean exceptionsPresent,
                               boolean policyQualified, boolean primaryQualified,
                               boolean independentBackupQualified,
                               boolean failClosedRoutingQualified) {
        Outcome baseline = evaluate(securityEnabled, exceptionsPresent, policyQualified,
                                    primaryQualified, independentBackupQualified);
        if (baseline != Outcome.ELIGIBLE_FOR_REVIEW) return baseline;
        return failClosedRoutingQualified ? Outcome.ELIGIBLE_FOR_REVIEW : Outcome.NO_QUALIFIED_ROUTE;
    }
}
