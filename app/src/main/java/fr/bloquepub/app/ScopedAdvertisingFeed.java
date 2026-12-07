package fr.bloquepub.app;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Candidate wire grammar, not yet admitted by the signed production pipeline.
 * Every rule has an explicit scope; the legacy strict domain reader rejects this format. */
final class ScopedAdvertisingFeed {
    static final int MAX_RULES=100000;
    static final String HEADER="pepouz:ads:scope:v1";
    private ScopedAdvertisingFeed() {}
    /** Immutable scoped rules, suitable for carrying verified data without losing scope. */
    static final class Parsed {
        final Set<String> exact,suffix;
        private Parsed(Set<String> exact,Set<String> suffix){
            this.exact=Collections.unmodifiableSet(exact);
            this.suffix=Collections.unmodifiableSet(suffix);
        }
        FilterIndex index(Set<String> exceptions)throws IOException {
            if(exceptions.size()>RuleParser.MAX_RULES)throw new IOException("Too many exceptions");
            return FilterIndex.withExactAdvertising(suffix,exceptions,exact);
        }
    }
    /** Decode only the authenticated advertising family. Legacy suffix bodies remain compatible. */
    static Parsed signed(byte[] body)throws IOException {
        byte[] header=(HEADER+"\n").getBytes(StandardCharsets.US_ASCII);
        boolean scoped=body.length>=header.length;
        for(int i=0;scoped&&i<header.length;i++)scoped=body[i]==header[i];
        if(scoped)return parse(new ByteArrayInputStream(body));
        return new Parsed(Collections.emptySet(),SecurityDomainFeed.read(new ByteArrayInputStream(body)));
    }
    static FilterIndex read(InputStream input,Set<String> exceptions)throws IOException {
        return parse(input).index(exceptions);
    }
    static Parsed parse(InputStream input)throws IOException {
        Set<String> exact=new HashSet<>(),suffix=new HashSet<>();
        try(InputStream in=new BufferedInputStream(input)) {
            byte[] line=new byte[255]; int used=0,total=0; boolean header=false;
            while(true){
                RuleParser.checkInterrupted();
                int b=in.read();
                if(b<0){if(used!=0)throw new IOException("Missing final newline");break;}
                if(++total>SecurityDomainFeed.MAX_BYTES)throw new IOException("Advertising feed too large");
                if(b=='\n'){
                    String text=new String(line,0,used,StandardCharsets.US_ASCII);used=0;
                    if(!header){if(!HEADER.equals(text))throw new IOException("Wrong scoped format");header=true;continue;}
                    if(text.length()<3||text.charAt(1)!=':')throw new IOException("Missing rule scope");
                    String name=text.substring(2),canonical=RuleParser.domain(name);
                    if(canonical==null||!name.equals(canonical)||name.indexOf('_')>=0||name.charAt(name.lastIndexOf('.')+1)<'a'||name.charAt(name.lastIndexOf('.')+1)>'z')throw new IOException("Invalid domain");
                    Set<String> target;
                    if(text.charAt(0)=='e')target=exact;else if(text.charAt(0)=='s')target=suffix;else throw new IOException("Unknown scope");
                    if(!target.add(name)||(long)exact.size()+suffix.size()>MAX_RULES)throw new IOException("Duplicate or excessive rules");
                }else{if(b<32||b>126||used==line.length)throw new IOException("Invalid scoped line");line[used++]=(byte)b;}
            }
        }
        if(exact.isEmpty()&&suffix.isEmpty())throw new IOException("Empty scoped feed");
        return new Parsed(exact,suffix);
    }
}
