package fr.bloquepub.app;

/** Candidate admission policy only. No DNS I/O, no runtime activation. */
final class H4Admission {
    private H4Admission() {}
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
