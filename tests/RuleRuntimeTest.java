package fr.bloquepub.app;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Tests both the actual unconfigured runtime and the future trusted-provider lifecycle. */
public final class RuleRuntimeTest {
    private static int checks;
    interface Attempt {void run()throws Exception;}
    private static void ok(boolean b){if(!b)throw new AssertionError("runtime "+(checks+1));checks++;}
    private static void reject(Attempt attempt)throws Exception{
        try{attempt.run();throw new AssertionError("Expected rejection");}catch(IOException expected){ok(true);}
    }
    public static void main(String[] args)throws Exception {
        for(SecurityRulePublication.Protection protection:SecurityRulePublication.Protection.values()){
            String summary=protection.homeDescription();
            ok(!summary.isBlank());
            ok(summary.startsWith("Liste de sécurité vérifiée : filtrage actif")== (protection==SecurityRulePublication.Protection.ACTIVE));
        }
        RuleRuntime plain=new RuleRuntime();
        SecurityRulePublication.State initial=plain.current();
        ok(!initial.loaded&&!initial.downloaded&&initial.protection==SecurityRulePublication.Protection.NOT_CONFIGURED);
        reject(()->plain.replaceBase(Set.of("ads.example"),Set.of(),false,()->{throw new IOException("write failed");}));
        ok(plain.current()==initial);
        plain.replaceBase(Set.of("ads.example","allowed.example"),Set.of("allowed.example"),true,()->ok(plain.current()==initial));
        SecurityRulePublication.State base=plain.current();
        ok(base.loaded&&base.downloaded&&base.blocked("ads.example")&&!base.blocked("allowed.example"));
        ok(base.generation()!=initial.generation());
        ok(base.protectionText().contains("aucune source approuvée"));
        ok(base.homeProtectionText(true).equals("Non activé : aucune liste de sécurité approuvée."));
        ok(base.homeProtectionText(false).equals(base.homeProtectionText(true)));
        Thread.currentThread().interrupt();
        try{reject(()->plain.replaceBase(Set.of(),Set.of(),true,()->{throw new AssertionError("cancelled write");}));}
        finally{Thread.interrupted();}
        ok(plain.current()==base);
        reject(()->plain.replaceBase(Set.of(),Set.of(),false,()->plain.replaceBase(Set.of(),Set.of(),false,()->{})));
        ok(plain.current()==base);

        Path dir=Files.createTempDirectory("rule-runtime-test");
        try {
            KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);KeyPair k=generator.generateKeyPair();
            String endpoint="https://feed.example/list";
            AtomicLong now=new AtomicLong(100);
            RuleRuntime runtime=new RuleRuntime(dir,"synthetic",endpoint,k.getPublic(),now::get);
            AtomicInteger writes=new AtomicInteger();
            runtime.replaceBase(Set.of("ads.example"),Set.of(),false,writes::incrementAndGet);
            SecurityRulePublication.State fallback=runtime.current();
            ok(fallback.loaded&&!fallback.downloaded&&fallback.blocked("ads.example"));
            ok(fallback.protection==SecurityRulePublication.Protection.UNAVAILABLE);
            ok(writes.get()==1);
            byte[] body="malware.example\nother.example\n".getBytes(StandardCharsets.US_ASCII);
            SecurityFeedCoordinator feed=new SecurityFeedCoordinator(dir,"synthetic",endpoint,k.getPublic(),Set.of(),Set.of(),now::get,(u,m)->body);
            feed.update("synthetic",1,200,body.length,SecurityFeedStoreTest.hash(body),SecurityFeedStoreTest.sign(k,1,200,body));
            runtime.replaceBase(Set.of("ads.example"),Set.of(),true,()->{
                ok(runtime.current()==fallback);writes.incrementAndGet();
            });
            SecurityRulePublication.State active=runtime.current();
            ok(active.loaded&&active.downloaded&&active.protection==SecurityRulePublication.Protection.ACTIVE);
            ok(active.blocked("ads.example")&&active.blocked("malware.example")&&active.blocked("other.example"));
            ok(active.manifest.sequence()==1&&writes.get()==2&&active.generation()!=fallback.generation());
            ok(active.homeProtectionText(true).equals("Liste de sécurité vérifiée : filtrage actif."));
            ok(active.protectionText().equals("Active (liste authentifiée)"));
            ok(active.homeProtectionText(false).contains("non confirmée"));
            ok(!active.homeProtectionText(false).equals(active.homeProtectionText(true)));
            ok(active.homeProtectionText(false).contains("filtrage arrêté ou limité"));
            // Failed persistence must not change a published state or retry the callback.
            reject(()->runtime.replaceBase(Set.of("newads.example"),Set.of(),true,()->{writes.incrementAndGet();throw new IOException("write failed");}));
            ok(runtime.current()==active&&writes.get()==3);
            // Readers keep serving the previous complete state during replacement and I/O.
            CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
            ExecutorService pool=Executors.newSingleThreadExecutor();
            try {
                Future<?> f=pool.submit(()->{runtime.replaceBase(Set.of("newads.example"),Set.of("malware.example"),false,()->{
                    writes.incrementAndGet();entered.countDown();
                    try{if(!release.await(3,TimeUnit.SECONDS))throw new IOException("test timeout");}
                    catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException();}
                });return null;});
                ok(entered.await(3,TimeUnit.SECONDS));ok(runtime.current()==active);
                release.countDown();f.get(3,TimeUnit.SECONDS);
            }finally{release.countDown();pool.shutdownNow();}
            SecurityRulePublication.State next=runtime.current();
            ok(next!=active&&next.manifest.sequence()==1&&next.loaded&&!next.downloaded);
            ok(!next.blocked("ads.example")&&next.blocked("newads.example")&&!next.blocked("malware.example")&&next.blocked("other.example"));
            ok(writes.get()==4);
            // A corrupted store while protection is active cannot silently drop the layer.
            Path file=dir.resolve("security-feed.bin");byte[] valid=Files.readAllBytes(file);
            Files.write(file,new byte[]{1,2,3});
            reject(()->runtime.replaceBase(Set.of("third.example"),Set.of(),true,writes::incrementAndGet));
            ok(runtime.current()==next&&writes.get()==4);
            Files.write(file,valid);
            // Expiration during persistence: report failure, never publish the expired candidate.
            reject(()->runtime.replaceBase(Set.of("third.example"),Set.of(),true,()->{writes.incrementAndGet();now.set(200);}));
            SecurityRulePublication.State expired=runtime.current();
            ok(expired.protection==SecurityRulePublication.Protection.EXPIRED&&expired.manifest==null);
            ok(expired.homeProtectionText(true).contains("expirée"));
            ok(expired.homeProtectionText(false).equals(expired.homeProtectionText(true)));
            ok(expired.protectionText().equals("Indisponible : liste expirée"));
            ok(expired.blocked("newads.example")&&!expired.blocked("other.example")&&!expired.blocked("third.example"));
            ok(expired.generation()!=next.generation()&&writes.get()==5);
            runtime.replaceBase(Set.of("third.example"),Set.of(),true,writes::incrementAndGet);
            SecurityRulePublication.State recovered=runtime.current();
            ok(recovered.protection==SecurityRulePublication.Protection.UNAVAILABLE&&recovered.blocked("third.example"));
            ok(!recovered.blocked("newads.example")&&recovered.downloaded&&writes.get()==6);
            // A newer signed list permits recovery; same runtime observes fresh generation.
            now.set(201);
            feed.update("synthetic",2,300,body.length,SecurityFeedStoreTest.hash(body),SecurityFeedStoreTest.sign(k,2,300,body));
            runtime.replaceBase(Set.of("third.example"),Set.of(),true,writes::incrementAndGet);
            ok(runtime.current().manifest.sequence()==2&&runtime.current().blocked("malware.example")&&writes.get()==7);
            // Configured refresh uses the installed baseline and does not rewrite ordinary filters.
            byte[] updated="fresh.example\n".getBytes(StandardCharsets.US_ASCII);
            AtomicInteger downloads=new AtomicInteger();
            RuleRuntime refreshing=new RuleRuntime(dir,"synthetic",endpoint,k.getPublic(),now::get,
                    (u,m)->{downloads.incrementAndGet();return updated;});
            byte[] hash=SecurityFeedStoreTest.hash(updated),sig=SecurityFeedStoreTest.sign(k,3,400,updated);
            reject(()->plain.refreshSecurity("synthetic",3,400,updated.length,hash,sig));
            reject(()->refreshing.refreshSecurity("synthetic",3,400,updated.length,hash,sig));
            ok(downloads.get()==0);
            refreshing.replaceBase(Set.of("ads.example"),Set.of("fresh.example"),true,()->{});
            SecurityRulePublication.State beforeRefresh=refreshing.current();
            byte[] envelope=SecurityManifestWire.encode("synthetic",3,400,updated.length,hash,sig);
            byte[] tampered=SecurityManifestWire.encode("synthetic",4,400,updated.length,hash,sig);
            reject(()->refreshing.refreshSecurity(tampered));
            reject(()->refreshing.refreshSecurity(new byte[]{1,2,3}));
            ok(downloads.get()==0&&refreshing.current()==beforeRefresh);
            refreshing.refreshSecurity(envelope);
            SecurityRulePublication.State afterRefresh=refreshing.current();
            ok(afterRefresh.manifest.sequence()==3&&afterRefresh.generation()!=beforeRefresh.generation());
            ok(afterRefresh.blocked("ads.example")&&!afterRefresh.blocked("fresh.example")&&!afterRefresh.blocked("malware.example"));
            reject(()->refreshing.refreshSecurity("synthetic",3,400,updated.length,hash,sig));
            ok(downloads.get()==1&&refreshing.current()==afterRefresh);
            // A newer authenticated disk record can be reconciled without another download.
            reject(plain::recoverSecurity);
            feed.update("synthetic",4,500,body.length,SecurityFeedStoreTest.hash(body),SecurityFeedStoreTest.sign(k,4,500,body));
            refreshing.recoverSecurity();
            SecurityRulePublication.State reconciled=refreshing.current();
            ok(reconciled.manifest.sequence()==4&&reconciled.generation()!=afterRefresh.generation());
            ok(reconciled.blocked("ads.example")&&reconciled.blocked("malware.example")&&!reconciled.blocked("fresh.example"));
            ok(downloads.get()==1);
            byte[] saved=Files.readAllBytes(file);
            Files.write(file,new byte[]{1,2,3});
            reject(refreshing::recoverSecurity);
            ok(refreshing.current()==reconciled);
            Files.write(file,saved);
            Thread.currentThread().interrupt();
            try{reject(refreshing::recoverSecurity);}finally{Thread.interrupted();}
            ok(refreshing.current()==reconciled);
            reject(()->refreshing.replaceBase(Set.of("new.example"),Set.of(),false,()->{throw new IOException("failure");}));
            reject(()->refreshing.refreshSecurity("synthetic",4,400,updated.length,hash,SecurityFeedStoreTest.sign(k,4,400,updated)));
            ok(downloads.get()==1&&refreshing.current()==reconciled);
            reject(refreshing::recoverSecurity);
            System.out.println("RuleRuntime: "+checks+" assertions OK");
        }finally{try(java.util.stream.Stream<Path> files=Files.walk(dir)){
            for(Path p:(Iterable<Path>)files.sorted(Comparator.reverseOrder())::iterator)Files.deleteIfExists(p);
        }}
    }
}
