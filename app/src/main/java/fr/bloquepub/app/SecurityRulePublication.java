package fr.bloquepub.app;

import java.io.IOException;
import java.util.*;

/** Experimental generation gate for the future DNS integration. No Android I/O.
 * All baseline/exception changes must use this gate before building new rules. */
final class SecurityRulePublication {
    enum Protection {
        NOT_CONFIGURED, BASE_ONLY, ACTIVE, EXPIRED, CLOCK_INVALID, DISABLED, UNAVAILABLE;
        String description() {
            switch(this) {
                case ACTIVE: return "Active (liste authentifiée)";
                case EXPIRED: return "Indisponible : liste expirée";
                case CLOCK_INVALID: return "Indisponible : horloge incohérente";
                case DISABLED: return "Désactivée";
                case NOT_CONFIGURED: return "Non configurée : aucune source approuvée";
                case UNAVAILABLE: return "Indisponible : liste fraîche authentifiée non attestée";
                default: return "Inactive : filtrage historique seul";
            }
        }
        /** Short, human-facing summary; technical report wording remains in description(). */
        String homeDescription() {
            switch(this) {
                case ACTIVE: return "Liste de sécurité vérifiée : filtrage actif.";
                case EXPIRED: return "Indisponible : la liste de sécurité est expirée.";
                case CLOCK_INVALID: return "Indisponible : vérifiez la date et l’heure du téléphone.";
                case DISABLED: return "Désactivé.";
                case NOT_CONFIGURED: return "Non activé : aucune liste de sécurité approuvée.";
                case UNAVAILABLE: return "Indisponible : aucune liste de sécurité récente et vérifiée.";
                default: return "Inactif : seul le filtrage habituel est disponible.";
            }
        }
    }
    static final class State implements DnsPolicy.RuleView {
        final FilterIndex index;
        final Object generation = new Object();
        final SecurityFeedManifest manifest;
        final Protection protection;
        final boolean loaded, downloaded;
        private State(FilterIndex index, SecurityFeedManifest manifest, Protection protection, boolean loaded, boolean downloaded) {
            this.index = index; this.manifest = manifest; this.protection = protection;
            this.loaded = loaded; this.downloaded = downloaded;
        }
        static State plain(FilterIndex index, boolean loaded, boolean downloaded) {
            return new State(index,null,Protection.NOT_CONFIGURED,loaded,downloaded);
        }
        String protectionText(){return protection.description();}
        /** A published index does not establish that the VPN is actually filtering traffic. */
        String homeProtectionText(boolean tunnelReady){
            if(protection==Protection.ACTIVE&&!tunnelReady)
                return "Liste de sécurité vérifiée. Protection non confirmée : filtrage arrêté ou limité.";
            return protection.homeDescription();
        }
        public Object generation(){return generation;}
        public boolean blocked(String name){return index.blocked(name);}

    }
    // The generation identity does not retain large rule sets or the previous index.
    static final class Generation {
        private Generation() {}
    }
    /** Temporary immutable inputs bound to a pending or installed baseline generation. */
    static final class Inputs {
        private final Generation generation;
        final Set<String> deny, allow;
        final boolean downloaded;
        private final FilterIndex baseline;
        private Inputs(Generation generation, Set<String> deny, Set<String> allow, boolean downloaded) {
            this.generation = generation; this.deny = deny; this.allow = allow; this.downloaded = downloaded;
            this.baseline=new FilterIndex(deny,allow);
        }
    }
    private final SecurityFeedCoordinator.Trust trust;
    private SecurityFeedManifest accepted;
    private Generation generation = new Generation();
    private boolean ready;
    private State baseline = new State(new FilterIndex(Collections.emptySet(), Collections.emptySet()), null,Protection.BASE_ONLY,false,false);
    private volatile State state = baseline;
    private long observedTime = -1;

    SecurityRulePublication(String source, String endpoint, java.security.PublicKey key) throws IOException {
        this.trust = new SecurityFeedCoordinator.Trust(source, endpoint, key);
    }

    void requireTrust(SecurityFeedCoordinator.Trust candidate) throws IOException {
        if (!trust.matches(candidate)) throw new IOException("Untrusted security publication");
    }

    /** Raw snapshot for host diagnostics only; decisions must use current(now). */
    State current() { return state; }

    /** Expire to the exact baseline; do not automatically restore a removed list after a clock rollback. */
    synchronized State current(java.util.function.LongSupplier clock) { return current(clock.getAsLong()); }
    synchronized State current(long now) {
        if (now < 0 || now < observedTime) { dropProtection(Protection.CLOCK_INVALID); return state; }
        observedTime = now;
        if (state.manifest != null && state.manifest.expires() <= now) dropProtection(Protection.EXPIRED);
        return state;
    }

    // A fresh token on every transition avoids an A -> B -> A generation reuse.
    private void dropProtection(Protection reason) {
        if (state.manifest != null) state = new State(baseline.index, null, reason,baseline.loaded,baseline.downloaded);
    }

    /** Explicit disable invalidates outstanding candidates; never an implicit baseline update. */
    synchronized void disableProtection() {
        generation = new Generation(); ready = false;
        dropProtection(Protection.DISABLED);
    }

