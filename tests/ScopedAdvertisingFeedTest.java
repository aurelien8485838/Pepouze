package fr.bloquepub.app;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Set;
public final class ScopedAdvertisingFeedTest {
    static ByteArrayInputStream bytes(String s){return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));}
    static void reject(String s)throws Exception{try{ScopedAdvertisingFeed.read(bytes(s),Set.of());throw new AssertionError("accepted invalid format");}catch(IOException expected){}}
    public static void main(String[] args)throws Exception{
        String h="pepouz:ads:scope:v1\n",body=h+"e:ads.test\ne:child.ads.test\ns:suffix.test\ne:safe.test\n";
        ScopedAdvertisingFeed.Parsed parsed=ScopedAdvertisingFeed.parse(bytes(body));
        if(!parsed.exact.equals(Set.of("ads.test","child.ads.test","safe.test"))||!parsed.suffix.equals(Set.of("suffix.test")))throw new AssertionError("scope lost");
        try{parsed.exact.add("injected.test");throw new AssertionError("mutable exact");}catch(UnsupportedOperationException expected){}
        try{parsed.suffix.clear();throw new AssertionError("mutable suffix");}catch(UnsupportedOperationException expected){}
        FilterIndex i=parsed.index(Set.of("safe.test"));
        if(!parsed.index(Set.of()).blocked("safe.test"))throw new AssertionError("exceptions persisted across indexes");
        if(!i.blocked("ads.test")||!i.blocked("child.ads.test")||i.blocked("x.ads.test")||i.blocked("x.child.ads.test")||!i.blocked("x.suffix.test")||i.blocked("safe.test"))throw new AssertionError("scope");
        try{SecurityDomainFeed.read(bytes(body));throw new AssertionError("legacy accepted scoped body");}catch(IOException expected){}
        for(String bad:new String[]{"",h,h+"ads.test\n",h+"x:ads.test\n",h+"e:ADS.test\n",h+"e:ads.test.\n",h+"e:ads_test.test\n",h+"e:ads.123\n",h+"e:ads.test",h+"e:ads.test\ne:ads.test\n",h+"e:ads.test\r\n",h+"e:é.test\n",h+"\n"})reject(bad);
        StringBuilder many=new StringBuilder(h);for(int n=0;n<=100000;n++)many.append("e:a").append(n).append(".test\n");reject(many.toString());
        Thread.currentThread().interrupt();try{reject(body);}finally{Thread.interrupted();}
        System.out.println("Scoped feed: scope, legacy rejection, malformed input, capacity and cancellation passed");
    }
}
