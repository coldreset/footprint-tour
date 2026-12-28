package com.footprinttour.app;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** 更新功能中不依赖 Android 框架的校验与哈希工具，可在桌面 JVM 上直接测试。 */
final class UpdateLogic {
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private UpdateLogic() {}

    /** 只接受不含用户信息的 HTTPS 地址；升级包和版本清单都不得走明文 HTTP。 */
    static boolean isHttpsUrl(String raw) {
        if (raw == null || raw.isEmpty() || !raw.startsWith("https://")) return false;
        try {
            URL url = new URL(raw);
            return "https".equalsIgnoreCase(url.getProtocol())
                    && url.getHost() != null && !url.getHost().isEmpty()
                    && url.getUserInfo() == null;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean isValidSha256(String value) {
        if (value == null || value.length() != 64) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return false;
        }
        return true;
    }

    static String hex(byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xff;
            out[i * 2] = HEX[v >>> 4];
            out[i * 2 + 1] = HEX[v & 0x0f];
        }
        return new String(out);
    }

    static String sha256Hex(InputStream input) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            int n;
            while ((n = input.read(buffer)) != -1) digest.update(buffer, 0, n);
            return hex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /**
     * Reads the first byte position from an RFC 7233 Content-Range value such as
     * "bytes 1024-4095/8192". Returns -1 for malformed, unsatisfied or non-byte ranges.
     */
    static long contentRangeStart(String value) {
        if (value == null) return -1L;
        String raw = value.trim();
        if (raw.length() < 8 || !raw.regionMatches(true, 0, "bytes ", 0, 6)) return -1L;
        int dash = raw.indexOf('-', 6);
        if (dash <= 6 || dash == raw.length() - 1) return -1L;
        String start = raw.substring(6, dash).trim();
        for (int i = 0; i < start.length(); i++) {
            if (start.charAt(i) < '0' || start.charAt(i) > '9') return -1L;
        }
        try {
            return Long.parseLong(start);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    /** Transient HTTP failures worth retrying; authorization and missing-file errors are not. */
    static boolean isRetryableHttpStatus(int status) {
        return status == 408 || status == 425 || status == 429
                || (status >= 500 && status <= 511);
    }

    /** Exponential back-off after a failed transfer attempt, capped at eight seconds. */
    static long retryDelayMillis(int failedAttempt) {
        int exponent = Math.min(Math.max(failedAttempt, 1) - 1, 3);
        return 1000L << exponent;
    }
}
