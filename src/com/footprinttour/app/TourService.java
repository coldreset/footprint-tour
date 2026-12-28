package com.footprinttour.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * 前台“巡游”服务。
 *
 * 默认路径：作为“开发者选项 → 选择虚拟定位应用”里选中的 App，
 * 通过 LocationManager.addTestProvider 依次写入每个城市的位置。
 *
 * 实验路径：Root 模式下用 su 调系统的 `cmd location providers add-test-provider`，
 * 以系统级测试提供者写入位置（不保证所有 ROM 可用）。
 */
public class TourService extends Service {
    public static final String ACTION_START = "com.footprinttour.app.action.START";
    public static final String ACTION_PAUSE = "com.footprinttour.app.action.PAUSE";
    public static final String ACTION_RESUME = "com.footprinttour.app.action.RESUME";
    public static final String ACTION_STOP = "com.footprinttour.app.action.STOP";

    /** 路线文件由 Activity 写入本应用缓存目录：每行 lat\tlng\tname。 */
    public static final String EXTRA_PLAN = "plan_path";
    public static final String EXTRA_DWELL_MS = "dwell_ms";
    public static final String EXTRA_ROOT = "root";

    private static final String CHANNEL_ID = "tour_progress";
    private static final int NOTIF_ID = 2107;
    private static final long PUSH_INTERVAL_MS = 800L;
    private static final long TICK_MS = 200L;

    // ---- 供 Activity 读取的进程内状态 ----
    public static volatile boolean starting = false;
    public static volatile boolean running = false;
    public static volatile boolean paused = false;
    public static volatile boolean completed = false;
    public static volatile boolean stopped = false;
    public static volatile String error = null;
    public static volatile int index = -1;
    public static volatile int total = 0;
    public static volatile String cityName = "";
    public static volatile long dwellMs = 20000L;
    public static volatile long remainingMs = 0L;
    public static volatile boolean rootMode = false;

    private Handler handler;
    private LocationManager locationManager;
    private NotificationManager notificationManager;
    private final List<String> mockedProviders = new ArrayList<>();
    private ExecutorService rootExecutor;

    private boolean rootSetupDone = false;
    private boolean rootCleanupScheduled = false;
    private volatile boolean rootPushBusy = false;
    private boolean foregroundStarted = false;

