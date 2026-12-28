package com.footprinttour.app;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Orders writes, stream closure and the installer commit for one APK update.
 *
 * <p>Android's PackageInstaller rejects commit() with "Files still open" while the
 * stream from openWrite() is open. Keeping this small transaction free of Android
 * types lets the desktop JVM tests exercise that ordering directly.</p>
 */
final class PackageInstallFlow {
    interface WritableSession {
        OutputStream openWrite(String name, long offsetBytes, long lengthBytes) throws IOException;
        void fsync(OutputStream out) throws IOException;
        void commit() throws IOException;
        void abandon();
    }

    private PackageInstallFlow() { }

    /**
     * Copies the APK into the session, closes the output stream (and input stream)
     * completely, and only then seals the session with commit(). Any failure abandons
     * the session and never attempts to commit a partially written package.
     */
    static void writeAndCommit(InputStream input, WritableSession session, String name, long length) throws IOException {
        boolean committed = false;
        try {
            try (InputStream source = input;
                 OutputStream target = session.openWrite(name, 0L, length)) {
                byte[] buffer = new byte[65536];
                int count;
                while ((count = source.read(buffer)) != -1) target.write(buffer, 0, count);
                target.flush();
                session.fsync(target);
            }
            // Both try-with-resources blocks above have completed: no stream is open here.
            session.commit();
            committed = true;
        } finally {
            if (!committed) {
                try { session.abandon(); } catch (RuntimeException ignored) { }
            }
        }
    }
}
