package fr.bloquepub.app;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.LongSupplier;

/** Fixed, build-reviewed trust for both signed families. No remote config or UI switch.
 * This experimental checkout has no approved operational sources or anchors. */
final class SignedFeedBootstrap {
    // The first operational trust namespace must not reuse the offline experimental store.
    // Never change/delete this directory to recover a failure or rotate a key.
    static final String DIRECTORY = "signed-filters-v1";
    static final Configuration APPROVED = null;
    private SignedFeedBootstrap() {}

    static final class Profile {
        final String source, body, manifest, publicKeySha256;
        // 21f79 (AR-1 c): when set, publicKeySha256 is null and this pins the OFFLINE root key;
        // the signing key comes from a verified, time-limited delegation (DelegatedTrust).
        final String rootKeySha256, delegation;
        Profile(String source,String body,String manifest,String publicKeySha256) {
            this(source,body,manifest,publicKeySha256,null,null);
        }
        private Profile(String source,String body,String manifest,String publicKeySha256,String rootKeySha256,String delegation) {
            this.source=source;this.body=body;this.manifest=manifest;this.publicKeySha256=publicKeySha256;this.rootKeySha256=rootKeySha256;
            this.delegation=delegation;
        }
        /** delegation: fixed HTTPS route of the published key-delegation certificate. */
        static Profile delegated(String source,String body,String manifest,String delegation,String rootKeySha256) {
            return new Profile(source,body,manifest,null,rootKeySha256,delegation);
        }
        boolean delegated(){return rootKeySha256!=null;}
    }
    static final class Configuration {
        final Profile security, advertising;
        Configuration(Profile security,Profile advertising) {
            this.security=security;this.advertising=advertising;
        }
    }
    static boolean configured(){return APPROVED!=null;}

    // Only the two family-specific asset names are accepted, never a path from a manifest.
    private static String prefix(SecurityFeedManifest.Family family){
        return family==SecurityFeedManifest.Family.SECURITY?"signed-security":"signed-advertising";
    }
    private static String route(String value)throws IOException {
        URL url=SecurityFeedTransport.authorized(value,value);
        // Static hosting uses simple canonical paths. Do not admit ambiguous encodings
        // or aliases of the same host/path through explicit default ports or case.
        String path=url.getPath();
        if(!path.matches("/[A-Za-z0-9._/-]+")||path.contains("//")||path.endsWith("/"))
            throw new IOException("Invalid signed distribution path");
        return url.getHost().toLowerCase(Locale.ROOT)+":443"+path;
    }
    private static void validate(Profile p,Set<String> routes)throws IOException {
        String pinned=p==null?null:p.delegated()?p.rootKeySha256:p.publicKeySha256;
        if(p==null||p.source==null||!p.source.matches("[a-z0-9][a-z0-9-]{0,63}")||
                (p.publicKeySha256!=null&&p.rootKeySha256!=null)||pinned==null||!pinned.matches("[0-9a-f]{64}"))
            throw new IOException("Incomplete signed distribution profile");
        if(!routes.add(route(p.body))||!routes.add(route(p.manifest))||(p.delegated()&&!routes.add(route(p.delegation))))
            throw new IOException("Distinct signed distribution routes required");
    }
    /** Direct mode: the pinned key. Delegated mode: the pinned root verifies the best
     * delegation (stored, else shipped in the APK); the returned key is the delegated one. */
    private static PublicKey key(ExperimentalFeedBootstrap.Assets assets,Profile p,SecurityFeedManifest.Family family,
            Path directory,LongSupplier clock)throws IOException {
        if(!p.delegated())return pinnedKey(assets,p.publicKeySha256,prefix(family)+"-public.der",p,family,true);
        PublicKey root=pinnedKey(assets,p.rootKeySha256,prefix(family)+"-root.der",p,family,false);
        byte[] shipped=ExperimentalFeedBootstrap.read(assets,prefix(family)+"-delegation.txt",SigningKeyDelegation.MAX_BYTES);
        Files.createDirectories(directory);
        PublicKey delegated=new DelegatedTrust(directory,family,root).current(shipped,clock.getAsLong()).key;
        try{new SecurityFeedCoordinator.Trust(p.source,p.body,delegated,family);}
        catch(RuntimeException e){throw new IOException("Invalid delegated signing key",e);}
        return delegated;
    }
    private static PublicKey pinnedKey(ExperimentalFeedBootstrap.Assets assets,String sha256,String asset,Profile p,
            SecurityFeedManifest.Family family,boolean signing)throws IOException {
        byte[] der=ExperimentalFeedBootstrap.read(assets,asset,1024);
        try {
            byte[] expected=new byte[32];
            for(int i=0;i<expected.length;i++)expected[i]=(byte)Integer.parseInt(sha256.substring(2*i,2*i+2),16);
            if(!MessageDigest.isEqual(expected,MessageDigest.getInstance("SHA-256").digest(der)))
                throw new IOException("Unapproved signed distribution public key");
            PublicKey key=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
            if(!Arrays.equals(der,key.getEncoded()))throw new IOException("Noncanonical signed distribution key");
            if(signing)new SecurityFeedCoordinator.Trust(p.source,p.body,key,family);
            return key;
        }catch(GeneralSecurityException e){throw new IOException("Invalid signed distribution key",e);}
    }

