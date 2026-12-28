package com.footprinttour.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;

/** 离线全球城市模拟定位：纯 Android Framework 实现，无第三方运行库。 */
public class MainActivity extends Activity {
    private static final String PREFS = "tour_prefs_v2";
    private static final String KEY_DWELL = "dwell_seconds";
    private static final String KEY_ROOT = "root_system";
    private static final String KEY_SMART_ROUTE = "smart_route";
    private static final String KEY_ASKED_PERM = "asked_permissions_v2";
    private static final String KEY_LEAD = "lead_seconds";
    private static final String KEY_END_MODE = "end_mode";
    private static final String KEY_TRAVEL_MODE = "travel_mode";
    private static final String KEY_SPEED = "speed_kmh";
    private static final String KEY_REMEMBER = "remember_route";
    private static final String KEY_APPEARANCE = "appearance";
    private static final String KEY_SAVED_PLANS = "saved_plans";
    private static final String KEY_STOP_DWELLS = "stop_dwells";
    private static final int[] LEAD_OPTIONS = {0, 3, 5, 10, 30};
    private static final String[] APPEARANCE_OPTIONS = {"system", "light", "dark"};
    private static final int[] SPEED_OPTIONS = {
            TravelPath.WALK_KMH, TravelPath.CYCLE_KMH, TravelPath.DRIVE_KMH, TravelPath.FLIGHT_KMH
    };
    private static final int REQUEST_PERMISSIONS = 100;
    /** Keep the browsable list compact so it never pushes the tour controls several screens away. */
    private static final int PAGE_SIZE = 8;
    private static final int[] DWELL_PRESETS = {10, 20, 30, 60, 120, 300, 600, 1800, 3600};

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

    private static int COLOR_BG = 0xFFF4F1EA;
    private static int COLOR_CARD = 0xFFFFFFFF;
    private static int COLOR_INK = 0xFF132B2A;
    private static int COLOR_MUTED = 0xFF667875;
    private static int COLOR_TEAL = 0xFF0E7C66;
    private static int COLOR_TEAL_DARK = 0xFF0A5F50;
    private static int COLOR_TEAL_SOFT = 0xFFE3F1EC;
    private static int COLOR_BORDER = 0xFFE5E1D8;
    private static int COLOR_INPUT = 0xFFF3F0E8;
    private static int COLOR_ERROR = 0xFFB42318;
    private static int COLOR_WARN = 0xFF8A5600;
    private static int COLOR_SUBTLE = 0xFF9AA6A1;
    private static int COLOR_WHITE = 0xFFFFFFFF;
    private static boolean darkPalette = false;

    /** Keeps an unsaved selection across a same-process UI recreation (theme or rotation). */
    private static final class DraftState {
        final BitSet selected;
        final LinkedHashSet<Integer> order;
        final String planName;

        DraftState(BitSet selected, LinkedHashSet<Integer> order, String planName) {
            this.selected = (BitSet) selected.clone();
            this.order = new LinkedHashSet<>(order);
            this.planName = planName == null ? "" : planName;
        }
    }
    private static DraftState pendingDraft;

    private static final int STYLE_PRIMARY = 0;
    private static final int STYLE_OUTLINE = 1;
    private static final int CHIP_TEAL = 0;
    private static final int CHIP_GRAY = 1;
    private static final int UPDATE_IDLE = 0;
    private static final int UPDATE_CHECKING = 1;
    private static final int UPDATE_DOWNLOADING = 2;
    private static final int UPDATE_VERIFYING = 3;

    private SharedPreferences prefs;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean uiReady = false;
    private boolean destroyed = false;
    private boolean askedRuntimePermissions = false;
    private boolean bindingRows = false;
    private boolean updatingSpinner = false;
    private Boolean lastConfigEnabled = null;
    private String localError = null;

    private final BitSet selected = new BitSet();
    /** 记录勾选先后顺序；路线按这个顺序出发，而不是按城市人口或编号排序。 */
    private final LinkedHashSet<Integer> pickOrder = new LinkedHashSet<>();
    private int dwellSec = 20;
    private boolean useRootMode = false;
    /** 默认延续早期版本：从最近位置出发，每次去最近的下一站。 */
    private boolean smartRoute = true;
    private int leadSec = 0;
    private int endMode = TourService.END_RESTORE;
    private int travelMode = TourService.TRAVEL_ORBIT;
    private int speedKmh = TourService.DEFAULT_SPEED_KMH;
    private boolean rememberRoute = false;
    private String appearance = "system";
    private final Map<String, Integer> stopDwells = new HashMap<>();
    private final List<TourPlanCodec.Plan> savedPlans = new ArrayList<>();
    private String currentPlanName = "";
    private int region = CityCatalog.REGION_ALL;
    private String selectedCountry = "";
    private String query = "";
    private String pendingQuery = "";
    private int[] visible = new int[0];
    private int page = 0;

    private final Button[] regionChips = new Button[CityCatalog.REGION_COUNT];
    private final Button[] dwellPresetButtons = new Button[DWELL_PRESETS.length];
    private final CheckBox[] rowBoxes = new CheckBox[PAGE_SIZE];
    private Button selectAllBtn, clearRangeBtn, clearAllBtn, prevBtn, nextBtn;
    private EditText searchEdit;
    private Spinner countrySpinner;
    private TextView rangeSummary, listFootnote, emptyHint, pageInfo, selectionSummary, planText;
    private LinearLayout listContainer;
    private EditText dwellInput;
    private boolean syncingDwellInput = false;
    private TextView dwellValue, statusMain, statusSub, errorText, permissionText;
    private CheckBox rootCheck;
    private CheckBox smartRouteCheck;
    private List<Integer> routeOrderCache;
    private long routeTotalSecCache = -1L;
    private ProgressBar progressBar;
    private Button startBtn, pauseBtn, stopBtn, nextStopBtn, replayBtn, resumeBtn;
    private final Button[] leadButtons = new Button[LEAD_OPTIONS.length];
    private final Button[] endButtons = new Button[3];
    private final Button[] travelButtons = new Button[2];
    private final Button[] speedButtons = new Button[SPEED_OPTIONS.length];
    private final Button[] appearanceButtons = new Button[3];
    private CheckBox rememberCheck;
    private EditText planNameEdit;
    private TextView savedPlanSpin;
    private LinearLayout runControls;
    private TourService.ResumeInfo resumeInfo;
    private boolean resumePromptShown = false;
    private ArrayList<String> countryCodesFiltered = new ArrayList<>();
    private UpdateManager updateManager;
    private UpdateInfo pendingUpdateInfo;
    private TextView updateStatus;
    private Button updateBtn;
    private boolean installReceiverRegistered = false;

