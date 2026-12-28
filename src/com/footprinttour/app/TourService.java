package com.footprinttour.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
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
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Foreground tour engine. Location writes are either app-level test providers
 * (the usual developer-option setup) or the optional rooted cmd-location path.
 * All scheduling uses monotonic uptime; checkpoints are only a best-effort restart hint.
 */
public class TourService extends Service {
    public static final String ACTION_START = "com.footprinttour.app.action.START";
    public static final String ACTION_PAUSE = "com.footprinttour.app.action.PAUSE";
    public static final String ACTION_RESUME = "com.footprinttour.app.action.RESUME";
    public static final String ACTION_STOP = "com.footprinttour.app.action.STOP";
    public static final String ACTION_NEXT = "com.footprinttour.app.action.NEXT";
    public static final String ACTION_REPLAY = "com.footprinttour.app.action.REPLAY";

    public static final String EXTRA_PLAN = "plan_path";
    public static final String EXTRA_DWELL_MS = "dwell_ms";
    public static final String EXTRA_ROOT = "root";
    public static final String EXTRA_LEAD_MS = "lead_ms";
    public static final String EXTRA_END_MODE = "end_mode";
    public static final String EXTRA_TRAVEL_MODE = "travel_mode";
    public static final String EXTRA_SPEED_KMH = "speed_kmh";
    public static final String EXTRA_REMEMBER = "remember_route";
    public static final String EXTRA_RESUMED = "resumed_route";
    public static final String EXTRA_START_INDEX = "start_index";

    public static final int END_RESTORE = 0;
    public static final int END_HOLD = 1;
    public static final int END_LOOP = 2;
    public static final int TRAVEL_ORBIT = 0;
    public static final int TRAVEL_UNIFORM = 1;
    public static final int DEFAULT_SPEED_KMH = TravelPath.DEFAULT_KMH;

    private static final String CHANNEL_ID = "tour_progress";
    private static final int NOTIF_ID = 2107;
    private static final long PUSH_INTERVAL_MS = 800L;
    private static final long TICK_MS = 200L;
    private static final String ROUTE_FILE = "tour_resume_route.tsv";
    private static final String CHECKPOINT_FILE = "tour_checkpoint.txt";

    // ---- Process-local state read by MainActivity and the copied diagnostic report. ----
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
    public static volatile boolean countdown = false;
    public static volatile long countdownRemainingMs = 0L;
    public static volatile long leadMs = 0L;
    public static volatile boolean holdingLast = false;
    public static volatile boolean singleHold = false;
    public static volatile boolean traveling = false;
    public static volatile long transitRemainingMs = 0L;
    public static volatile long lastPushWallMs = 0L;
    public static volatile long pushesOk = 0L;
    public static volatile long pushesFailed = 0L;
    public static volatile int mockProviderCount = 0;
    public static volatile long injectedWallMs = 0L;
    public static volatile double injectedLat = Double.NaN;
    public static volatile double injectedLng = Double.NaN;
    public static volatile long readbackWallMs = 0L;
    public static volatile long readbackFixAgeMs = -1L;
    public static volatile double readbackLat = Double.NaN;
    public static volatile double readbackLng = Double.NaN;
    public static volatile float readbackAccuracyM = -1.0f;
    public static volatile String readbackProvider = "";
    public static volatile boolean readbackMock = false;
    public static volatile boolean readbackMatches = false;
    public static volatile int endMode = END_RESTORE;
    public static volatile int travelMode = TRAVEL_ORBIT;
    public static volatile int speedKmh = DEFAULT_SPEED_KMH;
    public static volatile String nextName = "";
    public static volatile boolean rememberRoute = false;
    // ---- Last exit cleanup result. These remain readable after the Service is destroyed. ----
    public static volatile long cleanupWallMs = 0L;
    public static volatile int cleanupOwned = 0;
    public static volatile int cleanupRemoved = 0;
    public static volatile int cleanupRemoveErrors = 0;
    public static volatile int cleanupMockFixesVisible = 0;
    public static volatile int cleanupProbeUnknown = 0;
    public static volatile String cleanupDetail = "";
    public static volatile long taskRemovedWallMs = 0L;
    public static volatile long serviceDestroyedWallMs = 0L;

    /** Small decoder for the UI's “continue unfinished route” card. */
    public static final class ResumeInfo {
        public final int index;
        public final int total;
        public final String city;
        public final long savedAt;
        public final long dwellMs;

