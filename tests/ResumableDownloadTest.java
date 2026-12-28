package com.footprinttour.app;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 桌面 JVM 本地 HTTP 回归：真实 Socket 中断、Range 续传、服务器忽略 Range、换备用源。
 * 生产环境只允许 HTTPS；这里的 127.0.0.1 HTTP 仅作为 Transport 注入到下载核心。
 */
public final class ResumableDownloadTest {
    private static int checks = 0;
    private static byte[] payload;
    private static String wantedHash;

    private static void check(boolean ok, String label) {
        checks++;
        if (!ok) throw new AssertionError("FAILED: " + label);
    }

    private static void eq(Object got, Object want, String label) {
        checks++;
        if (got == null ? want != null : !got.equals(want)) {
            throw new AssertionError("FAILED: " + label + " expected=[" + want + "] got=[" + got + "]");
        }
    }

    private static HttpURLConnection localOpen(String raw, long offset) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(raw).openConnection();
        c.setConnectTimeout(3000);
        c.setReadTimeout(3000);
        if (offset >= 0L) c.setRequestProperty("Range", "bytes=" + offset + "-");
        int status = c.getResponseCode();
        if (status == 200 || status == 206) return c;
        c.disconnect();
        throw new UpdateHttpException(status);
    }

    private static final class Events implements ResumableDownload.Listener {
        final List<Integer> progress = new ArrayList<>();
        final List<Long> retryAt = new ArrayList<>();
        int retries = 0;

        @Override
        public void onProgress(long done, long total, int percent) {
            check(done >= 0 && done <= total, "progress bounds");
            progress.add(percent);
        }

        @Override
        public void onRetry(int nextAttempt, int maxAttempts, long done, long delayMillis) {
            retries++;
            eq(maxAttempts, ResumableDownload.MAX_ATTEMPTS, "advertised attempt budget");
            check(nextAttempt >= 2 && nextAttempt <= maxAttempts, "retry ordinal");
            check(delayMillis >= 1000 && delayMillis <= 8000, "retry delay bounds");
            retryAt.add(done);
        }
    }

    private static void sendRange(HttpExchange ex, int status, int start, int count) throws IOException {
        ex.getResponseHeaders().set("Content-Type", "application/octet-stream");
        if (status == 206) {
            ex.getResponseHeaders().set("Content-Range", "bytes " + start + "-" + (payload.length - 1) + "/" + payload.length);
        }
        ex.sendResponseHeaders(status, count);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(payload, start, count);
            out.flush();
        }
    }

    private static void dropAfter(HttpExchange ex, int start, int count, boolean ignoreRange) throws IOException {
        int total = payload.length;
        ex.getResponseHeaders().set("Content-Type", "application/octet-stream");
        boolean partial = !ignoreRange && start > 0;
        if (partial) ex.getResponseHeaders().set("Content-Range", "bytes " + start + "-" + (total - 1) + "/" + total);
        int remaining = ignoreRange ? total : total - start;
        ex.sendResponseHeaders(partial ? 206 : 200, remaining);
        OutputStream out = ex.getResponseBody();
        out.write(payload, start, count);
        out.flush();
        // Close the TCP exchange before Content-Length bytes are written: the client sees a broken download.
        ex.close();
    }

    private static String run(File dir, String name, String[] sources, ResumableDownload.Listener listener) throws Exception {
        File out = new File(dir, name);
        return ResumableDownload.fetch(sources, out, payload.length, ResumableDownloadTest::localOpen, listener);
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE);
        payload = new byte[300000];
        for (int i = 0; i < payload.length; i++) payload[i] = (byte) ((i * 31 + 7) & 255);
        wantedHash = UpdateLogic.sha256Hex(new ByteArrayInputStream(payload));
        File dir = Files.createTempDirectory("footprint-resume-test").toFile();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final AtomicInteger requests = new AtomicInteger();
        final List<String> ranges = Collections.synchronizedList(new ArrayList<>());
        final AtomicInteger thirdAttempts = new AtomicInteger();

        // 1. 主线路传一部分后断流，备用线路按 Range 续传剩余字节。
        server.createContext("/primary-drop", ex -> {
            requests.incrementAndGet();
            ranges.add(ex.getRequestHeaders().getFirst("Range"));
            int[] range = parseRange(ex);
            if (range == null || range[0] == 0) {
                dropAfter(ex, 0, 120000, false);
            } else {
                int start = range[0];
                sendRange(ex, 206, start, payload.length - start);
            }
        });
        server.createContext("/mirror-rest", ex -> {
            requests.incrementAndGet();
            ranges.add(ex.getRequestHeaders().getFirst("Range"));
            int[] range = parseRange(ex);
            if (range == null) throw new IOException("mirror expected a Range request");
            sendRange(ex, 206, range[0], payload.length - range[0]);
        });

        // 2. 服务器忽略 Range，每次返回完整 200；客户端应丢弃前段并从零重来。
        server.createContext("/ignore-range", ex -> {
            requests.incrementAndGet();
            ranges.add(ex.getRequestHeaders().getFirst("Range"));
            int[] range = parseRange(ex);
            if (range == null || range[0] == 0) {
                dropAfter(ex, 0, 77777, true);
            } else {
                ex.getResponseHeaders().set("Content-Type", "application/octet-stream");
                ex.sendResponseHeaders(200, payload.length);
                try (OutputStream out = ex.getResponseBody()) { out.write(payload); }
            }
        });

        // 3. 两次续传都在不同位置断流，第三次才完成；同时覆盖主/备线路轮换。
        server.createContext("/twice-left", ex -> {
            requests.incrementAndGet();
            ranges.add(ex.getRequestHeaders().getFirst("Range"));
            int[] range = parseRange(ex);
            int start = range == null ? 0 : range[0];
            if (start == 0) dropAfter(ex, 0, 50000, false);
            else if (start == 90000) sendRange(ex, 206, start, payload.length - start);
            else throw new IOException("unexpected offset " + start);
        });
        server.createContext("/twice-right", ex -> {
            requests.incrementAndGet();
            ranges.add(ex.getRequestHeaders().getFirst("Range"));
            int[] range = parseRange(ex);
            if (range == null) throw new IOException("mirror should only receive resume request");
            if (range[0] == 50000) dropAfter(ex, range[0], 40000, false);
            else sendRange(ex, 206, range[0], payload.length - range[0]);
        });
        server.createContext("/down503", ex -> {
            requests.incrementAndGet();
            ex.sendResponseHeaders(503, -1);
            ex.close();
        });
        server.createContext("/missing404", ex -> {
            requests.incrementAndGet();
            ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            byte[] body = "{\"message\":\"Not Found\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(404, body.length);
            try (OutputStream out = ex.getResponseBody()) { out.write(body); }
        });
        server.setExecutor(null);
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            Events first = new Events();
            String h1 = run(dir, "one.apk", new String[] {base + "/primary-drop", base + "/mirror-rest"}, first);
            eq(h1, wantedHash, "resumed bytes hash");
            eq(Files.size(new File(dir, "one.apk").toPath()), (long) payload.length, "resumed exact size");
            check(Files.readAllBytes(new File(dir, "one.apk").toPath()).length == payload.length, "resumed file readable");
            eq(first.retries, 1, "one retry after drop");
            eq(first.retryAt.get(0), 120000L, "retry knows bytes already persisted");
            eq(ranges.get(0), "bytes=0-", "first request starts at byte zero");
            eq(ranges.get(1), "bytes=120000-", "second request asks for exact missing range");

            ranges.clear();
            Events ignoring = new Events();
            String h2 = run(dir, "two.apk", new String[] {base + "/ignore-range"}, ignoring);
            eq(h2, wantedHash, "server ignoring Range restarts safely");
            eq(ignoring.retries, 1, "ignored Range takes one retry");
            check(ranges.size() == 2, "two requests when Range ignored");
            eq(ranges.get(1), "bytes=77777-", "client tried to resume before 200 handling");
            eq(Files.size(new File(dir, "two.apk").toPath()), (long) payload.length, "restarted file has no stale prefix");

            ranges.clear();
            Events twice = new Events();
            String h3 = run(dir, "three.apk", new String[] {base + "/twice-left", base + "/twice-right"}, twice);
            eq(h3, wantedHash, "multiple resumes hash");
            eq(twice.retries, 2, "two interruptions");
            eq(ranges.get(0), "bytes=0-", "twice: first starts at zero");
            eq(ranges.get(1), "bytes=50000-", "twice: first resume on alternate");
            eq(ranges.get(2), "bytes=90000-", "twice: second resume back on primary");
            eq(Files.size(new File(dir, "three.apk").toPath()), (long) payload.length, "twice: final size");

            Events unavailable = new Events();
            String h4 = run(dir, "four.apk", new String[] {base + "/down503", base + "/mirror-rest"}, unavailable);
            eq(h4, wantedHash, "503 falls over to healthy mirror");
            eq(unavailable.retries, 1, "503 triggers retry");

            requests.set(0);
            boolean notFound = false;
            try {
                run(dir, "five.apk", new String[] {base + "/missing404", base + "/missing404"}, new Events());
            } catch (UpdateHttpException e) {
                notFound = e.status == 404;
            }
            check(notFound, "404 after all mirrors rejected surfaces HTTP error");
            eq(requests.get(), 2, "hard 404 does not hammer one host twelve times");

            System.out.println("ALL RESUMABLE DOWNLOAD TESTS PASSED (" + checks + " checks)");
        } finally {
            server.stop(0);
            File[] leftovers = dir.listFiles();
            if (leftovers != null) for (File f : leftovers) f.delete();
            dir.delete();
        }
    }

    private static int[] parseRange(HttpExchange ex) {
        String value = ex.getRequestHeaders().getFirst("Range");
        if (value == null || !value.startsWith("bytes=") || !value.endsWith("-")) return null;
        String digits = value.substring("bytes=".length(), value.length() - 1);
        if (digits.isEmpty() || digits.length() > 10) return null;
        for (int i = 0; i < digits.length(); i++) {
            if (digits.charAt(i) < '0' || digits.charAt(i) > '9') return null;
        }
        long start = Long.parseLong(digits);
        if (start < 0 || start > Integer.MAX_VALUE) return null;
        return new int[] {(int) start};
    }
}
