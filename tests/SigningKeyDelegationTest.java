package fr.bloquepub.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;

/** 21f77 host tests of AR-1 (c) key delegation. Optional interop mode:
 *  java SigningKeyDelegationTest <rootPublic.der> <cert> <family> <nowMs> <expectOk:true|false> */
public final class SigningKeyDelegationTest {
    static int checks;
    static void check(boolean b) { checks++; if (!b) throw new AssertionError("check " + checks); }
    interface IO { void run() throws Exception; }
    static boolean rejects(IO a) { try { a.run(); return false; } catch (IOException e) { return true; } catch (Exception e) { return false; } }
    static byte[] sign(PrivateKey k, byte[] m) throws Exception { Signature s = Signature.getInstance("SHA256withRSA"); s.initSign(k); s.update(m); return s.sign(); }
    static final SecurityFeedManifest.Family SEC = SecurityFeedManifest.Family.SECURITY, ADS = SecurityFeedManifest.Family.ADVERTISING;

    public static void main(String[] args) throws Exception {
        if (args.length == 5) { interop(args); return; }
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA"); g.initialize(2048);
        KeyPair root = g.generateKeyPair(), online = g.generateKeyPair(), other = g.generateKeyPair();
        long day = 24L * 60 * 60 * 1000, nb = 1_000_000L, na = nb + 90 * day;
        byte[] spki = online.getPublic().getEncoded();
        byte[] cert = SigningKeyDelegation.encode(SEC, 5, nb, na, spki, sign(root.getPrivate(), SigningKeyDelegation.canonical(SEC, 5, nb, na, spki)));
        // Valid grant: delegated key returned, pinned family, inside validity, serial >= floor.
        SigningKeyDelegation.Grant grant = SigningKeyDelegation.verify(SEC, root.getPublic(), 0, nb, cert);
        check(grant.serial == 5 && grant.notAfter == na && java.util.Arrays.equals(grant.key.getEncoded(), spki));
        check(SigningKeyDelegation.verify(SEC, root.getPublic(), 5, na - 1, cert) != null); // same serial still in use
        // Validity window, revocation floor, family pinning, wrong root.
        check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), 0, nb - 1, cert)));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), 0, na, cert)));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), 6, nb, cert)));
        check(rejects(() -> SigningKeyDelegation.verify(ADS, root.getPublic(), 0, nb, cert)));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, other.getPublic(), 0, nb, cert)));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, null, 0, nb, cert)));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), -1, nb, cert)));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), 0, 0, cert)));
        // Validity longer than 90 days or inverted is never encodable nor accepted.
        check(rejects(() -> SigningKeyDelegation.canonical(SEC, 5, nb, nb + 90 * day + 1, spki)));
        check(rejects(() -> SigningKeyDelegation.canonical(SEC, 5, nb, nb, spki)));
        check(rejects(() -> SigningKeyDelegation.canonical(SEC, 0, nb, na, spki)));
        // Root key cannot delegate to itself (independence).
        byte[] rootSpki = root.getPublic().getEncoded();
        byte[] self = SigningKeyDelegation.encode(SEC, 7, nb, na, rootSpki, sign(root.getPrivate(), SigningKeyDelegation.canonical(SEC, 7, nb, na, rootSpki)));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), 0, nb, self)));
        // Signature by the delegated key itself (self-issued) is rejected.
        byte[] selfIssued = SigningKeyDelegation.encode(SEC, 8, nb, na, spki, sign(online.getPrivate(), SigningKeyDelegation.canonical(SEC, 8, nb, na, spki)));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), 0, nb, selfIssued)));
        // Small keys refused for delegated and root.
        KeyPairGenerator small = KeyPairGenerator.getInstance("RSA"); small.initialize(1024);
        KeyPair weak = small.generateKeyPair();
        byte[] weakSpki = weak.getPublic().getEncoded();
        check(weakSpki.length < 200 && rejects(() -> SigningKeyDelegation.canonical(SEC, 9, nb, na, weakSpki)));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, weak.getPublic(), 0, nb, cert)));
        // Every single-byte alteration of the certificate is rejected.
        int altered = 0;
        for (int i = 0; i < cert.length; i++) {
            byte[] bad = cert.clone(); bad[i] = (byte) (bad[i] == '0' ? '1' : bad[i] == '\n' ? ' ' : '0');
            if (java.util.Arrays.equals(bad, cert)) continue;
            final byte[] b = bad; check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), 0, nb, b))); altered++;
        }
        check(altered > 1000);
        // Format: uppercase hex, trailing data, CR, oversize, empty.
        String text = new String(cert, StandardCharsets.US_ASCII);
        check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), 0, nb, text.toUpperCase().replace("PEPOUZE.KEY-DELEGATION.V1", SigningKeyDelegation.HEADER).replace("SECURITY", "security").getBytes(StandardCharsets.US_ASCII))));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), 0, nb, (text + "x").getBytes(StandardCharsets.US_ASCII))));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), 0, nb, text.replace("\n", "\r\n").getBytes(StandardCharsets.US_ASCII))));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), 0, nb, new byte[SigningKeyDelegation.MAX_BYTES + 1])));
        check(rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), 0, nb, new byte[0])));
        // Revocation by rotation: serial 6 accepted, then floor 6 refuses the older serial 5.
        KeyPair next = g.generateKeyPair(); byte[] nextSpki = next.getPublic().getEncoded();
        byte[] cert6 = SigningKeyDelegation.encode(SEC, 6, nb, na, nextSpki, sign(root.getPrivate(), SigningKeyDelegation.canonical(SEC, 6, nb, na, nextSpki)));
        long floor = SigningKeyDelegation.verify(SEC, root.getPublic(), 5, nb, cert6).serial;
        check(floor == 6 && rejects(() -> SigningKeyDelegation.verify(SEC, root.getPublic(), floor, nb, cert)));
        // Chain: the delegated key verifies a manifest through the unchanged existing path.
        byte[] body = "example.test\n".getBytes(StandardCharsets.US_ASCII);
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(body);
        long expires = nb + 6 * day;
        byte[] manifest = SecurityFeedManifest.canonical(SEC, "candidate", 3, expires, body.length, digest);
        byte[] msig = sign(online.getPrivate(), manifest);
        check(SecurityFeedManifest.verify(SEC, "candidate", grant.key, 2, nb, "candidate", 3, expires, body.length, digest, msig) != null);
        check(rejects(() -> SecurityFeedManifest.verify(SEC, "candidate", root.getPublic(), 2, nb, "candidate", 3, expires, body.length, digest, msig)));
        System.out.println("Signing key delegation: " + checks + " assertions OK");
    }
    static void interop(String[] a) throws Exception {
        PublicKey root = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Files.readAllBytes(Path.of(a[0]))));
        SecurityFeedManifest.Family fam = a[2].equals("security") ? SEC : ADS;
        boolean ok;
        try { SigningKeyDelegation.verify(fam, root, 0, Long.parseLong(a[3]), Files.readAllBytes(Path.of(a[1]))); ok = true; }
        catch (IOException e) { ok = false; }
        if (ok != Boolean.parseBoolean(a[4])) throw new AssertionError("interop expectation " + a[4]);
        System.out.println("Delegation interop " + a[2] + " " + a[3] + ": " + (ok ? "accepted" : "rejected") + " as expected");
    }
}
