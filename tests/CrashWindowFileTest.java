package fr.bloquepub.app;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/** Real-file host tests of the durable crash window: format, integrity, atomicity,
 * interrupted writes, revocation fallback, foreign/future formats and concurrent readers. */
public final class CrashWindowFileTest {
    static int checks;
    static void check(boolean b) { checks++; if (!b) throw new AssertionError("check " + checks); }
    static boolean fails(IOAction a) { try { a.run(); return false; } catch (IOException e) { return true; } }
    interface IOAction { void run() throws IOException; }

    static final class FaultDisk implements CrashWindowFile.Disk {
        boolean failPublish, failDelete, failSync, failFileSync, fakeDelete, crashAfterTempBeforePublish;
        int publishes, deletes, syncs, fileSyncs;
        public void syncFile(java.io.FileOutputStream out) throws IOException {
            if (failFileSync) throw new IOException("EIO");
            fileSyncs++; CrashWindowFile.SYSTEM.syncFile(out);
        }
        public void publish(Path from, Path to) throws IOException {
            if (crashAfterTempBeforePublish) throw new RuntimeException("simulated process death");
            if (failPublish) throw new IOException("ENOSPC");
            publishes++; CrashWindowFile.SYSTEM.publish(from, to);
        }
        public void delete(Path p) throws IOException {
            if (failDelete) throw new IOException("EROFS");
            deletes++; if (!fakeDelete) Files.deleteIfExists(p);
        }
        public void syncDirectory(Path d) throws IOException { if (failSync) throw new IOException("EIO"); syncs++; CrashWindowFile.SYSTEM.syncDirectory(d); }
    }
    static long temps(Path dir) throws IOException {
        try (var s = Files.list(dir)) { return s.filter(p -> p.getFileName().toString().endsWith(".tmp")).count(); }
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("pepouz-crash-window");
        Path file = dir.resolve("crash_window_v1");
        FaultDisk disk = new FaultDisk();
        CrashWindowFile store = new CrashWindowFile(file, disk);

        // Absent file: never consented.
        check(store.read() == null);
        // Round trip, exact length, all fields, scope preserved.
        CrashRecovery.Window w = new CrashRecovery.Window(35, 100, 150, 77);
        store.commit(w);
        check(Files.size(file) == CrashWindowFile.LENGTH && CrashWindowFile.LENGTH == 69);
        CrashRecovery.Window r = store.read();
        check(r.version == 35 && r.consentAt == 100 && r.consumedThrough == 150 && r.scope == 77);
        check(disk.publishes == 1 && disk.syncs == 1 && disk.fileSyncs == 1 && temps(dir) == 0);
        // Legacy scope 0 is a valid record.
        store.commit(new CrashRecovery.Window(35, 100, 100));
        check(store.read().scope == 0);
        // Tombstone: revocation reads as disabled, file still present and canonical.
        store.commit(null);
        check(Files.exists(file) && store.read() == null);
        byte[] tomb = Files.readAllBytes(file);
        check(tomb[8] == 0 && CrashWindowFile.decode(tomb) == null);
        // Invalid windows are never written.
        store.commit(w);
        check(fails(() -> store.commit(new CrashRecovery.Window(0, 100, 100))));
        check(fails(() -> store.commit(new CrashRecovery.Window(35, 0, 0))));
        check(fails(() -> store.commit(new CrashRecovery.Window(35, 200, 100))));
        check(fails(() -> store.commit(new CrashRecovery.Window(35, 100, 100, -1))));
        check(store.read().consumedThrough == 150);

        // Integrity: every single-bit flip of a valid record fails closed (no consent read).
        byte[] good = Files.readAllBytes(file);
        int flipped = 0;
        for (int i = 0; i < good.length; i++) for (int bit = 0; bit < 8; bit++) {
            byte[] bad = good.clone(); bad[i] ^= (byte) (1 << bit);
            final byte[] fb = bad;
            check(fails(() -> CrashWindowFile.decode(fb))); flipped++;
        }
        check(flipped == 69 * 8);
        // Truncation and extension at every length, on disk.
        for (int len = 0; len <= good.length + 3; len++) {
            if (len == good.length) continue;
            byte[] cut = new byte[len];
            System.arraycopy(good, 0, cut, 0, Math.min(len, good.length));
            Files.write(file, cut);
            check(fails(store::read));
        }
        // Tombstone with residual non-zero fields is rejected even with a matching digest.
        byte[] forged = CrashWindowFile.encode(null);
        forged[12] = 1; // version field of a kind-0 record
        byte[] resealed = reseal(forged);
        check(fails(() -> CrashWindowFile.decode(resealed)));
        // Unknown kind, future format and foreign magic fail closed even when correctly sealed.
        byte[] kind2 = CrashWindowFile.encode(w); kind2[8] = 2; byte[] k2 = reseal(kind2);
        check(fails(() -> CrashWindowFile.decode(k2)));
        byte[] future = CrashWindowFile.encode(w); future[7] = 2; byte[] fu = reseal(future);
        check(fails(() -> CrashWindowFile.decode(fu)));
        byte[] foreign = CrashWindowFile.encode(w); foreign[0] = 'X'; byte[] fo = reseal(foreign);
        check(fails(() -> CrashWindowFile.decode(fo)));
        // Sealed but semantically invalid active record is rejected.
        byte[] inv = CrashWindowFile.encode(w); inv[9] = 0; inv[10] = 0; inv[11] = 0; inv[12] = 0; // version 0
        byte[] iv = reseal(inv);
        check(fails(() -> CrashWindowFile.decode(iv)));
        // Legacy SharedPreferences-style text never migrates into a consent.
        Files.writeString(file, "1:100:35:1:1");
        check(fails(store::read));
        // A directory at the path is a fault, not a consent.
        Files.delete(file); Files.createDirectory(file);
        check(fails(store::read));
        Files.delete(file);
        check(store.read() == null);

        // Interrupted write (process death after temp, before rename): previous record intact.
        store.commit(w);
        disk.crashAfterTempBeforePublish = true;
        check(fails(() -> store.commit(new CrashRecovery.Window(35, 100, 999, 77))));
        disk.crashAfterTempBeforePublish = false;
        check(store.read().consumedThrough == 150 && temps(dir) == 0);
        // Leftover temp from a hard kill is ignored by readers and cleaned at initialization.
        Path orphan = Files.createTempFile(dir, "pepouz-crash_window_v1-", ".tmp");
        Files.write(orphan, CrashWindowFile.encode(new CrashRecovery.Window(35, 1, 1, 77)));
        check(store.read().consumedThrough == 150);
        Path unrelated = Files.createTempFile(dir, "other-", ".tmp");
        store.cleanTemps();
        check(!Files.exists(orphan) && Files.exists(unrelated));
        Files.delete(unrelated);

        // Publish failure (full disk): commit reported failed, previous record intact.
        disk.failPublish = true;
        check(fails(() -> store.commit(new CrashRecovery.Window(35, 100, 500, 77))));
        check(store.read().consumedThrough == 150 && temps(dir) == 0);
        // Revocation on full disk: tombstone fails, deletion fallback succeeds -> disabled.
        int deletes = disk.deletes;
        store.commit(null);
        check(disk.deletes == deletes + 1 && !Files.exists(file) && store.read() == null);
        // Revocation when both tombstone and deletion fail: reported, never presented as done.
        disk.failPublish = false; store.commit(w);
        disk.failPublish = true; disk.failDelete = true;
        check(fails(() -> store.commit(null)));
        check(store.read() != null);
        disk.failPublish = false; disk.failDelete = false;
        // Deletion that reports success but leaves the record: revocation not confirmed.
        disk.failPublish = true; disk.fakeDelete = true;
        check(fails(() -> store.commit(null)) && store.read() != null);
        disk.failPublish = false; disk.fakeDelete = false;
        // Data sync failure before publication: nothing published, previous record intact.
        disk.failFileSync = true;
        check(fails(() -> store.commit(new CrashRecovery.Window(35, 100, 700, 77))));
        disk.failFileSync = false;
        check(store.read().consumedThrough == 150 && temps(dir) == 0);
        // Every successful publication was preceded by a data sync.
        check(disk.fileSyncs >= disk.publishes);
        // Directory sync failure after rename: reported as unconfirmed (fail closed).
        disk.failSync = true;
        check(fails(() -> store.commit(new CrashRecovery.Window(35, 100, 600, 77))));
        disk.failSync = false;
        CrashRecovery.Window after = store.read();
        check(after != null && after.consentAt == 100); // previous or next complete record only
        check(after.consumedThrough == 150 || after.consumedThrough == 600);
        // Constructor guards.
        check(threw(() -> new CrashWindowFile(null)));
        check(threw(() -> new CrashWindowFile(file, null)));

        // Concurrency: writers and independent instances never expose a torn or invalid record.
        store.commit(new CrashRecovery.Window(35, 1, 1, 77));
        CrashWindowFile other = new CrashWindowFile(file);
        AtomicInteger bad = new AtomicInteger(), reads = new AtomicInteger();
        CountDownLatch go = new CountDownLatch(1);
        Thread[] threads = new Thread[6];
        for (int t = 0; t < threads.length; t++) {
            final int id = t;
            threads[t] = new Thread(() -> {
                try {
                    go.await();
                    for (int i = 1; i <= 150; i++) {
                        if (id % 2 == 0) {
                            CrashWindowFile s = id == 0 ? store : other;
                            s.commit(new CrashRecovery.Window(35, 1, 1 + i * 10L + id, 77));
                        } else {
                            CrashRecovery.Window x = (id == 1 ? store : other).read();
                            reads.incrementAndGet();
                            if (x == null || !x.valid() || x.scope != 77 || x.version != 35) bad.incrementAndGet();
                        }
                    }
                } catch (Exception e) { bad.incrementAndGet(); }
            });
            threads[t].start();
        }
        go.countDown();
        for (Thread t : threads) t.join();
        check(bad.get() == 0 && reads.get() == 450 && temps(dir) == 0);

        try (var s = Files.walk(dir)) { s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        System.out.println("Crash window file: " + checks + " assertions OK");
    }
    interface Thrower { void run() throws Exception; }
    static boolean threw(Thrower t) { try { t.run(); return false; } catch (Exception e) { return true; } }
    static byte[] reseal(byte[] raw) throws Exception {
        byte[] out = raw.clone();
        java.security.MessageDigest d = java.security.MessageDigest.getInstance("SHA-256");
        d.update(out, 0, CrashWindowFile.BODY);
        System.arraycopy(d.digest(), 0, out, CrashWindowFile.BODY, 32);
        return out;
    }
}