    private String[] names;
    private double[] lats;
    private double[] lngs;
    private String planPath;
    private long nextSwitchAt = 0L;
    private long remainingAtPause = 0L;
    private long pausedAt = 0L;
    private long cityStartUptime = 0L;
    private long lastPushAt = 0L;
    private int lastNotifiedSecond = -1;
    private int lastNotifiedIndex = -1;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            tick();
        }
    };

    private static String t(String zh, String en) {
        return AppLocale.text(zh, en);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        rootExecutor = Executors.newSingleThreadExecutor();
        createChannel();
    }

    private void createChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, t("巡游状态", "Tour status"), NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(t("显示正在模拟的城市与停留倒计时", "Shows the current city and countdown"));
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        notificationManager.createNotificationChannel(channel);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_STOP : intent.getAction();
        if (ACTION_PAUSE.equals(action)) {
            pauseTour();
        } else if (ACTION_RESUME.equals(action)) {
            resumeTour();
        } else if (ACTION_STOP.equals(action)) {
            stopTour(true);
        } else if (ACTION_START.equals(action)) {
            handleStart(intent);
        }
        return START_NOT_STICKY;
    }

    private void handleStart(Intent intent) {
        handler.removeCallbacks(ticker);
        cleanupAppMock();
        error = null;
        completed = false;
        stopped = false;
        paused = false;
        running = false;
        starting = true;
        index = -1;
        remainingMs = 0L;
        lastNotifiedSecond = -1;
        lastNotifiedIndex = -1;
        rootSetupDone = false;
        rootCleanupScheduled = false;
        rootPushBusy = false;

        names = null;
        lats = null;
        lngs = null;
        planPath = null;
        dwellMs = intent.getLongExtra(EXTRA_DWELL_MS, 20000L);
        rootMode = intent.getBooleanExtra(EXTRA_ROOT, false);
        total = 0;
        cityName = "";

        // startForegroundService 之后必须尽快进入前台。
        try {
            startForegroundCompat(t("足迹巡游 · 正在准备", "Footprint Tour · Preparing"),
                    t("马上出发，正在初始化定位…", "Getting ready. Initializing location…"));
        } catch (RuntimeException e) {
            starting = false;
            error = t("无法启动前台服务：", "Could not start the foreground service: ") + shortMessage(e);
            stopSelf();
            return;
        }

        if (dwellMs < 3000L || dwellMs > 86400000L) {
            fail(t("每站停留时间应在 3 秒到 24 小时之间，请返回重新设置。",
                    "Time at each stop must be between 3 seconds and 24 hours. Go back and change it."));
            return;
        }
        String path = intent.getStringExtra(EXTRA_PLAN);
        try {
            loadPlan(path);
            planPath = path;
        } catch (IOException | IllegalArgumentException e) {
            fail(t("读取路线失败：" + shortMessage(e) + "。请返回重新选择地点后再试。",
                    "Could not read the route: " + shortMessage(e) + ". Go back, select the places again, and retry."));
            return;
        }
        total = names.length;
        cityName = names[0];

        if (rootMode) {
            rootExecutor.execute(this::setupRootMode);
        } else {
            try {
                setupAppMock();
            } catch (RuntimeException e) {
                fail(t("无法写入模拟位置：" + shortMessage(e)
                        + "。请确认已在开发者选项里把“虚拟定位应用”设为“足迹巡游”，并允许精确位置。",
                        "Could not set the mock location: " + shortMessage(e)
                        + ". Make sure Footprint Tour is selected as the mock location app in Developer options, and that precise location is allowed."));
                return;
            }
            beginTicking();
        }
    }

    /** 从缓存文件读取任意数量地点，避开 Intent Binder 事务大小限制。 */
    private void loadPlan(String path) throws IOException {
        if (path == null || path.isEmpty()) throw new IOException(t("没有路线文件", "Route file is missing"));
        File file = new File(path);
        int cap = 1024;
        String[] loadedNames = new String[cap];
        double[] loadedLats = new double[cap];
        double[] loadedLngs = new double[cap];
        int count = 0;
        BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8));
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                int t1 = line.indexOf('\t');
                int t2 = t1 < 0 ? -1 : line.indexOf('\t', t1 + 1);
                if (t2 < 0) throw new IOException(t("路线格式错误", "Invalid route format"));
                double lat;
                double lng;
                try {
                    lat = Double.parseDouble(line.substring(0, t1));
                    lng = Double.parseDouble(line.substring(t1 + 1, t2));
                } catch (NumberFormatException bad) {
                    throw new IOException(t("坐标格式错误", "Invalid coordinate format"));
                }
                if (Double.isNaN(lat) || Double.isNaN(lng)) throw new IOException(t("坐标无效", "Invalid coordinates"));
                if (lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) {
                    throw new IOException(t("坐标超出范围", "Coordinates out of range"));
                }
                String name = line.substring(t2 + 1).trim();
                if (name.isEmpty()) throw new IOException(t("地点名称为空", "Place name is empty"));
                if (count == loadedNames.length) {
                    if (count >= 500000) throw new IOException(t("单次路线地点过多", "Too many places in one route"));
                    int bigger = loadedNames.length + (loadedNames.length >> 1) + 32;
                    String[] nn = new String[bigger];
                    double[] nla = new double[bigger];
                    double[] nlo = new double[bigger];
                    System.arraycopy(loadedNames, 0, nn, 0, count);
                    System.arraycopy(loadedLats, 0, nla, 0, count);
                    System.arraycopy(loadedLngs, 0, nlo, 0, count);
                    loadedNames = nn;
                    loadedLats = nla;
                    loadedLngs = nlo;
                }
                loadedNames[count] = name;
                loadedLats[count] = lat;
                loadedLngs[count] = lng;
                count++;
            }
        } finally {
            reader.close();
        }
        if (count == 0) throw new IOException(t("路线为空", "The route is empty"));
        names = new String[count];
        lats = new double[count];
        lngs = new double[count];
        System.arraycopy(loadedNames, 0, names, 0, count);
        System.arraycopy(loadedLats, 0, lats, 0, count);
        System.arraycopy(loadedLngs, 0, lngs, 0, count);
    }

    private void deletePlan() {
        if (planPath == null) return;
        String path = planPath;
        planPath = null;
        try {
            File file = new File(path);
            if (file.exists()) file.delete();
        } catch (RuntimeException ignored) {
        }
    }

    // ---------------------------------------------------------------------
    // 普通模式：App 级测试定位提供者
    // ---------------------------------------------------------------------

    private void setupAppMock() {
        cleanupAppMock();
        RuntimeException last = null;
        boolean anyEnabled = false;
        String[] providers = new String[] {
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.FUSED_PROVIDER
        };
        for (String provider : providers) {
            try {
                locationManager.addTestProvider(provider,
                        false, false, false, false,
                        true, true, true,
                        Criteria.POWER_LOW, Criteria.ACCURACY_FINE);
                mockedProviders.add(provider);
                locationManager.setTestProviderEnabled(provider, true);
                anyEnabled = true;
            } catch (RuntimeException e) {
                // 有的 ROM 不提供 fused，或对 network 有限制；只要至少一个成功即可继续。
                last = e;
            }
        }
        if (!anyEnabled) {
            if (last != null) throw last;
            throw new IllegalStateException(t("系统没有可用的测试定位提供者", "No usable test location provider is available"));
        }
    }

    private void cleanupAppMock() {
        if (locationManager == null || mockedProviders.isEmpty()) return;
        List<String> copy = new ArrayList<>(mockedProviders);
        mockedProviders.clear();
        for (String provider : copy) {
            try {
                locationManager.setTestProviderEnabled(provider, false);
            } catch (RuntimeException ignored) {
            }
            try {
                locationManager.removeTestProvider(provider);
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** 在真实定位提供者里找一个最近一次已知位置，仅用作“顺路排序”的起点，不上传。 */
    private void pushAppLocation() {
        if (mockedProviders.isEmpty() || index < 0 || index >= total) return;
        double[] point = currentPoint();
        long now = System.currentTimeMillis();
        long elapsed = SystemClock.elapsedRealtimeNanos();
        for (String provider : new ArrayList<>(mockedProviders)) {
            try {
                Location location = new Location(provider);
                location.setLatitude(point[0]);
                location.setLongitude(point[1]);
                location.setAccuracy(5.0f);
                location.setAltitude(30.0);
                location.setSpeed(1.2f);
                location.setBearing((float) point[2]);
                location.setTime(now);
                location.setElapsedRealtimeNanos(elapsed);
                locationManager.setTestProviderLocation(provider, location);
            } catch (SecurityException e) {
                fail(t("定位权限被收回，或“虚拟定位应用”授权已失效。请重新授权后再试。",
                        "Location permission was revoked, or the mock location app authorization is no longer valid. Grant it again and retry."));
                return;
            } catch (IllegalArgumentException e) {
                // 该提供者已被 ROM 移除，忽略；其它提供者仍会继续写入。
            }
        }
    }

    // ---------------------------------------------------------------------
    // 实验模式：su + cmd location
    // ---------------------------------------------------------------------

    private static final class CmdResult {
        final int code;
        final String output;

        CmdResult(int code, String output) {
            this.code = code;
            this.output = output == null ? "" : output;
        }
    }

    private CmdResult runSu(String command) {
        Process process = null;
        try {
            process = new ProcessBuilder("su", "-c", command)
                    .redirectErrorStream(true)
                    .start();
            boolean finished = process.waitFor(8, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new CmdResult(-1, t("su 命令执行超时（可能正在等待 Root 授权弹窗）",
                        "su command timed out (a Root authorization prompt may be waiting)"));
            }
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (output.length() < 1000) output.append(line).append(' ');
                }
            }
            return new CmdResult(process.exitValue(), output.toString().trim());
        } catch (Exception e) {
            if (process != null) process.destroyForcibly();
            return new CmdResult(-1, shortMessage(e));
        }
    }

    private static String rootCleanupCommand() {
        return "cmd location providers remove-test-provider gps >/dev/null 2>&1; "
                + "cmd location providers remove-test-provider network >/dev/null 2>&1; "
                + "cmd location providers remove-test-provider fused >/dev/null 2>&1";
    }

    private static String rootSetupCommand(double lat, double lng) {
        String where = String.format(Locale.US, " --location \"%.6f,%.6f\" --accuracy 5", lat, lng);
        return rootCleanupCommand() + "; "
                + "cmd location providers add-test-provider gps --requiresSatellite --supportsAltitude "
                + "--supportsSpeed --supportsBearing --powerRequirement 3 --accuracy 1 || exit 21; "
                + "cmd location providers set-test-provider-enabled gps true || exit 22; "
                + "cmd location providers add-test-provider network --requiresNetwork "
                + "--powerRequirement 1 --accuracy 2 >/dev/null 2>&1; "
                + "cmd location providers set-test-provider-enabled network true >/dev/null 2>&1; "
                + "cmd location providers add-test-provider fused --requiresNetwork --supportsAltitude "
                + "--supportsSpeed --supportsBearing --powerRequirement 1 --accuracy 1 >/dev/null 2>&1; "
                + "cmd location providers set-test-provider-enabled fused true >/dev/null 2>&1; "
                + "cmd location providers set-test-provider-location gps" + where + " || exit 23";
    }

    private void setupRootMode() {
        CmdResult id = runSu("id");
        if (id.code != 0 || !id.output.contains("uid=0")) {
            failOnMain(t("Root 模式不可用：没有拿到 su 权限" + detail(id.output) + "。如果手机未 root，请取消勾选 Root 模式后重试。",
                    "Root mode unavailable: could not obtain su permission" + detail(id.output) + ". If the phone is not rooted, uncheck Root mode and retry."));
            return;
        }
        CmdResult result = runSu(rootSetupCommand(lats[0], lngs[0]));
        if (result.code != 0) {
            runSu(rootCleanupCommand());
            failOnMain(t("Root 模式写入失败（退出码 " + result.code + "）" + detail(result.output)
                            + "。部分机型不支持 cmd location 测试提供者，请取消 Root 模式改用普通模式。",
                    "Root mode write failed (exit code " + result.code + ")" + detail(result.output)
                            + ". Some devices do not support cmd location test providers. Uncheck Root mode and use the standard mode."));
            return;
        }
        rootSetupDone = true;
        rootCleanupScheduled = false;
        handler.post(() -> {
            if (starting && rootMode && !stopped) {
                beginTicking();
            } else {
                scheduleRootCleanup();
            }
        });
    }

    private void pushRootLocation() {
        if (rootPushBusy || rootExecutor == null || index < 0 || index >= total) return;
        rootPushBusy = true;
        double[] point = currentPoint();
        final String command = String.format(Locale.US,
                "cmd location providers set-test-provider-location gps --location \"%.6f,%.6f\" --accuracy 5 || exit 41; "
                        + "cmd location providers set-test-provider-location network --location \"%.6f,%.6f\" --accuracy 5 >/dev/null 2>&1; "
                        + "cmd location providers set-test-provider-location fused --location \"%.6f,%.6f\" --accuracy 5 >/dev/null 2>&1; exit 0",
                point[0], point[1], point[0], point[1], point[0], point[1]);
        rootExecutor.execute(() -> {
            try {
                CmdResult result = runSu(command);
                if (result.code != 0 && running && rootMode) {
                    failOnMain(t("Root 写入定位失败（退出码 " + result.code + "）" + detail(result.output)
                                    + "。请停止后改用普通模式，或检查系统是否支持 cmd location。",
                            "Root location write failed (exit code " + result.code + ")" + detail(result.output)
                                    + ". Stop the tour and use the standard mode, or check whether your system supports cmd location."));
                }
            } finally {
                rootPushBusy = false;
            }
        });
    }

    private void scheduleRootCleanup() {
        if (!rootSetupDone || rootCleanupScheduled) return;
        rootCleanupScheduled = true;
        Runnable cleanup = () -> {
            runSu(rootCleanupCommand());
            rootSetupDone = false;
        };
        try {
            if (rootExecutor == null) throw new RejectedExecutionException("no executor");
            rootExecutor.execute(cleanup);
        } catch (RejectedExecutionException e) {
            // 服务已经销毁、执行器已关闭时仍要把系统测试提供者清掉，否则真实定位可能一直被遮住。
            Thread cleanupThread = new Thread(cleanup, "footprint-root-cleanup");
            cleanupThread.setDaemon(true);
            cleanupThread.start();
        }
    }

    private void failOnMain(String message) {
        handler.post(() -> {
            if (running || starting) fail(message);
            else if (rootSetupDone) scheduleRootCleanup();
        });
    }

    private static String detail(String output) {
        if (output == null || output.trim().isEmpty()) return "";
        return (AppLocale.isChinese() ? "：" : ": ") + shorten(output.trim(), 180);
    }

    // ---------------------------------------------------------------------
    // 计时与切换
    // ---------------------------------------------------------------------

    private void beginTicking() {
        running = true;
        starting = false;
        paused = false;
        index = 0;
        cityName = names[0];
        long now = SystemClock.uptimeMillis();
        cityStartUptime = now;
        nextSwitchAt = now + dwellMs;
        remainingMs = dwellMs;
        lastPushAt = now;
        applyLocation();
        if (!running) return;
        handler.removeCallbacks(ticker);
        handler.post(ticker);
        updateNotification(t("足迹巡游 · 1/", "Footprint Tour · 1/") + total,
                cityName + t(" · 剩余 " + secondsLeft() + " 秒", " · " + secondsLeft() + " sec left"));
    }

    private void tick() {
        if (!running || paused) return;
        long now = SystemClock.uptimeMillis();
        if (now >= nextSwitchAt) {
            index++;
            if (index >= total) {
                completeTour();
                return;
            }
            cityName = names[index];
            cityStartUptime = now;
            nextSwitchAt = now + dwellMs;
            remainingMs = dwellMs;
            lastPushAt = now;
            applyLocation();
            lastNotifiedSecond = -1;
            lastNotifiedIndex = -1;
        } else if (now - lastPushAt >= PUSH_INTERVAL_MS) {
            lastPushAt = now;
            applyLocation();
        }
        if (!running) return;
        remainingMs = Math.max(0L, nextSwitchAt - now);
        int second = secondsLeft();
        if (second != lastNotifiedSecond || index != lastNotifiedIndex) {
            lastNotifiedSecond = second;
            lastNotifiedIndex = index;
            updateNotification(t("足迹巡游 · ", "Footprint Tour · ") + (index + 1) + "/" + total,
                    cityName + t(" · 剩余 " + second + " 秒", " · " + second + " sec left"));
        }
        handler.postDelayed(ticker, TICK_MS);
    }

    private void applyLocation() {
        if (!running || paused) return;
        if (rootMode) pushRootLocation();
        else pushAppLocation();
    }

    /**
     * 在城市中心附近做半径约 110–150 米的小范围匀速绕行，
     * 每次刷新都带新的时间戳，避免测试定位被认为过期。
     */
    private double[] currentPoint() {
        double seconds = Math.max(0.0, (SystemClock.uptimeMillis() - cityStartUptime) / 1000.0);
        double angle = seconds * 0.045 + index * 0.9;
        double radius = 0.0011 + 0.0002 * Math.sin(seconds * 0.09 + index);
        double lat = lats[index] + radius * Math.cos(angle);
        double lng = lngs[index] + radius * Math.sin(angle)
                / Math.max(0.2, Math.cos(Math.toRadians(lats[index])));
        double bearing = (Math.toDegrees(angle) + 90.0) % 360.0;
        return new double[] {lat, lng, bearing};
    }

    private int secondsLeft() {
        return (int) Math.max(1L, (remainingMs + 999L) / 1000L);
    }

    private void pauseTour() {
        if (!running || paused) return;
        long now = SystemClock.uptimeMillis();
        remainingAtPause = Math.max(0L, nextSwitchAt - now);
        pausedAt = now;
        paused = true;
        remainingMs = remainingAtPause;
        handler.removeCallbacks(ticker);
        updateNotification(t("足迹巡游 · 已暂停", "Footprint Tour · Paused"),
                cityName + t(" · 剩余 " + ((remainingAtPause + 999L) / 1000L) + " 秒",
                        " · " + ((remainingAtPause + 999L) / 1000L) + " sec left"));
    }

    private void resumeTour() {
        if (!running || !paused) return;
        long now = SystemClock.uptimeMillis();
        long pausedFor = now - pausedAt;
        cityStartUptime += pausedFor;
        nextSwitchAt = now + remainingAtPause;
        paused = false;
        lastPushAt = 0L;
        lastNotifiedSecond = -1;
        lastNotifiedIndex = -1;
        applyLocation();
        lastPushAt = now;
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    private void completeTour() {
        handler.removeCallbacks(ticker);
        running = false;
        starting = false;
        paused = false;
        completed = true;
        stopped = false;
        remainingMs = 0L;
        cityName = "";
        if (rootMode) scheduleRootCleanup();
        else cleanupAppMock();
        rootMode = false;
        deletePlan();
        stopForegroundAndNotify();
        stopSelf();
    }

    private void stopTour(boolean byUser) {
        boolean wasActive = running || starting;
        handler.removeCallbacks(ticker);
        running = false;
        starting = false;
        paused = false;
        completed = false;
        stopped = byUser && wasActive;
        remainingMs = 0L;
        cityName = "";
        if (rootMode) scheduleRootCleanup();
        cleanupAppMock();
        rootMode = false;
        deletePlan();
        stopForegroundAndNotify();
        stopSelf();
    }

    private void fail(String message) {
        boolean wasActive = running || starting;
        handler.removeCallbacks(ticker);
        error = message;
        running = false;
        starting = false;
        paused = false;
        completed = false;
        stopped = false;
        remainingMs = 0L;
        cityName = "";
        if (rootMode) scheduleRootCleanup();
        cleanupAppMock();
        rootMode = false;
        deletePlan();
        stopForegroundAndNotify();
        stopSelf();
    }

    // ---------------------------------------------------------------------
    // 通知
    // ---------------------------------------------------------------------

    private Notification buildNotification(String title, String text) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openIntent = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, TourService.class).setAction(ACTION_STOP);
        PendingIntent stopIntent = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_tour)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(openIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE);
        builder.addAction(0, t("停止并还原", "Stop & restore"), stopIntent);
        return builder.build();
    }

    private void startForegroundCompat(String title, String text) {
        Notification notification = buildNotification(title, text);
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, notification);
        }
        foregroundStarted = true;
    }

    private void updateNotification(String title, String text) {
        if (!foregroundStarted) return;
        try {
            notificationManager.notify(NOTIF_ID, buildNotification(title, text));
        } catch (RuntimeException ignored) {
            // 通知被系统或用户禁用时不影响定位服务本身。
        }
    }

    private void stopForegroundAndNotify() {
        handler.removeCallbacks(ticker);
        if (foregroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            foregroundStarted = false;
        }
        try {
            notificationManager.cancel(NOTIF_ID);
        } catch (RuntimeException ignored) {
        }
    }

    private static String shortMessage(Throwable t) {
        String msg = t.getMessage();
        return shorten(msg == null || msg.trim().isEmpty() ? t.getClass().getSimpleName() : msg, 160);
    }

    private static String shorten(String s, int max) {
        if (s == null) return "";
        String oneLine = s.replace('\n', ' ').replace('\r', ' ').trim();
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max) + "…";
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(ticker);
        if (rootMode) scheduleRootCleanup();
        cleanupAppMock();
        if (rootExecutor != null) rootExecutor.shutdown();
        deletePlan();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
