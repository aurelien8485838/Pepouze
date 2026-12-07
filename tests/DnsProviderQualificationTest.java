package fr.bloquepub.app;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
public final class DnsProviderQualificationTest {
    static int checks;
    static void ok(boolean b){if(!b)throw new AssertionError("Qualification #"+checks);checks++;}
    public static void main(String[] args)throws Exception{
        for(Net.DnsProfile profile:Net.DnsProfile.values())for(boolean secondary:new boolean[]{false,true}){
            byte[] q=DnsProviderQualification.query("example.com",1,42);byte[] good=NetworkTest.answer(q,10);
            AtomicInteger calls=new AtomicInteger();AtomicLong clock=new AtomicLong();Net.Budget budget=new Net.Budget(12000,clock::get);
            String expected=profile==Net.DnsProfile.STANDARD?(secondary?"https://dns.google/dns-query":"https://cloudflare-dns.com/dns-query"):(secondary?"https://protective.joindns4.eu/dns-query":"https://security.cloudflare-dns.com/dns-query");
            ok(Net.probeEndpoint(q,profile,secondary,budget,(url,query,b)->{calls.incrementAndGet();ok(url.equals(expected));ok(query==q&&b==budget);return good;})==good);ok(calls.get()==1);
            calls.set(0);try{Net.probeEndpoint(q,profile,secondary,budget,(url,query,b)->{calls.incrementAndGet();throw new IOException();});throw new AssertionError();}catch(IOException e){ok(calls.get()==1);}
            calls.set(0);try{Net.probeEndpoint(q,profile,secondary,budget,(url,query,b)->{calls.incrementAndGet();return new byte[0];});throw new AssertionError();}catch(IOException e){ok(calls.get()==1);}
            ok(DnsProviderQualification.describe(q,good).equals("0\t0\t1\t0\t1\t0"));
            java.util.Arrays.fill(good,good.length-4,good.length,(byte)0);ok(DnsProviderQualification.describe(q,good).equals("0\t0\t1\t1\t0\t0"));
            ok(DnsProviderQualification.describe(q,Dns.error(q,Dns.question(q),3)).equals("3\t0\t0\t0\t0\t0"));
            // Valid envelope with wrong A RDATA length is rejected by probe reporting.
            byte[] malformed=java.util.Arrays.copyOf(good,good.length-1);Dns.put(malformed,q.length+10,3);ok(Dns.validResponse(q,malformed));
            try{DnsProviderQualification.describe(q,malformed);throw new AssertionError();}catch(IOException e){ok(true);}
        }
        byte[] q6=DnsProviderQualification.query("test.joindns4.eu",28,65535);ok(Dns.question(q6).name.equals("test.joindns4.eu"));ok(Dns.u16(q6,q6.length-4)==28);ok(Dns.u16(q6,0)==65535);
        try{DnsProviderQualification.query("private.example",1,0);throw new AssertionError();}catch(IllegalArgumentException e){ok(true);}
        try{DnsProviderQualification.query("example.com",255,0);throw new AssertionError();}catch(IllegalArgumentException e){ok(true);}
        System.out.println("DNS provider qualification: "+checks+" assertions OK (fixed public names, one endpoint, aggregate response)");
    }
}
