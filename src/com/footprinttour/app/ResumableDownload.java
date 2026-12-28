package com.footprinttour.app;

import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Downloads one immutable release asset into a cache file with byte-range resume.
 * A stalled or reset connection is reopened at the first missing byte, rotating through
 * the supplied HTTPS sources. The caller must still compare the returned SHA-256 and
 * verify the APK before installing it.
 */
final class ResumableDownload {
    interface Transport {
        /** Opens the URL, requests {@code bytes=offset-} when offset is non-negative, follows HTTPS redirects. */
        HttpURLConnection open(String url, long offset) throws IOException;
    }

    interface Listener {
        void onProgress(long done, long total, int percent);
        void onRetry(int nextAttempt, int maxAttempts, long done, long delayMillis);
    }

    static final int MAX_ATTEMPTS = 12;

    private ResumableDownload() {}

    static String fetch(String[] sources, File target, long expectedSize,
                        Transport transport, Listener listener) throws IOException {
        if (sources == null || sources.length == 0) throw new IOException("No download source");
        if (expectedSize <= 0) throw new IOException("Invalid download size");
        if (target.exists() && !target.delete()) throw new IOException("Cannot clear old partial download");
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
        long done = 0L;
        int lastPercent = -1;
        boolean[] hardRejected = new boolean[sources.length];
        int rejectedCount = 0;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            // Start with the canonical release URL, then alternate the mirrors on every retry.
            int sourceIndex = (attempt - 1) % sources.length;
            String source = sources[sourceIndex];
            HttpURLConnection connection = null;
            try {
                connection = transport.open(source, done);
                int status = connection.getResponseCode();
                if (status == HttpURLConnection.HTTP_PARTIAL) {
                    long start = UpdateLogic.contentRangeStart(connection.getHeaderField("Content-Range"));
                    if (start != done) {
                        throw new IOException("Unexpected Content-Range start " + start + ", expected " + done);
                    }
                } else if (status == HttpURLConnection.HTTP_OK) {
                    if (done > 0L) {
                        // This mirror ignores Range. Its complete response is still usable from byte zero.
                        done = 0L;
                        digest.reset();
                        lastPercent = -1;
                        listener.onProgress(0L, expectedSize, 0);
                    }
                } else {
                    throw new IOException("Unexpected HTTP " + status);
                }
                boolean append = done > 0L;
                try (InputStream in = connection.getInputStream();
                     FileOutputStream out = new FileOutputStream(target, append)) {
                    byte[] buffer = new byte[65536];
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        if (done + n > expectedSize) throw new IOException("Downloaded size exceeds manifest");
                        out.write(buffer, 0, n);
                        digest.update(buffer, 0, n);
                        done += n;
                        int percent = (int) Math.min(100L, done * 100L / expectedSize);
                        if (percent != lastPercent) {
                            lastPercent = percent;
                            listener.onProgress(done, expectedSize, percent);
                        }
                        if (done == expectedSize) break;
                    }
                    out.flush();
                    out.getFD().sync();
                }
                if (done == expectedSize) return UpdateLogic.hex(digest.digest());
                throw new EOFException("Connection closed at " + done + " of " + expectedSize + " bytes");
            } catch (IOException e) {
                if (!retryable(e)) {
                    if (!hardRejected[sourceIndex]) {
                        hardRejected[sourceIndex] = true;
                        rejectedCount++;
                    }
                    // A missing or forbidden asset on one host must not prevent trying another mirror.
                    if (rejectedCount >= sources.length) throw e;
                }
                if (attempt >= MAX_ATTEMPTS) throw e;
                long delay = UpdateLogic.retryDelayMillis(attempt);
                listener.onRetry(attempt + 1, MAX_ATTEMPTS, done, delay);
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    IOException stopped = new IOException("Download interrupted");
                    stopped.initCause(interrupted);
                    throw stopped;
                }
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
        throw new IOException("Download attempts exhausted");
    }

    private static boolean retryable(IOException error) {
        if (error instanceof UpdateHttpException) {
            return UpdateLogic.isRetryableHttpStatus(((UpdateHttpException) error).status);
        }
        return true;
    }
}
