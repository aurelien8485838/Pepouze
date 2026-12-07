package fr.bloquepub.app;

/** Exhaustive candidate gate combinations; does not activate a resolver. */
public final class H4AdmissionTest {
    public static void main(String[] args) {
        int checks=0;
        for(int bits=0;bits<32;bits++) {
            boolean enabled=(bits&1)!=0, exceptions=(bits&2)!=0,
                policy=(bits&4)!=0, primary=(bits&8)!=0, backup=(bits&16)!=0;
            H4Admission.Outcome actual=H4Admission.evaluate(enabled,exceptions,policy,primary,backup);
            H4Admission.Outcome expected=!enabled?H4Admission.Outcome.DISABLED_BY_CHOICE:
                exceptions?H4Admission.Outcome.EXCEPTIONS_INCOMPATIBLE:
                !policy?H4Admission.Outcome.NOT_QUALIFIED:
                !(primary&&backup)?H4Admission.Outcome.NO_QUALIFIED_ROUTE:
                H4Admission.Outcome.ELIGIBLE_FOR_REVIEW;
            if(actual!=expected || (actual==H4Admission.Outcome.ELIGIBLE_FOR_REVIEW && bits!=29))
                throw new AssertionError("H4 admission combination "+bits);
            checks++;
        }
        System.out.println("H4 admission candidate : "+checks+" assertions OK");
    }
}