        ResumeInfo(int index, int total, String city, long savedAt, long dwellMs) {
            this.index = index;
            this.total = total;
            this.city = city;
            this.savedAt = savedAt;
            this.dwellMs = dwellMs;
        }
    }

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
    private long[] stopDwellsMs;
    private String planPath;
    private int startIndex = 0;
    private boolean resumedSession = false;
    private long countdownEndsAt = 0L;
    private long nextSwitchAt = 0L;
    private long remainingAtPause = 0L;
    private long pausedAt = 0L;
    private long cityStartUptime = 0L;
    private long lastPushAt = 0L;
    private int lastNotifiedSecond = -1;
    private int lastNotifiedIndex = -1;
    private boolean transitActive = false;
    private int transitTarget = 0;
    private long transitStartUptime = 0L;
    private long transitEndUptime = 0L;
    private long transitDurationMs = 0L;
    private double transitFromLat = 0.0;
    private double transitFromLng = 0.0;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            tick();
        }
    };

    private static String t(String zh, String en) {
        return AppLocale.text(zh, en);
    }

    private File resumeFile() {
        return new File(getFilesDir(), ROUTE_FILE);
    }

    private File checkpointFile() {
        return new File(getFilesDir(), CHECKPOINT_FILE);
    }

    public static boolean hasResumeFile(Context context) {
        File route = new File(context.getFilesDir(), ROUTE_FILE);
        File checkpoint = new File(context.getFilesDir(), CHECKPOINT_FILE);
        return route.isFile() && route.length() > 0 && checkpoint.isFile();
    }

    public static String resumeRoutePath(Context context) {
        return new File(context.getFilesDir(), ROUTE_FILE).getAbsolutePath();
    }

    public static void clearResume(Context context) {
        try {
            File route = new File(context.getFilesDir(), ROUTE_FILE);
            if (route.exists()) route.delete();
            File checkpoint = new File(context.getFilesDir(), CHECKPOINT_FILE);
            if (checkpoint.exists()) checkpoint.delete();
        } catch (RuntimeException ignored) {
        }
    }

    /** Returns null if both small files are absent or their metadata is inconsistent. */
    public static ResumeInfo loadResumeInfo(Context context) {
        File checkpoint = new File(context.getFilesDir(), CHECKPOINT_FILE);
        File route = new File(context.getFilesDir(), ROUTE_FILE);
        if (!checkpoint.isFile() || !route.isFile() || route.length() == 0) return null;
        int savedIndex = -1;
        int savedTotal = -1;
        long savedDwell = 0L;
        long savedAt = 0L;
        String city = "";
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(checkpoint), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String key = line.substring(0, eq);
                String value = line.substring(eq + 1);
                if ("index".equals(key)) savedIndex = Integer.parseInt(value);
                else if ("total".equals(key)) savedTotal = Integer.parseInt(value);
                else if ("dwell".equals(key)) savedDwell = Long.parseLong(value);
                else if ("savedAt".equals(key)) savedAt = Long.parseLong(value);
                else if ("city".equals(key)) city = value;
            }
            if (savedIndex < 0 || savedTotal <= 0 || savedIndex >= savedTotal || savedDwell < 3000L
                    || savedDwell > 86400000L || city.isEmpty()) return null;
            return new ResumeInfo(savedIndex, savedTotal, city, savedAt, savedDwell);
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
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
        channel.setDescription(t("显示当前地点、阶段与倒计时", "Shows the current place, phase and countdown"));
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        notificationManager.createNotificationChannel(channel);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_STOP : intent.getAction();
        if (ACTION_PAUSE.equals(action)) pauseTour();
        else if (ACTION_RESUME.equals(action)) resumeTour();
        else if (ACTION_STOP.equals(action)) stopTour(true);
        else if (ACTION_NEXT.equals(action)) nextStop();
        else if (ACTION_REPLAY.equals(action)) replayStop();
        else if (ACTION_START.equals(action)) handleStart(intent);
        return START_NOT_STICKY;
    }

    private void resetStaticForStart() {
        error = null;
        completed = false;
        stopped = false;
        paused = false;
        running = false;
        starting = true;
        countdown = false;
        holdingLast = false;
        singleHold = false;
        traveling = false;
        countdownRemainingMs = 0L;
        transitRemainingMs = 0L;
        lastPushWallMs = 0L;
        pushesOk = 0L;
        pushesFailed = 0L;
        mockProviderCount = 0;
        cleanupWallMs = 0L;
        cleanupOwned = 0;
        cleanupRemoved = 0;
        cleanupRemoveErrors = 0;
        cleanupMockFixesVisible = 0;
        cleanupProbeUnknown = 0;
        cleanupDetail = "";
        taskRemovedWallMs = 0L;
        serviceDestroyedWallMs = 0L;
        injectedWallMs = 0L;
        injectedLat = Double.NaN;
        injectedLng = Double.NaN;
        clearReadback();
        index = -1;
        remainingMs = 0L;
        lastNotifiedSecond = -1;
        lastNotifiedIndex = -1;
        rootSetupDone = false;
        rootCleanupScheduled = false;
        rootPushBusy = false;
        transitActive = false;
        names = null;
        lats = null;
        lngs = null;
        stopDwellsMs = null;
        planPath = null;
    }

    private void handleStart(Intent intent) {
        handler.removeCallbacks(ticker);
        cleanupAppMock();
        resetStaticForStart();

        names = null;
        lats = null;
        lngs = null;
        planPath = null;
        dwellMs = intent.getLongExtra(EXTRA_DWELL_MS, 20000L);
        leadMs = Math.max(0L, Math.min(60000L, intent.getLongExtra(EXTRA_LEAD_MS, 0L)));
        endMode = normalizeEndMode(intent.getIntExtra(EXTRA_END_MODE, END_RESTORE));
        travelMode = intent.getIntExtra(EXTRA_TRAVEL_MODE, TRAVEL_ORBIT) == TRAVEL_UNIFORM
                ? TRAVEL_UNIFORM : TRAVEL_ORBIT;
        int requestedSpeed = intent.getIntExtra(EXTRA_SPEED_KMH, DEFAULT_SPEED_KMH);
        speedKmh = TravelPath.normalizedSpeedKmh(requestedSpeed);
        rememberRoute = intent.getBooleanExtra(EXTRA_REMEMBER, false);
        resumedSession = rememberRoute && intent.getBooleanExtra(EXTRA_RESUMED, false);
        rootMode = intent.getBooleanExtra(EXTRA_ROOT, false);
        startIndex = Math.max(0, intent.getIntExtra(EXTRA_START_INDEX, 0));
        total = 0;
        cityName = "";
        nextName = "";

        try {
            startForegroundCompat(t("足迹巡游 · 正在准备", "Footprint Tour · Preparing"),
                    t("马上出发，正在初始化…", "Getting ready. Initializing…"));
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
            if (rememberRoute) {
                File durable = resumeFile();
                if (resumedSession && (!durable.isFile() || durable.length() == 0L)) resumedSession = false;
                if (!resumedSession) {
                    if (path == null || path.isEmpty()) throw new IOException(t("没有路线文件", "Route file is missing"));
                    archivePlan(path);
                }
                planPath = durable.getAbsolutePath();
                loadPlan(planPath);
            } else {
                deleteFileQuiet(checkpointFile());
                deleteFileQuiet(resumeFile());
                loadPlan(path);
                planPath = path;
            }
        } catch (IOException | IllegalArgumentException e) {
            fail(t("读取路线失败：" + shortMessage(e) + "。请返回重新选择地点后再试。",
                    "Could not read the route: " + shortMessage(e) + ". Go back, select the places again, and retry."));
            return;
        }
        total = names.length;
        if (resumedSession) {
            ResumeInfo resume = loadResumeInfo(this);
            startIndex = resume == null ? 0 : resume.index;
            if (startIndex >= total) startIndex = 0;
        }
        if (startIndex >= total) startIndex = 0;
        cityName = names[startIndex];
        nextName = total > 1 ? names[(startIndex + 1) % total] : cityName;

        if (leadMs > 0L && !resumedSession) {
            beginCountdown();
        } else {
            continuePreparation();
        }
    }

    private static int normalizeEndMode(int value) {
        return value == END_HOLD || value == END_LOOP ? value : END_RESTORE;
    }

    private void beginCountdown() {
        countdown = true;
        starting = true;
        running = false;
        countdownEndsAt = SystemClock.uptimeMillis() + leadMs;
        countdownRemainingMs = leadMs;
        notifyState(true);
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    private void continuePreparation() {
        if (rootMode) {
            try {
                rootExecutor.execute(this::setupRootMode);
            } catch (RejectedExecutionException e) {
                fail(t("Root 执行器不可用。", "The root executor is unavailable."));
            }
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
            beginTicking(startIndex);
        }
    }

    /** Copy a new route atomically into app-private storage; ordinary cache routes still work unchanged. */
    private void archivePlan(String sourcePath) throws IOException {
        if (sourcePath == null || sourcePath.isEmpty()) throw new IOException(t("没有路线文件", "Route file is missing"));
        File source = new File(sourcePath);
        if (!source.isFile()) throw new IOException(t("没有路线文件", "Route file is missing"));
        File target = resumeFile();
        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        File temp = new File(parent, ROUTE_FILE + ".tmp");
        byte[] buffer = new byte[8192];
        int read;
        try (FileInputStream in = new FileInputStream(source); FileOutputStream out = new FileOutputStream(temp)) {
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            out.getFD().sync();
        } catch (IOException e) {
            deleteFileQuiet(temp);
            throw e;
        }
        deleteFileQuiet(target);
        if (!temp.renameTo(target)) {
            deleteFileQuiet(temp);
            throw new IOException(t("无法保存未完成路线", "Could not save the unfinished route"));
        }
        deleteFileQuiet(checkpointFile());
        deleteFileQuiet(source);
    }

    private void deleteFileQuiet(File file) {
        try {
            if (file != null && file.exists()) file.delete();
        } catch (RuntimeException ignored) {
        }
    }

    private void writeCheckpoint(int atIndex) {
        if (!rememberRoute || atIndex < 0 || atIndex >= total) return;
        File target = checkpointFile();
        File temp = new File(target.getParentFile(), CHECKPOINT_FILE + ".tmp");
        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(temp), StandardCharsets.UTF_8))) {
            writer.write("index=" + atIndex);
            writer.newLine();
            writer.write("total=" + total);
            writer.newLine();
            writer.write("dwell=" + dwellMs);
            writer.newLine();
            writer.write("savedAt=" + System.currentTimeMillis());
            writer.newLine();
            writer.write("city=" + names[atIndex].replace('\n', ' ').replace('\r', ' '));
            writer.newLine();
            writer.flush();
            writer.close();
            deleteFileQuiet(target);
            if (!temp.renameTo(target)) deleteFileQuiet(temp);
        } catch (IOException | RuntimeException ignored) {
            deleteFileQuiet(temp);
        }
    }

    /** Reads lat, lng, name and optional per-stop dwell (milliseconds). Old three-column files remain valid. */
    private void loadPlan(String path) throws IOException {
        if (path == null || path.isEmpty()) throw new IOException(t("没有路线文件", "Route file is missing"));
        File file = new File(path);
        int cap = 1024;
        String[] loadedNames = new String[cap];
        double[] loadedLats = new double[cap];
        double[] loadedLngs = new double[cap];
        long[] loadedDwells = new long[cap];
        int count = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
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
                int t3 = line.indexOf('\t', t2 + 1);
                String name = (t3 < 0 ? line.substring(t2 + 1) : line.substring(t2 + 1, t3)).trim();
                if (name.isEmpty()) throw new IOException(t("地点名称为空", "Place name is empty"));
                long stopDwell = dwellMs;
                if (t3 >= 0) {
                    try {
                        long fromFile = Long.parseLong(line.substring(t3 + 1).trim());
                        if (fromFile < 3000L || fromFile > 86400000L) {
                            throw new IOException(t("站点停留时间无效", "Invalid stop dwell time"));
                        }
                        stopDwell = fromFile;
                    } catch (NumberFormatException bad) {
                        throw new IOException(t("站点停留时间无效", "Invalid stop dwell time"));
                    }
                }
                if (count == loadedNames.length) {
                    if (count >= 500000) throw new IOException(t("单次路线地点过多", "Too many places in one route"));
                    int bigger = loadedNames.length + (loadedNames.length >> 1) + 32;
                    String[] nn = new String[bigger];
                    double[] nla = new double[bigger];
                    double[] nlo = new double[bigger];
                    long[] nd = new long[bigger];
                    System.arraycopy(loadedNames, 0, nn, 0, count);
                    System.arraycopy(loadedLats, 0, nla, 0, count);
                    System.arraycopy(loadedLngs, 0, nlo, 0, count);
                    System.arraycopy(loadedDwells, 0, nd, 0, count);
                    loadedNames = nn;
                    loadedLats = nla;
                    loadedLngs = nlo;
                    loadedDwells = nd;
                }
                loadedNames[count] = name;
                loadedLats[count] = lat;
                loadedLngs[count] = lng;
                loadedDwells[count] = stopDwell;
                count++;
            }
        }
        if (count == 0) throw new IOException(t("路线为空", "The route is empty"));
        names = new String[count];
        lats = new double[count];
        lngs = new double[count];
        stopDwellsMs = new long[count];
        System.arraycopy(loadedNames, 0, names, 0, count);
        System.arraycopy(loadedLats, 0, lats, 0, count);
        System.arraycopy(loadedLngs, 0, lngs, 0, count);
        System.arraycopy(loadedDwells, 0, stopDwellsMs, 0, count);
    }

    private void deletePlan() {
        if (planPath != null) deleteFileQuiet(new File(planPath));
        planPath = null;
        deleteFileQuiet(resumeFile());
        deleteFileQuiet(checkpointFile());
    }

    // ---------------------------------------------------------------------
    // Standard app-level test providers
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
                last = e;
            }
        }
        if (!anyEnabled) {
            if (last != null) throw last;
            throw new IllegalStateException(t("系统没有可用的测试定位提供者", "No usable test location provider is available"));
        }
        mockProviderCount = mockedProviders.size();
    }

    private void cleanupAppMock() {
        List<String> owned = new ArrayList<>(mockedProviders);
        mockedProviders.clear();
        // When our in-memory list is empty, try the known names as a recovery sweep:
        // a previous process may have left a provider behind. Calls on ordinary system
        // providers are rejected or ignored according to the platform implementation.
        String[] known = new String[] {
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.FUSED_PROVIDER
        };
        if (owned.isEmpty()) {
            // Recovery-only sweep, for example after process restart or repeated onDestroy.
            // It is not attributed to this run's telemetry: an ordinary system provider may
            // legitimately reject removal when we own no test provider.
            if (locationManager != null) {
                try {
                    MockProviderCleanup.release(new ArrayList<>(java.util.Arrays.asList(known)),
                            appMockControl(locationManager));
                } catch (RuntimeException ignored) {
                }
            }
            return;
        }
        if (locationManager == null) {
            cleanupWallMs = System.currentTimeMillis();
            cleanupOwned = owned.size();
            cleanupRemoved = 0;
            cleanupRemoveErrors = owned.size();
            cleanupMockFixesVisible = 0;
            cleanupProbeUnknown = 0;
            cleanupDetail = "locationManager:unavailable";
            mockProviderCount = owned.size();
            clearReadback();
            return;
        }
        MockProviderCleanup.Outcome outcome = MockProviderCleanup.release(owned, appMockControl(locationManager));
        cleanupWallMs = System.currentTimeMillis();
        cleanupOwned = outcome.owned;
        cleanupRemoved = outcome.removed;
        cleanupRemoveErrors = outcome.removeErrors;
        cleanupMockFixesVisible = outcome.mockFixesVisible;
        cleanupProbeUnknown = outcome.probeUnknown;
        cleanupDetail = shorten(outcome.detail, 180);
        mockProviderCount = Math.min(outcome.owned,
                outcome.removeErrors + outcome.mockFixesVisible + outcome.probeUnknown);
        clearReadback();
    }

    private MockProviderCleanup.Control appMockControl(final LocationManager manager) {
        return new MockProviderCleanup.Control() {
            @Override public void disable(String provider) {
                manager.setTestProviderEnabled(provider, false);
            }
            @Override public void remove(String provider) {
                manager.removeTestProvider(provider);
            }
            @Override public boolean mockFixVisible(String provider) {
                Location last = manager.getLastKnownLocation(provider);
                return last != null && (Build.VERSION.SDK_INT >= 31 ? last.isMock() : last.isFromMockProvider());
            }
        };
    }

    private void pushAppLocation() {
        if (mockedProviders.isEmpty() || index < 0 || index >= total) return;
        double[] point = currentPoint();
        long now = System.currentTimeMillis();
        long elapsed = SystemClock.elapsedRealtimeNanos();
        boolean anySuccess = false;
        for (String provider : new ArrayList<>(mockedProviders)) {
            try {
                Location location = new Location(provider);
                location.setLatitude(point[0]);
                location.setLongitude(point[1]);
                location.setAccuracy(5.0f);
                location.setAltitude(30.0);
                location.setSpeed(traveling ? speedKmh / 3.6f : 1.2f);
                location.setBearing((float) point[2]);
                location.setTime(now);
                location.setElapsedRealtimeNanos(elapsed);
                locationManager.setTestProviderLocation(provider, location);
                pushesOk++;
                anySuccess = true;
            } catch (SecurityException e) {
                pushesFailed++;
                fail(t("定位权限被收回，或“虚拟定位应用”授权已失效。请重新授权后再试。",
                        "Location permission was revoked, or the mock location app authorization is no longer valid. Grant it again and retry."));
                return;
            } catch (IllegalArgumentException e) {
                pushesFailed++;
            }
        }
        if (anySuccess) {
            lastPushWallMs = now;
            injectedWallMs = now;
            injectedLat = point[0];
            injectedLng = point[1];
            probeFrameworkReadback(now);
        }
    }

    private void clearReadback() {
        readbackWallMs = 0L;
        readbackFixAgeMs = -1L;
        readbackLat = Double.NaN;
        readbackLng = Double.NaN;
        readbackAccuracyM = -1.0f;
        readbackProvider = "";
        readbackMock = false;
        readbackMatches = false;
    }

    /** Read back from Android itself; never queries another application. */
    private void probeFrameworkReadback(long now) {
        Location best = null;
        String bestProvider = "";
        for (String provider : new ArrayList<>(mockedProviders)) {
            try {
                Location candidate = locationManager.getLastKnownLocation(provider);
                if (candidate != null && (best == null || candidate.getTime() >= best.getTime())) {
                    best = candidate;
                    bestProvider = provider;
                }
            } catch (RuntimeException ignored) {
            }
        }
        if (best == null) {
            clearReadback();
            readbackWallMs = now;
            return;
        }
        readbackWallMs = now;
        readbackFixAgeMs = now - best.getTime();
        readbackLat = best.getLatitude();
        readbackLng = best.getLongitude();
        readbackAccuracyM = best.hasAccuracy() ? best.getAccuracy() : -1.0f;
        readbackProvider = bestProvider;
        readbackMock = Build.VERSION.SDK_INT >= 31 ? best.isMock() : best.isFromMockProvider();
        readbackMatches = LocationEcho.matches(injectedLat, injectedLng, injectedWallMs,
                readbackLat, readbackLng, readbackWallMs, best.getTime());
    }

    // ---------------------------------------------------------------------
    // Optional rooted cmd-location path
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
        CmdResult result = runSu(rootSetupCommand(lats[startIndex], lngs[startIndex]));
        if (result.code != 0) {
            runSu(rootCleanupCommand());
            pushesFailed++;
            failOnMain(t("Root 模式写入失败（退出码 " + result.code + "）" + detail(result.output)
                            + "。部分机型不支持 cmd location 测试提供者，请取消 Root 模式改用普通模式。",
                    "Root mode write failed (exit code " + result.code + ")" + detail(result.output)
                            + ". Some devices do not support cmd location test providers. Uncheck Root mode and use the standard mode."));
            return;
        }
        rootSetupDone = true;
        rootCleanupScheduled = false;
        handler.post(() -> {
            if ((starting || countdown) && rootMode && !stopped) {
                if (countdown) return;
                beginTicking(startIndex);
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
        try {
            rootExecutor.execute(() -> {
                try {
                    CmdResult result = runSu(command);
                    if (result.code == 0) {
                        pushesOk++;
                        lastPushWallMs = System.currentTimeMillis();
                    } else {
                        pushesFailed++;
                        if (running && rootMode) {
                            failOnMain(t("Root 写入定位失败（退出码 " + result.code + "）" + detail(result.output)
                                            + "。请停止后改用普通模式，或检查系统是否支持 cmd location。",
                                    "Root location write failed (exit code " + result.code + ")" + detail(result.output)
                                            + ". Stop the tour and use the standard mode, or check whether your system supports cmd location."));
                        }
                    }
                } finally {
                    rootPushBusy = false;
                }
            });
        } catch (RejectedExecutionException e) {
            rootPushBusy = false;
        }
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
            Thread cleanupThread = new Thread(cleanup, "footprint-root-cleanup");
            cleanupThread.setDaemon(true);
            cleanupThread.start();
        }
    }

    private void failOnMain(String message) {
        handler.post(() -> {
            if (running || starting || countdown) fail(message);
            else if (rootSetupDone) scheduleRootCleanup();
        });
    }

    private static String detail(String output) {
        if (output == null || output.trim().isEmpty()) return "";
        return (AppLocale.isChinese() ? "：" : ": ") + shorten(output.trim(), 180);
    }

    // ---------------------------------------------------------------------
    // Timing, phases, movement and replay
    // ---------------------------------------------------------------------

    private void beginTicking(int atIndex) {
        running = true;
        starting = false;
        countdown = false;
        paused = false;
        completed = false;
        stopped = false;
        error = null;
        index = Math.max(0, Math.min(total - 1, atIndex));
        long now = SystemClock.uptimeMillis();
        cityName = names[index];
        dwellMs = stopDwellsMs[index];
        traveling = false;
        transitActive = false;
        transitTarget = index;
        transitRemainingMs = 0L;
        singleHold = total <= 1;
        holdingLast = singleHold;
        cityStartUptime = now;
        nextSwitchAt = singleHold ? Long.MAX_VALUE : now + dwellMs;
        remainingMs = singleHold ? 0L : dwellMs;
        nextName = total > 1 ? names[(index + 1) % total] : cityName;
        lastPushAt = now;
        writeCheckpoint(index);
        applyLocation();
        if (!running) return;
        handler.removeCallbacks(ticker);
        handler.post(ticker);
        notifyState(true);
    }

    private int nextTargetFrom(int from) {
        int target = from + 1;
        return target >= total ? 0 : target;
    }

    /** Called when dwell expires or the user skips the current stop. */
    private void proceedAfterDwell(long now) {
        if (total <= 1) return;
        int target = index + 1;
        if (target >= total) {
            if (endMode == END_HOLD) {
                startHolding(now);
                return;
            }
            if (endMode != END_LOOP) {
                completeTour();
                return;
            }
            target = 0;
        }
        enterOrTravel(target, now);
    }

    private void enterOrTravel(int target, long now) {
        if (travelMode == TRAVEL_UNIFORM && target != index) {
            double[] from = currentPoint();
            double km = TravelPath.distanceKm(from[0], from[1], lats[target], lngs[target]);
            long duration = TravelPath.durationMs(km, speedKmh);
            if (duration > 0L) {
                transitFromLat = from[0];
                transitFromLng = from[1];
                transitActive = true;
                traveling = true;
                transitTarget = target;
                transitStartUptime = now;
                transitDurationMs = duration;
                transitEndUptime = now + duration;
                transitRemainingMs = duration;
                nextName = names[target];
                lastPushAt = now;
                applyLocation();
                if (!running) return;
                notifyState(true);
                return;
            }
        }
        enterStop(target, now);
    }

    private void enterStop(int atIndex, long now) {
        index = atIndex;
        cityName = names[index];
        dwellMs = stopDwellsMs[index];
        traveling = false;
        transitActive = false;
        transitTarget = index;
        transitRemainingMs = 0L;
        holdingLast = false;
        singleHold = false;
        cityStartUptime = now;
        nextSwitchAt = now + dwellMs;
        remainingMs = dwellMs;
        nextName = total > 1 ? names[nextTargetFrom(index)] : cityName;
        lastPushAt = now;
        writeCheckpoint(index);
        applyLocation();
        if (!running) return;
        lastNotifiedSecond = -1;
        lastNotifiedIndex = -1;
        notifyState(true);
    }

    private void startHolding(long now) {
        traveling = false;
        transitActive = false;
        transitRemainingMs = 0L;
        holdingLast = true;
        singleHold = false;
        cityStartUptime = now;
        nextSwitchAt = Long.MAX_VALUE;
        remainingMs = 0L;
        nextName = names[index];
        lastPushAt = now;
        writeCheckpoint(index);
        applyLocation();
        if (!running) return;
        notifyState(true);
    }

    private void tick() {
        if (!running && !countdown) return;
        long now = SystemClock.uptimeMillis();
        if (countdown) {
            if (!starting) return;
            countdownRemainingMs = Math.max(0L, countdownEndsAt - now);
            if (countdownRemainingMs <= 0L) {
                countdown = false;
                countdownRemainingMs = 0L;
                continuePreparation();
                return;
            }
            notifyState(false);
            handler.postDelayed(ticker, TICK_MS);
            return;
        }
        if (!running || paused) return;
        if (traveling) {
            if (now >= transitEndUptime) {
                enterStop(transitTarget, now);
            } else {
                transitRemainingMs = Math.max(0L, transitEndUptime - now);
            }
        } else if (!holdingLast && now >= nextSwitchAt) {
            proceedAfterDwell(now);
        }
        if (!running) return;

        if (traveling) {
            transitRemainingMs = Math.max(0L, transitEndUptime - now);
        } else if (!holdingLast) {
            remainingMs = Math.max(0L, nextSwitchAt - now);
        } else {
            remainingMs = 0L;
        }
        if (now - lastPushAt >= PUSH_INTERVAL_MS) {
            lastPushAt = now;
            applyLocation();
            if (!running) return;
        }
        notifyState(false);
        handler.postDelayed(ticker, TICK_MS);
    }

    private void applyLocation() {
        if (!running || paused) return;
        if (rootMode) pushRootLocation();
        else pushAppLocation();
    }

    /** Orbit around a dwelling city, or follow the great-circle arc in uniform mode. */
    private double[] currentPoint() {
        long now = SystemClock.uptimeMillis();
        if (traveling && transitActive && transitDurationMs > 0L) {
            double f = Math.max(0.0, Math.min(1.0, (now - transitStartUptime) / (double) transitDurationMs));
            double[] at = TravelPath.interpolate(transitFromLat, transitFromLng,
                    lats[transitTarget], lngs[transitTarget], f);
            double bearing = TravelPath.bearing(transitFromLat, transitFromLng,
                    lats[transitTarget], lngs[transitTarget]);
            return new double[] {at[0], at[1], bearing};
        }
        double seconds = Math.max(0.0, (now - cityStartUptime) / 1000.0);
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
        remainingAtPause = traveling ? Math.max(0L, transitEndUptime - now)
                : (holdingLast ? 0L : Math.max(0L, nextSwitchAt - now));
        pausedAt = now;
        paused = true;
        remainingMs = traveling || holdingLast ? 0L : remainingAtPause;
        if (traveling) transitRemainingMs = remainingAtPause;
        handler.removeCallbacks(ticker);
        writeCheckpoint(index);
        notifyState(true);
    }

    private void resumeTour() {
        if (!running || !paused) return;
        long now = SystemClock.uptimeMillis();
        long pausedFor = now - pausedAt;
        cityStartUptime += pausedFor;
        if (traveling) {
            transitStartUptime += pausedFor;
            transitEndUptime += pausedFor;
            transitRemainingMs = remainingAtPause;
        } else if (!holdingLast) {
            nextSwitchAt = now + remainingAtPause;
            remainingMs = remainingAtPause;
        }
        paused = false;
        lastPushAt = 0L;
        lastNotifiedSecond = -1;
        lastNotifiedIndex = -1;
        applyLocation();
        lastPushAt = now;
        handler.removeCallbacks(ticker);
        handler.post(ticker);
        notifyState(true);
    }

    private void nextStop() {
        if (!running || paused || total <= 1 || holdingLast) return;
        long now = SystemClock.uptimeMillis();
        if (traveling) {
            enterStop(transitTarget, now);
        } else {
            proceedAfterDwell(now);
        }
    }

    private void replayStop() {
        if (!running || paused) return;
        long now = SystemClock.uptimeMillis();
        if (traveling) {
            enterStop(index, now);
            return;
        }
        if (holdingLast) {
            if (singleHold) {
                cityStartUptime = now;
                applyLocation();
                return;
            }
            holdingLast = false;
            cityStartUptime = now;
            nextSwitchAt = now + dwellMs;
            remainingMs = dwellMs;
            writeCheckpoint(index);
            applyLocation();
            notifyState(true);
            return;
        }
        if (singleHold) {
            cityStartUptime = now;
            applyLocation();
            return;
        }
        enterStop(index, now);
    }

    private void completeTour() {
        handler.removeCallbacks(ticker);
        running = false;
        starting = false;
        countdown = false;
        paused = false;
        completed = true;
        stopped = false;
        holdingLast = false;
        singleHold = false;
        traveling = false;
        transitActive = false;
        transitRemainingMs = 0L;
        countdownRemainingMs = 0L;
        remainingMs = 0L;
        cityName = "";
        nextName = "";
        rememberRoute = false;
        if (rootMode) scheduleRootCleanup();
        else cleanupAppMock();
        rootMode = false;
        deletePlan();
        stopForegroundAndNotify();
        stopSelf();
    }

    private void stopTour(boolean byUser) {
        boolean wasActive = running || starting || countdown;
        handler.removeCallbacks(ticker);
        running = false;
        starting = false;
        countdown = false;
        paused = false;
        completed = false;
        holdingLast = false;
        singleHold = false;
        traveling = false;
        transitActive = false;
        transitRemainingMs = 0L;
        countdownRemainingMs = 0L;
        stopped = byUser && wasActive;
        remainingMs = 0L;
        cityName = "";
        nextName = "";
        rememberRoute = false;
        if (rootMode) scheduleRootCleanup();
        cleanupAppMock();
        rootMode = false;
        deletePlan();
        stopForegroundAndNotify();
        stopSelf();
    }

    private void fail(String message) {
        handler.removeCallbacks(ticker);
        error = message;
        running = false;
        starting = false;
        countdown = false;
        paused = false;
        completed = false;
        stopped = false;
        holdingLast = false;
        singleHold = false;
        traveling = false;
        transitActive = false;
        transitRemainingMs = 0L;
        countdownRemainingMs = 0L;
        remainingMs = 0L;
        cityName = "";
        nextName = "";
        rememberRoute = false;
        if (rootMode) scheduleRootCleanup();
        cleanupAppMock();
        rootMode = false;
        deletePlan();
        stopForegroundAndNotify();
        stopSelf();
    }

    // ---------------------------------------------------------------------
    // Notification quick actions
    // ---------------------------------------------------------------------

    private PendingIntent serviceAction(String action, int requestCode) {
        Intent intent = new Intent(this, TourService.class).setAction(action);
        return PendingIntent.getService(this, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification buildNotification(String title, String text) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openIntent = PendingIntent.getActivity(this, 0, open,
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
        if ((running || countdown) && !stopped && error == null) {
            if (running) {
                if (paused) {
                    builder.addAction(0, t("继续", "Resume"), serviceAction(ACTION_RESUME, 2));
                } else {
                    builder.addAction(0, t("暂停", "Pause"), serviceAction(ACTION_PAUSE, 2));
                }
                if (!paused) {
                    if (total > 1 && !holdingLast) {
                        builder.addAction(0, t("下一站", "Next"), serviceAction(ACTION_NEXT, 3));
                    }
                    builder.addAction(0, t("重播本段", "Replay"), serviceAction(ACTION_REPLAY, 4));
                }
            }
            builder.addAction(0, t("停止并还原", "Stop & restore"), serviceAction(ACTION_STOP, 1));
        }
        return builder.build();
    }

    private void notifyState(boolean force) {
        if (!foregroundStarted) return;
        String title;
        String text;
        long remaining;
        if (countdown) {
            int seconds = (int) Math.max(1L, (countdownRemainingMs + 999L) / 1000L);
            title = t("足迹巡游 · 即将出发", "Footprint Tour · Starting soon");
            text = t(seconds + " 秒后开始写入定位 · 首站 " + cityName,
                    "Location writes begin in " + seconds + " sec · First stop " + cityName);
            remaining = seconds;
        } else if (singleHold) {
            title = t("单点长驻", "Single-place hold") + (paused ? t(" · 已暂停", " · Paused") : "");
            text = cityName + t(" · 持续刷新中，手动停止后还原", " · Refreshing continuously; stop manually to restore");
            remaining = 0L;
        } else if (holdingLast) {
            title = t("终点保持 · ", "Holding at destination · ") + total + "/" + total
                    + (paused ? t(" · 已暂停", " · Paused") : "");
            text = cityName + t(" · 已到终点，保持刷新；可暂停、重播或停止", " · Refreshing at the last stop; pause, replay or stop");
            remaining = 0L;
        } else if (traveling) {
            int sec = (int) Math.max(1L, (transitRemainingMs + 999L) / 1000L);
            title = (paused ? t("已暂停 · ", "Paused · ") : t("匀速移动 · ", "Moving · ")) + (index + 1) + "/" + total;
            text = AppLocale.isChinese()
                    ? cityName + " → " + nextName + " · 距到达约 " + TourMath.formatDurationSeconds(sec) + " · " + speedKmh + " km/h"
                    : cityName + " → " + nextName + " · about " + TourMath.formatDurationSeconds(sec) + " to arrival · " + speedKmh + " km/h";
            remaining = sec;
        } else {
            int sec = secondsLeft();
            title = (paused ? t("已暂停 · ", "Paused · ") : "") + (index + 1) + "/" + total + " · " + cityName;
            text = paused
                    ? cityName + t(" · 暂停前剩余 " + ((remainingAtPause + 999L) / 1000L) + " 秒",
                    " · " + ((remainingAtPause + 999L) / 1000L) + " sec remained at pause")
                    : t("剩余 " + sec + " 秒 · 下一站 " + nextName, sec + " sec left · Next " + nextName);
            remaining = sec;
        }
        if (!force && countdown == false && remaining == lastNotifiedSecond && index == lastNotifiedIndex) return;
        lastNotifiedSecond = (int) Math.min(Integer.MAX_VALUE, remaining);
        lastNotifiedIndex = index;
        updateNotification(title, text);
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
        return oneLine.length() <= max ? oneLine : s.substring(0, max) + "…";
    }

    @Override
    public void onDestroy() {
        serviceDestroyedWallMs = System.currentTimeMillis();
        handler.removeCallbacks(ticker);
        if (rootMode) scheduleRootCleanup();
        cleanupAppMock();
        if (rootExecutor != null) rootExecutor.shutdown();
        // A bound/service-only destruction can happen without completeTour/stopTour.
        // Never leave the Activity thinking a dead in-process service is still busy.
        if (starting || running || countdown || paused) {
            starting = false;
            running = false;
            paused = false;
            countdown = false;
            holdingLast = false;
            singleHold = false;
            traveling = false;
            transitActive = false;
            cityName = "";
            nextName = "";
            rootMode = false;
            remainingMs = 0L;
            transitRemainingMs = 0L;
            countdownRemainingMs = 0L;
        }
        stopForegroundAndNotify();
        // Deliberately keep the route and checkpoint on process death: they are only a restart hint.
        // Explicit stop / completion / error already deleted them before stopSelf().
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Home or switching apps keeps the task and the foreground service alive.
        // Removing this app from Recents is an explicit end: release every mock provider now.
        taskRemovedWallMs = System.currentTimeMillis();
        if (starting || running || paused || countdown || foregroundStarted) stopTour(true);
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
