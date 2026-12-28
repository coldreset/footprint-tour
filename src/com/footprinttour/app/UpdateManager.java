package com.footprinttour.app;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * 应用内更新：HTTPS 清单 → 用户确认 → 下载 → SHA-256 → 与当前安装包比对签名 → 系统安装确认。
 * 不自动静默安装； GitHub 只承载公开文件，不接收本应用的任何本地数据。
 */
final class UpdateManager {
    static final String ACTION_INSTALL_STATUS = "com.footprinttour.app.INSTALL_STATUS";
    // 每次发布把 update.json 与 APK 一起挂到同一个 Release；这个固定地址始终指向最新正式版。
    static final String DEFAULT_FEED_URL =
            "https://github.com/coldreset/footprint-tour/releases/latest/download/update.json";
    static final int MAX_MANIFEST_BYTES = 128 * 1024;
    static final long MAX_APK_BYTES = 150L * 1024L * 1024L;
    private static final int MAX_REDIRECTS = 5;
    // The version manifest is tiny. Keep its transport waits short and enforce an overall
    // deadline on the UI operation so a slow or unreachable GitHub route cannot pin the UI.
    static final int CHECK_CONNECT_TIMEOUT_MS = 5000;
    static final int CHECK_READ_TIMEOUT_MS = 8000;
    static final int AUTO_CHECK_DEADLINE_MS = 10000;
    static final int MANUAL_CHECK_DEADLINE_MS = 20000;

    interface Callback {
        void onProgress(String message, int percent);
        void onUpdateFound(UpdateInfo info);
        /** 检查结束且没有可用更新，或安装会话已交给系统。 */
        void onIdle(String message);
        void onError(String message);
    }

    private final Activity activity;
    private final Callback callback;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean busy = false;
    /** Invalidates late network/progress callbacks after completion, cancellation, or timeout. */
    private volatile int operationId = 0;

    UpdateManager(Activity activity, Callback callback) {
        this.activity = activity;
        this.callback = callback;
    }

    boolean isBusy() {
        return busy;
    }

    private static String t(String zh, String en) {
        return AppLocale.text(zh, en);
    }

    private static String detail(Throwable error) {
        String msg = error.getMessage();
        return msg == null || msg.isEmpty() ? error.getClass().getSimpleName() : msg;
    }

    private boolean isCurrent(int operation) {
        return operation == operationId && busy;
    }

    private void postProgress(int operation, String message, int percent) {
        main.post(() -> {
            if (isCurrent(operation) && !activity.isFinishing() && !activity.isDestroyed()) {
                callback.onProgress(message, percent);
            }
        });
    }

    private void finishIdle(int operation, String message) {
        main.post(() -> {
            if (!isCurrent(operation)) return;
            operationId++;
            busy = false;
            if (!activity.isFinishing() && !activity.isDestroyed()) callback.onIdle(message);
        });
    }

    private void finishFound(int operation, final UpdateInfo info) {
        main.post(() -> {
            if (!isCurrent(operation)) return;
            operationId++;
            busy = false;
            if (!activity.isFinishing() && !activity.isDestroyed()) callback.onUpdateFound(info);
        });
    }

    private void finishError(int operation, String message) {
        main.post(() -> {
            if (!isCurrent(operation)) return;
            operationId++;
            busy = false;
            if (!activity.isFinishing() && !activity.isDestroyed()) callback.onError(message);
        });
    }

    private PackageInfo ownPackage() throws PackageManager.NameNotFoundException {
        return activity.getPackageManager().getPackageInfo(activity.getPackageName(), PackageManager.GET_SIGNATURES);
    }

