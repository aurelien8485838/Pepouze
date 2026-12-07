package fr.bloquepub.app;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.PublicKey;
import java.util.Arrays;

/** 21f79 (AR-1 c): per-family persistence of the accepted key-delegation certificate.
 * The certificate file is its own integrity proof (root signature): it is re-verified on every
 * read, never trusted from disk. The highest accepted serial only moves forward; an older,
 * altered or foreign certificate never replaces it. A certificate shipped in the APK is used
 * only while no newer one has been accepted. Rotation of the signing key preserves the feed's
 * rollback floor through SecurityFeedStore.migrateFrom (see rotate). */
final class DelegatedTrust {
    private final Path file;
    private final SecurityFeedManifest.Family family;
    private final PublicKey root;
    DelegatedTrust(Path directory, SecurityFeedManifest.Family family, PublicKey root) {
        if (directory == null || family == null || root == null) throw new IllegalArgumentException();
        this.family = family; this.root = root;
        this.file = directory.resolve((family == SecurityFeedManifest.Family.SECURITY ? "security" : "advertising") + "-delegation.txt");
    }

    /** Best currently valid grant: the stored certificate, or the APK one if none newer was accepted.
     * An expired stored certificate is not replaced by an older APK certificate (no rollback). */
    synchronized SigningKeyDelegation.Grant current(byte[] apkCertificate, long now) throws IOException {
        byte[] stored = read();
        long floor = 0;
        if (stored != null) {
            long serial = serialOf(stored);
            try { return SigningKeyDelegation.verify(family, root, serial, now, stored); }
            catch (IOException expiredOrInvalid) { floor = serial; }
        }
        if (apkCertificate == null) throw new IOException("No valid key delegation");
        return SigningKeyDelegation.verify(family, root, floor, now, apkCertificate);
    }

    /** Latest accepted grant even after expiry: its key only authenticates the existing record
     * during rotation (root signature, family and serial floor still enforced). Never used to
     * accept a new feed. */
    synchronized SigningKeyDelegation.Grant latest(byte[] apkCertificate) throws IOException {
        byte[] stored = read();
        if (stored != null) {
            try { return SigningKeyDelegation.verify(family, root, serialOf(stored), notBeforeOf(stored), stored); }
            catch (IOException invalid) { /* fall back to the APK certificate above the stored serial */ }
        }
        if (apkCertificate == null) throw new IOException("No key delegation");
        long floor = stored == null ? 0 : serialOf(stored);
        return SigningKeyDelegation.verify(family, root, floor, notBeforeOf(apkCertificate), apkCertificate);
    }

    /** Validates an offered certificate against the current floor; does not persist it. */
    synchronized SigningKeyDelegation.Grant offer(byte[] certificate, long now) throws IOException {
        byte[] stored = read();
        long floor = stored == null ? 0 : serialOf(stored) + 1;
        return SigningKeyDelegation.verify(family, root, floor, now, certificate);
    }

    /** Persist only after the feed has been migrated to the new key. Atomic replacement. */
    synchronized void accept(byte[] certificate, long now) throws IOException {
        offer(certificate, now);
        Path temp = Files.createTempFile(file.getParent(), "pepouz-delegation-", ".tmp");
        try {
            Files.write(temp, certificate);
            try (java.nio.channels.FileChannel c = java.nio.channels.FileChannel.open(temp, java.nio.file.StandardOpenOption.WRITE)) { c.force(true); }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            temp = null;
        } finally { if (temp != null) Files.deleteIfExists(temp); }
        byte[] check = read();
        if (check == null || !Arrays.equals(check, certificate)) throw new IOException("Delegation not confirmed");
    }

    /** Adopts a newer signing key without losing the rollback floor: the existing record is
     * authenticated with the old key, the new record must be signed by the new key and have a
     * higher sequence, then the certificate is persisted. Any failure keeps the old key. */
    synchronized SigningKeyDelegation.Grant rotate(Path feedDirectory, String source, SigningKeyDelegation.Grant current,
            byte[] certificate, long now, long sequence, long expires, byte[] digest, byte[] signature, byte[] body) throws IOException {
        if (current == null) throw new IOException("No current delegation");
        SigningKeyDelegation.Grant next = offer(certificate, now);
        if (next.serial <= current.serial) throw new IOException("Delegation not newer");
        new SecurityFeedStore(feedDirectory, source, next.key, family).migrateFrom(current.key, now, sequence, expires, digest, signature, body);
        accept(certificate, now);
        return next;
    }

    private byte[] read() throws IOException {
        try {
            if (Files.size(file) > SigningKeyDelegation.MAX_BYTES) throw new IOException("Invalid stored delegation");
            return Files.readAllBytes(file);
        } catch (NoSuchFileException absent) { return null; }
    }
    private static long notBeforeOf(byte[] certificate) throws IOException {
        String[] f = new String(certificate, java.nio.charset.StandardCharsets.US_ASCII).split("\n", -1);
        if (f.length != 8) throw new IOException("Invalid delegation");
        try { long v = Long.parseLong(f[3]); if (v <= 0) throw new IOException("Invalid delegation"); return v; }
        catch (NumberFormatException e) { throw new IOException("Invalid delegation"); }
    }
    private static long serialOf(byte[] certificate) throws IOException {
        String[] f = new String(certificate, java.nio.charset.StandardCharsets.US_ASCII).split("\n", -1);
        if (f.length != 8) throw new IOException("Invalid stored delegation");
        try { long s = Long.parseLong(f[2]); if (s <= 0) throw new IOException("Invalid stored delegation"); return s; }
        catch (NumberFormatException e) { throw new IOException("Invalid stored delegation"); }
    }
}
