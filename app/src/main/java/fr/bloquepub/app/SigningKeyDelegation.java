package fr.bloquepub.app;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;

/** AR-1 (c), decided 21f77: an offline root key per family, embedded in the APK, certifies a
 * time-limited online signing key; feeds keep the existing manifest format and are verified with
 * the delegated key returned here. A compromised online key expires by itself (<= 90 days) and
 * is revoked without an APK update by publishing a certificate with a higher serial: the
 * accepted serial floor only moves forward. Not activated until real root anchors are approved.
 *
 * Canonical ASCII certificate:
 *   pepouze.key-delegation.v1 \n family \n serial \n notBefore \n notAfter \n spkiHex \n signatureHex \n
 * signed (SHA256withRSA, PKCS#1 v1.5) over the first six lines including their newlines. */
final class SigningKeyDelegation {
    static final String HEADER = "pepouze.key-delegation.v1";
    static final long MAX_VALIDITY_MS = 90L * 24 * 60 * 60 * 1000;
    static final int MAX_BYTES = 4096;

    static final class Grant {
        final SecurityFeedManifest.Family family;
        final long serial, notBefore, notAfter;
        final PublicKey key;
        private Grant(SecurityFeedManifest.Family family, long serial, long notBefore, long notAfter, PublicKey key) {
            this.family = family; this.serial = serial; this.notBefore = notBefore; this.notAfter = notAfter; this.key = key;
        }
    }

    static byte[] canonical(SecurityFeedManifest.Family family, long serial, long notBefore, long notAfter, byte[] spki) throws IOException {
        if (family == null || serial <= 0 || notBefore <= 0 || notAfter <= notBefore || notAfter - notBefore > MAX_VALIDITY_MS
                || spki == null || spki.length < 200 || spki.length > 1024) throw new IOException("Invalid delegation fields");
        return (HEADER + "\n" + name(family) + "\n" + serial + "\n" + notBefore + "\n" + notAfter + "\n" + hex(spki) + "\n")
                .getBytes(StandardCharsets.US_ASCII);
    }

    static byte[] encode(SecurityFeedManifest.Family family, long serial, long notBefore, long notAfter, byte[] spki, byte[] signature) throws IOException {
        if (signature == null || signature.length < 256 || signature.length > 512) throw new IOException("Invalid delegation signature");
        byte[] c = canonical(family, serial, notBefore, notAfter, spki);
        byte[] s = (hex(signature) + "\n").getBytes(StandardCharsets.US_ASCII);
        byte[] out = Arrays.copyOf(c, c.length + s.length);
        System.arraycopy(s, 0, out, c.length, s.length);
        return out;
    }

    /** The family and the root are pinned by the caller. floor = highest serial already accepted
     * (or the revocation floor shipped in the APK); only a strictly higher or equal serial is
     * accepted, equal meaning the certificate already in use. Any doubt fails closed. */
    static Grant verify(SecurityFeedManifest.Family family, PublicKey root, long floor, long now, byte[] input) throws IOException {
        if (family == null || root == null || floor < 0 || now <= 0 || input == null || input.length == 0 || input.length > MAX_BYTES)
            throw new IOException("Invalid delegation input");
        for (byte b : input) if (b != '\n' && (b < 32 || b > 126)) throw new IOException("Invalid delegation character");
        String[] f = new String(input, StandardCharsets.US_ASCII).split("\n", -1);
        if (f.length != 8 || !f[0].equals(HEADER) || !f[1].equals(name(family)) || !f[7].isEmpty())
            throw new IOException("Invalid delegation format");
        final long serial, notBefore, notAfter;
        try { serial = Long.parseLong(f[2]); notBefore = Long.parseLong(f[3]); notAfter = Long.parseLong(f[4]); }
        catch (NumberFormatException e) { throw new IOException("Invalid delegation number"); }
        byte[] spki = unhex(f[5], 200, 1024), signature = unhex(f[6], 256, 512);
        if (!Arrays.equals(input, encode(family, serial, notBefore, notAfter, spki, signature)))
            throw new IOException("Noncanonical delegation");
        if (serial < floor) throw new IOException("Revoked delegation");
        if (now < notBefore || now >= notAfter) throw new IOException("Delegation outside validity");
        RSAPublicKey delegated = rsa(spki);
        if (!(root instanceof RSAPublicKey)) throw new IOException("Unsupported root key");
        RSAPublicKey r = (RSAPublicKey) root;
        int bits = r.getModulus().bitLength();
        if (bits < 2048 || bits > 4096) throw new IOException("Unsupported root key");
        if (delegated.getModulus().equals(r.getModulus())) throw new IOException("Delegated key must differ from root");
        try {
            Signature v = Signature.getInstance("SHA256withRSA");
            v.initVerify(root);
            v.update(canonical(family, serial, notBefore, notAfter, spki));
            if (!v.verify(signature)) throw new IOException("Invalid delegation signature");
        } catch (GeneralSecurityException e) { throw new IOException("Invalid delegation signature"); }
        return new Grant(family, serial, notBefore, notAfter, delegated);
    }

    private static RSAPublicKey rsa(byte[] spki) throws IOException {
        try {
            PublicKey k = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(spki));
            if (!(k instanceof RSAPublicKey) || !Arrays.equals(k.getEncoded(), spki)) throw new IOException("Invalid delegated key");
            RSAPublicKey r = (RSAPublicKey) k;
            int bits = r.getModulus().bitLength();
            if (bits < 2048 || bits > 4096 || r.getPublicExponent().compareTo(BigInteger.valueOf(3)) < 0)
                throw new IOException("Unsupported delegated key");
            return r;
        } catch (GeneralSecurityException | IllegalArgumentException e) { throw new IOException("Invalid delegated key"); }
    }
    private static String name(SecurityFeedManifest.Family f) { return f == SecurityFeedManifest.Family.SECURITY ? "security" : "advertising"; }
    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) { s.append(Character.forDigit((x & 255) >>> 4, 16)); s.append(Character.forDigit(x & 15, 16)); }
        return s.toString();
    }
    private static byte[] unhex(String s, int min, int max) throws IOException {
        if (s.length() % 2 != 0 || s.length() / 2 < min || s.length() / 2 > max || !s.matches("[0-9a-f]+")) throw new IOException("Invalid delegation hex");
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return out;
    }
    private SigningKeyDelegation() {}
}
