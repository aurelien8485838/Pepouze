package fr.bloquepub.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;

/** 21f79 host tests: delegation persistence, APK fallback without rollback, and key rotation
 * that preserves the feed rollback floor through SecurityFeedStore.migrateFrom. */
public final class DelegatedTrustTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("trust "+checks);}
    interface IO{void run()throws Exception;}
    static boolean rejects(IO a){try{a.run();return false;}catch(IOException e){return true;}catch(Exception e){return false;}}
    static byte[] sign(PrivateKey k,byte[] m)throws Exception{Signature s=Signature.getInstance("SHA256withRSA");s.initSign(k);s.update(m);return s.sign();}
    static final SecurityFeedManifest.Family SEC=SecurityFeedManifest.Family.SECURITY;
    static byte[] cert(KeyPair root,KeyPair online,long serial,long nb,long na)throws Exception{
        byte[] spki=online.getPublic().getEncoded();
        return SigningKeyDelegation.encode(SEC,serial,nb,na,spki,sign(root.getPrivate(),SigningKeyDelegation.canonical(SEC,serial,nb,na,spki)));
    }
    public static void main(String[] args)throws Exception{
        KeyPairGenerator g=KeyPairGenerator.getInstance("RSA");g.initialize(2048);
        KeyPair root=g.generateKeyPair(),k1=g.generateKeyPair(),k2=g.generateKeyPair(),k3=g.generateKeyPair();
        long day=86_400_000L,now=1_000_000_000L;
        byte[] c1=cert(root,k1,1,now-day,now+30*day),c2=cert(root,k2,2,now-day,now+60*day),c3=cert(root,k3,3,now-day,now+60*day);
        Path dir=Files.createTempDirectory("pepouz-trust");
        DelegatedTrust trust=new DelegatedTrust(dir,SEC,root.getPublic());
        // APK certificate while nothing stored.
        check(trust.current(c1,now).serial==1);
        check(rejects(()->trust.current(null,now)));
        // Offer validates against the stored floor; accept persists atomically.
        check(trust.offer(c2,now).serial==2);
        trust.accept(c1,now);
        check(trust.current(null,now).serial==1);
        check(rejects(()->trust.offer(c1,now))); // equal serial is not an offer
        // Rotation k1 -> k2 preserves the rollback floor and requires the new key's signature.
        byte[] body="bad.example\n".getBytes(StandardCharsets.US_ASCII);
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(body);
        long exp=now+6*day;
        SecurityFeedStore s1=new SecurityFeedStore(dir,"candidate",k1.getPublic(),SEC);
        s1.commit(now,5,exp,digest,sign(k1.getPrivate(),SecurityFeedManifest.canonical(SEC,"candidate",5,exp,body.length,digest)),body);
        SigningKeyDelegation.Grant g1=trust.current(null,now);
        byte[] sigOld6=sign(k1.getPrivate(),SecurityFeedManifest.canonical(SEC,"candidate",6,exp,body.length,digest));
        check(rejects(()->trust.rotate(dir,"candidate",g1,c2,now,6,exp,digest,sigOld6,body)));      // signed by old key
        byte[] sigNew5=sign(k2.getPrivate(),SecurityFeedManifest.canonical(SEC,"candidate",5,exp,body.length,digest));
        check(rejects(()->trust.rotate(dir,"candidate",g1,c2,now,5,exp,digest,sigNew5,body)));      // not above the floor
        check(trust.current(null,now).serial==1); // failures keep the old key
        byte[] sigNew6=sign(k2.getPrivate(),SecurityFeedManifest.canonical(SEC,"candidate",6,exp,body.length,digest));
        SigningKeyDelegation.Grant g2=trust.rotate(dir,"candidate",g1,c2,now,6,exp,digest,sigNew6,body);
        check(g2.serial==2&&new SecurityFeedStore(dir,"candidate",k2.getPublic(),SEC).floor()==6);
        check(trust.current(c1,now).serial==2); // older APK certificate never wins again
        check(rejects(()->trust.offer(c2,now))&&rejects(()->trust.offer(c1,now)));
        // A same-serial or older certificate cannot rotate.
        check(rejects(()->trust.rotate(dir,"candidate",g2,c2,now,7,exp,digest,sigNew6,body)));
        // Tampered stored file: never a key; falls back only to an APK certificate above its serial.
        Path stored=dir.resolve("security-delegation.txt");
        byte[] saved=Files.readAllBytes(stored);
        byte[] bad=saved.clone();bad[bad.length-3]=(byte)(bad[bad.length-3]=='0'?'1':'0');Files.write(stored,bad);
        check(rejects(()->trust.current(c1,now)));      // serial 1 < tampered serial 2
        check(trust.current(c3,now).serial==3);           // newer APK certificate after an update
        Files.write(stored,saved);
        // Expired stored certificate: an older APK certificate is refused (no rollback).
        check(rejects(()->trust.current(c1,now+61*day)));
        // Oversized stored file is refused.
        Files.write(stored,new byte[SigningKeyDelegation.MAX_BYTES+1]);
        check(rejects(()->trust.current(c3,now)));
        Files.write(stored,saved);
        // Foreign family certificate is refused.
        DelegatedTrust ads=new DelegatedTrust(dir,SecurityFeedManifest.Family.ADVERTISING,root.getPublic());
        check(rejects(()->ads.current(c1,now)));
        check(threw(()->new DelegatedTrust(null,SEC,root.getPublic()))&&threw(()->new DelegatedTrust(dir,SEC,null)));
        System.out.println("Delegated trust: "+checks+" assertions OK");
    }
    static boolean threw(IO a){try{a.run();return false;}catch(Exception e){return true;}}
}
