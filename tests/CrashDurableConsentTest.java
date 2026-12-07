package fr.bloquepub.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/** CrashRecovery with the real durable file: process restarts, qualified scope, update,
 * clock rollback, revocation (including disk failures), consumption-before-send and races. */
public final class CrashDurableConsentTest {
    static int checks;
    static void check(boolean b) { checks++; if (!b) throw new AssertionError("check " + checks); }
    static final class IO implements CrashRecovery.History, CrashReports.Transport {
        int reads, sends; boolean failSend; String payload;
        CrashExitWindow.Exit[] exits = {};
        public synchronized CrashExitWindow.Exit[] read() { reads++; return exits; }
        public synchronized void send(byte[] b) throws IOException {
            sends++; payload = new String(b, StandardCharsets.US_ASCII);
            if (failSend) throw new IOException("network");
        }
    }
    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("pepouz-crash-consent");
        Path file = dir.resolve("crash_window_v1");
        CrashWindowCrashDisk disk = new CrashWindowCrashDisk();
        long scope = CrashRecovery.scopeOf(1, "recipient-a", 1);
        IO io = new IO();

        // Scope fingerprint: positive, stable, sensitive to schema, recipient and retention policy.
        check(scope > 0 && scope == CrashRecovery.scopeOf(1, "recipient-a", 1));
        check(scope != CrashRecovery.scopeOf(2, "recipient-a", 1));
        check(scope != CrashRecovery.scopeOf(1, "recipient-b", 1));
        check(scope != CrashRecovery.scopeOf(1, "recipient-a", 2));
        check(threw(() -> CrashRecovery.scopeOf(0, "x", 1)) && threw(() -> CrashRecovery.scopeOf(1, "", 1))
                && threw(() -> CrashRecovery.scopeOf(1, null, 1)) && threw(() -> CrashRecovery.scopeOf(1, "x", 0)));
        check(threw(() -> new CrashRecovery(new CrashWindowFile(file), io, io, 35, -1)));