    /** Invalidate pending candidates before an advertising/exception change is prepared.
     * Keep serving the last complete state until its replacement is available. */
    synchronized Generation beginBaseChange() {
        generation = new Generation(); ready = false; return generation;
    }

    /** Build outside the publication monitor; reject a superseded baseline on commit.
     * Caller supplies exclusive, normalized parsed rules including all exceptions. */
    Inputs installBase(Generation expected, Set<String> deny, Set<String> allow) throws IOException {
        synchronized(this) {
            requirePending(expected);
            if(state.manifest!=null) throw new IOException("Protected baseline requires atomic replacement");
        }
        Inputs inputs=prepareBase(expected,deny,allow,false);
        installBase(inputs,Protection.BASE_ONLY);
        return inputs;
    }

    /** Commit a previously prepared baseline, only when no active protection would be lost.
     * The prebuilt fallback index belongs to the exact immutable input generation. */
    synchronized void installBase(Inputs inputs,Protection reason)throws IOException {
        RuleParser.checkInterrupted();
        requirePending(inputs.generation);
        if(state.manifest!=null) throw new IOException("Protected baseline requires atomic replacement");
        if(reason!=Protection.BASE_ONLY&&reason!=Protection.UNAVAILABLE) throw new IOException("Invalid baseline status");
        baseline=new State(inputs.baseline,null,reason,true,inputs.downloaded);
        state=baseline;ready=true;
    }

    private void requirePending(Generation expected)throws IOException {
        if(expected!=generation||ready)throw new IOException("Baseline superseded or already installed");
    }

    /** Prepare a new baseline without dropping the previously published protection. */
    Inputs prepareBase(Generation expected, Set<String> deny, Set<String> allow) throws IOException {
        return prepareBase(expected,deny,allow,false);
    }
    Inputs prepareBase(Generation expected, Set<String> deny, Set<String> allow,boolean downloaded) throws IOException {
        RuleParser.checkInterrupted();
        synchronized(this){requirePending(expected);}
        if (deny.size() > RuleParser.MAX_RULES || allow.size() > RuleParser.MAX_RULES)
            throw new IOException("Baseline too large");
        Inputs inputs = new Inputs(expected, Collections.unmodifiableSet(new HashSet<>(deny)),
                Collections.unmodifiableSet(new HashSet<>(allow)),downloaded);
        RuleParser.checkInterrupted();
        synchronized (this) { requirePending(expected); }
        return inputs;
    }

    synchronized void validateProtectedBase(Inputs inputs,SecurityFeedCoordinator.Candidate candidate,java.util.function.LongSupplier clock)throws IOException {
        RuleParser.checkInterrupted();
        if(inputs==null||candidate==null||candidate.inputs!=inputs)throw new IOException("Invalid protected baseline");
        requireTrust(candidate.trust);
        long now=clock.getAsLong();
        RuleParser.checkInterrupted();
        requirePending(inputs.generation);
        validate(candidate.manifest,now);
    }

    synchronized void installProtectedBase(Inputs inputs,SecurityFeedCoordinator.Candidate candidate,java.util.function.LongSupplier clock)throws IOException {
        validateProtectedBase(inputs,candidate,clock);
        baseline=new State(inputs.baseline,null,Protection.BASE_ONLY,true,inputs.downloaded);
        state=new State(candidate.index,candidate.manifest,Protection.ACTIVE,true,inputs.downloaded);
        accepted=candidate.manifest;ready=true;
    }

    synchronized void requireInstalled(Inputs inputs)throws IOException {
        if(!ready||inputs==null||inputs.generation!=generation)
            throw new IOException("Security candidate baseline superseded");
    }

    /** Only the coordinator can construct a candidate bound to these exact inputs.
     * Called under its operation lock. No I/O or large allocation under this monitor. */
    synchronized void publish(Inputs inputs, SecurityFeedCoordinator.Candidate candidate, java.util.function.LongSupplier clock) throws IOException {
        publish(inputs,candidate,clock.getAsLong());
    }
    synchronized void publish(Inputs inputs, SecurityFeedCoordinator.Candidate candidate, long now) throws IOException {
        RuleParser.checkInterrupted();
        if (!ready || inputs == null || inputs.generation != generation || candidate == null || candidate.inputs != inputs)
            throw new IOException("Security candidate baseline superseded");
        requireTrust(candidate.trust);
        SecurityFeedManifest m = candidate.manifest;
        validate(m, now);
        state = new State(candidate.index, m,Protection.ACTIVE,baseline.loaded,baseline.downloaded);
        accepted = m;
    }

    private void validate(SecurityFeedManifest m, long now) throws IOException {
        if (now < observedTime) throw new IOException("Security clock regressed");
        SecurityFeedManifest.requireFresh(m.expires(),now);
        if (!trust.source.equals(m.source()) || (accepted != null && (m.sequence() < accepted.sequence() ||
                (m.sequence() == accepted.sequence() && (m.expires() != accepted.expires() ||
                        m.length() != accepted.length() || !java.security.MessageDigest.isEqual(m.digest(), accepted.digest()))))))
            throw new IOException("Security candidate superseded or wrong source");
        observedTime = now;
    }
}
