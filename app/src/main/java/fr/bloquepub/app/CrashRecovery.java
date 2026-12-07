package fr.bloquepub.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Candidate recovery policy; no Android registration. One serialized owner per store.
 * Without a qualified scope, disk state alone never authorizes observing history or sending it.
 * 21f74: with a qualified, non-zero scope (fingerprint of schema, recipient and retention
 * policy), a prior explicit confirmation may be resumed durably by a new process. */
final class CrashRecovery {
    enum Result { DISABLED, EMPTY, AMBIGUOUS, SENT, FAILED }
    /** OFF: not authorized. ON: authorized in this process. FAULT: storage failed; a failed
     * revocation is never presented as confirmed and the disk may still hold a consent. */
    enum Status { OFF, ON, FAULT }
    static final class Window {
        final int version;
        final long consentAt, consumedThrough, scope;
        Window(int version, long consentAt, long consumedThrough) { this(version, consentAt, consumedThrough, 0); }
        Window(int version, long consentAt, long consumedThrough, long scope) {
            this.version = version; this.consentAt = consentAt; this.consumedThrough = consumedThrough; this.scope = scope;
        }
        boolean valid() { return version > 0 && consentAt > 0 && consumedThrough >= consentAt && scope >= 0; }
    }
    /** Positive non-zero fingerprint of what the user agreed to. Any change requires a new consent. */
    static long scopeOf(int schema, String recipient, int retentionPolicy) {
        if (schema <= 0 || retentionPolicy <= 0 || recipient == null || recipient.isEmpty() || recipient.length() > 512)
            throw new IllegalArgumentException();
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(("pepouz-crash-scope\n" + schema
                    + "\n" + recipient + "\n" + retentionPolicy).getBytes(StandardCharsets.UTF_8));
            long v = 0;
            for (int i = 0; i < 8; i++) v = (v << 8) | (h[i] & 0xff);
            v &= Long.MAX_VALUE;
            return v == 0 ? 1 : v;
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    interface Store {
        Window read() throws IOException;
        // Null means disabled. Commit must be atomic, durable, and report errors.
        void commit(Window window) throws IOException;
    }
    interface History { CrashExitWindow.Exit[] read() throws IOException; }
    private final Store store;
    private final History history;
    private final CrashReports.Transport transport;
    private final int version;
    private final long scope;
    private boolean authorized, fault;
    CrashRecovery(Store store, History history, CrashReports.Transport transport, int version) {
        this(store, history, transport, version, 0);
    }
    CrashRecovery(Store store, History history, CrashReports.Transport transport, int version, long scope) {
        if (store == null || history == null || version <= 0 || scope < 0) throw new IllegalArgumentException();
        this.store = store; this.history = history; this.transport = transport; this.version = version; this.scope = scope;
    }
    // Explicit confirmation in THIS process, including permission to recover earlier events.
    // A previous window may be resumed only if the user explicitly chooses this.
    synchronized boolean confirm(long now, boolean recoverEarlier) {
        if (fault || transport == null || now <= 0) return false;
        authorized = false;
        try {
            Window old = store.read();
            if (old != null && !old.valid()) throw new IOException("Invalid window");
            Window next = recoverEarlier && old != null && old.version == version && old.scope == scope
                    && now >= old.consumedThrough ? old : new Window(version, now, now, scope);
            store.commit(next);
            authorized = true;
            return true;
        } catch (IOException | RuntimeException e) { fault = true; return false; }
    }
    /** Durable automatic mode for a new process. Never creates a consent: it only restores a
     * prior explicit confirmation stored for exactly this qualified scope. Without a transport or
     * qualified scope it reads nothing. Mismatch, clock rollback or invalid state fail closed and
     * erase the consent; an application update restarts the window (no older-version events). */
    synchronized boolean resume(long now) {
        if (authorized) return true;
        if (fault || transport == null || scope == 0 || now <= 0) return false;
        try {
            Window w = store.read();
            if (w == null) return false;
            if (!w.valid() || w.scope != scope || now < w.consumedThrough) { store.commit(null); return false; }
            if (w.version != version) store.commit(new Window(version, now, now, scope));
            authorized = true;
            return true;
        } catch (IOException | RuntimeException e) { fault = true; return false; }
    }
    /** Revocation disarms this process immediately, even if the disk write fails. Only a
     * confirmed write clears an earlier storage fault: the state is then known to be off. */
    synchronized boolean revoke() {
        authorized = false;
        try { store.commit(null); fault = false; return true; }
        catch (IOException | RuntimeException e) { fault = true; return false; }
    }
    synchronized Status status() { return fault ? Status.FAULT : authorized ? Status.ON : Status.OFF; }
    synchronized Result recover(long now) {
        if (!authorized || fault || transport == null) return Result.DISABLED;
        try {
            Window w = store.read();
            if (w == null || !w.valid() || w.version != version || w.scope != scope || now < w.consumedThrough) {
                authorized = false;
                store.commit(null);
                return Result.DISABLED;
            }
            // No read of system history before confirmed consent and valid version/window.
            CrashExitWindow.Counts c = CrashExitWindow.classify(history.read(), w.consentAt, w.consumedThrough, now);
            if (c == null) return Result.AMBIGUOUS;
            // Commit before sending, including empty windows. Never retry a consumed aggregate.
            store.commit(new Window(version, w.consentAt, now, scope));
            if (c.javaCount == 0 && c.nativeCount == 0) return Result.EMPTY;
            byte[] payload = ("{\"schema\":1,\"versionCode\":" + version + ",\"java\":" + c.javaCount
                    + ",\"native\":" + c.nativeCount + "}").getBytes(StandardCharsets.US_ASCII);
            try { transport.send(payload); return Result.SENT; }
            catch (IOException | RuntimeException e) { return Result.FAILED; }
        } catch (IOException | RuntimeException e) { fault = true; authorized = false; return Result.FAILED; }
    }
}
