package fr.bloquepub.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.HashSet;
import java.util.List;

/** Host recipe on acquired bytes, not a population efficacy or admission test. */
public final class LiveAdvertisingCandidateTest {
    public static void main(String[] args) throws Exception {
        if(args.length!=1) throw new IllegalArgumentException("candidate path required");
        var lines=Files.readAllLines(Path.of(args[0]),java.nio.charset.StandardCharsets.US_ASCII);
        if(lines.isEmpty() || !lines.get(0).equals(ScopedAdvertisingFeed.HEADER))
            throw new AssertionError("candidate header");
        Set<String> expected=new HashSet<>();
        for(String line:lines.subList(1,lines.size())) {
            if(!line.startsWith("e:") || !expected.add(line.substring(2)))
                throw new AssertionError("non-exact or duplicate");
        }
        var parsed=ScopedAdvertisingFeed.parse(Files.newInputStream(Path.of(args[0])));
        if(expected.isEmpty() || !parsed.exact.equals(expected) || !parsed.suffix.isEmpty())
            throw new AssertionError("scope mismatch");
        var index=parsed.index(Set.of());
        int positive=0, negative=0;
        for(String name:expected) {
            if(index.decision(name)!=FilterIndex.Decision.ADVERTISING) throw new AssertionError("missed rule");
            positive++;
            String child="pepouz-recipe."+name;
            if(child.length()<=253 && !expected.contains(child)){
                if(index.decision(child)!=FilterIndex.Decision.ALLOW) throw new AssertionError("scope broadened");
                negative++;
            }
        }
        for(String name:List.of("example.com","www.iana.org","service-public.fr","ameli.fr","franceconnect.gouv.fr")) {
            if(index.decision(name)!=FilterIndex.Decision.ALLOW) throw new AssertionError("essential control blocked");
            negative++;
        }
        String chosen=expected.stream().sorted().findFirst().orElseThrow();
        if(parsed.index(Set.of(chosen)).decision(chosen)!=FilterIndex.Decision.ALLOW)
            throw new AssertionError("exception ignored");
        System.out.println("Live Ads structural recipe: "+positive+" exact positives, "+negative+" negative scope/control decisions, one exception; no efficacy claim");
    }
}
