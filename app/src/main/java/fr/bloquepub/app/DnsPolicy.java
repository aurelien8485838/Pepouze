package fr.bloquepub.app;

import java.io.IOException;
import java.util.List;
import java.util.Collections;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Shared UDP/TCP policy. No query history, no platform dependency. */
final class DnsPolicy {
    private DnsPolicy() {}
    /** One immutable index and its identity, never two independently sampled values. */
    interface RuleView {
        Object generation();
        FilterIndex.Decision decision(String name);
        default boolean blocked(String name){return decision(name)!=FilterIndex.Decision.ALLOW;}
    }

    /** Classify each reachable target independently; security wins on a chain overlap. */
    static FilterIndex.Decision aliasDecision(List<String> targets,RuleView rules){
        FilterIndex.Decision result=FilterIndex.Decision.ALLOW;
        for(String target:targets){
            FilterIndex.Decision next=rules.decision(target);
            if(next==FilterIndex.Decision.SECURITY)return next;
            if(next==FilterIndex.Decision.ADVERTISING)result=next;
        }
        return result;
    }

    /** Production path: bind both cache/upstream and final decision to one rule generation.
     * A change that now denies returns NXDOMAIN; any other change requires a client retry.
     * No lock is held during network I/O or TUN output. */
    static byte[] resolveCurrent(byte[] query, Supplier<? extends RuleView> rules, Resolver resolver,
                                 NetworkDiagnostics stats, int channel, LongSupplier clock) throws IOException {
        return resolveCurrent(query,rules,resolver,null,name->false,stats,channel,clock);
    }
    /** 21f78 (H4, AR-5): an allowed query uses the protective upstream only when the caller's
     * selector says so (cyberprotection chosen and the name is not a local security exception).
     * Each profile has its own Resolver, hence its own cache and health. A protective upstream
     * answer is never counted as a local decision. */
    static byte[] resolveCurrent(byte[] query, Supplier<? extends RuleView> rules, Resolver standard, Resolver protective,
                                 Predicate<String> useProtective, NetworkDiagnostics stats, int channel, LongSupplier clock) throws IOException {
        long start=clock.getAsLong(); FilterIndex.Decision decision=FilterIndex.Decision.ALLOW; boolean failed=true;
        try {
            Dns.Question q=Dns.question(query);
            if(q==null)throw new IOException("Requête DNS invalide");
            final Resolver resolver=protective!=null&&useProtective.test(q.name)?protective:standard;
            Object generation;
            {
                RuleView initial=rules.get();
                generation=initial.generation();
                decision=initial.decision(q.name);
            }
            byte[] response;
            if(decision!=FilterIndex.Decision.ALLOW)response=Dns.error(query,q,3);
            else {
                try {response=resolver.resolve(query,generation);}
                catch(Resolver.RulesChangedException changed){
                    decision=rules.get().decision(q.name);
                    if(decision==FilterIndex.Decision.ALLOW)throw changed;
                    failed=false;
                    return Dns.error(query,q,3);
                }
            }
            // Parse before sampling the final index. The ordinary no-alias path
            // keeps the original number of generation reads, with no new lock.
            List<String> targets=Collections.emptyList();
            if(decision==FilterIndex.Decision.ALLOW){
                try{targets=Dns.reachableAliases(response,q);}
                catch(IOException invalid){resolver.discardRejectedAnswer(query,generation);throw invalid;}
            }
            RuleView latest=rules.get();
            if(latest.generation()!=generation){
                decision=latest.decision(q.name);
                if(decision==FilterIndex.Decision.ALLOW)throw new Resolver.RulesChangedException();
                response=Dns.error(query,q,3);
            }
            else if(!targets.isEmpty()){
                decision=aliasDecision(targets,latest);
                RuleView confirmed=rules.get();
                if(confirmed.generation()!=generation){
                    decision=confirmed.decision(q.name);
                    if(decision==FilterIndex.Decision.ALLOW)throw new Resolver.RulesChangedException();
                }
                if(decision!=FilterIndex.Decision.ALLOW)response=Dns.error(query,q,3);
            }
            failed=response==null||response.length<12||(response[3]&15)==2||(response[3]&15)==5;
            return response;
        } finally {stats.completeClassified(channel,decision,failed,clock.getAsLong()-start);}
    }

    static byte[] resolve(byte[] query, Predicate<String> blocked, Resolver resolver,
                          NetworkDiagnostics stats, int channel, LongSupplier clock) throws IOException {
        long start=clock.getAsLong(); boolean denied=false, failed=true;
        try {
            Dns.Question q=Dns.question(query);
            if(q==null)throw new IOException("Requête DNS invalide");
            denied=blocked.test(q.name);
            byte[] response;
            if(denied)response=Dns.error(query,q,3);
            else {
                try {response=resolver.resolve(query);}
                catch(Resolver.RulesChangedException changed){
                    // Discard the old-generation answer. If the current policy now
                    // denies the domain, return that decision instead of SERVFAIL.
                    denied=blocked.test(q.name);
                    if(!denied)throw changed;
                    failed=false;
                    return Dns.error(query,q,3);
                }
                // A new filter snapshot can become active during HTTPS I/O. Recheck
                // before returning the answer (including a cache hit). No atomicity
                // is claimed between this decision and the later TUN write.
                denied=blocked.test(q.name);
                if(denied)response=Dns.error(query,q,3);
            }
            failed=response==null||response.length<12||(response[3]&15)==2||(response[3]&15)==5;
            return response;
        } finally {stats.complete(channel,denied,failed,clock.getAsLong()-start);}
    }
}