    @SuppressWarnings("deprecation")
    private static long versionCode(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    void checkForUpdates() {
        checkForUpdates(MANUAL_CHECK_DEADLINE_MS,
                t("检查更新超时，已停止等待。请检查网络后重试，或到发布页手动下载。",
                        "The update check timed out and was stopped. Check your connection and retry, or download from the release page."));
    }

    /** Startup check: silent networking, but never keeps the update card busy for more than a few seconds. */
    void checkForUpdatesInBackground() {
        checkForUpdates(AUTO_CHECK_DEADLINE_MS,
                t("自动检查更新超时，已停止等待，不影响离线选城与巡游。可稍后手动重试或到发布页下载。",
                        "The automatic update check timed out and was stopped. Offline browsing and tours are unaffected. Retry later or download from the release page."));
    }

    private void checkForUpdates(final long deadlineMs, final String deadlineMessage) {
        if (busy) return;
        busy = true;
        final int operation = ++operationId;
        callback.onProgress(t("正在检查更新…", "Checking for updates…"), -1);
        main.postDelayed(() -> {
            if (!isCurrent(operation)) return;
            operationId++;
            busy = false;
            if (!activity.isFinishing() && !activity.isDestroyed()) callback.onError(deadlineMessage);
        }, deadlineMs);
        new Thread(() -> {
            HttpURLConnection connection = null;
            try {
                PackageInfo own = ownPackage();
                connection = openHttps(DEFAULT_FEED_URL, -1L, CHECK_CONNECT_TIMEOUT_MS, CHECK_READ_TIMEOUT_MS);
                byte[] raw;
                try (InputStream in = connection.getInputStream()) {
                    raw = readLimited(in, MAX_MANIFEST_BYTES);
                }
                if (!isCurrent(operation)) return;
                UpdateInfo info = parseManifest(new String(raw, StandardCharsets.UTF_8));
                long installedCode = versionCode(own);
                if (info.versionCode <= installedCode) {
                    final String current = own.versionName == null ? String.valueOf(installedCode) : own.versionName;
                    finishIdle(operation, t("已是最新版本 v" + current, "You have the latest version v" + current));
                    return;
                }
                if (Build.VERSION.SDK_INT < info.minSdk) {
                    finishError(operation, t("新版本需要 Android API " + info.minSdk + " 或更高；当前设备为 API " + Build.VERSION.SDK_INT + "。",
                            "The new version requires Android API " + info.minSdk + " or later; this device is API " + Build.VERSION.SDK_INT + "."));
                    return;
                }
                finishFound(operation, info);
            } catch (Throwable e) {
                String reason = e instanceof SocketTimeoutException
                        ? t("请求超时，请检查网络或稍后再试。", "The request timed out. Check your connection or try again later.")
                        : detail(e);
                finishError(operation, t("检查更新失败：", "Update check failed: ") + reason);
            } finally {
                if (connection != null) connection.disconnect();
            }
        }, "update-check").start();
    }

    static UpdateInfo parseManifest(String json) throws Exception {
        JSONObject o = new JSONObject(json);
        int code = o.getInt("versionCode");
        String name = o.getString("versionName").trim();
        String url = o.getString("apkUrl").trim();
        String sha = o.getString("sha256").trim().toLowerCase();
        long size = o.getLong("size");
        int minSdk = o.optInt("minSdk", 26);
        String notes = o.optString("notes", "").trim();
        if (code <= 0 || name.isEmpty() || name.length() > 40) throw new IOException(t("清单的版本信息无效", "Invalid version in manifest"));
        if (!UpdateLogic.isHttpsUrl(url)) throw new IOException(t("清单的下载地址不是 HTTPS", "APK URL in manifest is not HTTPS"));
        if (!UpdateLogic.isValidSha256(sha)) throw new IOException(t("清单的 SHA-256 无效", "Invalid SHA-256 in manifest"));
        if (size <= 0 || size > MAX_APK_BYTES) throw new IOException(t("清单的安装包大小无效", "Invalid APK size in manifest"));
        if (minSdk < 1) throw new IOException(t("清单的最低系统版本无效", "Invalid minimum SDK in manifest"));
        if (notes.length() > 1500) notes = notes.substring(0, 1500) + "…";
        List<String> mirrors = new ArrayList<>();
        JSONArray extra = o.optJSONArray("apkMirrors");
        if (extra != null) {
            if (extra.length() > 4) throw new IOException(t("清单的备用下载地址过多", "Too many mirror URLs in manifest"));
            for (int i = 0; i < extra.length(); i++) {
                Object rawMirror = extra.opt(i);
                if (!(rawMirror instanceof String)) throw new IOException(t("清单的备用下载地址无效", "Invalid mirror URL in manifest"));
                String mirror = ((String) rawMirror).trim();
                if (mirror.length() > 2048 || !UpdateLogic.isHttpsUrl(mirror)) {
                    throw new IOException(t("清单的备用下载地址不是 HTTPS", "Mirror URL in manifest is not HTTPS"));
                }
                if (!url.equals(mirror) && !mirrors.contains(mirror)) mirrors.add(mirror);
            }
        }
        return new UpdateInfo(code, name, url, mirrors.toArray(new String[0]), sha, size, minSdk, notes);
    }

    void downloadAndInstall(final UpdateInfo info) {
        if (busy) return;
        busy = true;
        final int operation = ++operationId;
        callback.onProgress(t("准备下载 v" + info.versionName + "…", "Preparing to download v" + info.versionName + "…"), 0);
        new Thread(() -> {
            File part = new File(activity.getCacheDir(), "updates/pending-update.apk.part");
            File apk = new File(activity.getCacheDir(), "updates/update-" + info.versionCode + ".apk");
            try {
                File dir = part.getParentFile();
                if (dir != null && !dir.exists() && !dir.mkdirs()) throw new IOException("Cannot create update cache");
                String actualHash = ResumableDownload.fetch(info.downloadSources(), part, info.size,
                        UpdateManager::openHttps, new ResumableDownload.Listener() {
                            @Override
                            public void onProgress(long done, long total, int percent) {
                                if (done == total) return;
                                postProgress(operation, t("正在下载 v" + info.versionName + "… " + percent + "%（支持断点续传）",
                                        "Downloading v" + info.versionName + "… " + percent + "% (resume supported)"), percent);
                            }

                            @Override
                            public void onRetry(int nextAttempt, int maxAttempts, long done, long delayMillis) {
                                int percent = (int) Math.min(99L, done * 100L / info.size);
                                postProgress(operation, t("网络波动，将从 " + percent + "% 处自动续传（第 " + nextAttempt + "/" + maxAttempts + " 次尝试）…",
                                        "Connection interrupted. Resuming at " + percent + "% (attempt " + nextAttempt + " of " + maxAttempts + ")…"), percent);
                            }
                        });
                if (part.length() != info.size) throw new IOException(t("下载大小与清单不一致", "Downloaded size does not match manifest"));
                if (actualHash == null || !actualHash.equals(info.sha256)) {
                    throw new IOException(t("安装包 SHA-256 与清单不一致，已丢弃", "APK SHA-256 does not match manifest; download discarded"));
                }
                if (!isCurrent(operation)) return;
                postProgress(operation, t("下载完成，正在校验安装包签名…", "Download complete. Verifying APK signature…"), -2);
                if (apk.exists() && !apk.delete()) throw new IOException("Cannot replace old cached APK");
                if (!part.renameTo(apk)) throw new IOException("Cannot finalize downloaded APK");
                if (!verifyApk(apk, info)) {
                    apk.delete();
                    throw new IOException(t("安装包签名、包名或版本校验失败，已拒绝安装",
                            "APK signature, package name, or version verification failed; installation refused"));
                }
                if (!isCurrent(operation)) return;
                postProgress(operation, t("校验通过，正在打开系统安装界面…", "Verified. Opening the system installer…"), -2);
                installApk(apk);
                finishIdle(operation, t("校验通过，请在系统安装界面确认更新。", "Verified. Confirm the update in the system installer."));
            } catch (Throwable e) {
                if (part.exists()) part.delete();
                if (apk.exists()) apk.delete();
                String reason = e instanceof SocketTimeoutException
                        ? t("网络连接超时。已自动续传并尝试备用线路，仍未完成下载。请稍后重试，或到发布页手动下载安装包。",
                            "The connection timed out. Automatic resume and backup routes were tried, but the download did not finish. Please try again later or download the APK manually from the release page.")
                        : detail(e);
                finishError(operation, t("更新下载或安装准备失败：", "Update download/install preparation failed: ") + reason);
            }
        }, "update-download").start();
    }

    private static byte[] readLimited(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0, n;
        while ((n = in.read(buffer)) != -1) {
            total += n;
            if (total > max) throw new IOException("Response too large");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    private static HttpURLConnection openHttps(String raw) throws IOException {
        return openHttps(raw, -1L);
    }

    /**
     * Opens an HTTPS resource and follows redirects. For downloads, offset >= 0 asks for a
     * byte range; an origin ignoring Range may answer 200 and the caller restarts safely.
     */
    static HttpURLConnection openHttps(String raw, long offset) throws IOException {
        return openHttps(raw, offset, 30000, 45000);
    }

    static HttpURLConnection openHttps(String raw, long offset, int connectTimeoutMs, int readTimeoutMs) throws IOException {
        if (connectTimeoutMs <= 0 || readTimeoutMs <= 0) throw new IllegalArgumentException("Timeouts must be positive");
        String current = raw;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (!UpdateLogic.isHttpsUrl(current)) throw new IOException("HTTPS required");
            URL url = new URL(current);
            HttpURLConnection c = (HttpURLConnection) url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(connectTimeoutMs);
            c.setReadTimeout(readTimeoutMs);
            c.setRequestProperty("User-Agent", "FootprintTour-Updater");
            c.setRequestProperty("Accept", "application/json, application/vnd.android.package-archive, */*");
            c.setRequestProperty("Cache-Control", "no-cache");
            if (offset >= 0L) c.setRequestProperty("Range", "bytes=" + offset + "-");
            int code = c.getResponseCode();
            if (code == HttpURLConnection.HTTP_OK
                    || (offset >= 0L && code == HttpURLConnection.HTTP_PARTIAL)) return c;
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = c.getHeaderField("Location");
                c.disconnect();
                if (location == null || location.isEmpty()) throw new IOException("Redirect without Location");
                current = new URL(url, location).toString();
                continue;
            }
            c.disconnect();
            throw new UpdateHttpException(code);
        }
        throw new IOException("Too many redirects");
    }

    @SuppressWarnings("deprecation")
    private boolean verifyApk(File apk, UpdateInfo expected) {
        try {
            PackageManager pm = activity.getPackageManager();
            PackageInfo archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
            PackageInfo self = ownPackage();
            if (archive == null || archive.signatures == null || self.signatures == null) return false;
            if (!activity.getPackageName().equals(archive.packageName)) return false;
            if (versionCode(archive) != expected.versionCode) return false;
            if (!expected.versionName.equals(archive.versionName)) return false;
            return digestSet(archive.signatures).equals(digestSet(self.signatures));
        } catch (Throwable e) {
            return false;
        }
    }

    private static Set<String> digestSet(Signature[] signatures) throws Exception {
        Set<String> out = new TreeSet<>();
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (Signature signature : signatures) {
            digest.reset();
            out.add(UpdateLogic.hex(digest.digest(signature.toByteArray())));
        }
        return out;
    }

    private void installApk(File apk) throws IOException {
        PackageInstaller installer = activity.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setSize(apk.length());
        int sessionId = installer.createSession(params);
        boolean committed = false;
        try (PackageInstaller.Session session = installer.openSession(sessionId)) {
            Intent status = new Intent(ACTION_INSTALL_STATUS).setPackage(activity.getPackageName());
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent pending = PendingIntent.getBroadcast(activity, sessionId, status, flags);
            // PackageInstallFlow closes the APK input and session output streams before
            // commit(); otherwise Android rejects the session with "Files still open".
            PackageInstallFlow.writeAndCommit(new FileInputStream(apk), new PackageInstallFlow.WritableSession() {
                @Override
                public OutputStream openWrite(String name, long offset, long length) throws IOException {
                    return session.openWrite(name, offset, length);
                }

                @Override
                public void fsync(OutputStream out) throws IOException {
                    session.fsync(out);
                }

                @Override
                public void commit() throws IOException {
                    session.commit(pending.getIntentSender());
                }

                @Override
                public void abandon() {
                    try { installer.abandonSession(sessionId); } catch (RuntimeException ignored) { }
                }
            }, "base.apk", apk.length());
            committed = true;
        } finally {
            if (!committed) {
                try { installer.abandonSession(sessionId); } catch (RuntimeException ignored) {}
            }
        }
    }
}
