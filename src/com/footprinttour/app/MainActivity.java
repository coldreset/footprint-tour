package com.footprinttour.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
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
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/** 离线全球城市模拟定位：纯 Android Framework 实现，无第三方运行库。 */
public class MainActivity extends Activity {
    private static final String PREFS = "tour_prefs_v2";
    private static final String KEY_DWELL = "dwell_seconds";
    private static final String KEY_ROOT = "root_system";
    private static final String KEY_SMART_ROUTE = "smart_route";
    private static final String KEY_ASKED_PERM = "asked_permissions_v2";
    private static final int REQUEST_PERMISSIONS = 100;
    /** Keep the browsable list compact so it never pushes the tour controls several screens away. */
    private static final int PAGE_SIZE = 8;
    private static final int[] DWELL_PRESETS = {10, 20, 30, 60, 120, 300, 600, 1800, 3600};

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

    private static final int COLOR_BG = 0xFFF4F1EA;
    private static final int COLOR_CARD = 0xFFFFFFFF;
    private static final int COLOR_INK = 0xFF132B2A;
    private static final int COLOR_MUTED = 0xFF667875;
    private static final int COLOR_TEAL = 0xFF0E7C66;
    private static final int COLOR_TEAL_DARK = 0xFF0A5F50;
    private static final int COLOR_TEAL_SOFT = 0xFFE3F1EC;
    private static final int COLOR_BORDER = 0xFFE5E1D8;
    private static final int COLOR_INPUT = 0xFFF3F0E8;
    private static final int COLOR_ERROR = 0xFFB42318;
    private static final int COLOR_WARN = 0xFF8A5600;
    private static final int COLOR_SUBTLE = 0xFF9AA6A1;
    private static final int COLOR_WHITE = 0xFFFFFFFF;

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
    private ProgressBar progressBar;
    private Button startBtn, pauseBtn, stopBtn;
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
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
        buildUi();
        uiReady = true;
        rebuildCountrySpinner();
        rebuildRange();
        updatePermissionUi();
        refreshStatus();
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
    protected void onDestroy() {
        destroyed = true;
        uiReady = false;
        uiHandler.removeCallbacks(uiTicker);
        uiHandler.removeCallbacks(searchPending);
        if (installReceiverRegistered) {
            try { unregisterReceiver(installReceiver); } catch (RuntimeException ignored) { }
            installReceiverRegistered = false;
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
        content.addView(buildCitiesCard(), topLp(dp(14)));
        content.addView(buildPlanCard(), topLp(dp(14)));
        content.addView(buildUpdateCard(), topLp(dp(14)));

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
            long totalSec = (long) count * (long) dwellSec;
            planText.setText(AppLocale.isChinese()
                    ? "每站 " + dwellSec + " 秒  ·  整条路线预计 " + TourMath.formatDurationSeconds(totalSec) + "\n出发顺序：" + routePreview()
                    : dwellSummary(dwellSec) + "  ·  Estimated route time " + TourMath.formatDurationSeconds(totalSec) + "\nDeparture order: " + routePreview());
        } else {
            planText.setText(t("尚未选择地点。可搜索后逐个勾选，或选好范围后点“全选本范围”。",
                    "No places yet. Search and tick them one by one, or choose a range and tap “Select range”."));
        }
        boolean enabled = !isBusy();
        if (selectAllBtn != null) selectAllBtn.setEnabled(enabled && visible.length > 0);
        if (clearRangeBtn != null) clearRangeBtn.setEnabled(enabled && visible.length > 0 && count > 0);
        if (clearAllBtn != null) clearAllBtn.setEnabled(enabled && count > 0);
        refreshStartButton();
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
        refreshStartButton();
        updateSelectionUi();
    }

    private void refreshStatus() {
        if (!uiReady || statusMain == null) return;
        boolean starting = TourService.starting;
        boolean running = TourService.running;
        boolean paused = TourService.paused;
        String err = (localError != null && !localError.isEmpty()) ? localError : TourService.error;

        if (starting && !running) {
            statusMain.setText(t("正在准备巡游…", "Preparing tour…"));
            statusSub.setText(t("正在初始化模拟定位并读取路线，请稍候", "Initializing mock location and reading the route. Please wait."));
            progressBar.setProgress(0);
        } else if (running) {
            statusMain.setText((paused ? t("已暂停 · ", "Paused · ") : "") + (TourService.cityName.isEmpty() ? t("巡游中", "Touring") : TourService.cityName));
            int second = (int) Math.max(1L, (TourService.remainingMs + 999L) / 1000L);
            statusSub.setText(AppLocale.isChinese()
                    ? "第 " + TourMath.formatCount(TourService.index + 1) + " / " + TourMath.formatCount(TourService.total)
                    + " 站  ·  本站剩余 " + second + " 秒" + (paused ? "（已暂停）" : "")
                    : "Stop " + TourMath.formatCount(TourService.index + 1) + " / " + TourMath.formatCount(TourService.total)
                    + "  ·  " + second + " sec left at this stop" + (paused ? " (paused)" : ""));
            long dwell = Math.max(1L, TourService.dwellMs);
            float cityProgress = 1f - Math.min(1f, Math.max(0f, (float) TourService.remainingMs / dwell));
            long done = (long) Math.max(0, TourService.index) * 1000L + (long) (cityProgress * 1000f);
            int total = Math.max(1, TourService.total);
            progressBar.setProgress((int) Math.max(0, Math.min(1000, done / total)));
        } else if (err != null && !err.isEmpty()) {
            statusMain.setText(t("未能出发", "Could not start"));
            statusSub.setText(t("请按下方红色提示处理后重试。", "Fix the issue shown in red below, then try again."));
            progressBar.setProgress(0);
        } else if (TourService.completed) {
            statusMain.setText(t("巡游完成", "Tour complete"));
            statusSub.setText(t("已走完 " + TourMath.formatCount(TourService.total) + " 个地点，测试定位已清理，系统定位交还。",
                    "Visited " + TourMath.formatCount(TourService.total) + " places. Test location cleared; location control returned to the system."));
            progressBar.setProgress(1000);
        } else if (TourService.stopped) {
            statusMain.setText(t("已停止巡游", "Tour stopped"));
            statusSub.setText(t("测试定位已清理，手机回到真实定位。", "Test location cleared. The phone is back to its real location."));
            progressBar.setProgress(0);
        } else {
            statusMain.setText(t("待出发", "Ready"));
            int count = selected.cardinality();
            if (count > 0) {
                statusSub.setText(AppLocale.isChinese()
                        ? "已选 " + TourMath.formatCount(count) + " 个地点  ·  每站 " + dwellSec + " 秒  ·  预计 " + TourMath.formatDurationSeconds((long) count * dwellSec)
                        : TourMath.formatCount(count) + (count == 1 ? " place selected" : " places selected") + "  ·  " + dwellSummary(dwellSec)
                        + "  ·  Estimated " + TourMath.formatDurationSeconds((long) count * dwellSec));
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
                .putExtra(TourService.EXTRA_ROOT, useRootMode);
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
