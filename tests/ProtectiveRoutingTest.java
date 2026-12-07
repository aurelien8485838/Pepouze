package fr.bloquepub.app;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/** 21f78 H4 activation with AR-5 (b): protective upstream selection, local security
 * exceptions honored upstream, explicit fallback, per-profile caches. Host JVM only. */
public final class ProtectiveRoutingTest {
    static int checks;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("routing "+checks);}
    static final String PROTECTIVE="https://security.cloudflare-dns.com/dns-query", STANDARD1="https://cloudflare-dns.com/dns-query", STANDARD2="https://dns.google/dns-query";
    public static void main(String[] args)throws Exception{
        byte[] q=DnsPolicyTest.query("site.example",1,7);
        List<String> calls=new ArrayList<>();
        // 1. Protective answers are final: success, block (0.0.0.0-style answer) or refusal.
        for(int code:new int[]{0,3,5,2}){
            calls.clear();Net.ProtectiveStatus.set(true);
            byte[] r=Net.resolveProtective(q,new Net.Budget(12000),(u,x,b)->{calls.add(u);return Dns.error(x,Dns.question(x),code);});
            ok((r[3]&15)==code&&calls.equals(List.of(PROTECTIVE))&&!Net.ProtectiveStatus.reduced());
        }
        // 2. Transport failure of the protective service: second protective try, then explicit fallback.
        calls.clear();
        byte[] r=Net.resolveProtective(q,new Net.Budget(12000),(u,x,b)->{calls.add(u);if(u.equals(PROTECTIVE))throw new IOException("down");return DnsPolicyTest.answer(x);});
        ok((r[3]&15)==0&&calls.equals(List.of(PROTECTIVE,PROTECTIVE,STANDARD1))&&Net.ProtectiveStatus.reduced());
        // Next protective answer clears the reduced state.
        Net.resolveProtective(q,new Net.Budget(12000),(u,x,b)->DnsPolicyTest.answer(x));
        ok(!Net.ProtectiveStatus.reduced());
        // An invalid protective response is a failure (never trusted), then fallback.
        calls.clear();
        Net.resolveProtective(q,new Net.Budget(12000),(u,x,b)->{calls.add(u);return u.equals(PROTECTIVE)?new byte[]{1,2,3}:DnsPolicyTest.answer(x);});
        ok(calls.get(2).equals(STANDARD1)&&Net.ProtectiveStatus.reduced());
        // 3. DNS4EU (excluded) and any other provider never appear in the production profile.
        for(String u:calls)ok(!u.contains("joindns4")&&(u.equals(PROTECTIVE)||u.equals(STANDARD1)||u.equals(STANDARD2)));
        // 4. Cancellation never becomes a fallback.
        calls.clear();
        try{Net.resolveProtective(q,new Net.Budget(12000),(u,x,b)->{calls.add(u);throw new InterruptedIOException("cancel");});ok(false);}
        catch(InterruptedIOException expected){ok(calls.size()==1);}
        // 5. Shared budget: an exhausted budget gives no extra standard request.
        AtomicLong now=new AtomicLong();calls.clear();
        try{Net.resolveProtective(q,new Net.Budget(1000,now::get),(u,x,b)->{calls.add(u);now.addAndGet(600_000_000L);throw new IOException("slow");});ok(false);}
        catch(IOException expected){ok(calls.size()<=2&&!calls.contains(STANDARD1));}

        // 6. DnsPolicy selects per query; local blocks never reach any upstream.
        Object gen=new Object();
        DnsPolicy.RuleView view=new DnsPolicy.RuleView(){public Object generation(){return gen;}
            public FilterIndex.Decision decision(String n){return n.equals("ads.example")?FilterIndex.Decision.ADVERTISING:FilterIndex.Decision.ALLOW;}};
        AtomicLong clock=new AtomicLong();
        int[] std={0},pro={0};
        Resolver standard=new Resolver(x->{std[0]++;return NetworkTest.answer(x,30);},clock::get,()->gen);
        Resolver protective=new Resolver(x->{pro[0]++;return NetworkTest.answer(x,30);},clock::get,()->gen);
        NetworkDiagnostics stats=new NetworkDiagnostics();
        Set<String> exceptions=new HashSet<>(List.of("allowed.example"));
        SecurityExemptions ex=new SecurityExemptions(()->"allowed.example",raw->exceptions);
        boolean[] cyber={true};
        java.util.function.Predicate<String> select=n->cyber[0]&&!ex.exempt(n);
        DnsPolicy.resolveCurrent(DnsPolicyTest.query("news.example",1,1),()->view,standard,protective,select,stats,0,clock::get);
        ok(pro[0]==1&&std[0]==0);
        DnsPolicy.resolveCurrent(DnsPolicyTest.query("cdn.allowed.example",1,2),()->view,standard,protective,select,stats,0,clock::get);
        ok(pro[0]==1&&std[0]==1); // exception (suffix) honored upstream
        byte[] blocked=DnsPolicy.resolveCurrent(DnsPolicyTest.query("ads.example",1,3),()->view,standard,protective,select,stats,0,clock::get);
        ok((blocked[3]&15)==3&&pro[0]==1&&std[0]==1);
        cyber[0]=false;
        DnsPolicy.resolveCurrent(DnsPolicyTest.query("news.example",1,4),()->view,standard,protective,select,stats,0,clock::get);
        ok(pro[0]==1&&std[0]==2); // cyberprotection off: standard, and the protective cache is not reused
        cyber[0]=true;
        DnsPolicy.resolveCurrent(DnsPolicyTest.query("news.example",1,5),()->view,standard,protective,select,stats,0,clock::get);
        ok(pro[0]==1&&std[0]==2); // protective cache hit, separate from standard
        // Historical signature: always standard.
        DnsPolicy.resolveCurrent(DnsPolicyTest.query("other.example",1,6),()->view,standard,stats,0,clock::get);
        ok(std[0]==3&&pro[0]==1);
        // Null protective resolver: standard even if selected.
        DnsPolicy.resolveCurrent(DnsPolicyTest.query("third.example",1,7),()->view,standard,null,n->true,stats,0,clock::get);
        ok(std[0]==4);

        // 7. Exemption matching: suffix, case, trailing dot, no partial label, empty/invalid.
        Set<String> set=new HashSet<>(List.of("example.com"));
        ok(SecurityExemptions.matches(set,"example.com")&&SecurityExemptions.matches(set,"a.b.EXAMPLE.com.")&&!SecurityExemptions.matches(set,"badexample.com"));
        ok(!SecurityExemptions.matches(set,"com")&&!SecurityExemptions.matches(set,null)&&!SecurityExemptions.matches(Collections.emptySet(),"example.com"));
        int[] parses={0};String[] raw={"a.example"};
        SecurityExemptions cache=new SecurityExemptions(()->raw[0],v->{parses[0]++;return v.isEmpty()?Collections.<String>emptySet():new HashSet<>(Arrays.asList(v.split(",")));});
        ok(cache.exempt("x.a.example")&&cache.exempt("a.example")&&parses[0]==1);
        raw[0]="b.example";ok(!cache.exempt("a.example")&&cache.exempt("b.example")&&parses[0]==2);
        raw[0]=null;ok(!cache.exempt("b.example"));
        System.out.println("Protective routing: "+checks+" assertions OK");
    }
}
