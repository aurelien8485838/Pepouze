package fr.bloquepub.app;

import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/** 21f78: local security exceptions applied to the upstream choice with the filter's suffix
 * semantics (an exception for example.com also covers its subdomains). Exceptions are read
 * from the confirmed choice, not from the index, so they still apply when the security list
 * has expired. Recomputed only when the confirmed raw value changes. */
final class SecurityExemptions {
    private final Supplier<String> raw;
    private final Function<String,Set<String>> parse;
    private String lastRaw;
    private Set<String> names=Collections.emptySet();
    /** parse: Rules::securityExceptionSet in the app (invalid input grants no exception). */
    SecurityExemptions(Supplier<String> raw,Function<String,Set<String>> parse){this.raw=raw;this.parse=parse;}
    synchronized boolean exempt(String name){
        String current=raw.get();
        if(current!=lastRaw&&(current==null||!current.equals(lastRaw))){
            names=current==null?Collections.<String>emptySet():parse.apply(current);lastRaw=current;
        }
        return matches(names,name);
    }
    static boolean matches(Set<String> exceptions,String name){
        if(name==null||exceptions.isEmpty())return false;
        String n=name.toLowerCase(Locale.ROOT);
        if(n.endsWith("."))n=n.substring(0,n.length()-1);
        for(int i=-1;;){
            String candidate=n.substring(i+1);
            if(exceptions.contains(candidate))return true;
            i=n.indexOf('.',i+1);
            if(i<0)return false;
        }
    }
}