    private final BroadcastReceiver installReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !UpdateManager.ACTION_INSTALL_STATUS.equals(intent.getAction())) return;
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = (Intent) intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    setUpdateStatus(t("请在系统安装界面确认更新。", "Confirm the update in the system installer."), false);
                    try { startActivity(confirm); }
                    catch (RuntimeException e) { setUpdateStatus(t("无法打开系统安装界面：", "Could not open the system installer: ") + e.getMessage(), true); }
                }
            } else if (status == PackageInstaller.STATUS_SUCCESS) {
                setUpdateStatus(t("更新安装完成，正在重新启动应用…", "Update installed. Restarting the app…"), false);
            } else {
                String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                String reason = msg == null ? "status " + status : msg;
                setUpdateStatus(t("系统未完成更新安装：", "The system did not install the update: ") + reason
                        + t("。如反复失败，请从发布页手动下载最新 APK 覆盖安装。", ". If it keeps failing, download the latest APK from the release page and install it manually."), true);
            }
        }
    };

    private final Runnable searchPending = new Runnable() {
        @Override
        public void run() {
            if (!uiReady) return;
            query = pendingQuery;
            page = 0;
            rebuildRange();
        }
    };

    private final Runnable uiTicker = new Runnable() {
        @Override
        public void run() {
            if (!uiReady) return;
            refreshStatus();
            uiHandler.postDelayed(this, 250L);
        }
    };

    // ---------------------------------------------------------------------
    // 生命周期与离线库加载
    // ---------------------------------------------------------------------

    private static String t(String zh, String en) {
        return AppLocale.text(zh, en);
    }

    private boolean nightRequested() {
        if ("dark".equals(appearance)) return true;
        if ("light".equals(appearance)) return false;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private void applyPalette() {
        darkPalette = nightRequested();
        if (darkPalette) {
            COLOR_BG = 0xFF101A1A; COLOR_CARD = 0xFF182625; COLOR_INK = 0xFFE8F3EF;
            COLOR_MUTED = 0xFFA6B8B3; COLOR_TEAL = 0xFF168773; COLOR_TEAL_DARK = 0xFF78DCC6;
            COLOR_TEAL_SOFT = 0xFF163C35; COLOR_BORDER = 0xFF304642; COLOR_INPUT = 0xFF233533;
            COLOR_ERROR = 0xFFFF9B91; COLOR_WARN = 0xFFF2C36B; COLOR_SUBTLE = 0xFF718580;
        } else {
            COLOR_BG = 0xFFF4F1EA; COLOR_CARD = 0xFFFFFFFF; COLOR_INK = 0xFF132B2A;
            COLOR_MUTED = 0xFF667875; COLOR_TEAL = 0xFF0E7C66; COLOR_TEAL_DARK = 0xFF0A5F50;
            COLOR_TEAL_SOFT = 0xFFE3F1EC; COLOR_BORDER = 0xFFE5E1D8; COLOR_INPUT = 0xFFF3F0E8;
            COLOR_ERROR = 0xFFB42318; COLOR_WARN = 0xFF8A5600; COLOR_SUBTLE = 0xFF9AA6A1;
        }
    }

    private void loadSettings() {
        appearance = prefs.getString(KEY_APPEARANCE, "system");
        if (!"light".equals(appearance) && !"dark".equals(appearance)) appearance = "system";
        leadSec = clampIndex(prefs.getInt(KEY_LEAD, 0), LEAD_OPTIONS);
        endMode = prefs.getInt(KEY_END_MODE, TourService.END_RESTORE);
        if (endMode < 0 || endMode > 2) endMode = TourService.END_RESTORE;
        travelMode = prefs.getInt(KEY_TRAVEL_MODE, TourService.TRAVEL_ORBIT) == TourService.TRAVEL_UNIFORM
                ? TourService.TRAVEL_UNIFORM : TourService.TRAVEL_ORBIT;
        speedKmh = TravelPath.migratedSavedSpeed(prefs.getInt(KEY_SPEED, TourService.DEFAULT_SPEED_KMH));
        rememberRoute = prefs.getBoolean(KEY_REMEMBER, false);
        stopDwells.clear();
        try {
            JSONObject stored = new JSONObject(prefs.getString(KEY_STOP_DWELLS, "{}"));
            java.util.Iterator<String> names = stored.keys();
            while (names.hasNext()) {
                String key = names.next();
                int seconds = stored.optInt(key, -1);
                if (seconds >= 3 && seconds <= 3600) stopDwells.put(key, seconds);
            }
        } catch (Exception ignored) { }
        try {
            savedPlans.clear();
            savedPlans.addAll(TourPlanCodec.decode(prefs.getString(KEY_SAVED_PLANS, "")));
        } catch (RuntimeException ignored) { }
    }

    private static int clampIndex(int value, int[] options) {
        for (int option : options) if (option == value) return value;
        return options[0];
    }

    private void saveBehavior() {
        prefs.edit().putInt(KEY_LEAD, leadSec).putInt(KEY_END_MODE, endMode)
                .putInt(KEY_TRAVEL_MODE, travelMode).putInt(KEY_SPEED, speedKmh)
                .putBoolean(KEY_REMEMBER, rememberRoute).apply();
    }

    private void persistOverrides() {
        JSONObject stored = new JSONObject();
        try {
            for (Map.Entry<String, Integer> e : stopDwells.entrySet()) stored.put(e.getKey(), e.getValue());
        } catch (Exception ignored) { }
        prefs.edit().putString(KEY_STOP_DWELLS, stored.toString()).apply();
    }

    private void persistPlans() {
        try {
            prefs.edit().putString(KEY_SAVED_PLANS, TourPlanCodec.encode(savedPlans)).apply();
        } catch (RuntimeException ignored) { }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        loadSettings();
        applyPalette();
        updateManager = new UpdateManager(this, new UpdateManager.Callback() {
            @Override
            public void onProgress(String message, int percent) {
                int state = percent == -1 ? UPDATE_CHECKING : (percent < 0 ? UPDATE_VERIFYING : UPDATE_DOWNLOADING);
                setUpdateButtonState(state);
                setUpdateStatus(message, false);
            }

            @Override
            public void onUpdateFound(UpdateInfo info) {
                setUpdateButtonState(UPDATE_IDLE);
                setUpdateStatus(t("发现新版本 v" + info.versionName + "。", "Version " + info.versionName + " is available."), false);
                showUpdateDialog(info);
            }

            @Override
            public void onIdle(String message) {
                setUpdateButtonState(UPDATE_IDLE);
                setUpdateStatus(message, false);
            }

            @Override
            public void onError(String message) {
                setUpdateButtonState(UPDATE_IDLE);
                setUpdateStatus(message, true);
            }
        });
        IntentFilter installFilter = new IntentFilter(UpdateManager.ACTION_INSTALL_STATUS);
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(installReceiver, installFilter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(installReceiver, installFilter);
            installReceiverRegistered = true;
        } catch (RuntimeException ignored) { }
        askedRuntimePermissions = prefs.getBoolean(KEY_ASKED_PERM, false);
        dwellSec = TourMath.clampDwellSeconds(prefs.getInt(KEY_DWELL, 20));
        useRootMode = prefs.getBoolean(KEY_ROOT, false);
        smartRoute = prefs.getBoolean(KEY_SMART_ROUTE, true);
        // 兼容早期安装留下的偏好：保留用户调过的停留时间与系统级写入开关。
        SharedPreferences legacy = getSharedPreferences("tour_prefs", Context.MODE_PRIVATE);
        if (!prefs.contains(KEY_DWELL) && legacy.contains("dwell")) {
            dwellSec = TourMath.clampDwellSeconds(legacy.getInt("dwell", 20));
            prefs.edit().putInt(KEY_DWELL, dwellSec).apply();
        }
        if (!prefs.contains(KEY_ROOT) && legacy.contains("root")) {
            useRootMode = legacy.getBoolean("root", false);
            prefs.edit().putBoolean(KEY_ROOT, useRootMode).apply();
        }
        if (!prefs.contains(KEY_SMART_ROUTE) && legacy.contains("sort")) {
            smartRoute = legacy.getBoolean("sort", true);
            prefs.edit().putBoolean(KEY_SMART_ROUTE, smartRoute).apply();
        }
        getWindow().setStatusBarColor(0xFF0B3B36);
        getWindow().setNavigationBarColor(COLOR_BG);
        showLoadingScreen();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    CityCatalog.ensureLoaded(getApplicationContext());
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (!destroyed) onCatalogReady();
                        }
                    });
                } catch (final Throwable error) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (!destroyed) showLoadFailure(error);
                        }
                    });
                }
            }
        }, "offline-city-load").start();
    }

    private void showLoadingScreen() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(32), dp(32), dp(32), dp(32));
        box.setBackgroundColor(COLOR_BG);
        TextView title = text(t("足迹巡游", "Footprint Tour"), 28f, COLOR_INK, true);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        TextView hint = text(t("正在载入离线世界城市库…\n首次打开需要几秒钟，无需联网。",
                "Loading the offline world city library…\nThe first launch takes a few seconds. No internet needed."), 15f, COLOR_MUTED, false);
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(dp(4), 1.15f);
        box.addView(hint, topLp(dp(14)));
        setContentView(box);
    }

    private void showLoadFailure(Throwable error) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(32), dp(32), dp(32), dp(32));
        box.setBackgroundColor(COLOR_BG);
        TextView title = text(t("城市库载入失败", "Could not load the city library"), 24f, COLOR_ERROR, true);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        String msg = error.getMessage();
        TextView hint = text((msg == null || msg.isEmpty() ? error.getClass().getSimpleName() : msg)
                + (AppLocale.isChinese() ? "\n请确认安装包完整，重新安装后再试。"
                : "\nPlease make sure the installation is complete, then reinstall and try again."), 15f, COLOR_MUTED, false);
        hint.setGravity(Gravity.CENTER);
        box.addView(hint, topLp(dp(12)));
        setContentView(box);
    }

    private void onCatalogReady() {
        if (destroyed) return;
        if (pendingDraft != null) {
            DraftState draft = pendingDraft;
            pendingDraft = null;
            selected.clear();
            pickOrder.clear();
            int limit = CityCatalog.getVisibleCities().length;
            for (Integer id : draft.order) {
                if (id != null && id >= 0 && id < limit && draft.selected.get(id)) {
                    selected.set(id);
                    pickOrder.add(id);
                }
            }
            for (int id = draft.selected.nextSetBit(0); id >= 0 && id < limit; id = draft.selected.nextSetBit(id + 1)) {
                if (!selected.get(id)) {
                    selected.set(id);
                    pickOrder.add(id);
                }
            }
            currentPlanName = draft.planName;
            routeOrderCache = null;
            routeTotalSecCache = -1L;
        }
        buildUi();
        uiReady = true;
        rebuildCountrySpinner();
        rebuildRange();
        updatePermissionUi();
        refreshStatus();
        refreshResumeButton();
        if (resumeInfo != null && !resumePromptShown && !isBusy()) {
            resumePromptShown = true;
            uiHandler.postDelayed(new Runnable() {
                @Override public void run() { if (uiReady && !isDestroyed() && !isBusy()) promptResume(); }
            }, 350L);
        }
        uiHandler.removeCallbacks(uiTicker);
        uiHandler.post(uiTicker);
        maybeAskRuntimePermissions();
        if (updateManager != null) updateManager.checkForUpdatesInBackground();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (uiReady) {
            updatePermissionUi();
            uiHandler.removeCallbacks(uiTicker);
            uiHandler.post(uiTicker);
            if (pendingUpdateInfo != null && updateManager != null && !updateManager.isBusy()
                    && getPackageManager().canRequestPackageInstalls()) {
                UpdateInfo info = pendingUpdateInfo;
                pendingUpdateInfo = null;
                updateManager.downloadAndInstall(info);
            }
        }
        maybeAskRuntimePermissions();
    }

    private void maybeAskRuntimePermissions() {
        if (!uiReady || askedRuntimePermissions) return;
        askedRuntimePermissions = true;
        prefs.edit().putBoolean(KEY_ASKED_PERM, true).apply();
        uiHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (uiReady) requestMissingRuntimePermissions();
            }
        }, 350L);
    }

    @Override
    protected void onPause() {
        uiHandler.removeCallbacks(uiTicker);
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        // Theme changes use recreate(); rotation uses the same path. The draft is only
        // process-local and is applied after the city catalogue has loaded.
        if (uiReady) pendingDraft = new DraftState(selected, pickOrder, currentPlanName);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        uiReady = false;
        uiHandler.removeCallbacks(uiTicker);
        uiHandler.removeCallbacks(searchPending);
        if (installReceiverRegistered) {
            try { unregisterReceiver(installReceiver); } catch (RuntimeException ignored) { }
            installReceiverRegistered = false;
        }
        if (isFinishing() && !isChangingConfigurations()) {
            // Back/finish closes the app: the foreground tour must not keep holding mock
            // location. Service.onDestroy releases providers and preserves a resume hint.
            // Home, switching apps, rotation and appearance recreation do not finish here.
            try { stopService(new Intent(this, TourService.class)); } catch (RuntimeException ignored) { }
        }
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        updatePermissionUi();
        refreshStatus();
    }

    // ---------------------------------------------------------------------
    // 界面搭建
    // ---------------------------------------------------------------------

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(18), dp(18), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(MATCH, WRAP));
        root.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        content.addView(buildHero());
        content.addView(buildStatusCard(), topLp(dp(14)));
        content.addView(buildDwellCard(), topLp(dp(14)));
        content.addView(buildBehaviorCard(), topLp(dp(14)));
        content.addView(buildCitiesCard(), topLp(dp(14)));
        content.addView(buildPlanCard(), topLp(dp(14)));
        content.addView(buildUpdateCard(), topLp(dp(14)));
        content.addView(buildAppearanceCard(), topLp(dp(14)));
        content.addView(buildDiagnosticsButton(), topLp(dp(12)));

        TextView footer = text(
                AppLocale.isChinese()
                        ? "• 本应用只写入 Android 系统测试定位（模拟位置），不会修改任何账号、服务器或第三方业务数据。\n"
                        + "• 其它应用是否采用模拟位置、是否计入行程或统计，由对应应用决定，本工具不作保证。\n"
                        + "• 仅软件更新会联网访问 GitHub Releases：获取版本清单、在你确认后下载安装包；不登录、不上传数据。中文界面只列出有中文译名的地点。\n"
                        + "• 城市数据来自 GeoNames（CC BY 4.0），已内置离线使用。"
                        : "• This app only sets Android's test location (mock location). It does not change accounts, servers, or third-party data.\n"
                        + "• Whether other apps accept mock locations or count them in trips or statistics is up to those apps. No guarantee is made.\n"
                        + "• Only app updates use the network (GitHub Releases): fetch the manifest and, after your confirmation, download the APK. No sign-in, no data upload. English UI uses the full Latin catalogue.\n"
                        + "• City data: GeoNames (CC BY 4.0), bundled for offline use.",
                12f, COLOR_MUTED, false);
        footer.setLineSpacing(dp(3), 1.12f);
        footer.setPadding(dp(6), dp(18), dp(6), dp(8));
        content.addView(footer, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setBackgroundColor(COLOR_BG);
        bottomBar.setElevation(dp(10));
        bottomBar.setPadding(dp(18), dp(10), dp(18), dp(14));
        startBtn = button(t("先选择地点", "Select places first"), STYLE_PRIMARY);
        startBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        startBtn.setOnClickListener(v -> startTour());
        bottomBar.addView(startBtn, new LinearLayout.LayoutParams(MATCH, dp(54)));
        root.addView(bottomBar, new LinearLayout.LayoutParams(MATCH, WRAP));

        setContentView(root);
    }

    private View buildHero() {
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(24), dp(24), dp(24), dp(24));
        GradientDrawable gradient = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF0A3834, 0xFF126B5B});
        gradient.setCornerRadius(dp(28));
        hero.setBackground(gradient);
        hero.setElevation(dp(2));

        TextView brand = text(AppLocale.isChinese() ? "FOOTPRINT TOUR  ·  足迹巡游" : "FOOTPRINT TOUR", 12f, 0xFF9FE3D3, true);
        brand.setLetterSpacing(0.09f);
        hero.addView(brand, new LinearLayout.LayoutParams(MATCH, WRAP));

        TextView headline = text(t("把想去的地方，\n排成一次巡游。", "The places you want to see,\none route at a time."), 28f, COLOR_WHITE, true);
        headline.setLineSpacing(dp(2), 1.12f);
        hero.addView(headline, topLp(dp(12)));

        TextView body = text(
                t("离线世界城市库 · 按大洲或国家挑选 · 每站停留自由设定。一键把多个城市排进本机模拟定位路线。",
                        "Offline world city library · Pick by continent or country · Set how long to stay. Put many cities on a local mock-location route."),
                14f, 0xFFD3EEE6, false);
        body.setLineSpacing(dp(3), 1.18f);
        hero.addView(body, topLp(dp(12)));

        View accent = new View(this);
        accent.setBackgroundColor(0xFFF2A93B);
        LinearLayout.LayoutParams accentLp = new LinearLayout.LayoutParams(dp(44), dp(4));
        accentLp.topMargin = dp(18);
        hero.addView(accent, accentLp);
        return hero;
    }

    private View buildStatusCard() {
        LinearLayout card = card();
        TextView label = text(t("巡游进度", "TOUR PROGRESS"), 12f, COLOR_TEAL, true);
        label.setLetterSpacing(0.08f);
        card.addView(label, new LinearLayout.LayoutParams(MATCH, WRAP));

        statusMain = text(t("待出发", "Ready"), 25f, COLOR_INK, true);
        card.addView(statusMain, topLp(dp(6)));

        statusSub = text("", 13f, COLOR_MUTED, false);
        statusSub.setLineSpacing(dp(2), 1.15f);
        card.addView(statusSub, topLp(dp(6)));

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(1000);
        progressBar.setProgress(0);
        progressBar.setProgressTintList(ColorStateList.valueOf(COLOR_TEAL));
        progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(0xFFE6EEE9));
        card.addView(progressBar, topLpHeight(dp(14), dp(8)));

        errorText = text("", 13f, COLOR_ERROR, false);
        errorText.setLineSpacing(dp(2), 1.15f);
        errorText.setVisibility(View.GONE);
        card.addView(errorText, topLp(dp(10)));

        permissionText = text("", 12.5f, COLOR_MUTED, false);
        permissionText.setLineSpacing(dp(2), 1.15f);
        permissionText.setOnClickListener(v -> onPermissionTextClick());
        card.addView(permissionText, topLp(dp(12)));

        TextView devLink = text(t("前往开发者选项设置虚拟定位 →", "Open Developer options to select this mock app →"), 13f, COLOR_TEAL_DARK, true);
        devLink.setPadding(0, dp(8), 0, dp(2));
        devLink.setOnClickListener(v -> openDeveloperSettings());
        card.addView(devLink, new LinearLayout.LayoutParams(MATCH, WRAP));

        resumeBtn = button(t("恢复上次未完成的巡游", "Resume unfinished tour"), STYLE_OUTLINE);
        resumeBtn.setVisibility(View.GONE);
        resumeBtn.setOnClickListener(v -> promptResume());
        card.addView(resumeBtn, topLpHeight(dp(8), dp(44)));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        pauseBtn = button(t("暂停", "Pause"), STYLE_OUTLINE);
        stopBtn = button(t("停止还原", "Stop & restore"), STYLE_OUTLINE);
        pauseBtn.setOnClickListener(v -> togglePause());
        stopBtn.setOnClickListener(v -> stopTour());
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        p1.rightMargin = dp(10);
        controls.addView(pauseBtn, p1);
        controls.addView(stopBtn, new LinearLayout.LayoutParams(0, dp(46), 1f));
        card.addView(controls, topLp(dp(14)));

        runControls = new LinearLayout(this);
        runControls.setOrientation(LinearLayout.HORIZONTAL);
        nextStopBtn = button(t("下一站", "Next stop"), STYLE_OUTLINE);
        replayBtn = button(t("重播本站", "Replay stop"), STYLE_OUTLINE);
        nextStopBtn.setOnClickListener(v -> sendTourAction(TourService.ACTION_NEXT));
        replayBtn.setOnClickListener(v -> sendTourAction(TourService.ACTION_REPLAY));
        LinearLayout.LayoutParams n1 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        n1.rightMargin = dp(10);
        runControls.addView(nextStopBtn, n1);
        runControls.addView(replayBtn, new LinearLayout.LayoutParams(0, dp(44), 1f));
        runControls.setVisibility(View.GONE);
        card.addView(runControls, topLp(dp(8)));
        return card;
    }

    private View buildBehaviorCard() {
        LinearLayout card = card();
        TextView label = text(t("巡游节奏与结束方式", "TOUR TIMING & END BEHAVIOUR"), 12f, COLOR_TEAL, true);
        label.setLetterSpacing(0.06f);
        card.addView(label, new LinearLayout.LayoutParams(MATCH, WRAP));

        card.addView(text(t("出发前缓冲", "Buffer before departure"), 15f, COLOR_INK, true), topLp(dp(12)));
        LinearLayout leadRow = new LinearLayout(this);
        leadRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < LEAD_OPTIONS.length; i++) {
            final int value = LEAD_OPTIONS[i];
            Button b = button(value == 0 ? t("不等待", "None") : value + t(" 秒", " sec"), STYLE_OUTLINE);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            b.setOnClickListener(v -> {
                if (isBusy()) return;
                leadSec = value;
                saveBehavior();
                refreshBehaviorUi();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            if (i < LEAD_OPTIONS.length - 1) lp.rightMargin = dp(5);
            leadRow.addView(b, lp);
            leadButtons[i] = b;
        }
        card.addView(leadRow, topLp(dp(6)));
        TextView leadHint = text(t("倒计时结束前只显示提示，不写入任何模拟位置；可用来先切到导航应用。", "During the countdown only a notification is shown; no mock position is written. Switch to your other app first."), 12f, COLOR_MUTED, false);
        leadHint.setLineSpacing(dp(2), 1.12f);
        card.addView(leadHint, topLp(dp(5)));

        card.addView(text(t("走完最后一站", "After the last stop"), 15f, COLOR_INK, true), topLp(dp(14)));
        LinearLayout endRow = new LinearLayout(this);
        endRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] endLabels = {t("还原定位", "Restore"), t("保持末站", "Hold last"), t("从头循环", "Loop")};
        for (int i = 0; i < 3; i++) {
            final int mode = i;
            Button b = button(endLabels[i], STYLE_OUTLINE);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            b.setOnClickListener(v -> {
                if (isBusy()) return;
                endMode = mode;
                saveBehavior();
                refreshBehaviorUi();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            if (i < 2) lp.rightMargin = dp(5);
            endRow.addView(b, lp);
            endButtons[i] = b;
        }
        card.addView(endRow, topLp(dp(6)));
        TextView endHint = text(t("还原：结束后交还系统真实定位；保持末站：停在最后位置并继续运行，直到手动停止；循环：到最后一站后自动回到第一站。只选一个地点时会保持在该地点，直到手动停止。", "Restore returns control to the real location. Hold last stays at the final position until you stop. Loop returns to stop one. A one-stop route stays at that place until stopped."), 12f, COLOR_MUTED, false);
        endHint.setLineSpacing(dp(2), 1.12f);
        card.addView(endHint, topLp(dp(5)));

        card.addView(text(t("站点之间怎么移动", "Movement between stops"), 15f, COLOR_INK, true), topLp(dp(14)));
        LinearLayout travelRow = new LinearLayout(this);
        travelRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] travelLabels = {t("原地轨道（原版）", "Local orbit (original)"), t("按距离匀速", "Distance-based travel")};
        for (int i = 0; i < 2; i++) {
            final int mode = i;
            Button b = button(travelLabels[i], STYLE_OUTLINE);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            b.setOnClickListener(v -> {
                if (isBusy()) return;
                travelMode = mode;
                saveBehavior();
                refreshBehaviorUi();
                updateSelectionUi();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            if (i == 0) lp.rightMargin = dp(5);
            travelRow.addView(b, lp);
            travelButtons[i] = b;
        }
        card.addView(travelRow, topLp(dp(6)));

        LinearLayout speedRow = new LinearLayout(this);
        speedRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < SPEED_OPTIONS.length; i++) {
            final int speed = SPEED_OPTIONS[i];
            String speedLabel;
            if (speed == TravelPath.WALK_KMH) speedLabel = t("步行 5", "Walk 5");
            else if (speed == TravelPath.CYCLE_KMH) speedLabel = t("骑行 20", "Cycle 20");
            else if (speed == TravelPath.DRIVE_KMH) speedLabel = t("驾车 100", "Drive 100");
            else speedLabel = t("客机 900", "Fly 900");
            Button b = button(speedLabel, STYLE_OUTLINE);
            b.setContentDescription(t("约 " + speed + " 公里每小时", "Approximately " + speed + " km/h"));
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            b.setOnClickListener(v -> {
                if (isBusy()) return;
                speedKmh = speed;
                saveBehavior();
                refreshBehaviorUi();
                updateSelectionUi();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            if (i < SPEED_OPTIONS.length - 1) lp.rightMargin = dp(5);
            speedRow.addView(b, lp);
            speedButtons[i] = b;
        }
        card.addView(speedRow, topLp(dp(6)));
        TextView travelHint = text(t("匀速模式使用接近现实的参考速度：步行约 5、骑行 20、驾车 100、客机 900 km/h，按两站间大圆距离估算途中时间并沿球面平滑移动；到站后停留设定秒数。跨城或跨国可能耗时数小时，估算不含起降、候车、绕路和停留，也不是导航路线。它仍是模拟位置，不代表真实行程；想快速切换城市请用原地轨道，该模式没有途中耗时。", "Distance-based mode uses approximate real-world reference speeds: walking 5, cycling 20, driving 100 and passenger aircraft 900 km/h. Travel time is estimated from the great-circle distance and the simulated point moves smoothly along that arc, then dwells for the stop duration. Cross-city or international legs can take hours; estimates omit takeoff, check-in, waiting, detours and stops, and are not navigation routes. This is still simulated location, not real travel. Local orbit has no travel time and is better for a quick city tour."), 12f, COLOR_MUTED, false);
        travelHint.setLineSpacing(dp(2), 1.12f);
        card.addView(travelHint, topLp(dp(5)));

        rememberCheck = new CheckBox(this);
        rememberCheck.setText(t("保存未完成路线，应用重启后可继续", "Keep an unfinished route so it can be resumed after a restart"));
        rememberCheck.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        rememberCheck.setTextColor(COLOR_INK);
        rememberCheck.setButtonTintList(ColorStateList.valueOf(COLOR_TEAL));
        rememberCheck.setChecked(rememberRoute);
        rememberCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBusy()) {
                buttonView.setChecked(rememberRoute);
                return;
            }
            rememberRoute = isChecked;
            saveBehavior();
        });
        card.addView(rememberCheck, topLp(dp(12)));
        refreshBehaviorUi();
        return card;
    }

    private void refreshBehaviorUi() {
        for (int i = 0; i < leadButtons.length; i++) if (leadButtons[i] != null) styleChip(leadButtons[i], LEAD_OPTIONS[i] == leadSec);
        for (int i = 0; i < endButtons.length; i++) if (endButtons[i] != null) styleChip(endButtons[i], i == endMode);
        for (int i = 0; i < travelButtons.length; i++) if (travelButtons[i] != null) styleChip(travelButtons[i], i == travelMode);
        for (int i = 0; i < speedButtons.length; i++) if (speedButtons[i] != null) {
            styleChip(speedButtons[i], SPEED_OPTIONS[i] == speedKmh);
            speedButtons[i].setEnabled(!isBusy() && travelMode == TourService.TRAVEL_UNIFORM);
        }
    }

    private Button buildDiagnosticsButton() {
        Button diagnostics = button(t("运行诊断", "Run diagnostics"), STYLE_OUTLINE);
        diagnostics.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(42)));
        diagnostics.setOnClickListener(v -> showDiagnosticsDialog());
        return diagnostics;
    }

    /** Only build the report when requested, and show it in a dialog instead of a permanent card. */
    private void showDiagnosticsDialog() {
        final String report = buildDiagnosticsReport();
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(t("运行诊断", "Run diagnostics"))
                .setMessage(report)
                .setNeutralButton(t("复制报告", "Copy report"), (d, which) -> copyDiagnosticsReport(report))
                .setNegativeButton(t("分享报告", "Share report"), (d, which) -> shareDiagnosticsReport(report))
                .setPositiveButton(t("关闭", "Close"), null)
                .create();
        dialog.setOnShowListener(ignored -> {
            TextView message = dialog.findViewById(android.R.id.message);
            if (message != null) {
                message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                message.setLineSpacing(dp(2), 1.12f);
                message.setTypeface(Typeface.create("monospace", Typeface.NORMAL));
                message.setTextIsSelectable(true);
            }
        });
        dialog.show();
    }

    private void copyDiagnosticsReport(String report) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Footprint Tour diagnostics", report));
            Toast.makeText(this, t("诊断报告已复制。请检查内容后再发给他人。", "Diagnostics copied. Review it before sharing."), Toast.LENGTH_SHORT).show();
        }
    }

    private void shareDiagnosticsReport(String report) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Footprint Tour diagnostics")
                .putExtra(Intent.EXTRA_TEXT, report);
        try { startActivity(Intent.createChooser(send, t("分享诊断报告", "Share diagnostics"))); }
        catch (RuntimeException e) { Toast.makeText(this, t("没有可用的分享应用，可先复制报告。", "No app available to share. Copy the report instead."), Toast.LENGTH_LONG).show(); }
    }

    private View buildAppearanceCard() {
        LinearLayout card = card();
        card.addView(text(t("外观", "APPEARANCE"), 12f, COLOR_TEAL, true), new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = {t("跟随系统", "System"), t("浅色", "Light"), t("深色", "Dark")};
        for (int i = 0; i < 3; i++) {
            final String mode = APPEARANCE_OPTIONS[i];
            Button b = button(labels[i], STYLE_OUTLINE);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            b.setOnClickListener(v -> {
                if (mode.equals(appearance)) return;
                if (uiReady) pendingDraft = new DraftState(selected, pickOrder, currentPlanName);
                appearance = mode;
                prefs.edit().putString(KEY_APPEARANCE, appearance).apply();
                applyPalette();
                lastConfigEnabled = null;
                recreate();
            });
            styleChip(b, mode.equals(appearance));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            if (i < 2) lp.rightMargin = dp(5);
            row.addView(b, lp);
            appearanceButtons[i] = b;
        }
        card.addView(row, topLp(dp(8)));
        return card;
    }

    private View buildCitiesCard() {
        LinearLayout card = card();
        TextView label = text(t("02  ·  选择巡游地点", "02  ·  CHOOSE PLACES"), 12f, COLOR_TEAL, true);
        label.setLetterSpacing(0.06f);
        card.addView(label, new LinearLayout.LayoutParams(MATCH, WRAP));
        card.addView(text(t("搜索世界，或按大洲、国家挑选", "Search the world, or pick a continent or country"), 20f, COLOR_INK, true), topLp(dp(5)));

        searchEdit = new EditText(this);
        searchEdit.setSingleLine(true);
        searchEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        searchEdit.setHint(t("中文 / English：巴黎、Paris、Tokyo、New York…", "Search cities: Paris, Tokyo, New York, London…"));
        searchEdit.setHintTextColor(0xFF88958F);
        searchEdit.setTextColor(COLOR_INK);
        searchEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        searchEdit.setPadding(dp(14), dp(12), dp(14), dp(12));
        searchEdit.setBackground(rounded(COLOR_INPUT, 14f, COLOR_BORDER, 1));
        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                pendingQuery = s == null ? "" : s.toString();
                uiHandler.removeCallbacks(searchPending);
                if (pendingQuery.trim().isEmpty() && !query.isEmpty()) uiHandler.post(searchPending);
                else uiHandler.postDelayed(searchPending, 160L);
            }
        });
        card.addView(searchEdit, topLp(dp(14)));

        HorizontalScrollView regionScroll = new HorizontalScrollView(this);
        regionScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout regionRow = new LinearLayout(this);
        regionRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < regionChips.length; i++) {
            final int chosen = i;
            Button chip = chip("", CHIP_GRAY);
            chip.setOnClickListener(v -> selectRegion(chosen));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, dp(38));
            lp.rightMargin = dp(7);
            regionRow.addView(chip, lp);
            regionChips[i] = chip;
        }
        regionScroll.addView(regionRow);
        card.addView(regionScroll, topLp(dp(12)));

        LinearLayout countryRow = new LinearLayout(this);
        countryRow.setOrientation(LinearLayout.HORIZONTAL);
        countryRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView countryLabel = text(t("国家 / 地区", "Country / region"), 14f, COLOR_INK, true);
        countryRow.addView(countryLabel);
        countrySpinner = new Spinner(this);
        countrySpinner.setBackground(rounded(COLOR_INPUT, 12f, COLOR_BORDER, 1));
        countrySpinner.setPadding(dp(10), 0, dp(4), 0);
        countrySpinner.setMinimumHeight(dp(42));
        countrySpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (updatingSpinner || !uiReady) return;
                String next = position <= 0 || position - 1 >= countryCodesFiltered.size()
                        ? "" : countryCodesFiltered.get(position - 1);
                if (!next.equals(selectedCountry)) {
                    selectedCountry = next;
                    page = 0;
                    rebuildRange();
                }
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        LinearLayout.LayoutParams spinnerLp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        spinnerLp.leftMargin = dp(12);
        countryRow.addView(countrySpinner, spinnerLp);
        card.addView(countryRow, topLp(dp(10)));

        rangeSummary = text("", 13f, COLOR_MUTED, false);
        rangeSummary.setLineSpacing(dp(2), 1.1f);
        card.addView(rangeSummary, topLp(dp(12)));

        LinearLayout bulkRow = new LinearLayout(this);
        bulkRow.setOrientation(LinearLayout.HORIZONTAL);
        selectAllBtn = button(t("全选本范围", "Select range"), STYLE_OUTLINE);
        clearRangeBtn = button(t("取消本范围", "Unselect range"), STYLE_OUTLINE);
        clearAllBtn = button(t("清空已选", "Clear all"), STYLE_OUTLINE);
        selectAllBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        clearRangeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        clearAllBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        selectAllBtn.setOnClickListener(v -> selectAllVisible());
        clearRangeBtn.setOnClickListener(v -> clearVisible());
        clearAllBtn.setOnClickListener(v -> clearEverything());
        bulkRow.addView(selectAllBtn, weightedButtonLp(false));
        bulkRow.addView(clearRangeBtn, weightedButtonLp(false));
        bulkRow.addView(clearAllBtn, weightedButtonLp(true));
        card.addView(bulkRow, topLp(dp(10)));

        View divider = new View(this);
        divider.setBackgroundColor(COLOR_BORDER);
        card.addView(divider, topLpHeight(dp(12), dp(1)));

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < PAGE_SIZE; i++) {
            final int slot = i;
            CheckBox box = new CheckBox(this);
            box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            box.setTextColor(COLOR_INK);
            box.setLineSpacing(dp(2), 1.08f);
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setPadding(0, dp(4), 0, dp(4));
            box.setMinHeight(dp(54));
            box.setButtonTintList(ColorStateList.valueOf(COLOR_TEAL));
            box.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (bindingRows || !(buttonView.getTag() instanceof Integer)) return;
                int id = (Integer) buttonView.getTag();
                if (isChecked) {
                    selected.set(id);
                    pickOrder.add(id);
                } else {
                    selected.clear(id);
                    pickOrder.remove(id);
                }
                invalidateRouteOrder();
                updateSelectionUi();
            });
            listContainer.addView(box, new LinearLayout.LayoutParams(MATCH, WRAP));
            rowBoxes[i] = box;
        }
        card.addView(listContainer, topLp(dp(4)));

        emptyHint = text(t("没有找到匹配的地点。\n可以少输几个字、只输城市名，或换英文名再试。",
                "No matching places.\nTry fewer words, just the city name, or another spelling."), 14f, COLOR_MUTED, false);
        emptyHint.setGravity(Gravity.CENTER);
        emptyHint.setLineSpacing(dp(3), 1.15f);
        emptyHint.setPadding(dp(10), dp(24), dp(10), dp(24));
        emptyHint.setVisibility(View.GONE);
        card.addView(emptyHint, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout pager = new LinearLayout(this);
        pager.setOrientation(LinearLayout.HORIZONTAL);
        pager.setGravity(Gravity.CENTER_VERTICAL);
        prevBtn = button(t("‹ 上一页", "‹ Previous"), STYLE_OUTLINE);
        nextBtn = button(t("下一页 ›", "Next ›"), STYLE_OUTLINE);
        prevBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        nextBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        prevBtn.setOnClickListener(v -> {
            if (page > 0 && !isBusy()) {
                page--;
                refreshPage();
            }
        });
        nextBtn.setOnClickListener(v -> {
            int last = Math.max(0, (visible.length - 1) / PAGE_SIZE);
            if (page < last && !isBusy()) {
                page++;
                refreshPage();
            }
        });
        pageInfo = text(t("第 1 / 1 页", "Page 1 / 1"), 13f, COLOR_MUTED, true);
        pageInfo.setGravity(Gravity.CENTER);
        pager.addView(prevBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));
        pager.addView(pageInfo, new LinearLayout.LayoutParams(0, dp(42), 1.15f));
        pager.addView(nextBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));
        card.addView(pager, topLp(dp(6)));

        listFootnote = text("", 12f, COLOR_MUTED, false);
        listFootnote.setLineSpacing(dp(2), 1.12f);
        card.addView(listFootnote, topLp(dp(8)));
        return card;
    }

    private String installedVersionName() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.versionName == null ? "?" : info.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    private void setUpdateStatus(String message, boolean error) {
        if (updateStatus == null) return;
        updateStatus.setText(message);
        updateStatus.setTextColor(error ? COLOR_ERROR : COLOR_MUTED);
    }

    private void setUpdateButtonState(int state) {
        if (updateBtn == null) return;
        updateBtn.setEnabled(state == UPDATE_IDLE);
        if (state == UPDATE_CHECKING) {
            updateBtn.setText(t("正在检查…", "Checking…"));
        } else if (state == UPDATE_DOWNLOADING) {
            updateBtn.setText(t("正在下载…", "Downloading…"));
        } else if (state == UPDATE_VERIFYING) {
            updateBtn.setText(t("正在校验…", "Verifying…"));
        } else {
            updateBtn.setText(t("检查更新", "Check for updates"));
        }
    }

    private void showUpdateDialog(final UpdateInfo info) {
        if (isFinishing() || isDestroyed()) return;
        String notes = info.notes.isEmpty() ? t("问题修复与体验改进。", "Bug fixes and improvements.") : info.notes;
        String size = String.format(Locale.US, "%.2f MB", info.size / 1048576.0);
        String message = t(
                "已安装：v" + installedVersionName() + "  →  最新版：v" + info.versionName + "\n\n"
                        + notes + "\n\n安装包大小：" + size
                        + "\n下载后会校验 SHA-256，并确认 APK 签名与当前安装包一致，再打开系统安装界面。",
                "Installed: v" + installedVersionName() + "  →  Latest: v" + info.versionName + "\n\n"
                        + notes + "\n\nDownload size: " + size
                        + "\nAfter download, the app verifies SHA-256 and confirms the APK is signed by the same developer, then opens the system installer.");
        new AlertDialog.Builder(this)
                .setTitle(t("发现新版本 v" + info.versionName, "Update v" + info.versionName + " available"))
                .setMessage(message)
                .setPositiveButton(t("下载并安装", "Download & install"), (dialog, which) -> beginUpdateDownload(info))
                .setNegativeButton(t("稍后", "Later"), null)
                .show();
    }

    private void beginUpdateDownload(UpdateInfo info) {
        if (updateManager == null || updateManager.isBusy()) return;
        if (!getPackageManager().canRequestPackageInstalls()) {
            pendingUpdateInfo = info;
            setUpdateStatus(t("请先允许本应用安装未知来源的应用，授权后返回会自动继续下载。",
                    "Allow this app to install unknown apps first; downloading will continue when you return."), false);
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException e) {
                setUpdateStatus(t("无法打开安装授权页面，请在系统设置中允许本应用安装未知应用。",
                        "Could not open the install-permission page. Please allow this app to install unknown apps in system settings."), true);
            }
            return;
        }
        updateManager.downloadAndInstall(info);
    }

    private View buildUpdateCard() {
        LinearLayout card = card();
        TextView label = text(t("软件更新", "SOFTWARE UPDATE"), 12f, COLOR_TEAL, true);
        label.setLetterSpacing(0.08f);
        card.addView(label, new LinearLayout.LayoutParams(MATCH, WRAP));
        card.addView(text(t("保持最新版本", "Stay up to date"), 20f, COLOR_INK, true), topLp(dp(5)));
        card.addView(text(t("当前版本 v" + installedVersionName(), "Installed version v" + installedVersionName()), 14f, COLOR_MUTED, false), topLp(dp(6)));
        updateStatus = text(t("启动时自动检查一次（超时会自动结束，不影响离线使用）；仅在检查更新和下载经你确认的安装包时联网。",
                "One automatic check at startup; it stops on timeout and never affects offline use. Network access is used only to check for updates and download an update you approve."), 13f, COLOR_MUTED, false);
        updateStatus.setLineSpacing(dp(2), 1.15f);
        card.addView(updateStatus, topLp(dp(6)));
        updateBtn = button(t("检查更新", "Check for updates"), STYLE_OUTLINE);
        updateBtn.setOnClickListener(v -> {
            if (updateManager != null && !updateManager.isBusy()) updateManager.checkForUpdates();
        });
        card.addView(updateBtn, topLpHeight(dp(12), dp(46)));
        return card;
    }

    private View buildDwellCard() {
        LinearLayout card = card();
        TextView label = text(t("01  ·  停留时间", "01  ·  TIME AT EACH STOP"), 12f, COLOR_TEAL, true);
        label.setLetterSpacing(0.06f);
        card.addView(label, new LinearLayout.LayoutParams(MATCH, WRAP));
        dwellValue = text(dwellSummary(dwellSec), 22f, COLOR_INK, true);
        card.addView(dwellValue, topLp(dp(6)));

        LinearLayout adjustRow = new LinearLayout(this);
        adjustRow.setOrientation(LinearLayout.HORIZONTAL);
        adjustRow.setGravity(Gravity.CENTER_VERTICAL);

        Button minusButton = button(t("− 10 秒", "− 10 sec"), STYLE_OUTLINE);
        Button plusButton = button(t("+ 10 秒", "+ 10 sec"), STYLE_OUTLINE);
        minusButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        plusButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        minusButton.setOnClickListener(v -> stepDwell(-10));
        plusButton.setOnClickListener(v -> stepDwell(10));

        dwellInput = new EditText(this);
        dwellInput.setText(Integer.toString(dwellSec));
        dwellInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f);
        dwellInput.setTextColor(stateText(COLOR_INK, COLOR_SUBTLE));
        dwellInput.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        dwellInput.setGravity(Gravity.CENTER);
        dwellInput.setIncludeFontPadding(false);
        dwellInput.setSingleLine(true);
        dwellInput.setPadding(0, 0, 0, 0);
        dwellInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        dwellInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        dwellInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        dwellInput.setSelectAllOnFocus(true);
        dwellInput.setContentDescription(t("每站停留秒数，可输入 3 到 3600", "Seconds at each stop, from 3 to 3600"));
        dwellInput.setBackground(rounded(COLOR_INPUT, 14f, COLOR_BORDER, 1));
        dwellInput.setOnFocusChangeListener((v, hasFocus) -> {
            dwellInput.setBackground(rounded(COLOR_INPUT, 14f, hasFocus ? COLOR_TEAL : COLOR_BORDER, hasFocus ? 2 : 1));
            if (!hasFocus) normalizeDwellInput();
        });
        dwellInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                hideKeyboard();
                normalizeDwellInput();
                return true;
            }
            return false;
        });
        dwellInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (syncingDwellInput || isBusy()) return;
                String raw = s.toString().trim();
                if (raw.isEmpty()) return;
                int value;
                try {
                    value = Integer.parseInt(raw);
                } catch (NumberFormatException e) {
                    return;
                }
                // 输入过程中只接受有效值；过小或过大的数字在失焦、点“完成”或开始时自动校准。
                if (value < 3 || value > 3600) return;
                dwellSec = value;
                if (dwellValue != null) dwellValue.setText(dwellSummary(value));
                prefs.edit().putInt(KEY_DWELL, value).apply();
                updateDwellPresetUi();
                updateSelectionUi();
            }
        });

        adjustRow.addView(minusButton, new LinearLayout.LayoutParams(0, dp(48), 1f));
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(dp(88), dp(48));
        inputLp.leftMargin = dp(8);
        inputLp.rightMargin = dp(4);
        adjustRow.addView(dwellInput, inputLp);
        TextView unit = text(t("秒", "sec"), 15f, COLOR_MUTED, true);
        unit.setGravity(Gravity.CENTER);
        adjustRow.addView(unit, new LinearLayout.LayoutParams(dp(AppLocale.isChinese() ? 24 : 38), dp(48)));
        LinearLayout.LayoutParams plusLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        plusLp.leftMargin = dp(8);
        adjustRow.addView(plusButton, plusLp);
        card.addView(adjustRow, topLp(dp(10)));

        for (int row = 0; row < 3; row++) {
            LinearLayout presetRow = new LinearLayout(this);
            presetRow.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 3; col++) {
                final int i = row * 3 + col;
                Button b = button(dwellPresetLabel(DWELL_PRESETS[i]), STYLE_OUTLINE);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                b.setOnClickListener(v -> {
                    hideKeyboard();
                    setDwell(DWELL_PRESETS[i]);
                });
                presetRow.addView(b, weightedButtonLp(col == 2));
                dwellPresetButtons[i] = b;
            }
            card.addView(presetRow, topLp(dp(row == 0 ? 8 : 6)));
        }
        updateDwellPresetUi();

        smartRouteCheck = new CheckBox(this);
        smartRouteCheck.setText(t("顺路优先：从当前位置就近出发（最多 256 站）", "Smart route: nearest next stop from your current location (up to 256)"));
        smartRouteCheck.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        smartRouteCheck.setTextColor(COLOR_INK);
        smartRouteCheck.setButtonTintList(ColorStateList.valueOf(COLOR_TEAL));
        smartRouteCheck.setChecked(smartRoute);
        smartRouteCheck.setPadding(0, dp(4), 0, dp(4));
        smartRouteCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBusy()) return;
            smartRoute = isChecked;
            prefs.edit().putBoolean(KEY_SMART_ROUTE, isChecked).apply();
            invalidateRouteOrder();
            updateSelectionUi();
        });
        card.addView(smartRouteCheck, topLp(dp(10)));

        TextView hint = text(t("直接输入 3–3600 秒，或点 − / + 每次调 10 秒；也可以点快捷时长一键选择。默认按最近邻串成顺路路线；取消勾选则按勾选先后出发。原有 64 个精选城市沿用早期中心点，其余地点使用全球坐标。每一站多留一会儿，通常比匆匆切过更容易被地图识别。",
                "Enter 3–3600 seconds, or use − / + to change it by 10 seconds; the quick presets set a longer stop in one tap. By default places are linked nearest-first from your last known position; clear the checkbox to follow pick order. The original 64 curated Chinese cities keep their earlier centre points; other places use global coordinates. Staying longer usually gives a map more time to register a stop than passing through in a hurry."), 12f, COLOR_MUTED, false);
        hint.setLineSpacing(dp(2), 1.12f);
        card.addView(hint, topLp(dp(10)));

        rootCheck = new CheckBox(this);
        rootCheck.setText(t("系统级写入（Root，可选）", "System-level mock (Root, optional)"));
        rootCheck.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        rootCheck.setTextColor(COLOR_INK);
        rootCheck.setButtonTintList(ColorStateList.valueOf(COLOR_TEAL));
        rootCheck.setChecked(useRootMode);
        rootCheck.setPadding(0, dp(4), 0, dp(4));
        rootCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBusy()) return;
            useRootMode = isChecked;
            prefs.edit().putBoolean(KEY_ROOT, isChecked).apply();
            updatePermissionUi();
            refreshStatus();
        });
        card.addView(rootCheck, topLp(dp(8)));
        TextView rootHint = text(t("不勾选：走开发者选项里的「虚拟定位应用」。勾选：启动时通过 su 请求系统级测试定位，仅适用于已 Root 且系统支持 cmd location 的手机；授权失败会自动报错并清理。",
                "Unchecked: uses the mock location app selected in Developer options. Checked: asks su for a system-level test location when starting. Only for rooted devices that support cmd location. If access is refused, the tour reports an error and cleans up."), 12f, COLOR_MUTED, false);
        rootHint.setLineSpacing(dp(2), 1.12f);
        card.addView(rootHint, topLp(dp(2)));

        return card;
    }

    /** The review card follows the picks; timing stays above the list and is always easy to reach. */
    private View buildPlanCard() {
        LinearLayout card = card();
        TextView label = text(t("03  ·  行程预览", "03  ·  TOUR SUMMARY"), 12f, COLOR_TEAL, true);
        label.setLetterSpacing(0.06f);
        card.addView(label, new LinearLayout.LayoutParams(MATCH, WRAP));

        selectionSummary = text(t("已选 0 个地点", "0 places selected"), 20f, COLOR_INK, true);
        card.addView(selectionSummary, topLp(dp(7)));
        planText = text("", 14f, COLOR_TEAL_DARK, true);
        planText.setLineSpacing(dp(2), 1.15f);
        card.addView(planText, topLp(dp(7)));

        planNameEdit = new EditText(this);
        planNameEdit.setSingleLine(true);
        planNameEdit.setHint(t("给路线起个名字（可选）", "Name this route (optional)"));
        planNameEdit.setHintTextColor(COLOR_MUTED);
        planNameEdit.setTextColor(COLOR_INK);
        planNameEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        planNameEdit.setPadding(dp(12), dp(9), dp(12), dp(9));
        planNameEdit.setBackground(rounded(COLOR_INPUT, 12f, COLOR_BORDER, 1));
        card.addView(planNameEdit, topLp(dp(12)));
        savedPlanSpin = text("", 12f, COLOR_MUTED, false);
        card.addView(savedPlanSpin, topLp(dp(6)));

        LinearLayout saveRow = new LinearLayout(this);
        saveRow.setOrientation(LinearLayout.HORIZONTAL);
        Button savePlan = button(t("保存方案", "Save route"), STYLE_OUTLINE);
        Button loadPlan = button(t("载入方案", "Load route"), STYLE_OUTLINE);
        Button deletePlan = button(t("删除当前", "Delete current"), STYLE_OUTLINE);
        savePlan.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        loadPlan.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        deletePlan.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        savePlan.setOnClickListener(v -> saveCurrentPlan());
        loadPlan.setOnClickListener(v -> showLoadPlanDialog());
        deletePlan.setOnClickListener(v -> deleteCurrentPlan());
        LinearLayout.LayoutParams s1 = weightedButtonLp(false); s1.height = dp(42);
        LinearLayout.LayoutParams s2 = weightedButtonLp(false); s2.height = dp(42);
        LinearLayout.LayoutParams s3 = weightedButtonLp(true); s3.height = dp(42);
        saveRow.addView(savePlan, s1);
        saveRow.addView(loadPlan, s2);
        saveRow.addView(deletePlan, s3);
        card.addView(saveRow, topLp(dp(8)));

        LinearLayout tuneRow = new LinearLayout(this);
        tuneRow.setOrientation(LinearLayout.HORIZONTAL);
        Button reverse = button(t("倒序", "Reverse"), STYLE_OUTLINE);
        Button reorder = button(t("调序", "Reorder"), STYLE_OUTLINE);
        Button perStop = button(t("每站停留", "Stop durations"), STYLE_OUTLINE);
        reverse.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        reorder.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        perStop.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        reverse.setOnClickListener(v -> reverseRoute());
        reorder.setOnClickListener(v -> showReorderDialog());
        perStop.setOnClickListener(v -> showPerStopDialog());
        LinearLayout.LayoutParams t1 = weightedButtonLp(false); t1.height = dp(42);
        LinearLayout.LayoutParams t2 = weightedButtonLp(false); t2.height = dp(42);
        LinearLayout.LayoutParams t3 = weightedButtonLp(true); t3.height = dp(42);
        tuneRow.addView(reverse, t1);
        tuneRow.addView(reorder, t2);
        tuneRow.addView(perStop, t3);
        card.addView(tuneRow, topLp(dp(8)));
        return card;
    }

    private LinearLayout.LayoutParams weightedButtonLp(boolean last) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        if (!last) lp.rightMargin = dp(6);
        return lp;
    }

    // ---------------------------------------------------------------------
    // 筛选、分页与选择
    // ---------------------------------------------------------------------

    private static String dwellSummary(int seconds) {
        return AppLocale.isChinese() ? "每站停留 " + seconds + " 秒" : "Stay " + seconds + " sec at each stop";
    }

    private static String dwellPresetLabel(int seconds) {
        if (AppLocale.isChinese()) {
            if (seconds < 60) return seconds + " 秒";
            if (seconds < 3600) return (seconds / 60) + " 分钟";
            return (seconds / 3600) + " 小时";
        }
        if (seconds < 60) return seconds + " sec";
        if (seconds < 3600) return (seconds / 60) + " min";
        return (seconds / 3600) + " hr";
    }

    private void selectRegion(int newRegion) {
        if (isBusy()) return;
        region = newRegion;
        selectedCountry = "";
        page = 0;
        rebuildCountrySpinner();
        rebuildRange();
    }

    private void rebuildCountrySpinner() {
        List<String> codes = CityCatalog.countryCodesInRegion(region);
        countryCodesFiltered = new ArrayList<>(codes);
        ArrayList<String> labels = new ArrayList<>();
        labels.add(t("全部国家 / 地区", "All countries / regions"));
        for (String cc : countryCodesFiltered) labels.add(CityCatalog.countryName(cc) + " (" + cc + ")");
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        updatingSpinner = true;
        countrySpinner.setAdapter(adapter);
        countrySpinner.setSelection(0, false);
        updatingSpinner = false;
    }

    private void rebuildRange() {
        query = pendingQuery == null ? "" : pendingQuery;
        String normalized = CityCatalog.normalizeSearch(query);
        if (!normalized.isEmpty()) {
            visible = CityCatalog.filter(CityCatalog.REGION_ALL, "", query);
        } else {
            visible = CityCatalog.filter(region, selectedCountry, "");
        }
        refreshRegionChips();
        String scope;
        if (!normalized.isEmpty()) {
            String shown = query.trim();
            if (shown.length() > 24) shown = shown.substring(0, 24) + "…";
            scope = t("全球搜索 “", "Worldwide search “") + shown + "”";
        } else {
            scope = AppLocale.regionLabel(region);
            if (!selectedCountry.isEmpty()) scope += " · " + CityCatalog.countryName(selectedCountry);
        }
        rangeSummary.setText(AppLocale.isChinese()
                ? "当前范围：" + scope + "  ·  找到 " + TourMath.formatCount(visible.length) + " 个地点"
                : "Current range: " + scope + "  ·  " + TourMath.formatCount(visible.length) + " places found");
        refreshPage();
        updateSelectionUi();
    }

    private void refreshRegionChips() {
        for (int i = 0; i < regionChips.length; i++) {
            Button b = regionChips[i];
            int count = CityCatalog.countInRegion(i);
            if (count == 0 && i == CityCatalog.REGION_OTHER) {
                b.setVisibility(View.GONE);
                continue;
            }
            b.setText(AppLocale.regionLabel(i) + " " + TourMath.compactCount(count));
            styleChip(b, i == region);
        }
    }

    private void refreshPage() {
        int count = visible.length;
        int pages = Math.max(1, (count + PAGE_SIZE - 1) / PAGE_SIZE);
        if (page < 0) page = 0;
        if (page >= pages) page = pages - 1;
        bindingRows = true;
        int start = page * PAGE_SIZE;
        City[] all = CityCatalog.getVisibleCities();
        for (int slot = 0; slot < PAGE_SIZE; slot++) {
            CheckBox box = rowBoxes[slot];
            int pos = start + slot;
            if (pos >= count) {
                box.setVisibility(View.GONE);
                box.setTag(null);
                box.setChecked(false);
                continue;
            }
            int id = visible[pos];
            City c = all[id];
            box.setVisibility(View.VISIBLE);
            box.setTag(id);
            box.setChecked(selected.get(id));
            String title = c.name();
            String detail = c.countryName() + "  ·  " + AppLocale.regionLabel(c.region);
            if (c.population > 0) detail += (AppLocale.isChinese() ? "  ·  人口 " : "  ·  Population ") + TourMath.formatCount(c.population);
            box.setText(title + "\n" + detail);
            box.setEnabled(!isBusy());
        }
        bindingRows = false;
        emptyHint.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        pageInfo.setText(AppLocale.isChinese()
                ? "第 " + TourMath.formatCount(page + 1) + " / " + TourMath.formatCount(pages) + " 页"
                : "Page " + TourMath.formatCount(page + 1) + " / " + TourMath.formatCount(pages));
        prevBtn.setEnabled(!isBusy() && page > 0);
        nextBtn.setEnabled(!isBusy() && page < pages - 1);
        listFootnote.setText(AppLocale.isChinese()
                ? "离线收录 " + TourMath.formatCount(all.length) + " 个有中文译名的城市、县镇与聚居点（完整库 " + TourMath.formatCount(CityCatalog.getCities().length)
                + " 条；其它系统语言显示完整英文/拉丁目录）。按人口规模优先排序；不等同于各国官方行政区划全量名录。中文译名整理自 GeoNames alternateNames。来源：GeoNames（CC BY 4.0）。"
                : "Offline library: " + TourMath.formatCount(all.length)
                + " cities, towns and populated places, ranked by population. Not an official list of administrative divisions. Source: GeoNames (CC BY 4.0).");
    }

    private void selectAllVisible() {
        if (isBusy()) return;
        for (int id : visible) selected.set(id);
        for (int id : visible) pickOrder.add(id);
        invalidateRouteOrder();
        refreshPage();
        updateSelectionUi();
    }

    private void clearVisible() {
        if (isBusy()) return;
        for (int id : visible) selected.clear(id);
        for (int id : visible) pickOrder.remove(id);
        invalidateRouteOrder();
        refreshPage();
        updateSelectionUi();
    }

    private void clearEverything() {
        if (isBusy()) return;
        selected.clear();
        pickOrder.clear();
        invalidateRouteOrder();
        refreshPage();
        updateSelectionUi();
    }

    private void updateSelectionUi() {
        if (selectionSummary == null) return;
        int count = selected.cardinality();
        selectionSummary.setText(AppLocale.isChinese() ? "已选 " + TourMath.formatCount(count) + " 个地点"
                : TourMath.formatCount(count) + (count == 1 ? " place selected" : " places selected"));
        if (count > 0) {
            long totalSec = routeDwellTotalSec();
            planText.setText(AppLocale.isChinese()
                    ? "默认每站 " + dwellSec + " 秒  ·  停留合计 " + TourMath.formatDurationSeconds(totalSec) + "\n出发顺序：" + routePreview()
                    : dwellSummary(dwellSec) + "  ·  Total dwell " + TourMath.formatDurationSeconds(totalSec) + "\nDeparture order: " + routePreview());
        } else {
            planText.setText(t("尚未选择地点。可搜索后逐个勾选，或选好范围后点“全选本范围”。",
                    "No places yet. Search and tick them one by one, or choose a range and tap “Select range”."));
        }
        boolean enabled = !isBusy();
        if (selectAllBtn != null) selectAllBtn.setEnabled(enabled && visible.length > 0);
        if (clearRangeBtn != null) clearRangeBtn.setEnabled(enabled && visible.length > 0 && count > 0);
        if (clearAllBtn != null) clearAllBtn.setEnabled(enabled && count > 0);
        if (savedPlanSpin != null) {
            savedPlanSpin.setText((currentPlanName.isEmpty() ? t("当前：未命名草稿", "Current: unnamed draft") : t("当前方案：", "Current route: ") + currentPlanName)
                    + t("  ·  已保存 " + savedPlans.size() + " 个方案", "  ·  " + savedPlans.size() + " saved"));
        }
        refreshStartButton();
    }

    private long routeDwellTotalSec() {
        if (routeTotalSecCache >= 0L) return routeTotalSecCache;
        long sum = 0L;
        City[] all = CityCatalog.getVisibleCities();
        for (Integer id : departureOrder()) {
            if (id >= 0 && id < all.length) sum += effectiveDwellSec(id);
        }
        routeTotalSecCache = sum;
        return sum;
    }

    private int effectiveDwellSec(int id) {
        City[] all = CityCatalog.getVisibleCities();
        if (id < 0 || id >= all.length) return dwellSec;
        Integer override = stopDwells.get(TourPlanCodec.stableKey(all[id].latinName, all[id].lat, all[id].lng));
        return override == null ? dwellSec : override;
    }

    private void saveCurrentPlan() {
        if (isBusy()) return;
        List<Integer> order = departureOrder();
        if (order.isEmpty()) {
            Toast.makeText(this, t("还没有可保存的地点。", "There are no stops to save yet."), Toast.LENGTH_SHORT).show();
            return;
        }
        if (order.size() > TourPlanCodec.MAX_STOPS_PER_PLAN) {
            Toast.makeText(this, t("单个方案最多保存 " + TourPlanCodec.MAX_STOPS_PER_PLAN + " 个地点，请减少后再保存。",
                    "A saved route can contain up to " + TourPlanCodec.MAX_STOPS_PER_PLAN + " stops. Remove some first."), Toast.LENGTH_LONG).show();
            return;
        }
        String name = planNameEdit == null ? "" : planNameEdit.getText().toString().trim();
        if (name.isEmpty()) name = t("方案 ", "Route ") + (savedPlans.size() + 1);
        if (name.length() > 80) name = name.substring(0, 80);
        City[] all = CityCatalog.getVisibleCities();
        List<TourPlanCodec.Stop> stops = new ArrayList<>();
        for (Integer id : order) {
            if (id == null || id < 0 || id >= all.length) continue;
            City c = all[id];
            stops.add(new TourPlanCodec.Stop(TourPlanCodec.stableKey(c.latinName, c.lat, c.lng),
                    c.name(), c.lat, c.lng, (long) effectiveDwellSec(id) * 1000L));
        }
        int existing = -1;
        for (int i = 0; i < savedPlans.size(); i++) if (savedPlans.get(i).name.equals(name)) existing = i;
        if (existing < 0 && savedPlans.size() >= TourPlanCodec.MAX_PLANS) {
            Toast.makeText(this, t("最多保存 30 个方案，请先删除不用的方案。", "Up to 30 routes can be saved. Delete one first."), Toast.LENGTH_LONG).show();
            return;
        }
        TourPlanCodec.Plan plan = new TourPlanCodec.Plan(name, stops);
        if (existing >= 0) savedPlans.set(existing, plan); else savedPlans.add(plan);
        currentPlanName = name;
        if (planNameEdit != null) planNameEdit.setText(name);
        persistPlans();
        updateSelectionUi();
        hideKeyboard();
        Toast.makeText(this, t("已保存方案“" + name + "”。", "Saved route “" + name + "”."), Toast.LENGTH_SHORT).show();
    }

    private void showLoadPlanDialog() {
        if (isBusy()) return;
        if (savedPlans.isEmpty()) {
            Toast.makeText(this, t("还没有保存的方案。", "No saved routes yet."), Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[savedPlans.size()];
        for (int i = 0; i < labels.length; i++) {
            TourPlanCodec.Plan p = savedPlans.get(i);
            labels[i] = p.name + "  ·  " + p.stops.size() + t(" 站", " stops");
        }
        new AlertDialog.Builder(this).setTitle(t("载入哪个方案？", "Load which route?"))
                .setItems(labels, (dialog, which) -> loadPlan(savedPlans.get(which)))
                .setNegativeButton(t("取消", "Cancel"), null).show();
    }

    private void loadPlan(TourPlanCodec.Plan plan) {
        if (plan == null || isBusy()) return;
        City[] all = CityCatalog.getVisibleCities();
        BitSet nextSelected = new BitSet();
        LinkedHashSet<Integer> nextOrder = new LinkedHashSet<>();
        Map<String, Integer> nextOverrides = new HashMap<>();
        int missing = 0;
        for (TourPlanCodec.Stop stop : plan.stops) {
            int id = CityCatalog.findIndex(stop.key);
            if (id < 0 || id >= all.length || nextSelected.get(id)) {
                if (id < 0 || id >= all.length) missing++;
                continue;
            }
            nextSelected.set(id);
            nextOrder.add(id);
            long ms = stop.dwellMs > 0 ? stop.dwellMs : (long) dwellSec * 1000L;
            int seconds = (int) Math.max(3L, Math.min(3600L, ms / 1000L));
            if (seconds != dwellSec) nextOverrides.put(stop.key, seconds);
        }
        if (nextOrder.isEmpty()) {
            Toast.makeText(this, t("这个方案中的地点在当前城市目录里已不存在。", "None of these stops exist in the current city catalogue."), Toast.LENGTH_LONG).show();
            return;
        }
        selected.clear(); selected.or(nextSelected);
        pickOrder.clear(); pickOrder.addAll(nextOrder);
        stopDwells.clear(); stopDwells.putAll(nextOverrides);
        persistOverrides();
        // A saved route keeps its own order; nearest-neighbour can be turned back on afterwards.
        smartRoute = false;
        if (smartRouteCheck != null) smartRouteCheck.setChecked(false);
        prefs.edit().putBoolean(KEY_SMART_ROUTE, false).apply();
        currentPlanName = plan.name;
        if (planNameEdit != null) planNameEdit.setText(plan.name);
        invalidateRouteOrder();
        refreshPage();
        updateSelectionUi();
        Toast.makeText(this, missing == 0 ? t("已载入方案“" + plan.name + "”。", "Loaded route “" + plan.name + "”.")
                : t("已载入；有 " + missing + " 站在当前语言的城市目录中不可用。", "Loaded; " + missing + " stops are unavailable in the current language catalogue."), Toast.LENGTH_LONG).show();
    }

    private void deleteCurrentPlan() {
        if (isBusy()) return;
        if (currentPlanName.isEmpty()) {
            Toast.makeText(this, t("当前是未保存草稿。", "The current route is an unsaved draft."), Toast.LENGTH_SHORT).show();
            return;
        }
        final String target = currentPlanName;
        new AlertDialog.Builder(this).setTitle(t("删除保存的方案？", "Delete saved route?"))
                .setMessage(t("“" + target + "”会被移除，当前已选地点仍保留。", "“" + target + "” will be removed. Your current selection stays."))
                .setPositiveButton(t("删除", "Delete"), (d, w) -> {
                    for (int i = savedPlans.size() - 1; i >= 0; i--) if (savedPlans.get(i).name.equals(target)) savedPlans.remove(i);
                    currentPlanName = "";
                    if (planNameEdit != null) planNameEdit.setText("");
                    persistPlans();
                    updateSelectionUi();
                }).setNegativeButton(t("取消", "Cancel"), null).show();
    }

    private void reverseRoute() {
        if (isBusy()) return;
        List<Integer> order = new ArrayList<>(departureOrder());
        if (order.size() < 2) return;
        java.util.Collections.reverse(order);
        replaceManualOrder(order);
    }

    private void replaceManualOrder(List<Integer> order) {
        smartRoute = false;
        if (smartRouteCheck != null) smartRouteCheck.setChecked(false);
        prefs.edit().putBoolean(KEY_SMART_ROUTE, false).apply();
        pickOrder.clear();
        pickOrder.addAll(order);
        invalidateRouteOrder();
        refreshPage();
        updateSelectionUi();
    }

    private void showReorderDialog() {
        if (isBusy()) return;
        final List<Integer> order = new ArrayList<>(departureOrder());
        if (order.isEmpty()) return;
        City[] all = CityCatalog.getVisibleCities();
        String[] labels = new String[order.size()];
        for (int i = 0; i < order.size(); i++) labels[i] = (i + 1) + ". " + all[order.get(i)].name();
        new AlertDialog.Builder(this).setTitle(t("点选要调整的站点", "Choose a stop to move"))
                .setItems(labels, (dialog, which) -> showStopMoveDialog(order, which))
                .setNegativeButton(t("完成", "Done"), null).show();
    }

    private void showStopMoveDialog(final List<Integer> order, final int position) {
        City[] all = CityCatalog.getVisibleCities();
        final int id = order.get(position);
        String[] actions = {t("上移一位", "Move up"), t("下移一位", "Move down"), t("移到最前", "Move to start"), t("移到末尾", "Move to end"), t("从路线移除", "Remove from route")};
        new AlertDialog.Builder(this).setTitle(all[id].name())
                .setItems(actions, (dialog, which) -> {
                    if (isBusy()) return;
                    ArrayList<Integer> changed = new ArrayList<>(order);
                    changed.remove(position);
                    if (which == 0) changed.add(Math.max(0, position - 1), id);
                    else if (which == 1) changed.add(Math.min(changed.size(), position + 1), id);
                    else if (which == 2) changed.add(0, id);
                    else if (which == 3) changed.add(id);
                    else {
                        selected.clear(id);
                        pickOrder.remove(id);
                        replaceManualOrder(changed);
                        return;
                    }
                    replaceManualOrder(changed);
                    showReorderDialog();
                }).setNegativeButton(t("返回", "Back"), (d, w) -> showReorderDialog()).show();
    }

    private void showPerStopDialog() {
        if (isBusy()) return;
        final List<Integer> order = new ArrayList<>(departureOrder());
        if (order.isEmpty()) return;
        City[] all = CityCatalog.getVisibleCities();
        String[] labels = new String[order.size()];
        for (int i = 0; i < order.size(); i++) {
            int id = order.get(i);
            labels[i] = (i + 1) + ". " + all[id].name() + "  ·  " + effectiveDwellSec(id) + t(" 秒", " sec");
        }
        new AlertDialog.Builder(this).setTitle(t("每站单独设置停留时间", "Dwell time for each stop"))
                .setItems(labels, (dialog, which) -> showStopDwellEditor(order.get(which)))
                .setNegativeButton(t("关闭", "Close"), null).show();
    }

    private void showStopDwellEditor(final int id) {
        final City c = CityCatalog.getVisibleCities()[id];
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        input.setText(Integer.toString(effectiveDwellSec(id)));
        input.setSelectAllOnFocus(true);
        input.setPadding(dp(20), dp(10), dp(20), dp(10));
        new AlertDialog.Builder(this).setTitle(c.name() + t(" · 停留秒数", " · seconds"))
                .setMessage(t("可输入 3–3600 秒。这里只改这一站；默认值用上方“每站停留”调整。", "Enter 3–3600 seconds. This only changes this stop; the default is set above."))
                .setView(input)
                .setPositiveButton(t("保存", "Save"), (d, w) -> {
                    int seconds;
                    try { seconds = Integer.parseInt(input.getText().toString().trim()); }
                    catch (NumberFormatException e) { seconds = dwellSec; }
                    seconds = Math.max(3, Math.min(3600, seconds));
                    String key = TourPlanCodec.stableKey(c.latinName, c.lat, c.lng);
                    if (seconds == dwellSec) stopDwells.remove(key); else stopDwells.put(key, seconds);
                    persistOverrides();
                    routeTotalSecCache = -1L;
                    updateSelectionUi();
                    showPerStopDialog();
                })
                .setNeutralButton(t("恢复默认", "Use default"), (d, w) -> {
                    stopDwells.remove(TourPlanCodec.stableKey(c.latinName, c.lat, c.lng));
                    persistOverrides();
                    routeTotalSecCache = -1L;
                    updateSelectionUi();
                    showPerStopDialog();
                })
                .setNegativeButton(t("取消", "Cancel"), null).show();
    }

    private String routePreview() {
        City[] all = CityCatalog.getVisibleCities();
        StringBuilder out = new StringBuilder();
        List<Integer> route = departureOrder();
        int shown = 0;
        for (Integer id : route) {
            if (shown == 4) break;
            if (shown > 0) out.append(" → ");
            out.append(all[id].name());
            shown++;
        }
        if (route.size() > shown) out.append(" → …");
        return out.toString();
    }

    private void invalidateRouteOrder() {
        routeOrderCache = null;
        routeTotalSecCache = -1L;
    }

    /**
     * 是否顺路优先只决定访问次序，不改变选中的地点。大量地点或关闭开关时保持勾选顺序。
     * 起点取 24 小时内最近的真实定位；没有可用定位时从第一个勾选地点出发。
     */
    private List<Integer> departureOrder() {
        if (routeOrderCache != null) return routeOrderCache;
        City[] all = CityCatalog.getVisibleCities();
        if (!smartRoute || pickOrder.size() <= 1 || pickOrder.size() > RouteOptimizer.MAX_SMART_STOPS) {
            routeOrderCache = new ArrayList<>(pickOrder);
            return routeOrderCache;
        }
        City first = all[pickOrder.iterator().next()];
        double startLat = first.lat;
        double startLng = first.lng;
        Location last = newestKnownLocation();
        if (last != null) {
            startLat = last.getLatitude();
            startLng = last.getLongitude();
        }
        routeOrderCache = RouteOptimizer.orderByNearest(pickOrder, all, startLat, startLng);
        return routeOrderCache;
    }

    private Location newestKnownLocation() {
        if (!hasFineLocation() && !hasCoarseLocation()) return null;
        try {
            LocationManager manager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (manager == null) return null;
            Location best = null;
            for (String provider : manager.getAllProviders()) {
                Location candidate;
                try {
                    candidate = manager.getLastKnownLocation(provider);
                } catch (SecurityException | IllegalArgumentException unavailable) {
                    continue;
                }
                if (candidate == null || candidate.isFromMockProvider()) continue;
                if (best == null || candidate.getTime() > best.getTime()) best = candidate;
            }
            if (best != null && best.getTime() > 0
                    && System.currentTimeMillis() - best.getTime() <= 24L * 60L * 60L * 1000L) {
                return best;
            }
        } catch (RuntimeException ignored) {
            // 某些 ROM 的位置服务在启动早期或权限受限时会抛异常，此时直接从第一站出发。
        }
        return null;
    }

    private void setDwell(int seconds) {
        if (isBusy()) return;
        int value = TourMath.clampDwellSeconds(seconds);
        dwellSec = value;
        if (dwellInput != null) {
            syncingDwellInput = true;
            try {
                String next = Integer.toString(value);
                if (!next.contentEquals(dwellInput.getText())) dwellInput.setText(next);
                dwellInput.setSelection(dwellInput.getText().length());
            } finally {
                syncingDwellInput = false;
            }
        }
        if (dwellValue != null) dwellValue.setText(dwellSummary(value));
        prefs.edit().putInt(KEY_DWELL, value).apply();
        updateDwellPresetUi();
        updateSelectionUi();
    }

    /** 把输入框里的数字收敛到 3–3600；空内容或非法内容恢复为上一次有效值。 */
    private void normalizeDwellInput() {
        if (isBusy() || dwellInput == null) return;
        String raw = dwellInput.getText().toString().trim();
        int candidate = dwellSec;
        if (!raw.isEmpty()) {
            try {
                candidate = Integer.parseInt(raw);
            } catch (NumberFormatException ignored) {
            }
        }
        setDwell(candidate);
    }

    private void stepDwell(int deltaSeconds) {
        if (isBusy()) return;
        normalizeDwellInput();
        setDwell(dwellSec + deltaSeconds);
    }

    private void updateDwellPresetUi() {
        for (int i = 0; i < dwellPresetButtons.length; i++) {
            Button button = dwellPresetButtons[i];
            if (button != null) styleChip(button, DWELL_PRESETS[i] == dwellSec);
        }
    }

    // ---------------------------------------------------------------------
    // 权限检查
    // ---------------------------------------------------------------------

    private boolean hasFineLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasCoarseLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isMockLocationAllowed() {
        try {
            AppOpsManager ops = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
            if (ops == null) return false;
            int mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION,
                    android.os.Process.myUid(), getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void requestMissingRuntimePermissions() {
        if (Build.VERSION.SDK_INT < 23) return;
        List<String> wanted = new ArrayList<>();
        if (!hasFineLocation() || !hasCoarseLocation()) {
            wanted.add(Manifest.permission.ACCESS_FINE_LOCATION);
            wanted.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            wanted.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!wanted.isEmpty()) requestPermissions(wanted.toArray(new String[0]), REQUEST_PERMISSIONS);
    }

    private void onPermissionTextClick() {
        if (!hasFineLocation() && askedRuntimePermissions) {
            try {
                Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()));
                details.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(details);
                Toast.makeText(this, t("请在「权限 → 位置信息」中选择「使用应用时允许」并开启精确位置。",
                        "In App permissions → Location, allow access while using the app and enable precise location."), Toast.LENGTH_LONG).show();
                return;
            } catch (RuntimeException ignored) {
            }
        }
        requestMissingRuntimePermissions();
    }

    private void updatePermissionUi() {
        if (!uiReady || permissionText == null) return;
        boolean fine = hasFineLocation();
        boolean coarse = hasCoarseLocation();
        boolean mock = isMockLocationAllowed();
        String loc = fine ? t("精确位置已授权", "precise location granted")
                : (coarse ? t("仅大致位置（需要精确位置）", "approximate only (precise needed)") : t("未授权", "not granted"));
        String message;
        if (useRootMode) {
            message = t("权限检查  ·  位置：" + loc + "  ·  写入方式：Root 系统级（启动时请求 su）",
                    "Permissions  ·  Location: " + loc + "  ·  Write mode: rooted system service (asks su on start)");
        } else {
            message = t("权限检查  ·  位置：" + loc + "  ·  虚拟定位应用：" + (mock ? "已开启 ✓" : "未开启 ✗"),
                    "Permissions  ·  Location: " + loc + "  ·  Mock location app: " + (mock ? "selected ✓" : "not selected ✗"));
        }
        int color;
        if (fine && (mock || useRootMode)) color = COLOR_TEAL_DARK;
        else if (!fine && !coarse) color = COLOR_ERROR;
        else color = COLOR_WARN;
        permissionText.setText(message);
        permissionText.setTextColor(color);
    }

    // ---------------------------------------------------------------------
    // 状态与动作
    // ---------------------------------------------------------------------

    private boolean isBusy() {
        return TourService.starting || TourService.running;
    }

    private void setConfigEnabled(boolean enabled) {
        if (searchEdit != null) searchEdit.setEnabled(enabled);
        if (countrySpinner != null) countrySpinner.setEnabled(enabled);
        if (dwellInput != null) dwellInput.setEnabled(enabled);
        for (Button b : regionChips) if (b != null) b.setEnabled(enabled);
        for (Button b : dwellPresetButtons) if (b != null) b.setEnabled(enabled);
        for (CheckBox b : rowBoxes) if (b != null) b.setEnabled(enabled);
        if (rootCheck != null) rootCheck.setEnabled(enabled);
        if (smartRouteCheck != null) smartRouteCheck.setEnabled(enabled);
        if (rememberCheck != null) rememberCheck.setEnabled(enabled);
        if (leadButtons != null) for (Button b : leadButtons) if (b != null) b.setEnabled(enabled);
        if (endButtons != null) for (Button b : endButtons) if (b != null) b.setEnabled(enabled);
        if (travelButtons != null) for (Button b : travelButtons) if (b != null) b.setEnabled(enabled);
        if (speedButtons != null) for (Button b : speedButtons) if (b != null) b.setEnabled(enabled && travelMode == TourService.TRAVEL_UNIFORM);
    }

    private void refreshStartButton() {
        if (startBtn == null) return;
        boolean busy = isBusy();
        int count = selected.cardinality();
        startBtn.setEnabled(!busy && count > 0);
        if (busy) startBtn.setText(t(TourService.starting && !TourService.running ? "正在准备巡游…" : "巡游进行中…",
                TourService.starting && !TourService.running ? "Preparing tour…" : "Tour in progress…"));
        else startBtn.setText(count > 0 ? t("开始巡游  ·  " + TourMath.formatCount(count) + " 个地点",
                "Start tour  ·  " + TourMath.formatCount(count) + (count == 1 ? " place" : " places")) : t("先选择地点", "Select places first"));
    }

    private void updateControls() {
        if (startBtn == null) return;
        boolean enabled = !isBusy();
        if (lastConfigEnabled == null || lastConfigEnabled != enabled) {
            lastConfigEnabled = enabled;
            setConfigEnabled(enabled);
        }
        pauseBtn.setEnabled(TourService.running);
        pauseBtn.setText(TourService.paused ? t("继续", "Resume") : t("暂停", "Pause"));
        stopBtn.setEnabled(isBusy());
        if (runControls != null) {
            runControls.setVisibility(TourService.running ? View.VISIBLE : View.GONE);
            nextStopBtn.setEnabled(TourService.running && !TourService.paused && TourService.total > 1 && !TourService.holdingLast);
            replayBtn.setEnabled(TourService.running && !TourService.paused);
        }
        refreshResumeButton();
        refreshStartButton();
    }

    private void refreshResumeButton() {
        if (resumeBtn == null) return;
        resumeInfo = TourService.loadResumeInfo(this);
        resumeBtn.setVisibility(!isBusy() && resumeInfo != null ? View.VISIBLE : View.GONE);
    }

    private String buildDiagnosticsReport() {
        StringBuilder out = new StringBuilder();
        out.append("Footprint Tour diagnostics\n");
        out.append("time=").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(new Date())).append('\n');
        out.append("app=").append(installedVersionName()).append(" locale=").append(Locale.getDefault().toLanguageTag()).append('\n');
        out.append("android=").append(Build.VERSION.RELEASE).append(" sdk=").append(Build.VERSION.SDK_INT).append('\n');
        out.append("permissions fine=").append(hasFineLocation()).append(" coarse=").append(hasCoarseLocation())
                .append(" mockApp=").append(isMockLocationAllowed()).append('\n');
        out.append("config root=").append(useRootMode).append(" leadSec=").append(leadSec)
                .append(" endMode=").append(endMode).append(" travelMode=").append(travelMode)
                .append(" speedKmh=").append(speedKmh).append(" remember=").append(rememberRoute).append('\n');
        out.append("catalogue visible=").append(CityCatalog.getVisibleCities().length).append(" full=").append(CityCatalog.getCities().length).append('\n');
        out.append("selection count=").append(selected.cardinality()).append(" order=").append(pickOrder.size())
                .append(" smartRoute=").append(smartRoute).append(" perStopOverrides=").append(stopDwells.size())
                .append(" savedPlans=").append(savedPlans.size()).append('\n');
        List<Integer> route = departureOrder();
        if (!route.isEmpty()) {
            City[] all = CityCatalog.getVisibleCities();
            out.append("route=[");
            int limit = Math.min(8, route.size());
            for (int i = 0; i < limit; i++) {
                int id = route.get(i);
                if (i > 0) out.append(" -> ");
                out.append(id >= 0 && id < all.length ? all[id].name() : "?").append(" (").append(effectiveDwellSec(id)).append("s)");
            }
            if (route.size() > limit) out.append(" -> ...");
            out.append("] totalStops=").append(route.size()).append(" dwellTotalSec=").append(routeDwellTotalSec()).append('\n');
        }
        out.append("service starting=").append(TourService.starting).append(" running=").append(TourService.running)
                .append(" paused=").append(TourService.paused).append(" completed=").append(TourService.completed)
                .append(" stopped=").append(TourService.stopped).append(" countdown=").append(TourService.countdown).append('\n');
        out.append("service index=").append(TourService.index + 1).append('/').append(TourService.total)
                .append(" city=").append(TourService.cityName).append(" next=").append(TourService.nextName)
                .append(" remainingMs=").append(TourService.remainingMs).append(" dwellMs=").append(TourService.dwellMs).append('\n');
        out.append("service rootMode=").append(TourService.rootMode).append(" holdingLast=").append(TourService.holdingLast)
                .append(" singleHold=").append(TourService.singleHold).append(" traveling=").append(TourService.traveling)
                .append(" transitRemainingMs=").append(TourService.transitRemainingMs).append('\n');
        out.append("writes ok=").append(TourService.pushesOk).append(" failed=").append(TourService.pushesFailed)
                .append(" lastPushAgeMs=").append(TourService.lastPushWallMs <= 0 ? -1 : System.currentTimeMillis() - TourService.lastPushWallMs).append('\n');
        out.append("mockProviders=").append(TourService.mockProviderCount)
                .append(" injectedLat=").append(String.format(Locale.US, "%.6f", TourService.injectedLat))
                .append(" injectedLng=").append(String.format(Locale.US, "%.6f", TourService.injectedLng))
                .append(" injectedAgeMs=").append(TourService.injectedWallMs <= 0 ? -1 : System.currentTimeMillis() - TourService.injectedWallMs).append('\n');
        out.append("frameworkReadback provider=").append(TourService.readbackProvider.isEmpty() ? "none" : TourService.readbackProvider)
                .append(" matchesLatest=").append(TourService.readbackMatches).append(" mockFlag=").append(TourService.readbackMock)
                .append(" fixAgeMs=").append(TourService.readbackFixAgeMs)
                .append(" accuracyM=").append(String.format(Locale.US, "%.1f", TourService.readbackAccuracyM))
                .append(" lat=").append(String.format(Locale.US, "%.6f", TourService.readbackLat))
                .append(" lng=").append(String.format(Locale.US, "%.6f", TourService.readbackLng)).append('\n');
        long reportNow = System.currentTimeMillis();
        if (TourService.cleanupWallMs > 0L) {
            out.append("cleanup ageMs=").append(Math.max(0L, reportNow - TourService.cleanupWallMs))
                    .append(" owned=").append(TourService.cleanupOwned)
                    .append(" removed=").append(TourService.cleanupRemoved)
                    .append(" removeErrors=").append(TourService.cleanupRemoveErrors)
                    .append(" mockFixesVisible=").append(TourService.cleanupMockFixesVisible)
                    .append(" probeUnknown=").append(TourService.cleanupProbeUnknown)
                    .append(" detail=").append(TourService.cleanupDetail.isEmpty() ? "none" : TourService.cleanupDetail).append('\n');
        } else {
            out.append("cleanup=none\n");
        }
        out.append("lifecycle taskRemovedAgeMs=")
                .append(TourService.taskRemovedWallMs <= 0L ? -1L : Math.max(0L, reportNow - TourService.taskRemovedWallMs))
                .append(" destroyedAgeMs=")
                .append(TourService.serviceDestroyedWallMs <= 0L ? -1L : Math.max(0L, reportNow - TourService.serviceDestroyedWallMs)).append('\n');
        if (TourService.error != null && !TourService.error.isEmpty()) out.append("serviceError=").append(TourService.error).append('\n');
        if (localError != null && !localError.isEmpty()) out.append("localError=").append(localError).append('\n');
        out.append("note=frameworkReadback is Android last-known for our injected provider (cleared when cleanup is attempted), not proof that another app received or accepted it. cleanup reports API results and our mock-flag probe, not the vendor status chip. Third-party registration and logcat are separate.\n");
        return out.toString();
    }

    private void refreshStatus() {
        if (!uiReady || statusMain == null) return;
        boolean starting = TourService.starting;
        boolean running = TourService.running;
        boolean paused = TourService.paused;
        String err = (localError != null && !localError.isEmpty()) ? localError : TourService.error;

        if (starting && !running && TourService.countdown) {
            int wait = (int) Math.max(0L, (TourService.countdownRemainingMs + 999L) / 1000L);
            statusMain.setText(t("准备出发 · " + wait + " 秒", "Get ready · " + wait + " sec"));
            statusSub.setText(t("出发前缓冲：尚未写入模拟定位。请先切到需要定位的应用；倒计时结束即开始巡游。",
                    "Pre-departure buffer: no mock location is written yet. Switch to the app that needs location; the tour begins when the countdown ends."));
            progressBar.setProgress((int) Math.max(0L, Math.min(1000L, 1000L - (TourService.countdownRemainingMs * 1000L / Math.max(1L, TourService.leadMs)))));
        } else if (starting && !running) {
            statusMain.setText(t("正在准备巡游…", "Preparing tour…"));
            statusSub.setText(t("正在初始化模拟定位并读取路线，请稍候", "Initializing mock location and reading the route. Please wait."));
            progressBar.setProgress(0);
        } else if (running) {
            int second = (int) Math.max(1L, (TourService.remainingMs + 999L) / 1000L);
            int transitSecond = (int) Math.max(1L, (TourService.transitRemainingMs + 999L) / 1000L);
            String pausePrefix = paused ? t("已暂停 · ", "Paused · ") : "";
            if (TourService.singleHold) {
                statusMain.setText(pausePrefix + (TourService.cityName.isEmpty() ? t("单点驻留中", "Holding one place") : TourService.cityName));
                statusSub.setText(t("单点驻留：持续停留在这一地点，直到手动停止。", "One-stop hold: staying at this place until you stop."));
                progressBar.setProgress(1000);
            } else if (TourService.holdingLast) {
                statusMain.setText(pausePrefix + t("已到末站 · ", "At last stop · ") + TourService.cityName);
                statusSub.setText(t("保持末站位置，巡游仍在运行；点“停止还原”结束并交还系统定位。", "Holding the last position while the tour stays active. Tap “Stop & restore” to finish and return location control."));
                progressBar.setProgress(1000);
            } else if (TourService.traveling) {
                statusMain.setText(pausePrefix + (TourService.cityName.isEmpty() ? t("途中移动", "In transit") : TourService.cityName));
                statusSub.setText(t("从本站前往下一站：" + TourService.nextName + "  ·  途中约剩 " + transitSecond + " 秒" + (paused ? "（已暂停）" : ""),
                        "Travelling to " + TourService.nextName + "  ·  about " + transitSecond + " sec remaining" + (paused ? " (paused)" : "")));
                long dwell = Math.max(1L, TourService.dwellMs);
                float cityProgress = 1f - Math.min(1f, Math.max(0f, (float) TourService.remainingMs / dwell));
                long done = (long) Math.max(0, TourService.index) * 1000L + (long) (cityProgress * 1000f);
                progressBar.setProgress((int) Math.max(0, Math.min(1000, done / Math.max(1, TourService.total))));
            } else {
                statusMain.setText(pausePrefix + (TourService.cityName.isEmpty() ? t("巡游中", "Touring") : TourService.cityName));
                String next = TourService.nextName == null || TourService.nextName.isEmpty() ? "" : t("  ·  下一站 " + TourService.nextName, "  ·  next: " + TourService.nextName);
                statusSub.setText(AppLocale.isChinese()
                        ? "第 " + TourMath.formatCount(TourService.index + 1) + " / " + TourMath.formatCount(TourService.total)
                        + " 站  ·  本站剩余 " + second + " 秒" + (paused ? "（已暂停）" : "") + next
                        : "Stop " + TourMath.formatCount(TourService.index + 1) + " / " + TourMath.formatCount(TourService.total)
                        + "  ·  " + second + " sec left at this stop" + (paused ? " (paused)" : "") + next);
                long dwell = Math.max(1L, TourService.dwellMs);
                float cityProgress = 1f - Math.min(1f, Math.max(0f, (float) TourService.remainingMs / dwell));
                long done = (long) Math.max(0, TourService.index) * 1000L + (long) (cityProgress * 1000f);
                progressBar.setProgress((int) Math.max(0, Math.min(1000, done / Math.max(1, TourService.total))));
            }
        } else if (err != null && !err.isEmpty()) {
            statusMain.setText(t("未能出发", "Could not start"));
            statusSub.setText(t("请按下方红色提示处理后重试。", "Fix the issue shown in red below, then try again."));
            progressBar.setProgress(0);
        } else if (TourService.completed) {
            statusMain.setText(t("巡游完成", "Tour complete"));
            if (cleanupNeedsAttention()) {
                statusSub.setText(cleanupAttentionText());
            } else if (TourService.cleanupWallMs > 0L) {
                statusSub.setText(t("已走完 " + TourMath.formatCount(TourService.total) + " 个地点；本应用已请求释放测试定位提供者，清理检查未发现异常。",
                        "Visited " + TourMath.formatCount(TourService.total) + " places. This app requested release of its test providers; cleanup checks found no errors."));
            } else {
                statusSub.setText(t("已走完 " + TourMath.formatCount(TourService.total) + " 个地点。",
                        "Visited " + TourMath.formatCount(TourService.total) + " places."));
            }
            progressBar.setProgress(1000);
        } else if (TourService.stopped) {
            statusMain.setText(t("已停止巡游", "Tour stopped"));
            if (cleanupNeedsAttention()) {
                statusSub.setText(cleanupAttentionText());
            } else if (TourService.cleanupWallMs > 0L) {
                statusSub.setText(t("已停止并请求释放本应用创建的测试定位提供者；清理检查未发现异常。",
                        "Tour stopped and release of this app's test providers was requested; cleanup checks found no errors."));
            } else {
                statusSub.setText(t("已停止巡游；本应用本次未登记需要移除的测试定位提供者。",
                        "Tour stopped; this app registered no test location providers in this run that needed removal."));
            }
            progressBar.setProgress(0);
        } else {
            statusMain.setText(t("待出发", "Ready"));
            int count = selected.cardinality();
            if (count > 0) {
                long totalDwell = routeDwellTotalSec();
                statusSub.setText(AppLocale.isChinese()
                        ? "已选 " + TourMath.formatCount(count) + " 个地点  ·  默认每站 " + dwellSec + " 秒  ·  停留合计 " + TourMath.formatDurationSeconds(totalDwell)
                        + (travelMode == TourService.TRAVEL_UNIFORM ? "（匀速模式另含途中时间）" : "")
                        : TourMath.formatCount(count) + (count == 1 ? " place selected" : " places selected") + "  ·  " + dwellSummary(dwellSec)
                        + "  ·  Total dwell " + TourMath.formatDurationSeconds(totalDwell)
                        + (travelMode == TourService.TRAVEL_UNIFORM ? " (travel time is additional)" : ""));
            } else {
                statusSub.setText(t("选好地点、设好停留时间，然后点底部按钮出发。", "Choose places, set how long to stay, then tap the button at the bottom."));
            }
            progressBar.setProgress(0);
        }

        if (err != null && !err.isEmpty()) {
            errorText.setText(err);
            errorText.setVisibility(View.VISIBLE);
        } else {
            errorText.setVisibility(View.GONE);
        }
        updateControls();
    }

    private File writePlan() throws IOException {
        File file = new File(getCacheDir(), "tour_plan.tsv");
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(file, false), StandardCharsets.UTF_8), 1 << 16);
        City[] all = CityCatalog.getVisibleCities();
        try {
            for (Integer id : departureOrder()) {
                City c = all[id];
                String name = c.name().replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
                writer.write(Double.toString(c.lat));
                writer.write('\t');
                writer.write(Double.toString(c.lng));
                writer.write('\t');
                writer.write(name);
                writer.write('\t');
                writer.write(Long.toString((long) effectiveDwellSec(id) * 1000L));
                writer.newLine();
            }
        } finally {
            writer.close();
        }
        return file;
    }

    private void startTour() {
        hideKeyboard();
        localError = null;
        if (isBusy()) return;
        normalizeDwellInput();
        TourService.completed = false;
        TourService.stopped = false;
        int count = pickOrder.size();
        if (count == 0) {
            localError = t("至少先选择一个地点，再开始巡游。", "Select at least one place before starting the tour.");
            refreshStatus();
            return;
        }
        if (!hasFineLocation()) {
            localError = t("请先允许「精确位置」权限（点上方权限检查文字，在系统设置里开启后返回）。",
                    "Allow precise location first. Tap the permissions line above, enable it in system settings, then come back.");
            refreshStatus();
            return;
        }
        if (!useRootMode && !isMockLocationAllowed()) {
            localError = t("虚拟定位应用还未开启：点上方「前往开发者选项设置虚拟定位」，在「选择虚拟定位应用」里选中「足迹巡游」，再回来开始。",
                    "The mock location app is not selected yet. Tap the Developer options link above, choose Footprint Tour under “Select mock location app”, then come back and start.");
            refreshStatus();
            return;
        }

        File planFile;
        try {
            planFile = writePlan();
        } catch (IOException | RuntimeException e) {
            String msg = e.getMessage();
            localError = t("无法生成路线文件：", "Could not create the route file: ") + (msg == null ? e.getClass().getSimpleName() : msg);
            refreshStatus();
            return;
        }
        Intent serviceIntent = new Intent(this, TourService.class)
                .setAction(TourService.ACTION_START)
                .putExtra(TourService.EXTRA_PLAN, planFile.getAbsolutePath())
                .putExtra(TourService.EXTRA_DWELL_MS, (long) dwellSec * 1000L)
                .putExtra(TourService.EXTRA_ROOT, useRootMode)
                .putExtra(TourService.EXTRA_LEAD_MS, (long) leadSec * 1000L)
                .putExtra(TourService.EXTRA_END_MODE, endMode)
                .putExtra(TourService.EXTRA_TRAVEL_MODE, travelMode)
                .putExtra(TourService.EXTRA_SPEED_KMH, speedKmh)
                .putExtra(TourService.EXTRA_REMEMBER, rememberRoute);
        TourService.error = null;
        TourService.starting = true;
        try {
            startForegroundService(serviceIntent);
        } catch (RuntimeException e) {
            TourService.starting = false;
            localError = t("系统未能启动巡游服务：", "The system could not start the tour service: ") + e.getMessage();
        }
        refreshStatus();
    }

    private void togglePause() {
        if (!TourService.running) return;
        Intent intent = new Intent(this, TourService.class)
                .setAction(TourService.paused ? TourService.ACTION_RESUME : TourService.ACTION_PAUSE);
        startService(intent);
    }

    private void stopTour() {
        Intent intent = new Intent(this, TourService.class).setAction(TourService.ACTION_STOP);
        startService(intent);
    }

    private void sendTourAction(String action) {
        if (!TourService.running) return;
        try { startService(new Intent(this, TourService.class).setAction(action)); }
        catch (RuntimeException e) { Toast.makeText(this, t("系统未能发送巡游控制：", "Could not send tour control: ") + e.getMessage(), Toast.LENGTH_LONG).show(); }
    }

    private void promptResume() {
        if (isBusy()) return;
        final TourService.ResumeInfo info = TourService.loadResumeInfo(this);
        resumeInfo = info;
        if (info == null) {
            if (resumeBtn != null) resumeBtn.setVisibility(View.GONE);
            return;
        }
        String msg = t("上次停在第 " + (info.index + 1) + " / " + info.total + " 站：" + info.city
                        + "。\n继续会从这一站开始，重新计时本站停留；也可以丢弃保存的路线。",
                "Last stopped at stop " + (info.index + 1) + " / " + info.total + ": " + info.city
                        + ".\nContinue restarts this stop's dwell timer, or discard the saved route.");
        new AlertDialog.Builder(this).setTitle(t("继续上次未完成的巡游？", "Resume the unfinished tour?"))
                .setMessage(msg)
                .setPositiveButton(t("继续", "Continue"), (d, w) -> resumeSavedTour(info))
                .setNeutralButton(t("丢弃", "Discard"), (d, w) -> {
                    TourService.clearResume(this);
                    resumeInfo = null;
                    if (resumeBtn != null) resumeBtn.setVisibility(View.GONE);
                    refreshStatus();
                })
                .setNegativeButton(t("稍后决定", "Decide later"), null).show();
    }

    private void resumeSavedTour(TourService.ResumeInfo info) {
        localError = null;
        if (isBusy() || info == null) return;
        if (!hasFineLocation()) {
            localError = t("恢复前请先允许精确位置权限。", "Allow precise location before resuming.");
            refreshStatus();
            return;
        }
        if (!useRootMode && !isMockLocationAllowed()) {
            localError = t("恢复前请先在开发者选项里选中本应用作为虚拟定位应用。", "Select this app as the mock location app in Developer options before resuming.");
            refreshStatus();
            return;
        }
        Intent serviceIntent = new Intent(this, TourService.class)
                .setAction(TourService.ACTION_START)
                .putExtra(TourService.EXTRA_PLAN, TourService.resumeRoutePath(this))
                .putExtra(TourService.EXTRA_DWELL_MS, (long) dwellSec * 1000L)
                .putExtra(TourService.EXTRA_ROOT, useRootMode)
                .putExtra(TourService.EXTRA_LEAD_MS, 0L)
                .putExtra(TourService.EXTRA_END_MODE, endMode)
                .putExtra(TourService.EXTRA_TRAVEL_MODE, travelMode)
                .putExtra(TourService.EXTRA_SPEED_KMH, speedKmh)
                .putExtra(TourService.EXTRA_REMEMBER, true)
                .putExtra(TourService.EXTRA_RESUMED, true)
                .putExtra(TourService.EXTRA_START_INDEX, info.index);
        TourService.error = null;
        TourService.starting = true;
        try { startForegroundService(serviceIntent); }
        catch (RuntimeException e) {
            TourService.starting = false;
            localError = t("系统未能恢复巡游：", "The system could not resume the tour: ") + e.getMessage();
        }
        refreshStatus();
    }

    private void openDeveloperSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        } catch (RuntimeException e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_SETTINGS));
                Toast.makeText(this, t("请进入「开发者选项 → 选择虚拟定位应用」进行设置。",
                        "Go to Developer options → Select mock location app to configure it."), Toast.LENGTH_LONG).show();
            } catch (RuntimeException e2) {
                Toast.makeText(this, t("无法打开设置，请手动进入系统设置 → 开发者选项。",
                        "Could not open settings. Please go to System settings → Developer options manually."), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private boolean cleanupNeedsAttention() {
        return TourService.cleanupWallMs > 0L
                && (TourService.cleanupRemoveErrors > 0 || TourService.cleanupMockFixesVisible > 0
                || TourService.cleanupProbeUnknown > 0);
    }

    private String cleanupAttentionText() {
        return t("巡游已停止，但定位清理需要处理：移除异常 " + TourService.cleanupRemoveErrors
                        + " 项，仍可见模拟回读 " + TourService.cleanupMockFixesVisible + " 项，无法核验 "
                        + TourService.cleanupProbeUnknown + " 项。请点“运行诊断报告”复制详情；也可点系统提示的“关闭模拟定位”或重启手机释放。",
                "Tour stopped, but location cleanup needs attention: removal errors "
                        + TourService.cleanupRemoveErrors + ", visible mock fixes "
                        + TourService.cleanupMockFixesVisible + ", unverified "
                        + TourService.cleanupProbeUnknown
                        + ". Copy details from Diagnostics. You can also use the system chip's Turn off mock location action or restart the phone.");
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        focus.clearFocus();
    }

    // ---------------------------------------------------------------------
    // 视觉小工具
    // ---------------------------------------------------------------------

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        card.setBackground(rounded(COLOR_CARD, 24f, 0, 0));
        card.setElevation(dp(1.5f));
        return card;
    }

    private GradientDrawable rounded(int color, float radiusDp, int strokeColor, int strokeWidthDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeWidthDp > 0) drawable.setStroke(dp(strokeWidthDp), strokeColor);
        return drawable;
    }

    private StateListDrawable stateBackground(int normal, int pressed, int disabled,
                                              float radiusDp, boolean stroke) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] {-android.R.attr.state_enabled},
                rounded(disabled, radiusDp, stroke ? 0xFFEAE6DD : 0, stroke ? 1 : 0));
        states.addState(new int[] {android.R.attr.state_pressed},
                rounded(pressed, radiusDp, stroke ? COLOR_BORDER : 0, stroke ? 1 : 0));
        states.addState(new int[] {},
                rounded(normal, radiusDp, stroke ? COLOR_BORDER : 0, stroke ? 1 : 0));
        return states;
    }

    private ColorStateList stateText(int normal, int disabled) {
        return new ColorStateList(
                new int[][] {new int[] {-android.R.attr.state_enabled}, new int[] {}},
                new int[] {disabled, normal});
    }

    private TextView text(String value, float sizeSp, int color, boolean medium) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return view;
    }

    private Button button(String label, int style) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(6), 0, dp(6), 0);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setStateListAnimator(null);
        if (style == STYLE_PRIMARY) {
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            button.setTextColor(stateText(COLOR_WHITE, 0xFFF0F5F2));
            button.setBackground(stateBackground(COLOR_TEAL, COLOR_TEAL_DARK, 0xFFA9C6BF, 16f, false));
        } else {
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            button.setTextColor(stateText(COLOR_INK, COLOR_SUBTLE));
            button.setBackground(stateBackground(COLOR_CARD, 0xFFEDF4F0, 0xFFF2F0EA, 14f, true));
        }
        return button;
    }

    private Button chip(String label, int style) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setSingleLine(true);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setStateListAnimator(null);
        styleChip(button, style == CHIP_TEAL);
        return button;
    }

    private void styleChip(Button button, boolean active) {
        if (active) {
            button.setTextColor(stateText(COLOR_WHITE, COLOR_SUBTLE));
            button.setBackground(stateBackground(COLOR_TEAL, COLOR_TEAL_DARK, 0xFFA9C6BF, 19f, false));
        } else {
            button.setTextColor(stateText(COLOR_INK, COLOR_SUBTLE));
            button.setBackground(stateBackground(COLOR_INPUT, 0xFFE7E2D7, 0xFFF3F1EB, 19f, false));
        }
    }

    private LinearLayout.LayoutParams topLp(int topMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, WRAP);
        params.topMargin = topMargin;
        return params;
    }

    private LinearLayout.LayoutParams topLpHeight(int topMargin, int height) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, height);
        params.topMargin = topMargin;
        return params;
    }
}
