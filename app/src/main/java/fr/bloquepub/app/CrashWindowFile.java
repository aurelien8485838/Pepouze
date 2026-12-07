package fr.bloquepub.app;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Durable private storage of the crash-report consent window (21f74 candidate).
 * One fixed-length, versioned, SHA-256-checked record published by a same-directory atomic
 * rename: a reader sees the previous or the next complete record, never a partial one.
 * Revocation publishes an explicit tombstone; if that fails (e.g. full disk) the record is
 * deleted instead, absence meaning "never consented". Any unknown, foreign, truncated or
 * altered content fails closed (IOException), it is never interpreted as a consent.
 * Not registered with Android; call off the UI thread. All instances share one process lock. */
final class CrashWindowFile implements CrashRecovery.Store {
    static final int MAGIC = 0x50435231; // "PCR1"
    static final int FORMAT = 1;
    static final int BODY = 4 + 4 + 1 + 4 + 8 + 8 + 8, LENGTH = BODY + 32;
    private static final Object LOCK = new Object();
    /** Filesystem operations, replaceable only by fault-injection tests. */
    interface Disk {
        void syncFile(FileOutputStream out) throws IOException;
        void publish(Path from, Path to) throws IOException;
        void delete(Path path) throws IOException;
        void syncDirectory(Path dir) throws IOException;
    }
    static final Disk SYSTEM = new Disk() {
        public void syncFile(FileOutputStream out) throws IOException { out.flush(); out.getFD().sync(); }
        public void publish(Path from, Path to) throws IOException {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
        public void delete(Path path) throws IOException { Files.deleteIfExists(path); }
        public void syncDirectory(Path dir) throws IOException {
            // Makes the rename durable where the platform allows opening a directory.
            try (FileChannel c = FileChannel.open(dir, StandardOpenOption.READ)) { c.force(true); }
        }
    };
    private final Path path;
    private final Disk disk;
    CrashWindowFile(Path path) { this(path, SYSTEM); }
    CrashWindowFile(Path path, Disk disk) {
        if (path == null || path.getParent() == null || disk == null) throw new IllegalArgumentException();
        this.path = path; this.disk = disk;
    }

    @Override public CrashRecovery.Window read() throws IOException {
        synchronized (LOCK) {
            byte[] raw;
            try {
                if (Files.size(path) != LENGTH) throw new IOException("Invalid crash window");
                raw = Files.readAllBytes(path);
            } catch (NoSuchFileException absent) { return null; }
            catch (RuntimeException e) { throw new IOException("Crash window unavailable"); }
            return decode(raw);
        }
    }

    static CrashRecovery.Window decode(byte[] raw) throws IOException {
        if (raw == null || raw.length != LENGTH) throw new IOException("Invalid crash window");
        byte[] expected = digest(raw, BODY);
        byte[] actual = new byte[32];
        System.arraycopy(raw, BODY, actual, 0, 32);
        if (!MessageDigest.isEqual(expected, actual)) throw new IOException("Invalid crash window");
        ByteBuffer b = ByteBuffer.wrap(raw, 0, BODY);
        if (b.getInt() != MAGIC || b.getInt() != FORMAT) throw new IOException("Unsupported crash window");
        int kind = b.get();
        int version = b.getInt();
        long consentAt = b.getLong(), consumedThrough = b.getLong(), scope = b.getLong();
        if (kind == 0) {
            if (version != 0 || consentAt != 0 || consumedThrough != 0 || scope != 0) throw new IOException("Invalid crash window");
            return null;
        }
        CrashRecovery.Window w = new CrashRecovery.Window(version, consentAt, consumedThrough, scope);
        if (kind != 1 || !w.valid()) throw new IOException("Invalid crash window");
        return w;
    }

    static byte[] encode(CrashRecovery.Window w) throws IOException {
        if (w != null && !w.valid()) throw new IOException("Invalid crash window");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(LENGTH);
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(MAGIC); out.writeInt(FORMAT);
        out.writeByte(w == null ? 0 : 1);
        out.writeInt(w == null ? 0 : w.version);
        out.writeLong(w == null ? 0 : w.consentAt);
        out.writeLong(w == null ? 0 : w.consumedThrough);
        out.writeLong(w == null ? 0 : w.scope);
        out.flush();
        byte[] body = bytes.toByteArray();
        out.write(digest(body, BODY));
        out.flush();
        byte[] raw = bytes.toByteArray();
        if (raw.length != LENGTH) throw new IOException("Invalid crash window");
        return raw;
    }

    /** Null means disabled. Throws unless the new state is confirmed on disk. */
    @Override public void commit(CrashRecovery.Window w) throws IOException {
        synchronized (LOCK) {
            if (w != null) { write(encode(w)); return; }
            try { write(encode(null)); }
            catch (IOException | RuntimeException tombstoneFailed) {
                // Revocation fallback: removing the record frees space and needs no new block.
                try { disk.delete(path); disk.syncDirectory(path.getParent()); }
                catch (IOException | RuntimeException e) { throw new IOException("Revocation not confirmed"); }
                if (Files.exists(path)) throw new IOException("Revocation not confirmed");
            }
        }
    }

    private void write(byte[] raw) throws IOException {
        Path temp = null;
        try {
            temp = Files.createTempFile(path.getParent(), tempPrefix(), ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp.toFile())) {
                out.write(raw);
                disk.syncFile(out);
            }
            disk.publish(temp, path);
            temp = null;
            disk.syncDirectory(path.getParent());
        } catch (RuntimeException e) {
            throw new IOException("Crash window not confirmed");
        } finally {
            if (temp != null) try { Files.deleteIfExists(temp); } catch (IOException | RuntimeException ignored) {}
        }
    }

    private String tempPrefix() { return "pepouz-" + path.getFileName() + "-"; }

    /** Only at initialization, before the single owner starts: removes interrupted writes. */
    void cleanTemps() {
        synchronized (LOCK) {
            try (DirectoryStream<Path> paths = Files.newDirectoryStream(path.getParent(), tempPrefix() + "*.tmp")) {
                for (Path p : paths) try { Files.deleteIfExists(p); } catch (IOException | RuntimeException ignored) {}
            } catch (IOException | RuntimeException ignored) {}
        }
    }

    private static byte[] digest(byte[] bytes, int length) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            d.update(bytes, 0, length);
            return d.digest();
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
