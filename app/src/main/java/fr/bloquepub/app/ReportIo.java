package fr.bloquepub.app;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** One explicitly requested export at a time; no persistent queue or Activity reference. */
final class ReportIo {
    interface Destination { OutputStream open() throws IOException; }
    private final AtomicBoolean busy = new AtomicBoolean();
    boolean busy() { return busy.get(); }
    boolean export(String text, Destination destination, Consumer<Boolean> completion) {
        return exportBytes(text.getBytes(StandardCharsets.UTF_8),destination,completion);
    }
    boolean exportBytes(byte[] data, Destination destination, Consumer<Boolean> completion) {
        if(data==null||data.length>AuditExport.MAX_BYTES)throw new IllegalArgumentException("Rapport absent ou trop volumineux");
        if (!busy.compareAndSet(false,true)) return false;
        try {
            // Freeze the explicitly submitted payload before asynchronous destination access.
            final byte[] snapshot = data.clone();
            new Thread(() -> {
                boolean ok = false;
                try {
                    try (OutputStream out = destination.open()) {
                        if (out == null) throw new IOException("Destination indisponible");
                        out.write(snapshot);
                    }
                    ok = true;
                } catch (IOException | RuntimeException ignored) {
                    // Never include report contents or destination details in the error.
                } finally { busy.set(false); }
                completion.accept(ok);
            },"bp-report-export").start();
            return true;
        } catch (RuntimeException | Error e) { busy.set(false); throw e; }
    }
    /** Check the known AtomicFile paths after deletion, rather than reporting false success. */
    static void requireAbsent(File base) throws IOException {
        for (String suffix : new String[]{"", ".bak", ".new"})
            if (new File(base.getPath()+suffix).exists()) throw new IOException("Rapport local encore présent");
    }
}