    interface BodyTransport {
        byte[] fetch(String configured,String requested,SecurityFeedManifest manifest)throws IOException;
    }
    static RuleRuntime create(Path directory,ExperimentalFeedBootstrap.Assets assets,LongSupplier clock,
            boolean security,boolean advertising,Configuration configuration)throws IOException {
        return create(directory,assets,clock,security,advertising,configuration,SecurityFeedTransport::download);
    }
    // Host-only transport seam; the Android caller uses the fixed HTTPS transport above.
    static RuleRuntime create(Path directory,ExperimentalFeedBootstrap.Assets assets,LongSupplier clock,
            boolean security,boolean advertising,Configuration configuration,BodyTransport transport)throws IOException {
        RuleParser.checkInterrupted();
        if(configuration==null||assets==null||clock==null||transport==null)
            throw new IOException("Signed distribution configuration unavailable");
        Set<String> routes=new HashSet<>();
        Profile s=configuration.security,a=configuration.advertising;
        validate(s,routes);validate(a,routes);
        if(s.delegated()!=a.delegated())throw new IOException("Both families must use the same trust mode");
        if(s.delegated()&&s.rootKeySha256.equals(a.rootKeySha256))throw new IOException("Independent root keys required");
        PublicKey sk=key(assets,s,SecurityFeedManifest.Family.SECURITY,directory,clock);
        PublicKey ak=key(assets,a,SecurityFeedManifest.Family.ADVERTISING,directory,clock);
        if(((RSAPublicKey)sk).getModulus().equals(((RSAPublicKey)ak).getModulus()))
            throw new IOException("Independent signing keys required");
        RuleParser.checkInterrupted();
        Files.createDirectories(directory);
        if(!Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid signed distribution directory");
        RuleRuntime runtime=new RuleRuntime(directory,s.source,s.body,sk,clock,
                (requested,m)->transport.fetch(s.body,requested,m),s.manifest,
                a.source,a.body,ak,(requested,m)->transport.fetch(a.body,requested,m),a.manifest);
        runtime.initializeSecurityChoice(security);
        runtime.initializeAdvertisingChoice(advertising);
        // Seed independent empty stores from signed APK assets only. An expired or
        // missing seed is unavailable until authenticated renewal; no historical fallback.
        seed(directory,assets,clock,s,sk,SecurityFeedManifest.Family.SECURITY);
        seed(directory,assets,clock,a,ak,SecurityFeedManifest.Family.ADVERTISING);
        return runtime;
    }
    enum DelegationRenewal { UNCHANGED, ROTATED, FAILED }
    interface CertificateFetch { byte[] fetch(String url)throws IOException; }
    interface ManifestFetch { SecurityManifestWire.Declaration fetch(SecurityFeedManifest.Family family,String url)throws IOException; }
    /** 21f80 (AR-1 c): online renewal of the key delegation, before ordinary feed maintenance.
     * A newer valid certificate is adopted only together with a feed signed by the new key and a
     * higher sequence (rollback floor kept by migrateFrom). Anything else keeps the current key.
     * ROTATED means the runtime must be rebuilt so that the new key is used. */
    static DelegationRenewal renewDelegation(Path directory,ExperimentalFeedBootstrap.Assets assets,LongSupplier clock,
            Configuration configuration,SecurityFeedManifest.Family family,CertificateFetch certificates,
            ManifestFetch manifests,BodyTransport bodies)throws IOException {
        RuleParser.checkInterrupted();
        if(configuration==null||family==null)throw new IOException("Signed distribution configuration unavailable");
        Profile p=family==SecurityFeedManifest.Family.SECURITY?configuration.security:configuration.advertising;
        validate(p,new HashSet<>());
        if(!p.delegated())return DelegationRenewal.UNCHANGED;
        PublicKey root=pinnedKey(assets,p.rootKeySha256,prefix(family)+"-root.der",p,family,false);
        byte[] shipped=ExperimentalFeedBootstrap.read(assets,prefix(family)+"-delegation.txt",SigningKeyDelegation.MAX_BYTES);
        Files.createDirectories(directory);
        DelegatedTrust trust=new DelegatedTrust(directory,family,root);
        long now=clock.getAsLong();
        byte[] offered;
        try{offered=certificates.fetch(p.delegation);}
        catch(InterruptedIOException cancelled){throw cancelled;}
        catch(IOException unavailable){return DelegationRenewal.FAILED;}
        SigningKeyDelegation.Grant current=trust.latest(shipped), next;
        try{next=trust.offer(offered,now);}
        catch(IOException notNewer){
            try{SigningKeyDelegation.verify(family,root,0,now,offered);return DelegationRenewal.UNCHANGED;}
            catch(IOException invalid){return DelegationRenewal.FAILED;}
        }
        if(next.serial<=current.serial)return DelegationRenewal.UNCHANGED;
        try{
            SecurityManifestWire.Declaration d=manifests.fetch(family,p.manifest);
            long floor=new SecurityFeedStore(directory,p.source,current.key,family).floor();
            SecurityFeedManifest m=SecurityFeedManifest.verify(family,p.source,next.key,floor,now,d.source,d.sequence,d.expires,d.length,d.digest(),d.signature());
            byte[] body=bodies.fetch(p.body,p.body,m);
            trust.rotate(directory,p.source,current,offered,now,d.sequence,d.expires,d.digest(),d.signature(),body);
            return DelegationRenewal.ROTATED;
        }catch(InterruptedIOException cancelled){throw cancelled;}
        catch(IOException notYet){return DelegationRenewal.FAILED;}
    }
    private static void seed(Path dir,ExperimentalFeedBootstrap.Assets assets,LongSupplier clock,
            Profile profile,PublicKey key,SecurityFeedManifest.Family family)throws IOException {
        try {
            SecurityFeedStore store=new SecurityFeedStore(dir,profile.source,key,family);
            if(store.floor()!=0)return; // retain even an expired authenticated rollback floor
            String prefix=prefix(family);
            SecurityManifestWire.Declaration declaration=SecurityManifestWire.decode(family,
                    ExperimentalFeedBootstrap.read(assets,prefix+"-manifest.txt",SecurityManifestWire.MAX_BYTES));
            new SecurityFeedCoordinator(dir,profile.source,profile.body,key,Collections.emptySet(),Collections.emptySet(),clock,
                    (url,m)->{
                        if(!profile.body.equals(url)||m.family()!=family)throw new IOException("Unexpected seed route");
                        return ExperimentalFeedBootstrap.read(assets,prefix+"-domains.txt",m.length());
                    },family).update(declaration.source,declaration.sequence,declaration.expires,declaration.length,declaration.digest(),declaration.signature());
        }catch(InterruptedIOException cancelled){throw cancelled;}
        catch(IOException unavailable){RuleParser.checkInterrupted(); /* no seed applied; authenticated maintenance may recover */}
    }
}