        // 1. Default: nothing on disk, nothing read, no consent created by resume.
        CrashRecovery p1 = new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope);
        check(!p1.resume(100) && p1.status() == CrashRecovery.Status.OFF && !Files.exists(file) && io.reads == 0);
        check(p1.recover(100) == CrashRecovery.Result.DISABLED && io.reads == 0);
        // Without a transport (no qualified recipient) neither confirm nor resume is possible.
        CrashRecovery noTransport = new CrashRecovery(new CrashWindowFile(file, disk), io, null, 35, scope);
        check(!noTransport.confirm(100, false) && !noTransport.resume(100) && !Files.exists(file));

        // 2. Explicit confirmation persists with its scope.
        check(p1.confirm(100, false) && p1.status() == CrashRecovery.Status.ON);
        CrashRecovery.Window w = new CrashWindowFile(file).read();
        check(w.scope == scope && w.version == 35 && w.consentAt == 100 && w.consumedThrough == 100);

        // A process without transport never resumes nor reads, even with a stored consent.
        CrashRecovery noT = new CrashRecovery(new CrashWindowFile(file, disk), io, null, 35, scope);
        check(!noT.resume(150) && noT.status() == CrashRecovery.Status.OFF && new CrashWindowFile(file).read() != null && io.reads == 0);

        // 3. New process (same scope): automatic resume, no new consent prompt, history read only after.
        io.exits = new CrashExitWindow.Exit[]{new CrashExitWindow.Exit(180, 4), new CrashExitWindow.Exit(170, 5),
                new CrashExitWindow.Exit(90, 4)};
        CrashRecovery p2 = new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope);
        check(p2.status() == CrashRecovery.Status.OFF && p2.recover(200) == CrashRecovery.Result.DISABLED && io.reads == 0);
        check(p2.resume(200) && p2.status() == CrashRecovery.Status.ON);
        check(p2.recover(200) == CrashRecovery.Result.SENT && io.reads == 1);
        check(io.payload.equals("{\"schema\":1,\"versionCode\":35,\"java\":1,\"native\":1}"));
        check(new CrashWindowFile(file).read().consumedThrough == 200);
        // Consumption is durable across processes: the same events are never sent again.
        CrashRecovery p3 = new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope);
        check(p3.resume(250) && p3.recover(250) == CrashRecovery.Result.EMPTY && io.sends == 1);
        // resume is idempotent in a process.
        check(p3.resume(260));

        // 4. Consume-before-send: transport failure never re-sends the same aggregate.
        io.exits = new CrashExitWindow.Exit[]{new CrashExitWindow.Exit(300, 4)};
        io.failSend = true;
        check(p3.recover(310) == CrashRecovery.Result.FAILED && io.sends == 2);
        io.failSend = false;
        CrashRecovery p4 = new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope);
        check(p4.resume(320) && p4.recover(320) == CrashRecovery.Result.EMPTY && io.sends == 2);
        // Commit failure before send: nothing is transmitted.
        io.exits = new CrashExitWindow.Exit[]{new CrashExitWindow.Exit(330, 5)};
        disk.failPublish = true;
        check(p4.recover(340) == CrashRecovery.Result.FAILED && io.sends == 2 && p4.status() == CrashRecovery.Status.FAULT);
        disk.failPublish = false;
        check(p4.recover(341) == CrashRecovery.Result.DISABLED && !p4.resume(341));

        // 5. Application update: consent kept for the same scope, window restarted, older events dropped.
        CrashRecovery v36 = new CrashRecovery(new CrashWindowFile(file, disk), io, io, 36, scope);
        check(v36.resume(400));
        w = new CrashWindowFile(file).read();
        check(w.version == 36 && w.consentAt == 400 && w.consumedThrough == 400);
        check(v36.recover(410) == CrashRecovery.Result.EMPTY && io.sends == 2);
        // Downgrade behaves the same: fresh window for the running version.
        CrashRecovery v35 = new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope);
        check(v35.resume(420) && new CrashWindowFile(file).read().version == 35);

        // 6. Changed recipient/schema/retention: stored consent erased, nothing read, no send.
        int reads = io.reads;
        CrashRecovery other = new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, CrashRecovery.scopeOf(1, "recipient-b", 1));
        check(!other.resume(430) && new CrashWindowFile(file).read() == null && io.reads == reads);
        // The former scope cannot resurrect it either.
        check(!new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope).resume(431));

        // 7. Legacy per-process mode (scope 0) never resumes, even with a stored consent.
        CrashRecovery legacy = new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35);
        check(legacy.confirm(440, false));
        check(!new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35).resume(450));
        // A legacy (scope 0) record never authorizes a qualified scope.
        check(!new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope).resume(450));
        check(new CrashWindowFile(file).read() == null);
        // Explicit "recover earlier" never adopts a window of a different scope.
        check(legacy.confirm(460, false));
        CrashRecovery adopt = new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope);
        check(adopt.confirm(470, true) && new CrashWindowFile(file).read().consentAt == 470
                && new CrashWindowFile(file).read().scope == scope);

        // recover() re-checks the scope of what is on disk: a foreign-scope record written by
        // another owner disarms this process and is erased, nothing is read or sent.
        CrashRecovery live = new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope);
        check(live.resume(480));
        new CrashWindowFile(file).commit(new CrashRecovery.Window(35, 480, 480, 0));
        reads = io.reads;
        check(live.recover(490) == CrashRecovery.Result.DISABLED && io.reads == reads && new CrashWindowFile(file).read() == null);
        check(live.status() == CrashRecovery.Status.OFF);
        check(adopt.confirm(470, false));

        // 8. Clock rollback below the consumed bound: consent erased (fail closed).
        CrashRecovery back = new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope);
        check(!back.resume(100) && new CrashWindowFile(file).read() == null && back.status() == CrashRecovery.Status.OFF);

        // 9. Corrupted record: fault, never a consent; explicit revocation repairs it.
        check(adopt.confirm(500, false));
        byte[] raw = Files.readAllBytes(file); raw[20] ^= 1; Files.write(file, raw);
        reads = io.reads;
        CrashRecovery corrupt = new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope);
        check(!corrupt.resume(510) && corrupt.status() == CrashRecovery.Status.FAULT && io.reads == reads);
        check(corrupt.recover(510) == CrashRecovery.Result.DISABLED && !corrupt.confirm(510, false));
        check(corrupt.revoke() && corrupt.status() == CrashRecovery.Status.OFF && new CrashWindowFile(file).read() == null);
        check(corrupt.confirm(520, false) && corrupt.status() == CrashRecovery.Status.ON);

        // 10. Revocation: immediate in-process, durable for every later process.
        check(corrupt.revoke() && corrupt.recover(530) == CrashRecovery.Result.DISABLED);
        check(!new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope).resume(540));
        // Full disk during revocation: tombstone fails, deletion fallback confirms it.
        check(corrupt.confirm(550, false));
        disk.failPublish = true;
        check(corrupt.revoke() && !Files.exists(file) && corrupt.status() == CrashRecovery.Status.OFF);
        disk.failPublish = false;
        check(!new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope).resume(560));
        // Total disk failure: process disarmed at once, failure reported (FAULT), never "confirmed";
        // the durable consent may survive and is shown again by status() in the next process.
        check(corrupt.confirm(570, false));
        disk.failPublish = true; disk.failDelete = true;
        check(!corrupt.revoke() && corrupt.status() == CrashRecovery.Status.FAULT);
        check(corrupt.recover(580) == CrashRecovery.Result.DISABLED && !corrupt.confirm(580, false));
        disk.failPublish = false; disk.failDelete = false;
        // Retrying revocation once the disk recovers succeeds and clears the fault.
        check(corrupt.revoke() && corrupt.status() == CrashRecovery.Status.OFF);
        check(!new CrashRecovery(new CrashWindowFile(file, disk), io, io, 35, scope).resume(590));

        // 11. Ambiguous history: no consumption, no send.
        check(corrupt.confirm(600, false));
        io.exits = null;
        int sends = io.sends;
        check(corrupt.recover(610) == CrashRecovery.Result.AMBIGUOUS && io.sends == sends
                && new CrashWindowFile(file).read().consumedThrough == 600);
        io.exits = new CrashExitWindow.Exit[]{};

        // 12. Races in one process: revoke, recover and resume interleaved by threads on the single
        // owner. Invariants: no exception, every send follows a durable consumption, final state coherent.
        io.exits = new CrashExitWindow.Exit[]{new CrashExitWindow.Exit(650, 4)};
        CrashRecovery owner = new CrashRecovery(new CrashWindowFile(file), io, io, 35, scope);
        check(owner.confirm(620, false));
        AtomicInteger errors = new AtomicInteger(), sent = new AtomicInteger();
        AtomicInteger clock = new AtomicInteger(700);
        CountDownLatch go = new CountDownLatch(1);
        Thread[] ts = new Thread[4];
        for (int t = 0; t < ts.length; t++) {
            final int id = t;
            ts[t] = new Thread(() -> {
                try {
                    go.await();
                    for (int i = 0; i < 200; i++) {
                        long now = clock.incrementAndGet();
                        if (id == 0 && i % 50 == 49) owner.revoke();
                        else if (id == 1 && i % 50 == 0) owner.confirm(now, false);
                        else if (id == 2) owner.resume(now);
                        else if (owner.recover(now) == CrashRecovery.Result.SENT) sent.incrementAndGet();
                    }
                } catch (Throwable e) { errors.incrementAndGet(); }
            });
            ts[t].start();
        }
        go.countDown();
        for (Thread t : ts) t.join();
        check(errors.get() == 0 && owner.status() != CrashRecovery.Status.FAULT);
        // The single event at 650 precedes every consent granted during the race: never sent there.
        check(sent.get() <= 1);
        CrashRecovery.Window last = new CrashWindowFile(file).read();
        check(last == null || (last.valid() && last.scope == scope && last.version == 35));
        check(owner.revoke() && new CrashWindowFile(file).read() == null);

        try (var s = Files.walk(dir)) { s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        System.out.println("Crash durable consent: " + checks + " assertions OK");
    }
    static final class CrashWindowCrashDisk implements CrashWindowFile.Disk {
        boolean failPublish, failDelete;
        public void syncFile(java.io.FileOutputStream out) throws IOException { CrashWindowFile.SYSTEM.syncFile(out); }
        public void publish(Path from, Path to) throws IOException { if (failPublish) throw new IOException("ENOSPC"); CrashWindowFile.SYSTEM.publish(from, to); }
        public void delete(Path p) throws IOException { if (failDelete) throw new IOException("EROFS"); Files.deleteIfExists(p); }
        public void syncDirectory(Path d) throws IOException { CrashWindowFile.SYSTEM.syncDirectory(d); }
    }
    interface Thrower { void run() throws Exception; }
    static boolean threw(Thrower t) { try { t.run(); return false; } catch (Exception e) { return true; } }
}
