package com.tuan.luot;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.DownloadManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.window.OnBackInvokedDispatcher;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.MimeTypeMap;
import android.webkit.URLUtil;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.Autocomplete;
import org.mozilla.geckoview.BasicSelectionActionDelegate;
import org.mozilla.geckoview.ContentBlocking;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.GeckoWebExecutor;
import org.mozilla.geckoview.StorageController;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebExtensionController;
import org.mozilla.geckoview.WebRequest;
import org.mozilla.geckoview.WebRequestError;
import org.mozilla.geckoview.WebResponse;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    static final String HOME = "https://luot.home/";
    static final String HOME_HOST = "luot.home";
    static final String DATA_HOME = "data:text/html;charset=utf-8;speed=home;base64,";
    static final String DATA_READER = "data:text/html;charset=utf-8;speed=reader;base64,";
    static final String DATA_ERROR = "data:text/html;charset=utf-8;speed=error;base64,";
    static final String EXT_ID = "speed@tuan.luot";
    static final String EXT_URI = "resource://android/assets/extensions/speed/";
    static final int MAX_LIVE_TABS = 5;
    static final int REQ_FILE = 1, REQ_STORAGE = 2, REQ_ANDROID_PERM = 3, REQ_AUTH = 4, REQ_NOTIF = 9;

    static final String[] ENGINE_NAMES = {"Google", "Bing", "DuckDuckGo", "Cốc Cốc"};
    static final String[] ENGINE_URLS = {
            "https://www.google.com/search?q=",
            "https://www.bing.com/search?q=",
            "https://duckduckgo.com/?q=",
            "https://coccoc.com/search?query=",
    };
    static final String[] DOH_NAMES = {"Cloudflare (1.1.1.1)", "Google (8.8.8.8)", "Quad9 (9.9.9.9)", "NextDNS"};
    static final String[] DOH_URLS = {
            "https://mozilla.cloudflare-dns.com/dns-query",
            "https://dns.google/dns-query",
            "https://dns.quad9.net/dns-query",
            "https://firefox.dns.nextdns.io/",
    };

    static GeckoRuntime runtime;
    static WebExtension shieldExt;
    static volatile int adHostCount = 0;

    /** Một tab. Phiên Gecko chỉ được tạo khi cần (tiết kiệm RAM). */
    static final class Tab {
        Web wv;
        String url, title = "";
        String trLang, trHost, trOrig; // đang dịch sang ngôn ngữ nào, trên trang web nào
        boolean incognito, desktop, popup, external, popupFresh;
        String lastLoadUri;
        final AtomicInteger blocked = new AtomicInteger();
        volatile String pageHost = "";
        volatile boolean allowAds;
        Bitmap icon, thumb;
        long lastUsed;
        String state; // GeckoSession.SessionState – giữ cả lịch sử Quay lại/Tiến tới
        boolean restoring; // đang khôi phục: bỏ qua about:blank tạm thời của phiên mới
        int navCount;
    }

    /** Lớp bọc GeckoSession, có các hàm quen thuộc kiểu WebView để phần giao diện dùng chung. */
    final class Web {
        final Tab t;
        final GeckoSession s;
        String url = "", title = "";
        boolean canBack, canFwd, loading, secure;
        X509Certificate cert;
        WebExtension.Port port;
        String lastFind = "";

        Web(Tab t, GeckoSession s) { this.t = t; this.s = s; }

        void loadUrl(String u) {
            if (u == null) return;
            if (isHome(u) || u.equals(HOME)) {
                s.load(new GeckoSession.Loader().uri(DATA_HOME + b64(homeHtml())).flags(GeckoSession.LOAD_FLAGS_FORCE_ALLOW_DATA_URI));
            } else if (u.startsWith(HOME + "reader")) {
                s.load(new GeckoSession.Loader().uri(DATA_READER + b64(readerHtml)).flags(GeckoSession.LOAD_FLAGS_FORCE_ALLOW_DATA_URI));
            } else {
                s.loadUri(u);
            }
        }
        void reload() { if (isHome(url)) loadUrl(HOME); else s.reload(); }
        void stopLoading() { s.stop(); }
        boolean canGoBack() { return canBack; }
        boolean canGoForward() { return canFwd; }
        void goBack() { s.goBack(); }
        void goForward() { s.goForward(); }
        String getUrl() { return url; }
        String getTitle() { return title; }
        void onPause() { s.setActive(false); }
        void onResume() { s.setActive(true); }
        void findAllAsync(String q) {
            lastFind = q;
            if (q.isEmpty()) { s.getFinder().clear(); findCount.setText(""); return; }
            s.getFinder().find(q, 0).accept(this::showFind);
        }
        void findNext(boolean forward) {
            if (lastFind.isEmpty()) return;
            s.getFinder().find(null, forward ? 0 : GeckoSession.FINDER_FIND_BACKWARDS).accept(this::showFind);
        }
        void showFind(GeckoSession.FinderResult r) {
            if (r == null) return;
            findCount.setText(r.total == 0 ? "0/0" : r.current + "/" + r.total);
        }
        void clearMatches() { lastFind = ""; s.getFinder().clear(); }
        void destroy() { try { s.close(); } catch (Exception ignored) { } }
    }

    final ArrayList<Tab> tabs = new ArrayList<>();
    Tab cur;
    SharedPreferences sp;
    Db db;
    final Handler ui = new Handler(Looper.getMainLooper());
    final AtomicLong blockedTotal = new AtomicLong();
    volatile String readerHtml = "";
    boolean dark;
    WebExtension.Port bgPort;
    Runnable onListUpdated;
    GeckoView geckoView;
    GeckoWebExecutor executor;
    final Map<String, Bitmap> iconCache = new LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) { return size() > 60; }
    };

    // màu
    int cBg, cBar, cText, cHint, cAccent, cUrlBg, cLine, cSheet, cSel;
    static final int INC_BAR = 0xFF2B2440, INC_URL = 0xFF3D3459;

    // view
    FrameLayout root, webHolder, fullHolder;
    LinearLayout main, topBar, urlBox, bottomBar, findBar;
    EditText urlEdit, findEdit;
    ImageView secIcon, refreshBtn, shieldIcon, backBtn, fwdBtn;
    TextView shieldCount, tabCount, findCount;
    ProgressBar progress;
    FrameLayout content;
    ScrollView suggestScroll;
    LinearLayout suggestList;
    final List<ImageView> tintIcons = new ArrayList<>();

    boolean inFullscreen;
    final String mobileUA = null;
    GeckoResult<GeckoSession.PromptDelegate.PromptResponse> fileResult;
    GeckoSession.PromptDelegate.FilePrompt filePrompt;
    GeckoSession.PermissionDelegate.Callback androidPermCb;
    Runnable pendingDownload;
    long lastBack;
    Switch vpnSwitch;


    // ======================================================================
    // Giao diện
    // ======================================================================

    boolean computeDark() {
        int m = sp.getInt("theme", 0);
        if (m == 1) return false;
        if (m == 2) return true;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    void initColors() {
        if (dark) {
            cBg = 0xFF121316; cBar = 0xFF1C1D21; cText = 0xFFE6E7EA; cHint = 0xFF9AA0A8; cAccent = 0xFF6EA8FE;
            cUrlBg = 0xFF2A2C31; cLine = 0xFF2F3137; cSheet = 0xFF1F2024; cSel = 0xFF2C3A52;
        } else {
            cBg = 0xFFFFFFFF; cBar = 0xFFF4F5F7; cText = 0xFF1F2329; cHint = 0xFF6B7280; cAccent = 0xFF2563EB;
            cUrlBg = 0xFFE7E9EE; cLine = 0xFFE3E5E9; cSheet = 0xFFFFFFFF; cSel = 0xFFE3ECFD;
        }
    }


    // ======================================================================
    // Giao diện
    // ======================================================================

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    Drawable ripple(boolean borderless) {
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(borderless ? android.R.attr.selectableItemBackgroundBorderless : android.R.attr.selectableItemBackground, tv, true);
        return getDrawable(tv.resourceId);
    }

    GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    ImageView iconBtn(int res, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setColorFilter(cText);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setBackground(ripple(true));
        iv.setOnClickListener(l);
        tintIcons.add(iv);
        return iv;
    }

    void buildUi() {
        root = new FrameLayout(this);
        if (Build.VERSION.SDK_INT >= 30) {
            // Android 15+ luôn vẽ tràn màn hình: tự chừa chỗ cho thanh trạng thái, thanh điều hướng và bàn phím
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v, in) -> {
                if (inFullscreen) { v.setPadding(0, 0, 0, 0); return WindowInsets.CONSUMED; }
                android.graphics.Insets sb = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = in.getInsets(WindowInsets.Type.ime());
                v.setPadding(sb.left, sb.top, sb.right, Math.max(sb.bottom, ime.bottom));
                return WindowInsets.CONSUMED;
            });
        }
        main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        main.setBackgroundColor(cBg);
        root.addView(main, new FrameLayout.LayoutParams(-1, -1));

        // ---- thanh địa chỉ ----
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(cBar);
        topBar.setPadding(dp(8), dp(4), dp(4), dp(4));

        urlBox = new LinearLayout(this);
        urlBox.setOrientation(LinearLayout.HORIZONTAL);
        urlBox.setGravity(Gravity.CENTER_VERTICAL);
        urlBox.setBackground(round(cUrlBg, 17));
        urlBox.setPadding(dp(6), 0, dp(2), 0);

        secIcon = new ImageView(this);
        secIcon.setImageResource(R.drawable.ic_search);
        secIcon.setColorFilter(cHint);
        secIcon.setPadding(dp(6), dp(6), dp(6), dp(6));
        secIcon.setBackground(ripple(true));
        secIcon.setOnClickListener(v -> showSiteInfo());
        urlBox.addView(secIcon, new LinearLayout.LayoutParams(dp(26), dp(26)));

        urlEdit = new EditText(this);
        urlEdit.setBackground(null);
        urlEdit.setSingleLine(true);
        urlEdit.setTextSize(14);
        urlEdit.setTextColor(cText);
        urlEdit.setHintTextColor(cHint);
        urlEdit.setHint("Tìm kiếm hoặc nhập địa chỉ");
        urlEdit.setInputType(InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_CLASS_TEXT);
        urlEdit.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        urlEdit.setSelectAllOnFocus(true);
        urlEdit.setPadding(dp(8), 0, dp(4), 0);
        urlEdit.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_GO || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN)) {
                String s = urlEdit.getText().toString().trim();
                if (!s.isEmpty()) loadInput(s);
                return true;
            }
            return false;
        });
        urlEdit.setOnFocusChangeListener((v, has) -> {
            if (has) {
                String u = cur != null ? currentUrl(cur) : "";
                urlEdit.setText(isHome(u) ? "" : u);
                urlEdit.selectAll();
                bottomBar.setVisibility(View.GONE);
                refreshBtn.setImageResource(R.drawable.ic_close);
            } else {
                hideSuggest();
                bottomBar.setVisibility(View.VISIBLE);
                updateUi();
            }
        });
        urlEdit.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { if (urlEdit.hasFocus()) showSuggest(e.toString()); }
        });
        urlBox.addView(urlEdit, new LinearLayout.LayoutParams(0, -1, 1));

        refreshBtn = iconBtn(R.drawable.ic_refresh, v -> {
            if (urlEdit.hasFocus()) {
                if (urlEdit.getText().length() > 0) urlEdit.setText(""); else clearUrlFocus();
                return;
            }
            if (cur == null || cur.wv == null) return;
            if (progress.getVisibility() == View.VISIBLE) cur.wv.stopLoading(); else cur.wv.reload();
        });
        urlBox.addView(refreshBtn, new LinearLayout.LayoutParams(dp(32), dp(32)));
        topBar.addView(urlBox, new LinearLayout.LayoutParams(0, dp(34), 1));

        FrameLayout shield = new FrameLayout(this);
        shield.setBackground(ripple(true));
        shieldIcon = new ImageView(this);
        shieldIcon.setImageResource(R.drawable.ic_shield);
        shieldIcon.setScaleType(ImageView.ScaleType.CENTER);
        shield.addView(shieldIcon, new FrameLayout.LayoutParams(-1, -1));
        shieldCount = new TextView(this);
        shieldCount.setTextSize(9);
        shieldCount.setTypeface(Typeface.DEFAULT_BOLD);
        shieldCount.setTextColor(Color.WHITE);
        shieldCount.setGravity(Gravity.CENTER);
        shield.addView(shieldCount, new FrameLayout.LayoutParams(-1, -1));
        shield.setOnClickListener(v -> showShieldDialog());
        topBar.addView(shield, new LinearLayout.LayoutParams(dp(36), dp(36)));

        // ---- thanh tìm trong trang ----
        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.HORIZONTAL);
        findBar.setGravity(Gravity.CENTER_VERTICAL);
        findBar.setBackgroundColor(cBar);
        findBar.setPadding(dp(12), dp(4), dp(4), dp(4));
        findBar.setVisibility(View.GONE);
        findEdit = new EditText(this);
        findEdit.setSingleLine(true);
        findEdit.setHint("Tìm trong trang");
        findEdit.setTextColor(cText);
        findEdit.setHintTextColor(cHint);
        findEdit.setBackground(round(cUrlBg, 18));
        findEdit.setPadding(dp(14), dp(2), dp(14), dp(2));
        findEdit.setTextSize(15);
        findEdit.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        findEdit.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { if (cur != null && cur.wv != null) cur.wv.findAllAsync(e.toString()); }
        });
        findEdit.setOnEditorActionListener((v, id, ev) -> { if (cur != null && cur.wv != null) cur.wv.findNext(true); hideKeyboard(); return true; });
        findBar.addView(findEdit, new LinearLayout.LayoutParams(0, dp(34), 1));
        findCount = new TextView(this);
        findCount.setTextColor(cHint);
        findCount.setTextSize(13);
        findCount.setPadding(dp(8), 0, dp(4), 0);
        findBar.addView(findCount);
        findBar.addView(iconBtn(R.drawable.ic_up, v -> { if (cur.wv != null) cur.wv.findNext(false); }), new LinearLayout.LayoutParams(dp(40), dp(40)));
        findBar.addView(iconBtn(R.drawable.ic_down, v -> { if (cur.wv != null) cur.wv.findNext(true); }), new LinearLayout.LayoutParams(dp(40), dp(40)));
        findBar.addView(iconBtn(R.drawable.ic_close, v -> closeFind()), new LinearLayout.LayoutParams(dp(40), dp(40)));

        // ---- nội dung ----
        content = new FrameLayout(this);
        webHolder = new FrameLayout(this);
        content.addView(webHolder, new FrameLayout.LayoutParams(-1, -1));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(cAccent));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        progress.setVisibility(View.GONE);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(-1, dp(3), Gravity.TOP);
        plp.topMargin = -dp(1);
        content.addView(progress, plp);
        suggestScroll = new ScrollView(this);
        suggestScroll.setBackgroundColor(cBg);
        suggestScroll.setVisibility(View.GONE);
        suggestList = new LinearLayout(this);
        suggestList.setOrientation(LinearLayout.VERTICAL);
        suggestScroll.setFillViewport(true);
        suggestScroll.addView(suggestList, new FrameLayout.LayoutParams(-1, -1));
        content.addView(suggestScroll, new FrameLayout.LayoutParams(-1, -1));

        // ---- thanh dưới ----
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setBackgroundColor(cBar);
        backBtn = iconBtn(R.drawable.ic_back, v -> { if (cur != null && cur.wv != null && cur.wv.canGoBack()) cur.wv.goBack(); });
        fwdBtn = iconBtn(R.drawable.ic_forward, v -> { if (cur != null && cur.wv != null && cur.wv.canGoForward()) cur.wv.goForward(); });
        ImageView homeBtn = iconBtn(R.drawable.ic_home, v -> goHome());
        FrameLayout tabsBtn = new FrameLayout(this);
        tabsBtn.setBackground(ripple(true));
        tabCount = new TextView(this);
        tabCount.setGravity(Gravity.CENTER);
        tabCount.setTextSize(11);
        tabCount.setTypeface(Typeface.DEFAULT_BOLD);
        tabsBtn.addView(tabCount, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        tabsBtn.setOnClickListener(v -> showTabs());
        tabsBtn.setOnLongClickListener(v -> { newTab(null, false, true); return true; });
        ImageView menuBtn = iconBtn(R.drawable.ic_menu, v -> showMenu());
        View[] bb = {backBtn, fwdBtn, homeBtn, tabsBtn, menuBtn};
        for (View v : bb) bottomBar.addView(v, new LinearLayout.LayoutParams(0, dp(42), 1));
        applyBarPosition();

        fullHolder = new FrameLayout(this);
        fullHolder.setBackgroundColor(Color.BLACK);
        fullHolder.setVisibility(View.GONE);
        root.addView(fullHolder, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        paintSystemBars(cBar, !dark);
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);
        root.requestFocus();
    }

    /** Tô màu vùng thanh trạng thái / thanh điều hướng và chọn màu biểu tượng hệ thống. */
    @SuppressWarnings("deprecation")
    void paintSystemBars(int color, boolean lightIcons) {
        Window w = getWindow();
        if (root != null) root.setBackgroundColor(color);
        try {
            w.setStatusBarColor(color);
            w.setNavigationBarColor(color);
        } catch (Exception ignored) { }
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = w.getDecorView().getWindowInsetsController();
            if (c != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(lightIcons ? mask : 0, mask);
            }
        } else {
            int f = lightIcons ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0;
            w.getDecorView().setSystemUiVisibility(f);
        }
    }

    /** Đổi màu thanh công cụ khi ở tab ẩn danh. */
    void applyBarColors() {
        boolean inc = cur != null && cur.incognito;
        int bar = inc ? INC_BAR : cBar;
        int txt = inc ? Color.WHITE : cText;
        topBar.setBackgroundColor(bar);
        bottomBar.setBackgroundColor(bar);
        findBar.setBackgroundColor(bar);
        urlBox.setBackground(round(inc ? INC_URL : cUrlBg, 17));
        urlEdit.setTextColor(txt);
        urlEdit.setHintTextColor(inc ? 0xFFB9B3CC : cHint);
        for (ImageView iv : tintIcons) iv.setColorFilter(txt);
        paintSystemBars(bar, !dark && !inc);
        GradientDrawable tb = new GradientDrawable();
        tb.setStroke(dp(1.8f), txt);
        tb.setCornerRadius(dp(5));
        tabCount.setBackground(tb);
        tabCount.setTextColor(txt);
    }

    void updateUi() {
        if (cur == null) return;
        applyBarColors();
        boolean inc = cur.incognito;
        int txt = inc ? Color.WHITE : cText;
        int dim = inc ? 0x66FFFFFF : (dark ? 0x55FFFFFF : 0x44000000);
        Web wv = cur.wv;
        backBtn.setColorFilter(wv != null && wv.canGoBack() ? txt : dim);
        fwdBtn.setColorFilter(wv != null && wv.canGoForward() ? txt : dim);
        int n = tabs.size();
        tabCount.setText(n > 99 ? ":D" : String.valueOf(n));
        String u = currentUrl(cur);
        if (!urlEdit.hasFocus()) {
            urlEdit.setText(isHome(u) ? "" : displayUrl(u));
            boolean loading = progress.getVisibility() == View.VISIBLE;
            refreshBtn.setImageResource(loading ? R.drawable.ic_close : R.drawable.ic_refresh);
        }
        if (inc) { secIcon.setImageResource(R.drawable.ic_incognito); secIcon.setColorFilter(0xFFC4B5FD); }
        else if (u != null && u.startsWith("https://") && !isHome(u)) { secIcon.setImageResource(R.drawable.ic_lock); secIcon.setColorFilter(dark ? 0xFF7DD3A0 : 0xFF15803D); }
        else if (u != null && u.startsWith("http://")) { secIcon.setImageResource(R.drawable.ic_lock_open); secIcon.setColorFilter(0xFFF59E0B); }
        else { secIcon.setImageResource(R.drawable.ic_search); secIcon.setColorFilter(cHint); }
        updateShield();
    }

    void updateShield() {
        sendCfg();
        if (cur == null) return;
        boolean on = sp.getBoolean("adblock", true);
        boolean allowed = cur.allowAds;
        int b = cur.blocked.get();
        int col = !on || allowed ? (cur.incognito ? 0x88FFFFFF : cHint) : (dark ? 0xFF4ADE80 : 0xFF16A34A);
        shieldIcon.setColorFilter(col);
        shieldCount.setText(on && !allowed && b > 0 ? (b > 99 ? "99+" : String.valueOf(b)) : "");
    }

    // ======================================================================
    // Tab
    // ======================================================================

    Tab newTab(String url, boolean incognito, boolean switchNow) {
        Tab t = new Tab();
        t.url = url == null ? homeUrl() : url;
        t.incognito = incognito;
        t.desktop = sp.getBoolean("desktopDefault", false);
        int idx = cur != null ? tabs.indexOf(cur) + 1 : tabs.size();
        tabs.add(Math.max(0, Math.min(idx, tabs.size())), t);
        if (switchNow) switchTo(t); else { updateUi(); toast(incognito ? "Đã mở tab ẩn danh trong nền" : "Đã mở tab trong nền"); }
        return t;
    }




    /** Giới hạn số WebView sống cùng lúc để không tốn RAM. */
    void trimLiveTabs() {
        while (true) {
            int live = 0; Tab oldest = null;
            for (Tab t : tabs) if (t.wv != null) {
                live++;
                if (t != cur && (oldest == null || t.lastUsed < oldest.lastUsed)) oldest = t;
            }
            if (live <= MAX_LIVE_TABS || oldest == null) return;
            destroyWv(oldest);
        }
    }

    void closeTab(Tab t) {
        int i = tabs.indexOf(t);
        if (i < 0) return;
        tabs.remove(i);
        boolean wasInc = t.incognito;
        destroyWv(t);
        if (wasInc && !hasIncognito()) clearIncognitoTraces();
        if (tabs.isEmpty()) { cur = null; newTab(null, false, true); return; }
        if (t == cur) { cur = null; switchTo(tabs.get(Math.max(0, i - 1))); }
        else updateUi();
    }

    boolean hasIncognito() { for (Tab t : tabs) if (t.incognito) return true; return false; }



    boolean wipeOnExit;

    void saveTabs() {
        if (wipeOnExit) { sp.edit().putString("tabs", "[]").apply(); return; }
        try {
            JSONArray a = new JSONArray();
            int curIdx = 0;
            for (Tab t : tabs) {
                if (t.incognito) continue;
                if (t == cur) curIdx = a.length();
                JSONObject o = new JSONObject();
                o.put("u", currentUrl(t));
                o.put("t", t.title == null ? "" : t.title);
                o.put("d", t.desktop);
                String st = tabState(t);
                if (st != null && st.length() < 400_000) o.put("s", st);
                a.put(o);
            }
            sp.edit().putString("tabs", a.toString()).putInt("curTab", curIdx).apply();
        } catch (Exception ignored) { }
    }

    void restoreTabs(String json, boolean switchCur) {
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Tab t = new Tab();
                t.url = o.optString("u", HOME);
                if (t.url.isEmpty()) t.url = HOME;
                t.title = o.optString("t", "");
                t.desktop = o.optBoolean("d", false);
                String st = o.optString("s", "");
                if (!st.isEmpty()) t.state = st;
                tabs.add(t);
            }
            int c = sp.getInt("curTab", tabs.size() - 1);
            if (switchCur && !tabs.isEmpty()) switchTo(tabs.get(Math.max(0, Math.min(c, tabs.size() - 1))));
        } catch (Exception ignored) { }
    }

    // ======================================================================
    // Khi mở trình duyệt: tiếp tục / trang chủ / trang cụ thể
    // ======================================================================

    static final String[] STARTUP_NAMES = {"Tiếp tục từ trang đang xem", "Mở trang chủ", "Mở một trang cụ thể"};

    final Runnable saveRun = this::saveTabs;

    /** Lưu tab sau mỗi lần chuyển trang, để app bị hệ thống đóng khi chạy nền lâu vẫn không mất trang. */
    void scheduleSave() {
        ui.removeCallbacks(saveRun);
        ui.postDelayed(saveRun, 1500);
    }

    String startupLabel() {
        int m = sp.getInt("startup", 0);
        if (m == 2) {
            String u = sp.getString("startUrl", "");
            return u.isEmpty() ? STARTUP_NAMES[0] : "Mở trang: " + u;
        }
        return STARTUP_NAMES[Math.min(Math.max(m, 0), 2)];
    }

    /** Mở trang theo tùy chọn khi khởi động (các tab cũ vẫn được giữ trong danh sách tab). */
    void applyStartup() {
        int m = sp.getInt("startup", 0);
        if (m == 1) {
            Tab h = null;
            for (Tab t : tabs) if (!t.incognito && isHome(t.url == null ? HOME : t.url)) h = t;
            if (h != null) switchTo(h); else newTab(null, false, true);
        } else if (m == 2) {
            String u = sp.getString("startUrl", "");
            if (u.isEmpty()) return;
            for (Tab t : tabs) if (!t.incognito && u.equals(t.url)) { switchTo(t); return; }
            newTab(u, false, true);
        }
    }

    void pickStartup(TextView label) {
        new AlertDialog.Builder(this).setTitle("Khi mở trình duyệt")
                .setSingleChoiceItems(STARTUP_NAMES, Math.min(sp.getInt("startup", 0), 2), (d, w) -> {
                    d.dismiss();
                    if (w < 2) {
                        sp.edit().putInt("startup", w).apply();
                        label.setText(startupLabel());
                        return;
                    }
                    EditText e = new EditText(this);
                    e.setSingleLine(true);
                    e.setHint("Ví dụ: vnexpress.net");
                    String old = sp.getString("startUrl", "");
                    if (old.isEmpty() && cur != null && currentUrl(cur).startsWith("http")) old = currentUrl(cur);
                    e.setText(old);
                    e.selectAll();
                    FrameLayout f = new FrameLayout(this);
                    f.setPadding(dp(20), dp(8), dp(20), 0);
                    f.addView(e);
                    new AlertDialog.Builder(this).setTitle("Trang mở khi khởi động").setView(f)
                            .setPositiveButton("Lưu", (x, y) -> {
                                String v = e.getText().toString().trim();
                                if (v.isEmpty()) { toast("Chưa nhập địa chỉ"); return; }
                                sp.edit().putInt("startup", 2).putString("startUrl", toUrl(v)).apply();
                                label.setText(startupLabel());
                            })
                            .setNegativeButton("Hủy", null).show();
                }).show();
    }

    /** Sau sự cố: hỏi khôi phục các tab cũ thay vì xóa mất. */
    void offerCrashRestore(String backup) {
        int n;
        try { n = new JSONArray(backup).length(); } catch (Exception e) { n = 0; }
        if (n == 0) return;
        final int fn = n;
        ui.postDelayed(() -> new AlertDialog.Builder(this)
                .setTitle("Trình duyệt vừa gặp sự cố")
                .setMessage("Khôi phục " + fn + " tab đang mở trước đó?")
                .setPositiveButton("Khôi phục", (d, w) -> {
                    Tab before = cur;
                    restoreTabs(backup, false);
                    if (before != null && isHome(currentUrl(before)) && tabs.size() > 1) {
                        int c = sp.getInt("curTab", 0);
                        tabs.remove(before);
                        destroyWv(before);
                        cur = null;
                        switchTo(tabs.get(Math.max(0, Math.min(c, tabs.size() - 1))));
                    } else updateUi();
                    saveTabs();
                })
                .setNegativeButton("Bỏ qua", null).show(), 400);
    }

    String tabState(Tab t) { return t.state; }

    // ----- Ảnh chụp trang đang xem: mở lại app thấy ngay trang cũ trong lúc trang tải lại -----
    ImageView snapView;
    boolean activityResumed;

    java.io.File snapFile() { return new java.io.File(getFilesDir(), "last_page.jpg"); }

    void captureSnapshot() {
        final Tab t = cur;
        if (t == null || t.incognito || t.wv == null || geckoView == null || inFullscreen) return;
        final String u = currentUrl(t);
        if (isBlank(u) || isHome(u)) { sp.edit().remove("snapUrl").apply(); return; }
        try {
            geckoView.capturePixels().accept(bmp -> {
                if (bmp == null) return;
                new Thread(() -> {
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(snapFile())) {
                        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out);
                        sp.edit().putString("snapUrl", u).apply();
                    } catch (Exception ignored) { }
                }, "snap").start();
            }, e -> { });
        } catch (Exception ignored) { }
    }

    void showSnapshot() {
        if (cur == null || cur.incognito) return;
        String u = sp.getString("snapUrl", null);
        if (u == null || !u.equals(currentUrl(cur)) || !snapFile().exists()) return;
        try {
            Bitmap b = android.graphics.BitmapFactory.decodeFile(snapFile().getPath());
            if (b == null) return;
            snapView = new ImageView(this);
            snapView.setImageBitmap(b);
            snapView.setScaleType(ImageView.ScaleType.FIT_START);
            snapView.setBackgroundColor(Color.WHITE);
            webHolder.addView(snapView, new FrameLayout.LayoutParams(-1, -1));
            ui.postDelayed(this::hideSnapshot, 12000);
        } catch (Throwable ignored) { }
    }

    void hideSnapshot() {
        final ImageView v = snapView;
        if (v == null) return;
        snapView = null;
        v.animate().alpha(0f).setDuration(180).withEndAction(() -> webHolder.removeView(v)).start();
    }

    static boolean isBlank(String u) { return u == null || u.isEmpty() || u.startsWith("about:blank"); }

    /** Trạng thái không dùng được: rỗng, hoặc trang đang xem là about:blank. */
    static boolean isBlankState(GeckoSession.SessionState st) {
        try {
            if (st.size() == 0) return true;
            int i = Math.max(0, Math.min(st.getCurrentIndex(), st.size() - 1));
            return isBlank(st.get(i).getUri());
        } catch (Exception e) { return true; }
    }

    void restoreOrLoad(Tab t) {
        if (t.state != null) {
            try {
                GeckoSession.SessionState st = GeckoSession.SessionState.fromString(t.state);
                if (st != null && !isBlankState(st)) {
                    t.restoring = true;
                    t.wv.s.restoreState(st);
                    return;
                }
            } catch (Exception ignored) { }
            t.state = null;
        }
        t.wv.loadUrl(t.url == null || isBlank(t.url) ? homeUrl() : t.url);
    }

    // ======================================================================
    // Xem video & phim: cử chỉ, tốc độ, xoay theo video, cửa sổ nổi (PiP)
    // ======================================================================

    static final String PIP_ACTION = "com.tuan.luot.PIP_CONTROL";
    static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f};
    VideoGestures vg;
    boolean videoPlaying, pipMode;
    float vidAspect = 16f / 9f;
    long pipExitAt;
    android.content.BroadcastReceiver pipReceiver;

    final VideoGestures.Host vgHost = new VideoGestures.Host() {
        @Override public void videoCmd(String json) { sendVideoCmd(json); }
        @Override public void cancelPageTouch() { cancelTouch(); }
        @Override public void enterPip() { startPip(); }
        @Override public void rotate() {
            int o = getRequestedOrientation();
            boolean land = o == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE || o == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    || o == ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE;
            setRequestedOrientation(land ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }
        @Override public void pickSpeed() {
            String[] names = new String[SPEEDS.length];
            int sel = 2;
            for (int i = 0; i < SPEEDS.length; i++) {
                names[i] = VideoGestures.fmtRate(SPEEDS[i]) + (SPEEDS[i] == 1f ? "  (bình thường)" : "");
                if (vg != null && SPEEDS[i] == vg.rate) sel = i;
            }
            new AlertDialog.Builder(MainActivity.this).setTitle("Tốc độ phát")
                    .setSingleChoiceItems(names, sel, (d, w) -> { d.dismiss(); if (vg != null) vg.setRate(SPEEDS[w]); })
                    .show();
        }
    };

    void cancelTouch() {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent c = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_CANCEL, 0, 0, 0);
        super.dispatchTouchEvent(c);
        c.recycle();
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (vg != null && vg.active && !pipMode) {
            try { if (vg.onTouch(e)) return true; } catch (Exception ignored) { }
        }
        return super.dispatchTouchEvent(e);
    }

    void startVideoMode() {
        if (vg == null) vg = new VideoGestures(this, vgHost, sp, root);
        vg.start();
        applyVideoOrientation();
        registerPipReceiver();
        updatePip();
    }

    void stopVideoMode() {
        if (vg != null) vg.stop();
        vidAspect = 16f / 9f;
        updatePip();
        updateKeepOn();
    }

    void applyVideoOrientation() {
        if (!inFullscreen) return;
        boolean portrait = sp.getBoolean("vidAutoRotate", true) && vidAspect < 0.95f;
        setRequestedOrientation(portrait ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    /** Kích thước video (khi vào toàn màn hình): xoay đúng chiều và chỉnh tỉ lệ cửa sổ nổi. */
    void onVideoSize(int w, int h) {
        if (w <= 0 || h <= 0) return;
        vidAspect = w / (float) h;
        applyVideoOrientation();
        updatePip();
    }

    void onVideoPlaying(boolean on) {
        if (videoPlaying == on) return;
        videoPlaying = on;
        updateKeepOn();
        updatePip();
    }

    void updateKeepOn() {
        if (inFullscreen || (videoPlaying && sp.getBoolean("keepOnVideo", true)))
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    boolean pipSupported() {
        return Build.VERSION.SDK_INT >= 26 && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    android.app.PictureInPictureParams pipParams() {
        float r = Math.max(1f / 2.3f, Math.min(2.3f, vidAspect));
        android.app.PictureInPictureParams.Builder b = new android.app.PictureInPictureParams.Builder()
                .setAspectRatio(new android.util.Rational(Math.round(r * 1000), 1000));
        List<android.app.RemoteAction> acts = new ArrayList<>();
        acts.add(pipAction(android.R.drawable.ic_media_rew, "Lùi", "back", 1));
        acts.add(videoPlaying ? pipAction(android.R.drawable.ic_media_pause, "Tạm dừng", "toggle", 2)
                : pipAction(android.R.drawable.ic_media_play, "Phát", "toggle", 2));
        acts.add(pipAction(android.R.drawable.ic_media_ff, "Tới", "fwd", 3));
        b.setActions(acts);
        if (Build.VERSION.SDK_INT >= 31) {
            b.setAutoEnterEnabled(inFullscreen && sp.getBoolean("autoPip", true));
            b.setSeamlessResizeEnabled(true);
        }
        return b.build();
    }

    android.app.RemoteAction pipAction(int icon, String title, String op, int code) {
        Intent i = new Intent(PIP_ACTION).setPackage(getPackageName()).putExtra("op", op);
        android.app.PendingIntent pi = android.app.PendingIntent.getBroadcast(this, code, i,
                android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT);
        return new android.app.RemoteAction(Icon.createWithResource("android", icon), title, title, pi);
    }

    void registerPipReceiver() {
        if (pipReceiver != null || Build.VERSION.SDK_INT < 26) return;
        pipReceiver = new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                String op = i.getStringExtra("op");
                int step = sp.getInt("seekStep", 10);
                if ("toggle".equals(op)) { sendVideoCmd("{\"op\":\"toggle\"}"); onVideoPlaying(!videoPlaying); }
                else if ("back".equals(op)) sendVideoCmd("{\"op\":\"seek\",\"d\":" + (-step) + "}");
                else if ("fwd".equals(op)) sendVideoCmd("{\"op\":\"seek\",\"d\":" + step + "}");
            }
        };
        android.content.IntentFilter f = new android.content.IntentFilter(PIP_ACTION);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pipReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(pipReceiver, f);
    }

    void updatePip() {
        if (!pipSupported()) return;
        try { setPictureInPictureParams(pipParams()); } catch (Exception ignored) { }
    }

    void startPip() {
        if (!pipSupported()) { toast("Máy không hỗ trợ cửa sổ nổi (PiP)"); return; }
        if (!inFullscreen) { toast("Bấm nút toàn màn hình của video trước"); return; }
        try { enterPictureInPictureMode(pipParams()); }
        catch (Exception e) { toast("Hãy bật quyền “Hình trong hình” cho Speed Browser trong Cài đặt"); }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        // Android 8–11: tự thu nhỏ video khi về màn hình chính (Android 12+ dùng setAutoEnterEnabled)
        if (Build.VERSION.SDK_INT >= 26 && Build.VERSION.SDK_INT < 31 && inFullscreen && videoPlaying
                && sp.getBoolean("autoPip", true) && pipSupported()) {
            try { enterPictureInPictureMode(pipParams()); } catch (Exception ignored) { }
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean pip, Configuration c) {
        super.onPictureInPictureModeChanged(pip, c);
        pipMode = pip;
        if (vg != null) vg.setPip(pip);
        if (!pip) pipExitAt = android.os.SystemClock.uptimeMillis();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // người dùng đóng cửa sổ nổi: dừng video thay vì phát tiếp không nhìn thấy
        if (android.os.SystemClock.uptimeMillis() - pipExitAt < 1500 && !isChangingConfigurations()) {
            sendVideoCmd("{\"op\":\"pause\"}");
            pipExitAt = 0;
        }
    }

    void videoSettings(LinearLayout list) {
        section(list, "Xem video & phim");
        switchRow(list, "Cử chỉ khi xem toàn màn hình",
                "Vuốt trái: độ sáng · vuốt phải: âm lượng · vuốt ngang: tua · chạm 2 lần hai bên: tua nhanh · giữ: xem nhanh 2×",
                "vidGestures", true, null);
        final String[] steps = {"5 giây", "10 giây", "15 giây", "30 giây"};
        final int[] stepV = {5, 10, 15, 30};
        TextView[] stepT = new TextView[1];
        int cs = sp.getInt("seekStep", 10);
        int ci = cs <= 5 ? 0 : cs <= 10 ? 1 : cs <= 15 ? 2 : 3;
        stepT[0] = clickRow(list, "Bước tua khi chạm 2 lần", steps[ci], () ->
                new AlertDialog.Builder(this).setTitle("Bước tua")
                        .setSingleChoiceItems(steps, ci, (d, w) -> { sp.edit().putInt("seekStep", stepV[w]).apply(); stepT[0].setText(steps[w]); d.dismiss(); })
                        .show());
        TextView[] fitT = new TextView[1];
        int cf = Math.min(Math.max(sp.getInt("vidFit", 0), 0), 2);
        fitT[0] = clickRow(list, "Kiểu hiển thị khi toàn màn hình", VideoGestures.FIT_NAMES[cf], () ->
                new AlertDialog.Builder(this).setTitle("Kiểu hiển thị video")
                        .setSingleChoiceItems(VideoGestures.FIT_NAMES, cf, (d, w) -> { sp.edit().putInt("vidFit", w).apply(); fitT[0].setText(VideoGestures.FIT_NAMES[w]); d.dismiss(); })
                        .show());
        switchRow(list, "Tự xoay theo video", "Phim ngang tự xoay ngang, video dọc (Shorts, TikTok) giữ dọc", "vidAutoRotate", true, null);
        if (pipSupported())
            switchRow(list, "Cửa sổ nổi khi rời app", "Đang xem toàn màn hình mà về màn hình chính thì video thu nhỏ và phát tiếp", "autoPip", true, v -> updatePip());
        switchRow(list, "Giữ màn hình sáng khi phát video", "Không tắt màn hình giữa chừng khi đang xem", "keepOnVideo", true, v -> updateKeepOn());
    }

    void sendVideoCmd(String json) {
        try { if (cur != null && cur.wv != null && cur.wv.port != null) cur.wv.port.postMessage(new JSONObject().put("cmd", "video").put("c", json)); }
        catch (Exception ignored) { }
    }

    /** Nhận trạng thái phát / kích thước video từ lõi Gecko. */
    final class MediaDelegate implements org.mozilla.geckoview.MediaSession.Delegate {
        final Tab t;
        MediaDelegate(Tab t) { this.t = t; }
        @Override public void onPlay(GeckoSession s, org.mozilla.geckoview.MediaSession m) { if (t == cur) onVideoPlaying(true); }
        @Override public void onPause(GeckoSession s, org.mozilla.geckoview.MediaSession m) { if (t == cur) onVideoPlaying(false); }
        @Override public void onStop(GeckoSession s, org.mozilla.geckoview.MediaSession m) { if (t == cur) onVideoPlaying(false); }
        @Override public void onDeactivated(GeckoSession s, org.mozilla.geckoview.MediaSession m) { if (t == cur) onVideoPlaying(false); }
        @Override public void onFullscreen(GeckoSession s, org.mozilla.geckoview.MediaSession m, boolean on,
                                           org.mozilla.geckoview.MediaSession.ElementMetadata meta) {
            if (t == cur && on && meta != null) onVideoSize((int) meta.width, (int) meta.height);
        }
    }

    // ======================================================================
    // Dịch trang (Google Dịch): dịch ngay trên trang, dự phòng qua trang Google Dịch
    // ======================================================================

    static final String[][] TR_LANGS = {
            {"vi", "Tiếng Việt"}, {"en", "Tiếng Anh"}, {"zh-CN", "Tiếng Trung (giản thể)"}, {"zh-TW", "Tiếng Trung (phồn thể)"},
            {"ja", "Tiếng Nhật"}, {"ko", "Tiếng Hàn"}, {"th", "Tiếng Thái"}, {"fr", "Tiếng Pháp"}, {"de", "Tiếng Đức"},
            {"ru", "Tiếng Nga"}, {"es", "Tiếng Tây Ban Nha"}, {"pt", "Tiếng Bồ Đào Nha"}, {"it", "Tiếng Ý"},
            {"id", "Tiếng Indonesia"}, {"ms", "Tiếng Mã Lai"}, {"lo", "Tiếng Lào"}, {"km", "Tiếng Khmer"},
            {"ar", "Tiếng Ả Rập"}, {"hi", "Tiếng Hindi"}, {"tr", "Tiếng Thổ Nhĩ Kỳ"}, {"nl", "Tiếng Hà Lan"}, {"pl", "Tiếng Ba Lan"}};

    View trBar;
    String trJsCache;

    static String trPrimary(String l) {
        if (l == null) return "";
        String[] p = l.trim().toLowerCase(Locale.ROOT).split("[-_]");
        return p.length > 0 ? p[0] : "";
    }

    static String langName(String code) {
        for (String[] l : TR_LANGS) if (l[0].equalsIgnoreCase(code)) return l[1];
        String p = trPrimary(code);
        for (String[] l : TR_LANGS) if (trPrimary(l[0]).equals(p)) return p.equals("zh") ? "Tiếng Trung" : l[1];
        try {
            String n = new Locale(p).getDisplayLanguage(new Locale("vi"));
            if (n != null && !n.isEmpty() && !n.equalsIgnoreCase(p)) return n.substring(0, 1).toUpperCase(Locale.ROOT) + n.substring(1);
        } catch (Exception ignored) { }
        return code.toUpperCase(Locale.ROOT);
    }

    String trTarget() { return sp.getString("trTarget", "vi"); }

    static String trHostOf(String url) {
        try { String h = Uri.parse(url).getHost(); return h == null ? "" : h.toLowerCase(Locale.ROOT); } catch (Exception e) { return ""; }
    }

    String trJs() {
        if (trJsCache == null) {
            try (java.io.InputStream in = getAssets().open("translate.js")) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                trJsCache = bo.toString("UTF-8").trim();
            } catch (Exception e) { trJsCache = ""; }
        }
        return trJsCache;
    }

    /** Địa chỉ dịch qua máy chủ Google (xx-yy-com.translate.goog). */
    static String trProxyUrl(String url, String tl) {
        try {
            Uri u = Uri.parse(url);
            String host = u.getHost();
            if (host == null || u.getPort() > 0 || host.matches("[0-9.]+") || host.contains(":")) throw new Exception();
            String h = host.toLowerCase(Locale.ROOT).replace("-", "--").replace(".", "-") + ".translate.goog";
            String path = u.getEncodedPath() == null || u.getEncodedPath().isEmpty() ? "/" : u.getEncodedPath();
            String q = u.getEncodedQuery();
            String extra = "_x_tr_sl=auto&_x_tr_tl=" + Uri.encode(tl) + "&_x_tr_hl=vi&_x_tr_pto=wapp";
            String f = u.getEncodedFragment();
            return "https://" + h + path + "?" + (q == null || q.isEmpty() ? "" : q + "&") + extra + (f == null ? "" : "#" + f);
        } catch (Exception e) {
            return "https://translate.google.com/translate?sl=auto&tl=" + Uri.encode(tl) + "&hl=vi&u=" + Uri.encode(url);
        }
    }

    void translateMenu() {
        if (cur == null) return;
        String url = currentUrl(cur);
        if (!url.startsWith("http")) { toast("Mở một trang web để dịch"); return; }
        final Tab t = cur;
        final String tl = trTarget();
        boolean proxied = trHostOf(url).endsWith(".translate.goog");
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        if (!proxied) {
            names.add("Dịch sang " + langName(tl));
            acts.add(() -> translateTo(t, tl));
        }
        names.add("Dịch sang ngôn ngữ khác…");
        acts.add(() -> pickTrTarget(code -> { if (trHostOf(currentUrl(t)).endsWith(".translate.goog")) openTrProxy(t, code); else translateTo(t, code); }));
        if (!proxied) {
            names.add("Mở bằng trang Google Dịch");
            acts.add(() -> openTrProxy(t, tl));
        }
        if (t.trLang != null || proxied) {
            names.add("Xem bản gốc");
            acts.add(() -> showOriginal(t));
        }
        new AlertDialog.Builder(this).setTitle("Dịch trang · Google Dịch")
                .setItems(names.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton("Đóng", null).show();
    }

    interface StrCb { void on(String s); }

    void pickTrTarget(StrCb cb) {
        String[] names = new String[TR_LANGS.length];
        int sel = 0;
        for (int i = 0; i < TR_LANGS.length; i++) { names[i] = TR_LANGS[i][1]; if (TR_LANGS[i][0].equals(trTarget())) sel = i; }
        new AlertDialog.Builder(this).setTitle("Dịch sang")
                .setSingleChoiceItems(names, sel, (d, w) -> {
                    d.dismiss();
                    sp.edit().putString("trTarget", TR_LANGS[w][0]).apply();
                    cb.on(TR_LANGS[w][0]);
                }).show();
    }

    void translateTo(Tab t, String tl) {
        String url = currentUrl(t);
        if (!url.startsWith("http")) return;
        hideTrBar();
        t.trLang = tl;
        t.trHost = trHostOf(url);
        if (t == cur) toast("Đang dịch sang " + langName(tl) + "…");
        engineTranslate(t, tl);
    }

    void onTranslateResult(Tab t, boolean ok) {
        if (t.trLang == null || ok) return;
        // trang chặn script dịch (chính sách bảo mật của trang): mở qua máy chủ Google Dịch
        if (t == cur) toast("Trang này không cho dịch trực tiếp, đang mở qua Google Dịch");
        openTrProxy(t, t.trLang);
    }

    void openTrProxy(Tab t, String tl) {
        String url = currentUrl(t);
        if (!url.startsWith("http")) return;
        hideTrBar();
        if (!trHostOf(url).endsWith(".translate.goog")) t.trOrig = url;
        else if (t.trOrig != null) url = t.trOrig;
        t.trLang = null;
        ensureWv(t).loadUrl(trProxyUrl(url, tl));
    }

    void showOriginal(Tab t) {
        String url = currentUrl(t);
        t.trLang = null;
        hideTrBar();
        if (trHostOf(url).endsWith(".translate.goog")) {
            if (t.trOrig != null) ensureWv(t).loadUrl(t.trOrig);
            else ensureWv(t).goBack();
            return;
        }
        engineTranslate(t, "");
    }

    /** Sau khi trang tải: tiếp tục dịch trên cùng trang web, tự dịch, hoặc đề nghị dịch. */
    void onPageLang(Tab t, String lang, boolean already) {
        String url = currentUrl(t);
        if (!url.startsWith("http")) return;
        String host = trHostOf(url);
        if (host.endsWith(".translate.goog")) return;
        if (t.trLang != null && host.equals(t.trHost)) {
            if (!already) engineTranslate(t, t.trLang);
            return;
        }
        t.trLang = null;
        if (t == cur) hideTrBar();
        String p = trPrimary(lang), tp = trPrimary(trTarget());
        if (p.isEmpty() || p.equals(tp) || p.equals("und") || p.equals("mul")) return;
        if (sp.getStringSet("trAlways", new HashSet<>()).contains(p)) { translateTo(t, trTarget()); return; }
        if (!sp.getBoolean("offerTranslate", true) || sp.getStringSet("trNever", new HashSet<>()).contains(p)
                || sp.getStringSet("trNoSite", new HashSet<>()).contains(baseHost(host))) return;
        if (t == cur) showTrBar(t, p);
    }

    final Runnable hideTrRun = this::hideTrBar;

    void showTrBar(Tab t, String p) {
        hideTrBar();
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(4), dp(4), dp(4));
        bar.setBackground(round(cSheet, 16));
        bar.setElevation(dp(6));
        TextView ic = label("文A", 15, cAccent, true);
        ic.setPadding(0, 0, dp(10), 0);
        bar.addView(ic);
        TextView msg = label("Trang bằng " + langName(p) + ". Dịch sang " + langName(trTarget()) + "?", 14, cText, false);
        msg.setMaxLines(2);
        bar.addView(msg, new LinearLayout.LayoutParams(0, -2, 1));
        TextView go = label("Dịch", 15, cAccent, true);
        go.setPadding(dp(12), dp(10), dp(12), dp(10));
        go.setOnClickListener(v -> translateTo(t, trTarget()));
        bar.addView(go);
        TextView more = label("⋮", 20, cHint, true);
        more.setPadding(dp(10), dp(6), dp(10), dp(6));
        more.setOnClickListener(v -> {
            ui.removeCallbacks(hideTrRun);
            String name = langName(p), site = baseHost(trHostOf(currentUrl(t)));
            String[] opts = {"Luôn dịch " + name, "Không bao giờ dịch " + name, "Không dịch trang " + site, "Đổi ngôn ngữ dịch sang…"};
            new AlertDialog.Builder(this).setItems(opts, (d, w) -> {
                if (w == 0) { addToSet("trAlways", p); translateTo(t, trTarget()); }
                else if (w == 1) { addToSet("trNever", p); hideTrBar(); }
                else if (w == 2) { addToSet("trNoSite", site); hideTrBar(); }
                else pickTrTarget(code -> translateTo(t, code));
            }).setOnDismissListener(d -> ui.postDelayed(hideTrRun, 8000)).show();
        });
        bar.addView(more);
        TextView x = label("✕", 16, cHint, false);
        x.setPadding(dp(10), dp(8), dp(12), dp(8));
        x.setOnClickListener(v -> hideTrBar());
        bar.addView(x);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        lp.setMargins(dp(10), 0, dp(10), dp(10));
        webHolder.addView(bar, lp);
        bar.setAlpha(0f);
        bar.setTranslationY(dp(20));
        bar.animate().alpha(1f).translationY(0).setDuration(200).start();
        trBar = bar;
        ui.postDelayed(hideTrRun, 12000);
    }

    void hideTrBar() {
        ui.removeCallbacks(hideTrRun);
        final View b = trBar;
        if (b == null) return;
        trBar = null;
        b.animate().alpha(0f).setDuration(150).withEndAction(() -> webHolder.removeView(b)).start();
    }

    void addToSet(String key, String v) {
        Set<String> set = new HashSet<>(sp.getStringSet(key, new HashSet<>()));
        set.add(v);
        sp.edit().putStringSet(key, set).apply();
    }

    void manageTrSet(String title, String key, boolean langs, TextView countView) {
        List<String> items = new ArrayList<>(sp.getStringSet(key, new HashSet<>()));
        if (items.isEmpty()) { toast("Danh sách trống"); return; }
        java.util.Collections.sort(items);
        String[] names = new String[items.size()];
        for (int i = 0; i < names.length; i++) names[i] = langs ? langName(items.get(i)) : items.get(i);
        boolean[] checked = new boolean[names.length];
        new AlertDialog.Builder(this).setTitle(title + " · chọn để xóa")
                .setMultiChoiceItems(names, checked, (d, w, c) -> checked[w] = c)
                .setPositiveButton("Xóa mục đã chọn", (d, w) -> {
                    Set<String> set = new HashSet<>(sp.getStringSet(key, new HashSet<>()));
                    for (int i = 0; i < checked.length; i++) if (checked[i]) set.remove(items.get(i));
                    sp.edit().putStringSet(key, set).apply();
                    countView.setText(set.size() + (langs ? " ngôn ngữ" : " trang"));
                })
                .setNegativeButton("Đóng", null).show();
    }

    void translateSettings(LinearLayout list) {
        section(list, "Dịch trang");
        TextView[] tgt = new TextView[1];
        tgt[0] = clickRow(list, "Dịch sang", langName(trTarget()) + " · dùng Google Dịch", () ->
                pickTrTarget(code -> tgt[0].setText(langName(code) + " · dùng Google Dịch")));
        switchRow(list, "Đề nghị dịch trang tiếng nước ngoài", "Hiện thanh hỏi dịch khi trang không cùng ngôn ngữ của bạn", "offerTranslate", true, null);
        TextView[] al = new TextView[1], nv = new TextView[1], ns = new TextView[1];
        al[0] = clickRow(list, "Ngôn ngữ luôn tự dịch", sp.getStringSet("trAlways", new HashSet<>()).size() + " ngôn ngữ",
                () -> manageTrSet("Luôn tự dịch", "trAlways", true, al[0]));
        nv[0] = clickRow(list, "Ngôn ngữ không bao giờ dịch", sp.getStringSet("trNever", new HashSet<>()).size() + " ngôn ngữ",
                () -> manageTrSet("Không bao giờ dịch", "trNever", true, nv[0]));
        ns[0] = clickRow(list, "Trang không dịch", sp.getStringSet("trNoSite", new HashSet<>()).size() + " trang",
                () -> manageTrSet("Trang không dịch", "trNoSite", false, ns[0]));
    }

    void engineTranslate(Tab t, String tl) {
        try {
            if (t.wv != null && t.wv.port != null) {
                t.wv.port.postMessage(new JSONObject().put("cmd", "translate").put("code", trJs() + "(" + JSONObject.quote(tl) + ")"));
                return;
            }
        } catch (Exception ignored) { }
        if (!tl.isEmpty()) openTrProxy(t, tl); else if (t.wv != null) t.wv.reload();
    }

    boolean handleIntent(Intent i) {
        if (i == null) return false;
        String a = i.getAction();
        String url = null;
        if (Intent.ACTION_VIEW.equals(a) && i.getData() != null) url = i.getDataString();
        else if (Intent.ACTION_WEB_SEARCH.equals(a)) { String q = i.getStringExtra("query"); if (q != null) url = toUrl(q); }
        else if (Intent.ACTION_SEND.equals(a)) { String q = i.getStringExtra(Intent.EXTRA_TEXT); if (q != null) url = toUrl(extractUrl(q)); }
        else if (Intent.ACTION_PROCESS_TEXT.equals(a)) { CharSequence q = i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT); if (q != null) url = toUrl(q.toString()); }
        if (url == null) return false;
        Tab t = newTab(url, false, true);
        t.external = true;
        i.setAction(null);
        return true;
    }

    // ======================================================================
    // WebView
    // ======================================================================













    // ======================================================================
    // Điều hướng
    // ======================================================================

    String homeUrl() {
        String h = sp.getString("homeUrl", "");
        return h.isEmpty() ? HOME : h;
    }

    static boolean isHome(String u) { return u != null && u.startsWith(HOME) && !u.startsWith(HOME + "reader"); }



    String toUrl(String in) {
        String s = in.trim();
        if (s.isEmpty()) return homeUrl();
        String low = s.toLowerCase(Locale.ROOT);
        if (low.matches("^(https?|about|data|file|content):.*")) return s;
        if (!s.contains(" ") && (low.matches("^[\\w.-]+\\.[a-z]{2,}(:\\d+)?([/?#].*)?$")
                || low.matches("^(localhost|\\d{1,3}(\\.\\d{1,3}){3})(:\\d+)?([/?#].*)?$"))) {
            return (low.startsWith("localhost") || low.matches("^\\d.*") ? "http://" : "https://") + s;
        }
        int e = Math.max(0, Math.min(sp.getInt("engine", 0), ENGINE_URLS.length - 1));
        try { return ENGINE_URLS[e] + URLEncoder.encode(s, "UTF-8"); } catch (Exception ex) { return ENGINE_URLS[e] + s; }
    }

    static String extractUrl(String text) {
        Matcher m = Pattern.compile("https?://\\S+").matcher(text);
        return m.find() ? m.group() : text;
    }

    static String displayUrl(String u) {
        if (u == null) return "";
        if (u.startsWith(HOME + "reader")) return "Chế độ đọc";
        String s = u.replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
        if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    static String baseHost(String h) {
        if (h == null) return "";
        h = h.toLowerCase(Locale.ROOT);
        return h.startsWith("www.") ? h.substring(4) : h;
    }

    void openExternal(String url, boolean gesture) {
        try {
            Intent i;
            if (url.startsWith("intent:")) {
                i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
                i.addCategory(Intent.CATEGORY_BROWSABLE);
                i.setComponent(null);
                i.setSelector(null);
            } else {
                i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                i.addCategory(Intent.CATEGORY_BROWSABLE);
            }
            final Intent fi = i;
            String low = url.toLowerCase(Locale.ROOT);
            if (low.startsWith("tel:") || low.startsWith("mailto:") || low.startsWith("sms:")) { tryStart(fi, url); return; }
            if (!gesture && cur != null && cur.navCount > 0 && sp.getBoolean("blockPopups", true)) return; // chuyển hướng tự động sang app khác
            new AlertDialog.Builder(this)
                    .setTitle("Mở bằng ứng dụng khác?")
                    .setMessage("Trang này muốn mở một ứng dụng bên ngoài.")
                    .setPositiveButton("Mở", (d, w) -> tryStart(fi, url))
                    .setNegativeButton("Hủy", null)
                    .show();
        } catch (Exception e) {
            toast("Không mở được liên kết");
        }
    }

    void tryStart(Intent i, String url) {
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            String fb = i.getStringExtra("browser_fallback_url");
            if (fb != null && cur != null) { ensureWv(cur).loadUrl(fb); return; }
            String pkg = i.getPackage();
            if (pkg != null) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg))); return; }
                catch (Exception ignored) { }
            }
            toast("Không có ứng dụng để mở liên kết này");
        } catch (Exception e) {
            toast("Không mở được liên kết");
        }
    }

    // ======================================================================
    // Gợi ý khi gõ địa chỉ
    // ======================================================================

    void showSuggest(String q) {
        suggestList.removeAllViews();
        if (q.trim().isEmpty()) { hideSuggest(); return; }
        suggestScroll.setVisibility(View.VISIBLE);
        addSuggestRow(R.drawable.ic_search, q, "Tìm với " + ENGINE_NAMES[Math.max(0, Math.min(sp.getInt("engine", 0), 3))], () -> loadInput(q));
        final String qq = q;
        new Thread(() -> {
            List<String[]> r = db.suggest(qq);
            ui.post(() -> {
                if (!urlEdit.hasFocus() || !urlEdit.getText().toString().equals(qq)) return;
                for (String[] x : r) addSuggestRow(R.drawable.ic_history, TextUtils.isEmpty(x[0]) ? x[1] : x[0], displayUrl(x[1]), () -> loadInput(x[1]));
            });
        }).start();
    }

    void addSuggestRow(int icon, String title, String sub, Runnable click) {
        LinearLayout row = listRow(icon, null, title, sub);
        row.setOnClickListener(v -> click.run());
        if (urlBottom()) suggestList.addView(row, 0); else suggestList.addView(row);
    }

    boolean urlBottom() { return sp.getBoolean("urlBottom", false); }

    /** Đặt thanh địa chỉ ở trên hoặc ở dưới (kiểu iPhone). */
    void applyBarPosition() {
        boolean b = urlBottom();
        main.removeAllViews();
        LinearLayout.LayoutParams w = new LinearLayout.LayoutParams(-1, -2);
        if (!b) {
            main.addView(topBar, w);
            main.addView(findBar, new LinearLayout.LayoutParams(-1, -2));
            main.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
            main.addView(bottomBar, new LinearLayout.LayoutParams(-1, -2));
            topBar.setPadding(dp(8), dp(4), dp(4), dp(4));
        } else {
            main.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
            main.addView(findBar, new LinearLayout.LayoutParams(-1, -2));
            main.addView(topBar, w);
            main.addView(bottomBar, new LinearLayout.LayoutParams(-1, -2));
            topBar.setPadding(dp(8), dp(5), dp(4), dp(1));
        }
        FrameLayout.LayoutParams plp = (FrameLayout.LayoutParams) progress.getLayoutParams();
        plp.gravity = b ? Gravity.BOTTOM : Gravity.TOP;
        plp.topMargin = b ? 0 : -dp(1);
        plp.bottomMargin = b ? -dp(1) : 0;
        progress.setLayoutParams(plp);
        suggestList.setGravity(b ? Gravity.BOTTOM : Gravity.TOP);
    }

    void setUrlBottom(boolean on) {
        sp.edit().putBoolean("urlBottom", on).apply();
        clearUrlFocus();
        applyBarPosition();
        toast(on ? "Thanh địa chỉ ở dưới" : "Thanh địa chỉ ở trên");
    }

    void hideSuggest() {
        suggestScroll.setVisibility(View.GONE);
        suggestList.removeAllViews();
    }

    void clearUrlFocus() {
        hideKeyboard();
        urlEdit.clearFocus();
        hideSuggest();
        root.requestFocus();
    }

    void hideKeyboard() {
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        View f = getCurrentFocus();
        if (im != null && f != null) im.hideSoftInputFromWindow(f.getWindowToken(), 0);
    }

    // ======================================================================
    // Trang chủ & chế độ đọc
    // ======================================================================

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    static String hex(int c) { return String.format("#%06X", c & 0xFFFFFF); }

    static final int[] TILE_COLORS = {0xFF2563EB, 0xFFDC2626, 0xFF16A34A, 0xFFD97706, 0xFF7C3AED, 0xFFDB2777, 0xFF0891B2, 0xFF4B5563, 0xFF65A30D, 0xFFEA580C};

    static String homeTpl;

    String homeHtml() {
        if (homeTpl == null) {
            try (java.io.InputStream in = getAssets().open("home.html")) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                homeTpl = bo.toString("UTF-8");
            } catch (Exception e) { homeTpl = "<html><body>Trang chủ</body></html>"; }
        }
        StringBuilder tiles = new StringBuilder();
        List<String[]> dials = db.dials();
        int i = 0;
        for (String[] x : dials) {
            String title = TextUtils.isEmpty(x[0]) ? displayUrl(x[1]) : x[0];
            String letter = title.isEmpty() ? "?" : title.substring(0, title.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
            int col = TILE_COLORS[Math.abs(x[1].hashCode()) % TILE_COLORS.length];
            String host = Uri.parse(x[1]).getHost();
            tiles.append("<a class=t href=\"").append(esc(x[1])).append("\" style=\"animation-delay:").append(String.format(Locale.US, "%.2f", i * 0.04)).append("s\">")
                    .append("<div class=\"ic glass\"><div class=l style=\"background:").append(hex(col)).append("\">").append(esc(letter)).append("</div>");
            if (host != null) tiles.append("<img alt=\"\" src=\"https://www.google.com/s2/favicons?domain=").append(esc(host)).append("&amp;sz=128\" onerror=\"this.remove()\">");
            tiles.append("</div><div class=n>").append(esc(title)).append("</div></a>");
            i++;
        }
        long total = blockedTotal.get();
        double mb = total * 0.035;
        String saved = mb >= 1024 ? String.format(Locale.US, "%.1f GB", mb / 1024) : String.format(Locale.US, "%.0f MB", mb);
        boolean vpn = sp.getBoolean("vpn", false);
        String engine = ENGINE_NAMES[Math.max(0, Math.min(sp.getInt("engine", 0), ENGINE_NAMES.length - 1))];
        return homeTpl
                .replace("{{THEME}}", dark ? "dark" : "light")
                .replace("{{HOME}}", HOME)
                .replace("{{ENGINE}}", engine)
                .replace("{{TILES}}", tiles.toString())
                .replace("{{ADD_DELAY}}", String.format(Locale.US, "%.2f", i * 0.04))
                .replace("{{BLOCKED}}", String.format(Locale.US, "%,d", total).replace(',', '.'))
                .replace("{{SAVED}}", saved.replace('.', ','))
                .replace("{{VPN_CLASS}}", vpn ? "on" : "")
                .replace("{{VPN_TEXT}}", vpn ? "Đang bật · DNS mã hóa" : "Đang tắt · chạm để bật");
    }



    // ======================================================================
    // Nhấn giữ: liên kết / hình ảnh
    // ======================================================================


    void linkMenu(Tab t, String link, String img) {
        List<String> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        boolean onHome = isHome(currentUrl(t));
        if (link != null && !link.startsWith("javascript:")) {
            if (onHome && db.isDial(link)) {
                items.add("Sửa ô truy cập nhanh"); acts.add(() -> showDialAdd(link, null));
                items.add("Xóa khỏi trang chủ"); acts.add(() -> { db.deleteDial(link); if (cur.wv != null) cur.wv.reload(); });
            }
            items.add("Mở trong tab mới"); acts.add(() -> newTab(link, t.incognito, true));
            items.add("Mở trong tab nền"); acts.add(() -> newTab(link, t.incognito, false));
            if (!t.incognito) { items.add("Mở trong tab ẩn danh"); acts.add(() -> newTab(link, true, true)); }
            items.add("Sao chép liên kết"); acts.add(() -> copy(link));
            items.add("Chia sẻ liên kết"); acts.add(() -> share(link, null));
            items.add("Tải xuống liên kết"); acts.add(() -> askDownload(link, mobileUA, null, null));
        }
        if (img != null && !(onHome && link != null) && (img.startsWith("http") || img.startsWith("data:"))) {
            items.add("Xem hình ảnh trong tab mới"); acts.add(() -> newTab(img, t.incognito, true));
            items.add("Tải hình ảnh"); acts.add(() -> askDownload(img, mobileUA, null, "image/*"));
            if (img.startsWith("http")) { items.add("Sao chép địa chỉ hình ảnh"); acts.add(() -> copy(img)); }
        }
        if (items.isEmpty()) return;
        String title = link != null ? link : img;
        if (title.length() > 120) title = title.substring(0, 120) + "…";
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .show();
    }

    void copy(String s) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("url", s));
        if (Build.VERSION.SDK_INT < 33) toast("Đã sao chép");
    }

    void share(String url, String title) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, url);
        if (title != null) i.putExtra(Intent.EXTRA_SUBJECT, title);
        startActivity(Intent.createChooser(i, "Chia sẻ"));
    }

    // ======================================================================
    // Tải xuống
    // ======================================================================




    // ======================================================================
    // Bảng chọn dạng tấm trượt (bottom sheet)
    // ======================================================================

    Dialog sheet(View content) {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cSheet);
        float r = dp(22);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        content.setBackground(bg);
        d.setContentView(content);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
        }
        return d;
    }

    View handle() {
        View h = new View(this);
        h.setBackground(round(cLine, 3));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(5));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(6);
        h.setLayoutParams(lp);
        return h;
    }

    LinearLayout vbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    TextView label(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    LinearLayout listRow(int icon, Bitmap bmp, String title, String sub) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(10), dp(10), dp(10));
        row.setBackground(ripple(false));
        ImageView iv = new ImageView(this);
        if (bmp != null) iv.setImageBitmap(bmp);
        else { iv.setImageResource(icon); iv.setColorFilter(cHint); }
        row.addView(iv, new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout txt = vbox();
        txt.setPadding(dp(16), 0, dp(8), 0);
        TextView a = label(title, 15, cText, false);
        a.setSingleLine(true);
        a.setEllipsize(TextUtils.TruncateAt.END);
        txt.addView(a);
        if (sub != null && !sub.isEmpty()) {
            TextView b = label(sub, 12, cHint, false);
            b.setSingleLine(true);
            b.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            txt.addView(b);
        }
        row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    ScrollView limitedScroll(View child, int maxFrac) {
        ScrollView sv = new ScrollView(this) {
            @Override protected void onMeasure(int w, int h) {
                int max = getResources().getDisplayMetrics().heightPixels * maxFrac / 100;
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(max, View.MeasureSpec.AT_MOST));
            }
        };
        sv.addView(child);
        return sv;
    }

    // ---------- Menu chính ----------
    void showMenu() {
        if (cur == null) return;
        final String url = currentUrl(cur);
        final boolean web = url.startsWith("http") && !isHome(url);
        final boolean bm = web && db.isBookmarked(url);
        LinearLayout box = vbox();
        box.addView(handle());
        final Dialog[] dlg = new Dialog[1];

        // ---- 2 nút bật/tắt nhanh ----
        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        quick.setPadding(dp(14), dp(4), dp(14), dp(8));
        final View[] adCard = new View[1], vpnCard = new View[1];
        Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            boolean ad = sp.getBoolean("adblock", true);
            boolean vpn = sp.getBoolean("vpn", false);
            String adSub;
            if (!ad) adSub = "Đang tắt";
            else if (cur != null && cur.allowAds) adSub = "Đã tắt trên trang này";
            else adSub = "Đang bật · chặn " + (cur != null ? cur.blocked.get() : 0) + " mục";
            styleQuick(adCard[0], R.drawable.ic_shield, "Chặn quảng cáo", adSub, ad, 0xFF16A34A);
            styleQuick(vpnCard[0], R.drawable.ic_vpn, "Chống chặn web", vpn ? "Đang bật · DNS mã hóa" : "Đang tắt", vpn, 0xFF7C3AED);
        };
        adCard[0] = quickCard(v -> {
            boolean on = !sp.getBoolean("adblock", true);
            sp.edit().putBoolean("adblock", on).apply(); sendCfg();
            toast(on ? "Đã bật chặn quảng cáo" : "Đã tắt chặn quảng cáo");
            if (cur != null && cur.wv != null && !isHome(currentUrl(cur))) cur.wv.reload();
            updateShield();
            refresh[0].run();
        });
        vpnCard[0] = quickCard(v -> setVpn(!sp.getBoolean("vpn", false)));
        adCard[0].setOnLongClickListener(v -> { dlg[0].dismiss(); showShieldDialog(); return true; });
        vpnCard[0].setOnLongClickListener(v -> { dlg[0].dismiss(); showSettings(); return true; });
        LinearLayout.LayoutParams q1 = new LinearLayout.LayoutParams(0, -2, 1);
        LinearLayout.LayoutParams q2 = new LinearLayout.LayoutParams(0, -2, 1);
        q2.leftMargin = dp(10);
        quick.addView(adCard[0], q1);
        quick.addView(vpnCard[0], q2);
        box.addView(quick);
        refresh[0].run();
        menuRefresh = refresh[0];
        View sep = new View(this);
        sep.setBackgroundColor(cLine);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, dp(1));
        sl.setMargins(dp(20), dp(4), dp(20), dp(2));
        box.addView(sep, sl);

        Object[][] items = {
                {R.drawable.ic_bookmark, "Dấu trang", (Runnable) this::showBookmarks},
                {R.drawable.ic_history, "Lịch sử", (Runnable) this::showHistory},
                {R.drawable.ic_lock, "Mật khẩu", (Runnable) this::showPasswords},
                {R.drawable.ic_download, "Tải xuống", (Runnable) () -> {
                    showDownloads();
                }},
                {bm ? R.drawable.ic_star : R.drawable.ic_star_border, bm ? "Bỏ dấu trang" : "Thêm dấu trang", (Runnable) () -> {
                    if (!web) { toast("Không thể lưu trang này"); return; }
                    if (bm) { db.deleteBookmark(url); toast("Đã bỏ dấu trang"); }
                    else { db.addBookmark(cur.title == null || cur.title.isEmpty() ? displayUrl(url) : cur.title, url); toast("Đã thêm dấu trang"); }
                }},
                {R.drawable.ic_add, "Tab mới", (Runnable) () -> newTab(null, false, true)},
                {R.drawable.ic_incognito, "Tab ẩn danh", (Runnable) () -> newTab(null, true, true)},
                {R.drawable.ic_search, "Tìm trong trang", (Runnable) this::openFind},
                {R.drawable.ic_desktop, cur.desktop ? "Bản di động" : "Bản máy tính", (Runnable) this::toggleDesktop},
                {R.drawable.ic_share, "Chia sẻ", (Runnable) () -> { if (web) share(url, cur.title); }},
                {R.drawable.ic_translate, "Dịch trang", (Runnable) this::translateMenu},
                {R.drawable.ic_reader, "Chế độ đọc", (Runnable) () -> { if (web) openReader(); }},
                {R.drawable.ic_textsize, "Cỡ chữ", (Runnable) this::showTextSize},
                {urlBottom() ? R.drawable.ic_up : R.drawable.ic_down, urlBottom() ? "Địa chỉ lên trên" : "Địa chỉ xuống dưới", (Runnable) () -> setUrlBottom(!urlBottom())},
                {R.drawable.ic_pin, "Ghim trang chủ", (Runnable) () -> { if (web) showDialAdd(null, url); }},
                {R.drawable.ic_addbox, "Thêm vào MH chính", (Runnable) this::addShortcut},
                {R.drawable.ic_print, "Lưu PDF / In", (Runnable) this::printPage},
                {dark ? R.drawable.ic_sun : R.drawable.ic_moon, dark ? "Giao diện sáng" : "Giao diện tối", (Runnable) () -> {
                    sp.edit().putInt("theme", dark ? 1 : 2).apply();
                    saveTabs();
                    recreate();
                }},
                {R.drawable.ic_settings, "Cài đặt", (Runnable) this::showSettings},
                {R.drawable.ic_exit, "Thoát", (Runnable) () -> {
                    saveTabs();
                    if (sp.getBoolean("clearOnExit", false)) {
                        clearAllData(true, true, true, false);
                        wipeOnExit = true;
                        sp.edit().putString("tabs", "[]").apply();
                    }
                    finishAndRemoveTask();
                }},
        };

        LinearLayout row = null;
        for (int i = 0; i < items.length; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(dp(8), 0, dp(8), 0);
                box.addView(row);
            }
            final Object[] it = items[i];
            LinearLayout cell = vbox();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(dp(2), dp(12), dp(2), dp(10));
            cell.setBackground(ripple(false));
            ImageView iv = new ImageView(this);
            iv.setImageResource((Integer) it[0]);
            iv.setColorFilter(it[0].equals(R.drawable.ic_star) ? 0xFFF59E0B
                    : (it[0].equals(R.drawable.ic_vpn) && sp.getBoolean("vpn", false)) ? 0xFF10B981 : cText);
            cell.addView(iv, new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView tv = label((String) it[1], 11.5f, cText, false);
            tv.setGravity(Gravity.CENTER);
            tv.setMaxLines(2);
            tv.setPadding(0, dp(6), 0, 0);
            cell.addView(tv);
            cell.setOnClickListener(v -> { dlg[0].dismiss(); ((Runnable) it[2]).run(); });
            row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
        }
        for (int k = items.length % 4; k != 0 && k < 4; k++) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        View pad = new View(this);
        box.addView(pad, new LinearLayout.LayoutParams(1, dp(12)));
        dlg[0] = sheet(box);
        dlg[0].setOnDismissListener(d -> menuRefresh = null);
    }

    Runnable menuRefresh;

    View quickCard(View.OnClickListener l) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(12), dp(12), dp(10), dp(12));
        c.setForeground(ripple(false));
        c.setOnClickListener(l);
        ImageView ic = new ImageView(this);
        ic.setScaleType(ImageView.ScaleType.CENTER);
        c.addView(ic, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout tx = vbox();
        tx.setPadding(dp(10), 0, 0, 0);
        TextView t = label("", 14, cText, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        TextView sub = label("", 11.5f, cHint, false);
        sub.setMaxLines(2);
        tx.addView(t);
        tx.addView(sub);
        c.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        return c;
    }

    void styleQuick(View v, int icon, String title, String sub, boolean on, int color) {
        LinearLayout c = (LinearLayout) v;
        GradientDrawable bg = round(on ? (color & 0x00FFFFFF) | (dark ? 0x33000000 : 0x1F000000) : (dark ? 0xFF2A2C31 : 0xFFF1F3F6), 18);
        if (on) bg.setStroke(dp(1.5f), (color & 0x00FFFFFF) | 0x99000000);
        c.setBackground(bg);
        ImageView ic = (ImageView) c.getChildAt(0);
        ic.setImageResource(icon);
        ic.setColorFilter(on ? Color.WHITE : cHint);
        GradientDrawable circ = new GradientDrawable();
        circ.setShape(GradientDrawable.OVAL);
        circ.setColor(on ? color : (dark ? 0xFF3A3D44 : 0xFFDDE1E7));
        ic.setBackground(circ);
        LinearLayout tx = (LinearLayout) c.getChildAt(1);
        ((TextView) tx.getChildAt(0)).setText(title);
        TextView st = (TextView) tx.getChildAt(1);
        st.setText(sub);
        st.setTextColor(on ? (dark ? 0xFFE5E7EB : (color & 0x00FFFFFF) | 0xFF000000) : cHint);
    }


    void openFind() {
        if (cur == null || cur.wv == null) return;
        topBar.setVisibility(View.GONE);
        findBar.setVisibility(View.VISIBLE);
        findEdit.setText("");
        findCount.setText("");
        findEdit.requestFocus();
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        findEdit.postDelayed(() -> im.showSoftInput(findEdit, 0), 100);
    }

    void closeFind() {
        hideKeyboard();
        findBar.setVisibility(View.GONE);
        topBar.setVisibility(View.VISIBLE);
        if (cur != null && cur.wv != null) cur.wv.clearMatches();
    }

    void showTextSize() {
        LinearLayout box = vbox();
        box.addView(handle());
        box.setPadding(dp(20), 0, dp(20), dp(24));
        int z = sp.getInt("textZoom", 100);
        TextView t = label("Cỡ chữ: " + z + "%", 16, cText, true);
        t.setPadding(0, dp(8), 0, dp(8));
        box.addView(t);
        SeekBar sb = new SeekBar(this);
        sb.setMax(15); // 50..200
        sb.setProgress((z - 50) / 10);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                int v = 50 + p * 10;
                t.setText("Cỡ chữ: " + v + "%");
                sp.edit().putInt("textZoom", v).apply();
                applyFontSize(v);
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        box.addView(sb);
        sheet(box);
    }


    void addShortcut() {
        if (cur == null) return;
        String url = currentUrl(cur);
        if (!url.startsWith("http") || isHome(url)) { toast("Không thể thêm trang này"); return; }
        if (Build.VERSION.SDK_INT < 26) { toast("Cần Android 8 trở lên"); return; }
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) { toast("Màn hình chính không hỗ trợ"); return; }
        String title = cur.title == null || cur.title.isEmpty() ? displayUrl(url) : cur.title;
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url), this, MainActivity.class);
        ShortcutInfo si = new ShortcutInfo.Builder(this, "s" + url.hashCode())
                .setShortLabel(title.length() > 24 ? title.substring(0, 24) : title)
                .setIcon(Icon.createWithBitmap(shortcutIcon(cur.icon, title)))
                .setIntent(i)
                .build();
        sm.requestPinShortcut(si, null);
    }

    Bitmap shortcutIcon(Bitmap fav, String title) {
        int s = dp(48);
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (fav != null && fav.getWidth() >= 32) {
            p.setColor(Color.WHITE);
            c.drawOval(new RectF(0, 0, s, s), p);
            int pad = s / 5;
            c.drawBitmap(Bitmap.createScaledBitmap(fav, s - 2 * pad, s - 2 * pad, true), pad, pad, new Paint(Paint.FILTER_BITMAP_FLAG));
        } else {
            p.setColor(TILE_COLORS[Math.abs(title.hashCode()) % TILE_COLORS.length]);
            c.drawOval(new RectF(0, 0, s, s), p);
            p.setColor(Color.WHITE);
            p.setTextSize(s * 0.48f);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextAlign(Paint.Align.CENTER);
            String l = title.isEmpty() ? "?" : title.substring(0, 1).toUpperCase(Locale.ROOT);
            c.drawText(l, s / 2f, s / 2f - (p.descent() + p.ascent()) / 2, p);
        }
        return b;
    }

    // ---------- Truy cập nhanh ----------
    void showDialAdd(String editUrl, String presetUrl) {
        LinearLayout box = vbox();
        box.setPadding(dp(20), dp(8), dp(20), 0);
        EditText name = new EditText(this);
        name.setHint("Tên");
        name.setSingleLine(true);
        EditText addr = new EditText(this);
        addr.setHint("Địa chỉ (vd: vnexpress.net)");
        addr.setSingleLine(true);
        addr.setInputType(InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_CLASS_TEXT);
        if (editUrl != null) {
            addr.setText(editUrl);
            for (String[] x : db.dials()) if (x[1].equals(editUrl)) name.setText(x[0]);
        } else if (presetUrl != null) {
            addr.setText(presetUrl);
            name.setText(cur != null && cur.title != null ? cur.title : "");
        }
        box.addView(name);
        box.addView(addr);
        new AlertDialog.Builder(this)
                .setTitle(editUrl != null ? "Sửa ô truy cập nhanh" : "Thêm vào trang chủ")
                .setView(box)
                .setPositiveButton("Lưu", (d, w) -> {
                    String a = addr.getText().toString().trim();
                    if (a.isEmpty()) return;
                    String u = toUrl(a);
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) n = displayUrl(u);
                    if (editUrl != null) db.updateDial(editUrl, n, u); else db.addDial(n, u);
                    if (cur != null && cur.wv != null && isHome(currentUrl(cur))) cur.wv.reload();
                    else toast("Đã ghim vào trang chủ");
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    // ---------- Màn hình tab dạng thẻ lớn ----------
    FrameLayout tabsView;
    boolean gridIncognito;



    void showTabs() {
        if (cur != null) captureThumb(cur);
        gridIncognito = cur != null && cur.incognito;
        if (tabsView == null) {
            tabsView = new FrameLayout(this);
            tabsView.setClickable(true);
            root.addView(tabsView, new FrameLayout.LayoutParams(-1, -1));
        }
        tabsView.setVisibility(View.VISIBLE);
        tabsView.setAlpha(0f);
        tabsView.animate().alpha(1f).setDuration(160).start();
        buildTabGrid();
        hideKeyboard();
        if (Build.VERSION.SDK_INT >= 26) ui.postDelayed(() -> { if (tabsShown()) buildTabGrid(); }, 120);
    }

    void hideTabs() {
        if (tabsView == null || tabsView.getVisibility() != View.VISIBLE) return;
        tabsView.animate().alpha(0f).setDuration(140).withEndAction(() -> {
            tabsView.setVisibility(View.GONE);
            tabsView.removeAllViews();
        }).start();
        applyBarColors();
    }

    boolean tabsShown() { return tabsView != null && tabsView.getVisibility() == View.VISIBLE; }

    ImageView circleBtn(int icon, int size, int bg, int fg) {
        ImageView b = new ImageView(this);
        b.setImageResource(icon);
        b.setColorFilter(fg);
        b.setScaleType(ImageView.ScaleType.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(bg);
        b.setBackground(g);
        b.setForeground(ripple(true));
        b.setElevation(dp(3));
        return b;
    }

    void buildTabGrid() {
        tabsView.removeAllViews();
        boolean inc = gridIncognito;
        int screenBg = inc ? 0xFF17132A : (dark ? 0xFF0F1013 : 0xFFE9ECF1);
        tabsView.setBackgroundColor(screenBg);
        paintSystemBars(screenBg, !dark && !inc);
        int btnBg = inc ? 0xFF2E2748 : (dark ? 0xFF2A2C31 : 0xFFFFFFFF);
        int btnFg = inc || dark ? 0xFFF1F1F4 : 0xFF1F2329;

        List<Tab> list = new ArrayList<>();
        for (Tab t : tabs) if (t.incognito == inc) list.add(t);

        // ---- lưới thẻ ----
        int W = getResources().getDisplayMetrics().widthPixels;
        int side = dp(14), gap = dp(12);
        int cardW = (W - side * 2 - gap) / 2;
        int cardH = Math.round(cardW * 1.3f);

        LinearLayout grid = vbox();
        grid.setPadding(side, dp(76), side, dp(130));
        LinearLayout row = null;
        for (int i = 0; i < list.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                rlp.bottomMargin = gap;
                grid.addView(row, rlp);
            }
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(cardW, cardH);
            if (i % 2 == 1) clp.leftMargin = gap;
            row.addView(tabCard(list.get(i), cardW), clp);
        }
        if (list.isEmpty()) {
            LinearLayout e = vbox();
            e.setGravity(Gravity.CENTER_HORIZONTAL);
            e.setPadding(dp(32), dp(150), dp(32), 0);
            ImageView ic = new ImageView(this);
            ic.setImageResource(inc ? R.drawable.ic_incognito : R.drawable.ic_tabs);
            ic.setColorFilter(inc ? 0xFFC4B5FD : cHint);
            e.addView(ic, new LinearLayout.LayoutParams(dp(56), dp(56)));
            TextView t1 = label(inc ? "Chế độ ẩn danh" : "Không có tab nào", 20, inc ? Color.WHITE : cText, true);
            t1.setPadding(0, dp(16), 0, dp(8));
            e.addView(t1);
            TextView t2 = label(inc ? "Trang bạn xem trong tab ẩn danh sẽ không lưu vào lịch sử và dữ liệu biểu mẫu. Nhấn + để mở tab ẩn danh."
                    : "Nhấn + để mở tab mới.", 14, inc ? 0xFFB9B3CC : cHint, false);
            t2.setGravity(Gravity.CENTER);
            e.addView(t2);
            grid.addView(e);
        }
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(grid);
        tabsView.addView(sv, new FrameLayout.LayoutParams(-1, -1));

        // ---- nút trên cùng ----
        ImageView back = circleBtn(R.drawable.ic_back, 0, btnBg, btnFg);
        back.setOnClickListener(v -> hideTabs());
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.TOP | Gravity.START);
        blp.setMargins(dp(14), dp(12), 0, 0);
        tabsView.addView(back, blp);

        TextView title = label((inc ? "Tab ẩn danh · " : "Tab · ") + list.size(), 17, inc ? Color.WHITE : cText, true);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-2, dp(52), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        tlp.topMargin = dp(12);
        title.setGravity(Gravity.CENTER_VERTICAL);
        tabsView.addView(title, tlp);

        ImageView more = circleBtn(R.drawable.ic_menu, 0, btnBg, btnFg);
        more.setOnClickListener(v -> {
            String[] items = {inc ? "Đóng tất cả tab ẩn danh" : "Đóng tất cả tab", "Mở tab mới", "Mở tab ẩn danh"};
            new AlertDialog.Builder(this).setItems(items, (d, w) -> {
                if (w == 0) {
                    new AlertDialog.Builder(this).setMessage(items[0] + "?")
                            .setPositiveButton("Đóng", (d2, w2) -> closeGroup(inc))
                            .setNegativeButton("Hủy", null).show();
                } else { hideTabs(); newTab(null, w == 2, true); }
            }).show();
        });
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.TOP | Gravity.END);
        mlp.setMargins(0, dp(12), dp(14), 0);
        tabsView.addView(more, mlp);

        // ---- thanh dưới: chuyển nhóm tab + nút thêm ----
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(6), dp(6), dp(6), dp(6));
        pill.setBackground(round(btnBg, 34));
        pill.setElevation(dp(4));
        int normalCount = 0, incCount = 0;
        for (Tab t : tabs) if (t.incognito) incCount++; else normalCount++;
        pill.addView(segment(R.drawable.ic_tabs, String.valueOf(normalCount), !inc, btnFg, inc, () -> { gridIncognito = false; buildTabGrid(); }));
        pill.addView(segment(R.drawable.ic_incognito, incCount > 0 ? String.valueOf(incCount) : "", inc, btnFg, inc, () -> { gridIncognito = true; buildTabGrid(); }));
        bottom.addView(pill);
        ImageView add = circleBtn(R.drawable.ic_add, 0, inc ? 0xFF7C3AED : cAccent, Color.WHITE);
        add.setScaleX(1.0f);
        add.setOnClickListener(v -> { hideTabs(); newTab(null, inc, true); });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(64), dp(64));
        alp.leftMargin = dp(16);
        bottom.addView(add, alp);
        FrameLayout.LayoutParams bot = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bot.bottomMargin = dp(26);
        tabsView.addView(bottom, bot);

        // cuộn tới tab đang mở
        if (cur != null && cur.incognito == inc) {
            int idx = list.indexOf(cur);
            if (idx >= 2) sv.post(() -> sv.scrollTo(0, (idx / 2) * (cardH + gap) - dp(40)));
        }
    }

    View segment(int icon, String count, boolean selected, int fg, boolean inc, Runnable click) {
        FrameLayout f = new FrameLayout(this);
        if (selected) f.setBackground(round(inc ? 0xFF4C3F78 : (dark ? 0xFF3A3D44 : 0xFFE3E7EE), 28));
        f.setForeground(ripple(true));
        f.setOnClickListener(v -> { if (!selected) click.run(); });
        if (icon == R.drawable.ic_tabs) {
            TextView t = label(count, 13, fg, true);
            t.setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable();
            g.setStroke(dp(2), fg);
            g.setCornerRadius(dp(6));
            t.setBackground(g);
            f.addView(t, new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        } else {
            ImageView iv = new ImageView(this);
            iv.setImageResource(icon);
            iv.setColorFilter(fg);
            iv.setScaleType(ImageView.ScaleType.CENTER);
            f.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            if (!count.isEmpty()) {
                TextView b = label(count, 10, Color.WHITE, true);
                b.setGravity(Gravity.CENTER);
                b.setBackground(round(0xFF7C3AED, 9));
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP | Gravity.END);
                lp.setMargins(0, dp(6), dp(10), 0);
                f.addView(b, lp);
            }
        }
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(84), dp(56)));
        return f;
    }

    View tabCard(Tab t, int cardW) {
        FrameLayout card = new FrameLayout(this);
        card.setBackground(round(t.incognito ? 0xFF2A2342 : (dark ? 0xFF1D1F23 : 0xFFFFFFFF), 26));
        card.setClipToOutline(true);
        card.setElevation(dp(2));

        String u = currentUrl(t);
        boolean home = isHome(u);
        String title = home ? "Trang chủ" : (t.title == null || t.title.isEmpty() ? displayUrl(u) : t.title);

        // ảnh xem trước
        if (t.thumb != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(t.thumb);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            LinearLayout ph = vbox();
            ph.setGravity(Gravity.CENTER);
            int col = TILE_COLORS[Math.abs(u.hashCode()) % TILE_COLORS.length];
            ph.setBackgroundColor(t.incognito ? 0xFF2A2342 : (dark ? 0xFF1D1F23 : 0xFFF6F7F9));
            if (t.icon != null && !t.incognito) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(t.icon);
                ph.addView(iv, new LinearLayout.LayoutParams(dp(56), dp(56)));
            } else {
                TextView l = label(home ? "⚡" : (title.isEmpty() ? "?" : title.substring(0, title.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT)), 26, Color.WHITE, true);
                l.setGravity(Gravity.CENTER);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColors(home ? new int[]{0xFF00C6FF, 0xFF7B2FF7, 0xFFF107A3} : new int[]{col, col});
                g.setOrientation(GradientDrawable.Orientation.BL_TR);
                l.setBackground(g);
                ph.addView(l, new LinearLayout.LayoutParams(dp(64), dp(64)));
            }
            card.addView(ph, new FrameLayout.LayoutParams(-1, -1));
        }

        // dải tiêu đề phía dưới
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL | Gravity.BOTTOM);
        bar.setPadding(dp(14), dp(34), dp(12), dp(14));
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                t.incognito ? new int[]{0x002A2342, 0xE62A2342, 0xFF3B2F63} : new int[]{0x00202A44, 0xD9323C5A, 0xF0414B6B});
        bar.setBackground(shade);
        ImageView fav = new ImageView(this);
        if (t.incognito) { fav.setImageResource(R.drawable.ic_incognito); fav.setColorFilter(0xFFC4B5FD); }
        else if (t.icon != null) fav.setImageBitmap(t.icon);
        else if (home) { fav.setImageResource(R.drawable.ic_home); fav.setColorFilter(Color.WHITE); }
        else { fav.setImageResource(R.drawable.ic_globe); fav.setColorFilter(Color.WHITE); }
        bar.addView(fav, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView tv = label(title, 15.5f, Color.WHITE, true);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(dp(10), 0, 0, 0);
        tv.setShadowLayer(dp(2), 0, dp(1), 0x66000000);
        bar.addView(tv, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        // viền cho tab đang mở
        if (t == cur) {
            View border = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(26));
            g.setStroke(dp(3), t.incognito ? 0xFFA78BFA : cAccent);
            border.setBackground(g);
            card.addView(border, new FrameLayout.LayoutParams(-1, -1));
        }

        // nút đóng
        ImageView x = circleBtn(R.drawable.ic_close, 0, 0xB3505560, Color.WHITE);
        x.setElevation(0);
        x.setOnClickListener(v -> closeFromGrid(t));
        FrameLayout.LayoutParams xlp = new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP | Gravity.END);
        xlp.setMargins(0, dp(8), dp(8), 0);
        card.addView(x, xlp);

        card.setForeground(ripple(false));
        card.setOnClickListener(v -> { switchTo(t); hideTabs(); });
        card.setOnLongClickListener(v -> {
            String[] items = {"Mở tab", "Sao chép liên kết", "Chia sẻ", "Đóng tab"};
            new AlertDialog.Builder(this).setTitle(title).setItems(items, (d, w) -> {
                if (w == 0) { switchTo(t); hideTabs(); }
                else if (w == 1) copy(u);
                else if (w == 2) share(u, title);
                else closeFromGrid(t);
            }).show();
            return true;
        });
        return card;
    }

    /** Đóng tab từ màn hình tab: tự chuyển sang tab bên cạnh, hết tab thì về trang chủ. */
    /** Đóng tab từ màn hình tab: màn hình tab vẫn mở với các tab còn lại; chỉ khi hết tab mới về trang chủ. */
    void closeFromGrid(Tab t) {
        boolean inc = t.incognito;
        boolean wasCur = cur == t;
        List<Tab> group = new ArrayList<>();
        for (Tab x : tabs) if (x.incognito == inc) group.add(x);
        int gi = group.indexOf(t);
        Tab next = null;
        if (group.size() > 1) next = gi + 1 < group.size() ? group.get(gi + 1) : group.get(gi - 1);
        tabs.remove(t);
        if (wasCur) cur = null;
        destroyWv(t);
        if (inc && !hasIncognito()) clearIncognitoTraces();

        if (tabs.isEmpty()) {
            // đóng tab cuối cùng -> về trang chủ
            hideTabs();
            newTab(null, false, true);
            return;
        }
        if (next == null && inc) {
            // hết tab ẩn danh: chuyển màn hình tab sang nhóm tab thường
            for (Tab x : tabs) if (!x.incognito && (next == null || x.lastUsed > next.lastUsed)) next = x;
            gridIncognito = false;
        }
        if (wasCur && next != null) switchTo(next);   // đổi tab đang dùng ở phía sau, không đóng màn hình tab
        else updateUi();
        if (tabsShown()) buildTabGrid();
    }

    void closeGroup(boolean inc) {
        for (Tab t : new ArrayList<>(tabs)) if (t.incognito == inc) {
            tabs.remove(t);
            destroyWv(t);
        }
        if (inc) clearIncognitoTraces();
        if (cur != null && !tabs.contains(cur)) cur = null;
        if (tabs.isEmpty()) newTab(null, false, true);
        else if (cur == null) switchTo(tabs.get(tabs.size() - 1));
        else updateUi();
        if (inc && tabsShown() && !tabs.isEmpty()) { gridIncognito = false; buildTabGrid(); }
        else hideTabs();
    }

    // ---------- Dấu trang ----------
    void showBookmarks() {
        LinearLayout box = vbox();
        box.addView(handle());
        TextView h = label("Dấu trang", 17, cText, true);
        h.setPadding(dp(18), dp(2), dp(18), dp(8));
        box.addView(h);
        final Dialog[] dlg = new Dialog[1];
        LinearLayout list = vbox();
        list.setPadding(0, 0, 0, dp(12));
        List<String[]> bms = db.bookmarks();
        if (bms.isEmpty()) {
            TextView e = label("Chưa có dấu trang nào.\nMở Menu → Thêm dấu trang để lưu trang đang xem.", 14, cHint, false);
            e.setPadding(dp(18), dp(12), dp(18), dp(24));
            list.addView(e);
        }
        for (String[] x : bms) {
            LinearLayout row = listRow(R.drawable.ic_star, null, TextUtils.isEmpty(x[0]) ? x[1] : x[0], displayUrl(x[1]));
            row.setOnClickListener(v -> { dlg[0].dismiss(); loadInput(x[1]); });
            row.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this).setTitle(x[0])
                        .setItems(new String[]{"Mở trong tab mới", "Mở trong tab ẩn danh", "Sửa", "Ghim vào trang chủ", "Sao chép liên kết", "Xóa"}, (d, w) -> {
                            switch (w) {
                                case 0: dlg[0].dismiss(); newTab(x[1], false, true); break;
                                case 1: dlg[0].dismiss(); newTab(x[1], true, true); break;
                                case 2: dlg[0].dismiss(); editBookmark(x[0], x[1]); break;
                                case 3: db.addDial(x[0], x[1]); toast("Đã ghim vào trang chủ"); break;
                                case 4: copy(x[1]); break;
                                case 5: db.deleteBookmark(x[1]); list.removeView(row); break;
                            }
                        }).show();
                return true;
            });
            list.addView(row);
        }
        box.addView(limitedScroll(list, 65));
        dlg[0] = sheet(box);
    }

    void editBookmark(String title, String url) {
        LinearLayout box = vbox();
        box.setPadding(dp(20), dp(8), dp(20), 0);
        EditText n = new EditText(this); n.setText(title); n.setSingleLine(true);
        EditText u = new EditText(this); u.setText(url); u.setSingleLine(true);
        box.addView(n); box.addView(u);
        new AlertDialog.Builder(this).setTitle("Sửa dấu trang").setView(box)
                .setPositiveButton("Lưu", (d, w) -> { db.updateBookmark(url, n.getText().toString().trim(), toUrl(u.getText().toString())); showBookmarks(); })
                .setNegativeButton("Hủy", null).show();
    }

    // ---------- Lịch sử ----------
    void showHistory() {
        LinearLayout box = vbox();
        box.addView(handle());
        final Dialog[] dlg = new Dialog[1];
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(18), 0, dp(6), dp(4));
        head.addView(label("Lịch sử", 17, cText, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView clr = label("Xóa tất cả", 13, 0xFFDC2626, true);
        clr.setPadding(dp(10), dp(10), dp(10), dp(10));
        clr.setBackground(ripple(true));
        head.addView(clr);
        box.addView(head);
        EditText search = new EditText(this);
        search.setHint("Tìm trong lịch sử");
        search.setSingleLine(true);
        search.setTextSize(14);
        search.setTextColor(cText);
        search.setHintTextColor(cHint);
        search.setBackground(round(cUrlBg, 18));
        search.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(dp(16), 0, dp(16), dp(6));
        box.addView(search, slp);
        LinearLayout list = vbox();
        list.setPadding(0, 0, 0, dp(12));
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            List<String[]> hs = db.history(search.getText().toString(), 300);
            if (hs.isEmpty()) {
                TextView e = label("Không có mục nào.", 14, cHint, false);
                e.setPadding(dp(18), dp(12), dp(18), dp(24));
                list.addView(e);
            }
            for (String[] x : hs) {
                LinearLayout row = listRow(R.drawable.ic_history, null, TextUtils.isEmpty(x[0]) ? x[1] : x[0], displayUrl(x[1]));
                row.setOnClickListener(v -> { dlg[0].dismiss(); loadInput(x[1]); });
                row.setOnLongClickListener(v -> {
                    new AlertDialog.Builder(this).setTitle(x[0])
                            .setItems(new String[]{"Mở trong tab mới", "Sao chép liên kết", "Thêm dấu trang", "Xóa khỏi lịch sử"}, (d, w) -> {
                                if (w == 0) { dlg[0].dismiss(); newTab(x[1], false, true); }
                                else if (w == 1) copy(x[1]);
                                else if (w == 2) { db.addBookmark(x[0], x[1]); toast("Đã thêm dấu trang"); }
                                else { db.deleteHistory(x[1]); list.removeView(row); }
                            }).show();
                    return true;
                });
                list.addView(row);
            }
        };
        fill[0].run();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { fill[0].run(); }
        });
        clr.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage("Xóa toàn bộ lịch sử duyệt web?")
                .setPositiveButton("Xóa", (d, w) -> { db.clearHistory(); fill[0].run(); })
                .setNegativeButton("Hủy", null).show());
        box.addView(limitedScroll(list, 60));
        dlg[0] = sheet(box);
        if (dlg[0].getWindow() != null) dlg[0].getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    // ---------- Thông tin bảo mật trang ----------


    // ---------- Khiên chặn quảng cáo ----------
    void showShieldDialog() {
        if (cur == null) return;
        String u = currentUrl(cur);
        boolean on = sp.getBoolean("adblock", true);
        String host = baseHost(Uri.parse(u).getHost());
        StringBuilder msg = new StringBuilder();
        if (!on) msg.append("Trình chặn quảng cáo đang TẮT.\n\n");
        else if (cur.allowAds) msg.append("Đang cho phép quảng cáo trên ").append(host).append(".\n\n");
        else msg.append("Đã chặn ").append(cur.blocked.get()).append(" quảng cáo & trình theo dõi trên trang này.\n\n");
        msg.append("Tổng cộng: ").append(String.format(Locale.US, "%,d", blockedTotal.get()).replace(',', '.'))
                .append("\nDanh sách chặn: ").append(String.format(Locale.US, "%,d", adHostCount).replace(',', '.')).append(" tên miền");
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("🛡 Chặn quảng cáo").setMessage(msg);
        if (!on) {
            b.setPositiveButton("Bật chặn", (d, w) -> { sp.edit().putBoolean("adblock", true).apply(); sendCfg(); if (cur.wv != null) cur.wv.reload(); });
        } else if (!host.isEmpty() && !isHome(u)) {
            b.setPositiveButton(cur.allowAds ? "Chặn lại trên trang này" : "Tắt chặn trên trang này", (d, w) -> {
                Set<String> s = new HashSet<>(sp.getStringSet("allow", new HashSet<>()));
                boolean allow = !cur.allowAds;
                if (allow) s.add(host); else s.remove(host);
                sp.edit().putStringSet("allow", s).apply(); sendCfg();
                setTrackingException(u, allow, () -> { if (cur.wv != null) cur.wv.reload(); });
            });
        }
        b.setNeutralButton("Cài đặt", (d, w) -> showSettings());
        b.setNegativeButton("Đóng", null);
        b.show();
    }

    // ---------- Cài đặt ----------
    void showSettings() {
        LinearLayout box = vbox();
        box.addView(handle());
        TextView h = label("Cài đặt", 18, cText, true);
        h.setPadding(dp(20), dp(2), dp(20), dp(6));
        box.addView(h);
        LinearLayout list = vbox();
        list.setPadding(0, 0, 0, dp(16));
        final Dialog[] dlg = new Dialog[1];

        section(list, "Chung");
        final String[] themes = {"Theo hệ thống", "Sáng", "Tối"};
        TextView[] themeV = new TextView[1];
        themeV[0] = clickRow(list, "Giao diện", themes[sp.getInt("theme", 0)], () ->
                new AlertDialog.Builder(this).setTitle("Giao diện")
                        .setSingleChoiceItems(themes, sp.getInt("theme", 0), (d, w) -> {
                            d.dismiss();
                            if (w == sp.getInt("theme", 0)) return;
                            sp.edit().putInt("theme", w).apply();
                            dlg[0].dismiss();
                            saveTabs();
                            recreate();
                        }).show());
        TextView[] engV = new TextView[1];
        engV[0] = clickRow(list, "Công cụ tìm kiếm", ENGINE_NAMES[Math.min(sp.getInt("engine", 0), 3)], () ->
                new AlertDialog.Builder(this).setTitle("Công cụ tìm kiếm")
                        .setSingleChoiceItems(ENGINE_NAMES, sp.getInt("engine", 0), (d, w) -> {
                            sp.edit().putInt("engine", w).apply();
                            engV[0].setText(ENGINE_NAMES[w]);
                            d.dismiss();
                        }).show());
        TextView[] homeV = new TextView[1];
        homeV[0] = clickRow(list, "Trang chủ", sp.getString("homeUrl", "").isEmpty() ? "Trang truy cập nhanh" : sp.getString("homeUrl", ""), () -> {
            EditText e = new EditText(this);
            e.setHint("Để trống = trang truy cập nhanh");
            e.setText(sp.getString("homeUrl", ""));
            e.setSingleLine(true);
            FrameLayout f = new FrameLayout(this);
            f.setPadding(dp(20), dp(8), dp(20), 0);
            f.addView(e);
            new AlertDialog.Builder(this).setTitle("Địa chỉ trang chủ").setView(f)
                    .setPositiveButton("Lưu", (d, w) -> {
                        String s = e.getText().toString().trim();
                        String v = s.isEmpty() ? "" : toUrl(s);
                        sp.edit().putString("homeUrl", v).apply();
                        homeV[0].setText(v.isEmpty() ? "Trang truy cập nhanh" : v);
                    })
                    .setNegativeButton("Hủy", null).show();
        });
        TextView[] startV = new TextView[1];
        startV[0] = clickRow(list, "Khi mở trình duyệt", startupLabel(), () -> pickStartup(startV[0]));
        switchRow(list, "Thanh địa chỉ ở dưới", "Đặt thanh địa chỉ gần ngón tay như trên iPhone", "urlBottom", false, v -> { clearUrlFocus(); applyBarPosition(); });
        switchRow(list, "Mở trang ở bản máy tính", "Áp dụng cho tab mới", "desktopDefault", false, null);

        section(list, "Chống chặn web");
        {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(20), dp(9), dp(14), dp(9));
            row.setBackground(ripple(false));
            LinearLayout tx = vbox();
            tx.addView(label("Bật chống chặn", 15.5f, cText, false));
            tx.addView(label("Mở trang bị nhà mạng chặn nhờ DNS mã hóa (DoH) có sẵn trong lõi Firefox. Không cần VPN, không làm chậm mạng.", 12.5f, cHint, false));
            row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            vpnSwitch = new Switch(this);
            row.addView(vpnSwitch);
            syncVpnSwitch();
            row.setOnClickListener(v -> vpnSwitch.toggle());
            list.addView(row);
        }
        TextView[] dnsV = new TextView[1];
        dnsV[0] = clickRow(list, "Máy chủ DNS mã hóa", DOH_NAMES[dohIndex()], () ->
                new AlertDialog.Builder(this).setTitle("Máy chủ DNS mã hóa")
                        .setSingleChoiceItems(DOH_NAMES, sp.getInt("vpnProvider", 0), (d, w) -> {
                            sp.edit().putInt("vpnProvider", w).apply();
                            dnsV[0].setText(DOH_NAMES[w]);
                            d.dismiss();
                            if (sp.getBoolean("vpn", false)) startVpnService(true);
                            if (sp.getBoolean("vpn", false) && cur != null && cur.wv != null && !isHome(currentUrl(cur))) cur.wv.reload();
                        }).show());

        section(list, "Bảo mật");
        final String[] etp = {"Tiêu chuẩn (khuyên dùng)", "Nghiêm ngặt (chặn nhiều hơn, vài trang có thể lỗi)"};
        TextView[] etpV = new TextView[1];
        etpV[0] = clickRow(list, "Chống theo dõi", etp[sp.getBoolean("etpStrict", false) ? 1 : 0], () ->
                new AlertDialog.Builder(this).setTitle("Mức chống theo dõi")
                        .setSingleChoiceItems(etp, sp.getBoolean("etpStrict", false) ? 1 : 0, (d, w) -> {
                            sp.edit().putBoolean("etpStrict", w == 1).apply();
                            etpV[0].setText(etp[w]);
                            applySettingsAll();
                            d.dismiss();
                        }).show());
        clickRow(list, "Tự nâng cấp HTTPS", "Luôn thử kết nối mã hóa trước (HTTPS-First, luôn bật)", null);
        switchRow(list, "Chỉ dùng HTTPS (nghiêm ngặt)", "Không mở trang nào không có mã hóa", "httpsOnly", false, v -> applySettingsAll());
        clickRow(list, "Chống lừa đảo & mã độc", "Safe Browsing của Firefox: chặn trang nguy hiểm (luôn bật)", null);
        switchRow(list, "Yêu cầu không bán dữ liệu (GPC)", "Báo cho trang web không bán / chia sẻ dữ liệu của bạn", "gpc", true, v -> applySettingsAll());
        switchRow(list, "Xóa dữ liệu khi thoát", "Xóa lịch sử, bộ nhớ đệm, cookie khi bấm Thoát trong menu", "clearOnExit", false, null);

        section(list, "Mật khẩu");
        switchRow(list, "Lưu và tự điền mật khẩu", "Hỏi lưu khi bạn đăng nhập, tự điền lần sau (mã hóa trên máy)", "savePasswords", true, v -> applySettingsAll());
        clickRow(list, "Mật khẩu đã lưu", vault.count() + " tài khoản · cần vân tay / mã khóa để xem", this::showPasswords);
        clickRow(list, "Trang không bao giờ lưu", vault.nevers().size() + " trang", this::showNeverList);
        clickRow(list, "Trang không hỏi chọn tài khoản", sp.getStringSet("noSelectPrompt", new HashSet<>()).size() + " trang", this::showNoSelectList);

        section(list, "Chặn quảng cáo & quyền riêng tư");
        switchRow(list, "Chặn pop-up & chuyển hướng quảng cáo", "Đóng tab quảng cáo tự bật, chặn trang tự chuyển sang quảng cáo, ẩn khung quảng cáo che màn hình", "popupGuard", true, v -> sendCfg());
        switchRow(list, "Ẩn thông báo cookie", "Ẩn các bảng hỏi chấp nhận cookie che nội dung trang", "cookieBanners", true, v -> sendCfg());
        clickRow(list, "Giảm số lần gặp Captcha", "Dịch vụ Captcha luôn được cho phép · cài Privacy Pass", this::showCaptchaHelp);
        switchRow(list, "Chặn quảng cáo", "Chặn quảng cáo, trình theo dõi, mã độc", "adblock", true, v -> { sendCfg(); if (cur != null && cur.wv != null) cur.wv.reload(); updateShield(); });
        TextView[] listV = new TextView[1];
        listV[0] = clickRow(list, "Cập nhật danh sách chặn", String.format(Locale.US, "%,d", adHostCount).replace(',', '.') + " tên miền (hostsVN + AdAway)", () -> {
            listV[0].setText("Đang tải…");
            requestListUpdate(() -> {
                int n = listResult;
                if (n > 0) { listV[0].setText(String.format(Locale.US, "%,d", n).replace(',', '.') + " tên miền · vừa cập nhật"); toast("Đã cập nhật danh sách chặn"); }
                else { listV[0].setText("Lỗi – kiểm tra kết nối mạng"); toast("Không tải được danh sách"); }
            });
        });
        clickRow(list, "Tiện ích (uBlock Origin)", "Cài tiện ích Firefox để chặn quảng cáo mạnh hơn", this::showAddons);
        clickRow(list, "Trang được phép hiện quảng cáo", sp.getStringSet("allow", new HashSet<>()).size() + " trang", this::showAllowList);
        switchRow(list, "Hỏi khi trang mở cửa sổ bật lên", "Cửa sổ tự mở bị chặn, bạn chọn cho phép hay không", "blockPopups", true, null);
        clickRow(list, "Bảo vệ cookie toàn diện", "Mỗi trang có kho cookie riêng, không theo dõi chéo được (luôn bật)", null);
        switchRow(list, "Chặn hẳn cookie bên thứ ba", "Nghiêm ngặt hơn (có thể làm lỗi đăng nhập ở vài trang)", "block3p", false, v -> applySettingsAll());
        switchRow(list, "Lưu lịch sử duyệt web", null, "saveHistory", true, null);
        clickRow(list, "Xóa dữ liệu duyệt web", "Lịch sử, bộ nhớ đệm, cookie…", this::showClearData);

        translateSettings(list);
        videoSettings(list);

        section(list, "Tải xuống");
        switchRow(list, "Tăng tốc tải xuống", "Chia tệp thành nhiều phần tải song song (máy chủ hỗ trợ mới dùng được)", "dlAccel", true, null);
        final String[] th = {"2 luồng", "4 luồng (khuyên dùng)", "6 luồng", "8 luồng"};
        final int[] thv = {2, 4, 6, 8};
        TextView[] thV = new TextView[1];
        int curTh = sp.getInt("dlThreads", 4);
        int curIdx = curTh <= 2 ? 0 : curTh <= 4 ? 1 : curTh <= 6 ? 2 : 3;
        thV[0] = clickRow(list, "Số luồng tải", th[curIdx], () ->
                new AlertDialog.Builder(this).setTitle("Số luồng tải cùng lúc")
                        .setSingleChoiceItems(th, curIdx, (d, w) -> { sp.edit().putInt("dlThreads", thv[w]).apply(); thV[0].setText(th[w]); d.dismiss(); })
                        .show());
        clickRow(list, "Tệp đã tải", "Xem tiến trình, mở hoặc chia sẻ tệp", this::showDownloads);

        section(list, "Nâng cao");
        switchRow(list, "JavaScript", "Tắt có thể làm nhiều trang không hoạt động", "js", true, v -> applySettingsAll());
        clickRow(list, "Đặt làm trình duyệt mặc định", "Mở cài đặt ứng dụng mặc định", () -> {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        });
        String ver = "2.0";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        clickRow(list, "Kiểm tra cập nhật", "Phiên bản " + ver + " · tự kiểm tra mỗi ngày", () -> checkUpdate(true));
        clickRow(list, "Giới thiệu", "Speed Browser · lõi GeckoView " + BuildConfig.GECKO_VERSION.split("\\.")[0] + " (Firefox) · chặn quảng cáo, chống theo dõi", null);

        box.addView(limitedScroll(list, 75));
        dlg[0] = sheet(box);
        dlg[0].setOnDismissListener(d -> vpnSwitch = null);
    }

    void section(LinearLayout list, String s) {
        TextView t = label(s.toUpperCase(new Locale("vi")), 12, cAccent, true);
        t.setPadding(dp(20), dp(16), dp(20), dp(4));
        list.addView(t);
    }

    TextView clickRow(LinearLayout list, String title, String value, Runnable click) {
        LinearLayout row = vbox();
        row.setPadding(dp(20), dp(11), dp(20), dp(11));
        if (click != null) { row.setBackground(ripple(false)); row.setOnClickListener(v -> click.run()); }
        row.addView(label(title, 15.5f, cText, false));
        TextView v = label(value, 12.5f, cHint, false);
        row.addView(v);
        list.addView(row);
        return v;
    }

    void switchRow(LinearLayout list, String title, String sub, String key, boolean def, java.util.function.Consumer<Boolean> onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), dp(9), dp(14), dp(9));
        row.setBackground(ripple(false));
        LinearLayout tx = vbox();
        tx.addView(label(title, 15.5f, cText, false));
        if (sub != null) tx.addView(label(sub, 12.5f, cHint, false));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(this);
        sw.setChecked(sp.getBoolean(key, def));
        sw.setOnCheckedChangeListener((b, c) -> {
            sp.edit().putBoolean(key, c).apply();
            if (onChange != null) onChange.accept(c);
        });
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        list.addView(row);
    }

    void showAllowList() {
        List<String> hosts = new ArrayList<>(sp.getStringSet("allow", new HashSet<>()));
        if (hosts.isEmpty()) { toast("Chưa có trang nào được cho phép"); return; }
        boolean[] keep = new boolean[hosts.size()];
        java.util.Arrays.fill(keep, true);
        new AlertDialog.Builder(this).setTitle("Bỏ chọn để chặn lại")
                .setMultiChoiceItems(hosts.toArray(new String[0]), keep, (d, w, c) -> keep[w] = c)
                .setPositiveButton("Lưu", (d, w) -> {
                    Set<String> s = new HashSet<>();
                    for (int i = 0; i < hosts.size(); i++) if (keep[i]) s.add(hosts.get(i));
                    sp.edit().putStringSet("allow", s).apply(); sendCfg();
                })
                .setNegativeButton("Hủy", null).show();
    }


    // ======================================================================
    // Kết quả từ hệ thống
    // ======================================================================


    // ======================================================================
    // Vòng đời
    // ======================================================================

    @Override
    protected void onCreate(Bundle b) {
        sp = getSharedPreferences("luot", MODE_PRIVATE);
        dark = computeDark();
        setTheme(dark ? android.R.style.Theme_DeviceDefault_NoActionBar : android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        super.onCreate(b);
        initColors();
        db = new Db(this);
        blockedTotal.set(sp.getLong("blockedTotal", 0));
        buildUi();
        if (Build.VERSION.SDK_INT >= 33) {
            // Android 13+ (bắt buộc từ Android 16): cử chỉ vuốt Quay lại đi qua bộ xử lý này thay cho onBackPressed
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }
        geckoView = new GeckoView(this);
        webHolder.addView(geckoView, new FrameLayout.LayoutParams(-1, -1));
        initRuntime();
        createChannels();
        if (sp.getBoolean("safeModeNext", false)) {
            // vừa gặp sự cố: mở trang chủ sạch, không khôi phục tab cũ (có thể chính tab đó gây lỗi)
            // vừa gặp sự cố: mở trang chủ sạch trước (tab cũ có thể là nguyên nhân), rồi hỏi khôi phục
            String backup = sp.getString("tabs", "[]");
            sp.edit().putBoolean("safeModeNext", false).putString("tabs", "[]").apply();
            offerCrashRestore(backup);
        } else restoreTabs(sp.getString("tabs", "[]"), b != null || sp.getInt("startup", 0) == 0);
        boolean opened = handleIntent(getIntent());
        if (!opened && b == null) applyStartup();
        if (tabs.isEmpty()) newTab(null, false, true);
        if (cur == null && !tabs.isEmpty()) switchTo(tabs.get(tabs.size() - 1));
        if (!opened) showSnapshot();
        if (System.currentTimeMillis() - sp.getLong("lastUpdateCheck", 0) > 20 * 3600_000L) ui.postDelayed(() -> checkUpdate(false), 6000);
        if (Build.VERSION.SDK_INT >= 33 && !sp.getBoolean("askedNotif", false)
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            sp.edit().putBoolean("askedNotif", true).apply();
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
        }
    }

    void initRuntime() {
        if (runtime == null) {
            boolean strict = sp.getBoolean("etpStrict", false);
            GeckoRuntimeSettings.Builder rb = new GeckoRuntimeSettings.Builder()
                    .aboutConfigEnabled(false)
                    .loginAutofillEnabled(sp.getBoolean("savePasswords", true))
                    .automaticFontSizeAdjustment(false)
                    .fontSizeFactor(sp.getInt("textZoom", 100) / 100f)
                    .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_LIGHT)
                    .globalPrivacyControlEnabled(sp.getBoolean("gpc", true))
                    .allowInsecureConnections(sp.getBoolean("httpsOnly", false) ? GeckoRuntimeSettings.HTTPS_ONLY : GeckoRuntimeSettings.ALLOW_ALL)
                    .contentBlocking(new ContentBlocking.Settings.Builder()
                            .antiTracking(trackingCategories(strict))
                            .enhancedTrackingProtectionLevel(strict ? ContentBlocking.EtpLevel.STRICT : ContentBlocking.EtpLevel.DEFAULT)
                            .strictSocialTrackingProtection(strict)
                            .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
                            .cookieBehavior(cookieBehavior())
                            .cookieBehaviorPrivateMode(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
                            .cookiePurging(true)
                            .queryParameterStrippingEnabled(true)
                            .build());
            if (sp.getBoolean("vpn", false)) {
                rb.trustedRecursiveResolverUri(DOH_URLS[dohIndex()]);
                rb.trustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_FIRST);
            }
            runtime = GeckoRuntime.create(getApplicationContext(), rb.build());
        }
        applyRuntimeSettings();
        executor = new GeckoWebExecutor(runtime);
        Downloader.get(this).executor = executor;
        vault = new Vault(this);
        runtime.setAutocompleteStorageDelegate(vaultDelegate);
        installShield();
    }

    static int trackingCategories(boolean strict) {
        // Tiêu chuẩn: không chặn tải theo danh sách "quảng cáo/phân tích" của Disconnect — danh sách này gồm cả CDN
        // của các nền tảng web Việt Nam (vd. bizweb.dktcdn.net của Sapo chứa toàn bộ CSS/ảnh của shop), làm trang vỡ giao diện.
        // Quảng cáo đã do bộ chặn riêng của Speed Browser lo; cookie bên thứ ba vẫn được cô lập theo từng trang.
        return strict ? ContentBlocking.AntiTracking.STRICT
                : ContentBlocking.AntiTracking.CRYPTOMINING | ContentBlocking.AntiTracking.FINGERPRINTING;
    }

    /** Ngoại lệ chống theo dõi của lõi Gecko cho một trang (khi người dùng tắt chặn trên trang đó). */
    void setTrackingException(String url, boolean allow, Runnable done) {
        try {
            runtime.getStorageController().getPermissions(url).accept(list -> {
                if (list != null) for (GeckoSession.PermissionDelegate.ContentPermission p : list) {
                    if (p.permission == GeckoSession.PermissionDelegate.PERMISSION_TRACKING) {
                        runtime.getStorageController().setPermission(p, allow
                                ? GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                                : GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY);
                    }
                }
                ui.post(done);
            }, e -> ui.post(done));
        } catch (Exception e) { done.run(); }
    }

    int cookieBehavior() {
        return sp.getBoolean("block3p", false) ? ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
                : ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS;
    }

    int dohIndex() { return Math.max(0, Math.min(sp.getInt("vpnProvider", 0), DOH_URLS.length - 1)); }

    void applyRuntimeSettings() {
        GeckoRuntimeSettings s = runtime.getSettings();
        s.setPreferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_LIGHT); // trang web giữ giao diện gốc, chỉ app đổi sáng/tối
        s.setFontSizeFactor(sp.getInt("textZoom", 100) / 100f);
        s.setAllowInsecureConnections(sp.getBoolean("httpsOnly", false) ? GeckoRuntimeSettings.HTTPS_ONLY : GeckoRuntimeSettings.ALLOW_ALL);
        s.setGlobalPrivacyControl(sp.getBoolean("gpc", true));
        s.setLoginAutofillEnabled(sp.getBoolean("savePasswords", true));
        boolean strict = sp.getBoolean("etpStrict", false);
        ContentBlocking.Settings c = s.getContentBlocking();
        c.setAntiTracking(trackingCategories(strict));
        c.setEnhancedTrackingProtectionLevel(strict ? ContentBlocking.EtpLevel.STRICT : ContentBlocking.EtpLevel.DEFAULT);
        c.setStrictSocialTrackingProtection(strict);
        c.setCookieBehavior(cookieBehavior());
        applyTrr();
    }

    /** Chống chặn web: DNS mã hóa (DNS-over-HTTPS) có sẵn trong lõi Gecko, không cần VPN. */
    void applyTrr() {
        GeckoRuntimeSettings s = runtime.getSettings();
        if (sp.getBoolean("vpn", false)) {
            s.setTrustedRecursiveResolverUri(DOH_URLS[dohIndex()]);
            s.setTrustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_FIRST);
        } else {
            s.setTrustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_OFF);
        }
    }

    void setVpn(boolean on) {
        sp.edit().putBoolean("vpn", on).apply();
        applyTrr();
        toast(on ? "Đã bật chống chặn · DNS " + DOH_NAMES[dohIndex()] : "Đã tắt chống chặn");
        syncVpnSwitch();
        if (on && cur != null && cur.wv != null && !isHome(currentUrl(cur))) cur.wv.reload();
    }

    void startVpnService(boolean announce) { applyTrr(); if (announce) toast("Đã đổi máy chủ DNS: " + DOH_NAMES[dohIndex()]); }

    void syncVpnSwitch() {
        if (menuRefresh != null) menuRefresh.run();
        if (cur != null && cur.wv != null && isHome(currentUrl(cur))) cur.wv.reload();
        if (vpnSwitch != null) {
            vpnSwitch.setOnCheckedChangeListener(null);
            vpnSwitch.setChecked(sp.getBoolean("vpn", false));
            vpnSwitch.setOnCheckedChangeListener((b, c) -> setVpn(c));
        }
    }

    // ---------- Bộ chặn quảng cáo cài sẵn (WebExtension) ----------
    static WebExtension.Port sBgPort;
    String lastCfg = "";

    void installShield() {
        WebExtensionController c = runtime.getWebExtensionController();
        c.setPromptDelegate(new WebExtensionController.PromptDelegate() {
            @Override
            public GeckoResult<WebExtension.PermissionPromptResponse> onInstallPromptRequest(WebExtension ext, String[] perms, String[] origins, String[] data) {
                GeckoResult<WebExtension.PermissionPromptResponse> r = new GeckoResult<>();
                String name = ext.metaData != null && ext.metaData.name != null ? ext.metaData.name : ext.id;
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Cài tiện ích " + name + "?")
                        .setMessage("Tiện ích này được Mozilla kiểm duyệt và sẽ chạy trên các trang bạn mở.")
                        .setPositiveButton("Cài đặt", (d, w) -> r.complete(new WebExtension.PermissionPromptResponse(true, true, false)))
                        .setNegativeButton("Hủy", (d, w) -> r.complete(new WebExtension.PermissionPromptResponse(false, false, false)))
                        .setOnCancelListener(d -> r.complete(new WebExtension.PermissionPromptResponse(false, false, false)))
                        .show();
                return r;
            }

            @Override
            public GeckoResult<AllowOrDeny> onUpdatePrompt(WebExtension ext, String[] p, String[] o, String[] d) { return GeckoResult.allow(); }
        });
        if (shieldExt != null) { onShieldReady(shieldExt); return; }
        c.ensureBuiltIn(EXT_URI, EXT_ID).accept(ext -> {
            shieldExt = ext;
            c.setAllowedInPrivateBrowsing(ext, true);
            onShieldReady(ext);
        }, e -> toast("Không khởi động được bộ chặn quảng cáo"));
    }

    final Map<Integer, java.util.function.Consumer<Boolean>> pendingChecks = new HashMap<>();
    int checkSeq;

    /** Hỏi bộ chặn xem tên miền có phải quảng cáo không (trả lời trong ~800ms, quá hạn thì cho qua). */
    GeckoResult<AllowOrDeny> checkAdNavigation(Tab t, String host, boolean popupTab) {
        GeckoResult<AllowOrDeny> r = new GeckoResult<>();
        final int id = ++checkSeq;
        final boolean[] done = {false};
        pendingChecks.put(id, ad -> {
            if (done[0]) return;
            done[0] = true;
            if (ad) {
                r.complete(AllowOrDeny.DENY);
                if (popupTab) { ui.post(() -> { if (tabs.contains(t)) closeTab(t); }); toast("Đã chặn cửa sổ quảng cáo bật lên"); }
                else toast("Đã chặn chuyển hướng tới trang quảng cáo");
            } else r.complete(AllowOrDeny.ALLOW);
        });
        try { sBgPort.postMessage(new JSONObject().put("t", "check").put("id", id).put("host", host)); }
        catch (Exception e) { pendingChecks.remove(id); done[0] = true; r.complete(AllowOrDeny.ALLOW); return r; }
        ui.postDelayed(() -> {
            java.util.function.Consumer<Boolean> cb = pendingChecks.remove(id);
            if (cb != null) cb.accept(false);
        }, 800);
        return r;
    }

    // ---------- Kho mật khẩu ----------
    Vault vault;
    static final Set<String> selectDismissed = new HashSet<>();

    static boolean p_isComplete(GeckoSession.PromptDelegate.BasePrompt p) { return p.isComplete(); }

    void showNoSelectList() {
        List<String> list = new ArrayList<>(sp.getStringSet("noSelectPrompt", new HashSet<>()));
        if (list.isEmpty()) { toast("Chưa có trang nào"); return; }
        java.util.Collections.sort(list);
        boolean[] keep = new boolean[list.size()];
        java.util.Arrays.fill(keep, true);
        new AlertDialog.Builder(this).setTitle("Bỏ chọn để hỏi lại")
                .setMultiChoiceItems(list.toArray(new String[0]), keep, (d, w, c) -> keep[w] = c)
                .setPositiveButton("Lưu", (d, w) -> {
                    Set<String> set = new HashSet<>();
                    for (int i = 0; i < list.size(); i++) if (keep[i]) set.add(list.get(i));
                    sp.edit().putStringSet("noSelectPrompt", set).apply();
                })
                .setNegativeButton("Hủy", null).show();
    }

    final Autocomplete.StorageDelegate vaultDelegate = new Autocomplete.StorageDelegate() {
        @Override public GeckoResult<Autocomplete.LoginEntry[]> onLoginFetch(String domain) {
            if (!sp.getBoolean("savePasswords", true)) return GeckoResult.fromValue(new Autocomplete.LoginEntry[0]);
            return GeckoResult.fromValue(vault.entriesFor(domain));
        }
        @Override public GeckoResult<Autocomplete.LoginEntry[]> onLoginFetch() {
            if (!sp.getBoolean("savePasswords", true)) return GeckoResult.fromValue(new Autocomplete.LoginEntry[0]);
            return GeckoResult.fromValue(vault.allEntries());
        }
        @Override public void onLoginSave(Autocomplete.LoginEntry e) { if (sp.getBoolean("savePasswords", true)) vault.save(e); }
        @Override public void onLoginUsed(Autocomplete.LoginEntry e, int fields) { vault.used(e); }
    };

    Runnable pendingAuth;

    /** Xác thực bằng vân tay / khuôn mặt / mã khóa màn hình trước khi xem mật khẩu. */
    void authenticate(Runnable ok) {
        android.app.KeyguardManager km = getSystemService(android.app.KeyguardManager.class);
        if (km == null || !km.isDeviceSecure()) {
            new AlertDialog.Builder(this).setTitle("Máy chưa đặt khóa màn hình")
                    .setMessage("Nên đặt mã PIN / vân tay cho điện thoại để bảo vệ mật khẩu đã lưu.")
                    .setPositiveButton("Vẫn mở", (d, w) -> ok.run()).setNegativeButton("Hủy", null).show();
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                new android.hardware.biometrics.BiometricPrompt.Builder(this)
                        .setTitle("Mở kho mật khẩu")
                        .setSubtitle("Xác thực để xem mật khẩu đã lưu")
                        .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
                                | android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                        .build()
                        .authenticate(new android.os.CancellationSignal(), getMainExecutor(),
                                new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                                    @Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult r) { ok.run(); }
                                });
                return;
            }
        } catch (Exception ignored) { }
        @SuppressWarnings("deprecation")
        Intent i = km.createConfirmDeviceCredentialIntent("Mở kho mật khẩu", "Xác thực để xem mật khẩu đã lưu");
        if (i == null) { ok.run(); return; }
        pendingAuth = ok;
        startActivityForResult(i, REQ_AUTH);
    }

    void showPasswords() { authenticate(this::showVaultList); }

    void showVaultList() {
        LinearLayout box = vbox();
        box.addView(handle());
        final Dialog[] dlg = new Dialog[1];
        TextView h = label("Mật khẩu đã lưu", 17, cText, true);
        h.setPadding(dp(18), dp(2), dp(18), dp(6));
        box.addView(h);
        EditText search = new EditText(this);
        search.setHint("Tìm theo trang hoặc tài khoản");
        search.setSingleLine(true);
        search.setTextSize(14);
        search.setTextColor(cText);
        search.setHintTextColor(cHint);
        search.setBackground(round(cUrlBg, 18));
        search.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(dp(16), 0, dp(16), dp(6));
        box.addView(search, slp);
        LinearLayout list = vbox();
        list.setPadding(0, 0, 0, dp(12));
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            List<Vault.Login> all = vault.all();
            int shown = 0;
            for (Vault.Login l : all) {
                if (!q.isEmpty() && !l.host().toLowerCase(Locale.ROOT).contains(q) && !l.user.toLowerCase(Locale.ROOT).contains(q)) continue;
                shown++;
                LinearLayout row = listRow(R.drawable.ic_lock, iconCache.get(l.host()), baseHost(l.host()), l.user.isEmpty() ? "(không có tên đăng nhập)" : l.user);
                row.setOnClickListener(v -> loginActions(l, fill[0], dlg));
                list.addView(row);
            }
            if (shown == 0) {
                TextView e = label(all.isEmpty() ? "Chưa có mật khẩu nào.\nKhi bạn đăng nhập một trang, Speed Browser sẽ hỏi có lưu mật khẩu không." : "Không tìm thấy.", 14, cHint, false);
                e.setPadding(dp(18), dp(12), dp(18), dp(24));
                list.addView(e);
            }
        };
        fill[0].run();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
            public void onTextChanged(CharSequence x, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { fill[0].run(); }
        });
        box.addView(limitedScroll(list, 60));
        dlg[0] = sheet(box);
        if (dlg[0].getWindow() != null) dlg[0].getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); // chặn chụp màn hình
    }

    void loginActions(Vault.Login l, Runnable refresh, Dialog[] parent) {
        String[] items = {"Hiện mật khẩu", "Sao chép mật khẩu", "Sao chép tên đăng nhập", "Mở trang", "Xóa"};
        new AlertDialog.Builder(this).setTitle(l.host() + (l.user.isEmpty() ? "" : "\n" + l.user))
                .setItems(items, (d, w) -> {
                    switch (w) {
                        case 0:
                            AlertDialog a = new AlertDialog.Builder(this).setTitle(l.user.isEmpty() ? l.host() : l.user).setMessage(l.pass)
                                    .setPositiveButton("Đóng", null).create();
                            if (a.getWindow() != null) a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                            a.show();
                            break;
                        case 1: copySecret(l.pass); break;
                        case 2: copy(l.user); break;
                        case 3: if (parent[0] != null) parent[0].dismiss(); newTab(l.origin, false, true); break;
                        case 4:
                            new AlertDialog.Builder(this).setMessage("Xóa mật khẩu của " + l.host() + "?")
                                    .setPositiveButton("Xóa", (d2, w2) -> { vault.delete(l.guid); refresh.run(); })
                                    .setNegativeButton("Hủy", null).show();
                            break;
                    }
                }).show();
    }

    void copySecret(String s) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData cd = ClipData.newPlainText("password", s);
        if (Build.VERSION.SDK_INT >= 33) {
            android.os.PersistableBundle ex = new android.os.PersistableBundle();
            ex.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
            cd.getDescription().setExtras(ex);
        }
        cm.setPrimaryClip(cd);
        toast("Đã sao chép mật khẩu (sẽ tự xóa sau 60 giây)");
        ui.postDelayed(() -> { try { if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip(); } catch (Exception ignored) { } }, 60_000);
    }

    void showNeverList() {
        List<String> list = vault.nevers();
        if (list.isEmpty()) { toast("Chưa có trang nào"); return; }
        boolean[] keep = new boolean[list.size()];
        java.util.Arrays.fill(keep, true);
        new AlertDialog.Builder(this).setTitle("Bỏ chọn để cho phép lưu lại")
                .setMultiChoiceItems(list.toArray(new String[0]), keep, (d, w, c) -> keep[w] = c)
                .setPositiveButton("Lưu", (d, w) -> { for (int i = 0; i < list.size(); i++) if (!keep[i]) vault.removeNever(list.get(i)); })
                .setNegativeButton("Hủy", null).show();
    }

    void showCaptchaHelp() {
        new AlertDialog.Builder(this).setTitle("Giảm số lần gặp Captcha")
                .setMessage("Speed Browser không tự giải Captcha (đó là lớp bảo vệ chống bot của trang web), nhưng đã làm những việc giúp bạn ít bị hỏi hơn:\n\n"
                        + "• Không bao giờ chặn các dịch vụ Captcha (reCAPTCHA, hCaptcha, Cloudflare Turnstile…), nên Captcha luôn tải đủ và qua được ngay lần đầu.\n"
                        + "• Giữ cookie “đã xác minh” của trang để không phải làm lại mỗi lần mở.\n\n"
                        + "Mẹo thêm:\n• Để Chống theo dõi ở mức Tiêu chuẩn (mức Nghiêm ngặt dễ bị hỏi Captcha hơn).\n"
                        + "• Cài Privacy Pass của Cloudflare: giải 1 lần, được dùng lại cho nhiều trang dùng Cloudflare / hCaptcha.")
                .setPositiveButton("Cài Privacy Pass", (d, w) -> installAddon("privacy-pass", "Privacy Pass"))
                .setNegativeButton("Đóng", null).show();
    }

    final WebExtension.PortDelegate bgPortDelegate = new WebExtension.PortDelegate() {
        @Override public void onPortMessage(Object m, WebExtension.Port p) {
            if (!(m instanceof JSONObject)) return;
            JSONObject o = (JSONObject) m;
            switch (o.optString("t")) {
                case "total": blockedTotal.addAndGet(o.optLong("n")); break;
                case "hosts": adHostCount = o.optInt("n"); break;
                case "hello": lastCfg = ""; sendCfg(); break;
                case "checkResult": {
                    java.util.function.Consumer<Boolean> cb = pendingChecks.remove(o.optInt("id"));
                    if (cb != null) cb.accept(o.optBoolean("ad"));
                    break;
                }
                case "updated":
                    int n = o.optInt("n");
                    if (onListUpdated != null) { Runnable r = onListUpdated; onListUpdated = null; listResult = n; r.run(); }
                    break;
            }
        }
        @Override public void onDisconnect(WebExtension.Port p) { if (sBgPort == p) sBgPort = null; }
    };
    int listResult;

    void onShieldReady(WebExtension ext) {
        ext.setMessageDelegate(new WebExtension.MessageDelegate() {
            @Override public void onConnect(WebExtension.Port port) {
                sBgPort = port;
                port.setDelegate(bgPortDelegate);
                lastCfg = "";
                sendCfg();
            }
        }, "speed");
        if (sBgPort != null) { sBgPort.setDelegate(bgPortDelegate); lastCfg = ""; sendCfg(); }
        for (Tab t : tabs) attachShield(t);
    }

    void attachShield(Tab t) {
        if (shieldExt == null || t.wv == null) return;
        final Web w = t.wv;
        w.s.getWebExtensionController().setMessageDelegate(shieldExt, new WebExtension.MessageDelegate() {
            @Override public void onConnect(WebExtension.Port port) {
                w.port = port;
                port.setDelegate(new WebExtension.PortDelegate() {
                    @Override public void onPortMessage(Object m, WebExtension.Port p) {
                        if (m instanceof JSONObject) onContentMessage(t, (JSONObject) m);
                    }
                    @Override public void onDisconnect(WebExtension.Port p) { if (w.port == p) w.port = null; }
                });
            }
        }, "speed");
    }

    void onContentMessage(Tab t, JSONObject o) {
        switch (o.optString("t")) {
            case "count":
                t.blocked.set(o.optInt("n"));
                if (t == cur) updateShield();
                break;
            case "lang":
                onPageLang(t, o.optString("lang"), o.optBoolean("tr"));
                break;
            case "translated":
                onTranslateResult(t, o.optBoolean("ok"));
                break;
            case "reader":
                JSONObject d = o.optJSONObject("data");
                if (d != null && t == cur) showReader(d);
                break;
        }
    }

    void sendCfg() {
        if (sBgPort == null) return;
        try {
            JSONObject o = new JSONObject();
            o.put("t", "cfg");
            o.put("on", sp.getBoolean("adblock", true));
            o.put("allow", new JSONArray(sp.getStringSet("allow", new HashSet<>())));
            o.put("dark", false);
            o.put("popup", sp.getBoolean("popupGuard", true));
            o.put("cookies", sp.getBoolean("cookieBanners", true));
            String s = o.toString();
            if (s.equals(lastCfg)) return;
            lastCfg = s;
            sBgPort.postMessage(o);
        } catch (Exception ignored) { }
    }

    void requestListUpdate(Runnable done) {
        if (sBgPort == null) { listResult = -1; done.run(); return; }
        onListUpdated = done;
        try { sBgPort.postMessage(new JSONObject().put("t", "update")); } catch (Exception ignored) { }
    }

    void installAddon(String slug, String name) {
        toast("Đang tải " + name + "…");
        runtime.getWebExtensionController()
                .install("https://addons.mozilla.org/firefox/downloads/latest/" + slug + "/latest.xpi")
                .accept(ext -> { if (ext != null) { runtime.getWebExtensionController().setAllowedInPrivateBrowsing(ext, true); toast("Đã cài " + name); } },
                        e -> toast("Không cài được " + name));
    }

    void showAddons() {
        runtime.getWebExtensionController().list().accept(list -> {
            List<WebExtension> mine = new ArrayList<>();
            if (list != null) for (WebExtension e : list) if (!e.isBuiltIn) mine.add(e);
            List<String> items = new ArrayList<>();
            for (WebExtension e : mine) items.add("✓ " + (e.metaData != null ? e.metaData.name : e.id) + "  (chạm để gỡ)");
            items.add("+ Cài uBlock Origin (chặn quảng cáo mạnh)");
            items.add("+ Cài Privacy Pass (giảm Captcha Cloudflare / hCaptcha)");
            new AlertDialog.Builder(this).setTitle("Tiện ích")
                    .setItems(items.toArray(new String[0]), (d, w) -> {
                        if (w < mine.size()) {
                            WebExtension e = mine.get(w);
                            runtime.getWebExtensionController().uninstall(e).accept(v -> toast("Đã gỡ tiện ích"), err -> toast("Không gỡ được"));
                        } else if (w == mine.size()) installAddon("ublock-origin", "uBlock Origin");
                        else installAddon("privacy-pass", "Privacy Pass");
                    }).show();
        }, e -> toast("Không đọc được danh sách tiện ích"));
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handleIntent(i);
    }

    @Override
    protected void onPause() {
        super.onPause();
        captureSnapshot();
        saveTabs();
        sp.edit().putLong("blockedTotal", blockedTotal.get()).apply();
        activityResumed = false;
        if (cur != null && cur.wv != null && !(Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode())) {
            // chờ chụp ảnh trang xong rồi mới tạm dừng phiên
            final Web pw = cur.wv;
            ui.postDelayed(() -> { if (!activityResumed) pw.onPause(); }, 500);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityResumed = true;
        if (cur != null && cur.wv != null) cur.wv.onResume();
    }

    @Override
    protected void onDestroy() {
        if (pipReceiver != null) { try { unregisterReceiver(pipReceiver); } catch (Exception ignored) { } pipReceiver = null; }
        if (updateReceiver != null) { try { unregisterReceiver(updateReceiver); } catch (Exception ignored) { } updateReceiver = null; }
        try { geckoView.releaseSession(); } catch (Exception ignored) { }
        for (Tab t : tabs) destroyWv(t);
        super.onDestroy();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            for (Tab t : tabs) if (t != cur) destroyWv(t);
            if (level >= TRIM_MEMORY_COMPLETE) for (Tab t : tabs) t.thumb = null;
        }
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (runtime != null) runtime.configurationChanged(c);
        if (sp.getInt("theme", 0) == 0 && computeDark() != dark) {
            saveTabs();
            recreate();
        }
    }

    // ======================================================================
    // Tab & phiên Gecko
    // ======================================================================

    void switchTo(Tab t) {
        if (t != cur) hideTrBar();
        if (snapView != null && t != cur) hideSnapshot();
        if (t == null) return;
        if (cur != null && cur != t && cur.wv != null) {
            captureThumb(cur);
            cur.wv.onPause();
            if (findBar.getVisibility() == View.VISIBLE) closeFind();
        }
        cur = t;
        Web w = ensureWv(t);
        attachToView(w, 0);
        w.onResume();
        t.lastUsed = System.currentTimeMillis();
        progress.setVisibility(w.loading ? View.VISIBLE : View.GONE);
        trimLiveTabs();
        updateUi();
    }

    void attachToView(Web w, int attempt) {
        if (geckoView.getSession() == w.s) return;
        if (!w.s.isOpen()) {
            if (attempt < 30) ui.postDelayed(() -> { if (cur != null && cur.wv == w) attachToView(w, attempt + 1); }, 50);
            return;
        }
        try {
            geckoView.releaseSession();
            geckoView.setSession(w.s);
        } catch (Exception ignored) { }
    }

    Web ensureWv(Tab t) {
        if (t.wv == null) {
            createWebView(t, true);
            restoreOrLoad(t);
        }
        return t.wv;
    }

    void destroyWv(Tab t) {
        if (t.wv == null) return;
        String u = t.wv.url;
        if (u != null && !u.isEmpty()) t.url = u;
        try { if (geckoView != null && geckoView.getSession() == t.wv.s) geckoView.releaseSession(); } catch (Exception ignored) { }
        t.wv.destroy();
        t.wv = null;
    }

    void clearIncognitoTraces() { /* phiên riêng tư của Gecko tự xóa sạch khi đóng */ }

    String currentUrl(Tab t) {
        if (t == null) return "";
        String u = t.wv != null ? t.wv.url : null;
        if (u != null && !u.isEmpty()) return u;
        return t.url != null ? t.url : "";
    }

    Web createWebView(Tab t, boolean open) {
        GeckoSessionSettings st = new GeckoSessionSettings.Builder()
                .usePrivateMode(t.incognito)
                .useTrackingProtection(true)
                .userAgentMode(t.desktop ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP : GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
                .viewportMode(t.desktop ? GeckoSessionSettings.VIEWPORT_MODE_DESKTOP : GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
                .allowJavascript(sp.getBoolean("js", true))
                .suspendMediaWhenInactive(false)
                .build();
        GeckoSession s = new GeckoSession(st);
        Web w = new Web(t, s);
        t.wv = w;
        Delegates d = new Delegates(t, w);
        s.setNavigationDelegate(d);
        s.setProgressDelegate(d);
        s.setContentDelegate(d);
        s.setPermissionDelegate(d);
        s.setPromptDelegate(d);
        s.setHistoryDelegate(d);
        s.setMediaSessionDelegate(new MediaDelegate(t));
        s.setSelectionActionDelegate(new BasicSelectionActionDelegate(this));
        if (open) s.open(runtime);
        attachShield(t);
        return w;
    }

    void applySettings(Tab t, Web w) {
        GeckoSessionSettings st = w.s.getSettings();
        st.setAllowJavascript(sp.getBoolean("js", true));
    }

    void applySettingsAll() {
        if (runtime != null) applyRuntimeSettings();
        for (Tab t : tabs) if (t.wv != null) applySettings(t, t.wv);
        sendCfg();
    }

    void applyFontSize(int v) { if (runtime != null) runtime.getSettings().setFontSizeFactor(v / 100f); }

    static String mapUrl(String u) {
        if (u == null) return "";
        if (u.startsWith(DATA_HOME)) return HOME;
        if (u.startsWith(DATA_READER)) return HOME + "reader";
        return u;
    }

    static String b64(String s) { return Base64.encodeToString(s.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP); }

    static String hostOf(String u) {
        try { String h = Uri.parse(u).getHost(); return h == null ? "" : h; } catch (Exception e) { return ""; }
    }

    void handleHomeAction(Tab t, Uri u) {
        if (t.wv == null || !isHome(t.wv.url)) return;
        String p = u.getPath() == null ? "" : u.getPath();
        if (p.startsWith("/go")) { String q = u.getQueryParameter("q"); if (q != null && !q.trim().isEmpty()) loadInput(q); }
        else if (p.startsWith("/add")) showDialAdd(null, null);
        else if (p.startsWith("/shield")) showShieldDialog();
        else if (p.startsWith("/vpn")) setVpn(!sp.getBoolean("vpn", false));
    }

    /** Tất cả các sự kiện của một phiên Gecko. */
    final class Delegates implements GeckoSession.NavigationDelegate, GeckoSession.ProgressDelegate,
            GeckoSession.ContentDelegate, GeckoSession.PermissionDelegate, GeckoSession.PromptDelegate, GeckoSession.HistoryDelegate {
        final Tab t;
        final Web w;
        Delegates(Tab t, Web w) { this.t = t; this.w = w; }

        // ----- Điều hướng -----
        @Override
        public void onLocationChange(GeckoSession s, String url, List<GeckoSession.PermissionDelegate.ContentPermission> perms, Boolean gesture) {
            String u = mapUrl(url);
            if (isBlank(u) && t.url != null && !isBlank(t.url) && (t.restoring || !w.canBack)) return; // phiên mới chưa tải xong
            if (!isBlank(u)) t.restoring = false;
            w.url = u;
            t.url = u;
            t.pageHost = baseHost(hostOf(u));
            t.allowAds = sp.getStringSet("allow", new HashSet<>()).contains(t.pageHost);
            if (t == cur) updateUi();
        }

        @Override public void onCanGoBack(GeckoSession s, boolean b) { w.canBack = b; if (t == cur) updateUi(); }
        @Override public void onCanGoForward(GeckoSession s, boolean b) { w.canFwd = b; if (t == cur) updateUi(); }

        @Override
        public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s, GeckoSession.NavigationDelegate.LoadRequest req) {
            Uri u = Uri.parse(req.uri);
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            t.lastLoadUri = req.uri;
            if (HOME_HOST.equals(u.getHost())) { handleHomeAction(t, u); return GeckoResult.deny(); }
            if ((scheme.equals("http") || scheme.equals("https")) && !req.isDirectNavigation && sBgPort != null
                    && sp.getBoolean("popupGuard", true) && sp.getBoolean("adblock", true) && !t.allowAds) {
                String host = u.getHost() == null ? "" : u.getHost();
                boolean freshPopup = t.popupFresh;
                t.popupFresh = false;
                boolean autoRedirect = !req.hasUserGesture && !req.isRedirect && w.url.startsWith("http") && !baseHost(host).equals(t.pageHost);
                if (freshPopup || autoRedirect) return checkAdNavigation(t, host, freshPopup);
            }
            switch (scheme) {
                case "http": case "https": case "about": case "data": case "blob": case "file":
                case "moz-extension": case "resource": case "javascript": case "view-source":
                    return GeckoResult.allow();
            }
            openExternal(req.uri, req.hasUserGesture);
            return GeckoResult.deny();
        }

        @Override
        public GeckoResult<GeckoSession> onNewSession(GeckoSession s, String uri) {
            Tab nt = new Tab();
            nt.incognito = t.incognito;
            nt.popup = true;
            nt.popupFresh = true;
            nt.desktop = t.desktop;
            nt.url = uri;
            createWebView(nt, false);
            int idx = tabs.indexOf(t) + 1;
            tabs.add(Math.max(0, Math.min(idx, tabs.size())), nt);
            ui.post(() -> switchTo(nt));
            return GeckoResult.fromValue(nt.wv.s);
        }

        @Override
        public GeckoResult<String> onLoadError(GeckoSession s, String uri, WebRequestError err) {
            return GeckoResult.fromValue(errorPage(uri, err));
        }

        // ----- Tiến trình -----
        @Override public void onPageStart(GeckoSession s, String url) {
            w.loading = true;
            if (!url.startsWith("data:")) t.blocked.set(0);
            if (t == cur) { progress.setVisibility(View.VISIBLE); updateUi(); }
        }

        @Override public void onSessionStateChange(GeckoSession s, GeckoSession.SessionState st) {
            if (t.incognito || t.wv != w || st == null || t.restoring || isBlankState(st)) return;
            t.state = st.toString();
            scheduleSave();
        }

        @Override public void onFirstContentfulPaint(GeckoSession s) { if (t == cur) hideSnapshot(); }

        @Override public void onPageStop(GeckoSession s, boolean ok) {
            w.loading = false;
            t.restoring = false;
            if (t == cur) ui.postDelayed(MainActivity.this::hideSnapshot, 300);
            t.navCount++;
            if (t == cur) { progress.setVisibility(View.GONE); updateUi(); }
            fetchIcon(t);
        }

        @Override public void onProgressChange(GeckoSession s, int p) {
            if (t != cur) return;
            progress.setProgress(p);
            progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
            if (!urlEdit.hasFocus()) refreshBtn.setImageResource(p < 100 ? R.drawable.ic_close : R.drawable.ic_refresh);
        }

        @Override public void onSecurityChange(GeckoSession s, GeckoSession.ProgressDelegate.SecurityInformation info) {
            w.secure = info.isSecure;
            w.cert = info.certificate;
            if (t == cur) updateUi();
        }

        // ----- Nội dung -----
        @Override public void onTitleChange(GeckoSession s, String title) {
            w.title = title == null ? "" : title;
            t.title = w.title;
            String u = w.url;
            if (!t.incognito && u != null && u.startsWith("http") && sp.getBoolean("saveHistory", true) && title != null)
                new Thread(() -> db.setHistoryTitle(u, title)).start();
        }

        @Override public void onFullScreen(GeckoSession s, boolean full) { if (t == cur) setFullscreen(full); }

        @Override public void onContextMenu(GeckoSession s, int x, int y, GeckoSession.ContentDelegate.ContextElement el) {
            if (inFullscreen) return; // giữ để xem nhanh 2× khi xem phim, không hiện menu
            String link = el.linkUri;
            String img = el.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE ? el.srcUri : null;
            if ((el.type == GeckoSession.ContentDelegate.ContextElement.TYPE_VIDEO || el.type == GeckoSession.ContentDelegate.ContextElement.TYPE_AUDIO)
                    && link == null) link = el.srcUri;
            if (link != null || img != null) linkMenu(t, link, img);
        }

        @Override public void onExternalResponse(GeckoSession s, WebResponse r) { handleDownload(r, t.incognito, t.lastLoadUri); }

        @Override public void onCloseRequest(GeckoSession s) { closeTab(t); }

        @Override public void onCrash(GeckoSession s) { recover(); }
        @Override public void onKill(GeckoSession s) { recover(); }

        void recover() {
            ui.post(() -> {
                if (t.wv != w) return;
                try { if (geckoView.getSession() == w.s) geckoView.releaseSession(); } catch (Exception ignored) { }
                try { w.s.close(); } catch (Exception ignored) { }
                t.wv = null;
                if (t == cur) { switchTo(t); toast("Trang bị lỗi và đã được tải lại"); }
            });
        }

        // ----- Quyền -----
        @Override
        public void onAndroidPermissionsRequest(GeckoSession s, String[] perms, GeckoSession.PermissionDelegate.Callback cb) {
            if (perms == null || perms.length == 0) { cb.grant(); return; }
            boolean all = true;
            for (String p : perms) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) all = false;
            if (all) { cb.grant(); return; }
            androidPermCb = cb;
            requestPermissions(perms, REQ_ANDROID_PERM);
        }

        @Override
        public GeckoResult<Integer> onContentPermissionRequest(GeckoSession s, GeckoSession.PermissionDelegate.ContentPermission perm) {
            int ALLOW = GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW;
            int DENY = GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY;
            String host = hostOf(perm.uri);
            switch (perm.permission) {
                case GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION:
                    return ask("Truy cập vị trí", host + " muốn biết vị trí của bạn.");
                case GeckoSession.PermissionDelegate.PERMISSION_STORAGE_ACCESS:
                    return ask("Cho phép cookie bên thứ ba?", host + " muốn dùng cookie của " + hostOf(perm.thirdPartyOrigin) + " (thường để đăng nhập).");
                case GeckoSession.PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS:
                case GeckoSession.PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS:
                    return ask("Truy cập mạng nội bộ", host + " muốn kết nối tới thiết bị trong mạng nội bộ của bạn.");
                case GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE:
                case GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS:
                case GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE:
                    return GeckoResult.fromValue(ALLOW);
                default:
                    return GeckoResult.fromValue(DENY);
            }
        }

        GeckoResult<Integer> ask(String title, String msg) {
            GeckoResult<Integer> r = new GeckoResult<>();
            new AlertDialog.Builder(MainActivity.this).setTitle(title).setMessage(msg)
                    .setPositiveButton("Cho phép", (d, x) -> r.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW))
                    .setNegativeButton("Chặn", (d, x) -> r.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY))
                    .setOnCancelListener(d -> r.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY))
                    .show();
            return r;
        }

        @Override
        public void onMediaPermissionRequest(GeckoSession s, String uri, GeckoSession.PermissionDelegate.MediaSource[] video,
                                             GeckoSession.PermissionDelegate.MediaSource[] audio, GeckoSession.PermissionDelegate.MediaCallback cb) {
            boolean v = video != null && video.length > 0, a = audio != null && audio.length > 0;
            String what = v && a ? "camera và micro" : v ? "camera" : "micro";
            new AlertDialog.Builder(MainActivity.this).setTitle("Cho phép " + what + "?")
                    .setMessage(hostOf(uri) + " muốn dùng " + what + ".")
                    .setPositiveButton("Cho phép", (d, x) -> cb.grant(v ? video[0] : null, a ? audio[0] : null))
                    .setNegativeButton("Chặn", (d, x) -> cb.reject())
                    .setOnCancelListener(d -> cb.reject())
                    .show();
        }

        // ----- Hộp thoại của trang -----
        @Override
        public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession s, AlertPrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            new AlertDialog.Builder(MainActivity.this).setTitle(emptyTo(p.title, hostOf(w.url))).setMessage(p.message)
                    .setPositiveButton("OK", (d, x) -> r.complete(p.dismiss()))
                    .setOnCancelListener(d -> r.complete(p.dismiss())).show();
            return r;
        }

        @Override
        public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession s, ButtonPrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            new AlertDialog.Builder(MainActivity.this).setTitle(emptyTo(p.title, hostOf(w.url))).setMessage(p.message)
                    .setPositiveButton("OK", (d, x) -> r.complete(p.confirm(ButtonPrompt.Type.POSITIVE)))
                    .setNegativeButton("Hủy", (d, x) -> r.complete(p.confirm(ButtonPrompt.Type.NEGATIVE)))
                    .setOnCancelListener(d -> r.complete(p.dismiss())).show();
            return r;
        }

        @Override
        public GeckoResult<PromptResponse> onTextPrompt(GeckoSession s, TextPrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            EditText e = new EditText(MainActivity.this);
            e.setText(p.defaultValue);
            new AlertDialog.Builder(MainActivity.this).setTitle(emptyTo(p.title, hostOf(w.url))).setMessage(p.message).setView(padded(e))
                    .setPositiveButton("OK", (d, x) -> r.complete(p.confirm(e.getText().toString())))
                    .setNegativeButton("Hủy", (d, x) -> r.complete(p.dismiss()))
                    .setOnCancelListener(d -> r.complete(p.dismiss())).show();
            return r;
        }

        @Override
        public GeckoResult<PromptResponse> onAuthPrompt(GeckoSession s, AuthPrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            LinearLayout box = vbox();
            box.setPadding(dp(20), dp(8), dp(20), 0);
            EditText user = new EditText(MainActivity.this);
            user.setHint("Tên đăng nhập");
            user.setText(p.authOptions.username);
            EditText pass = new EditText(MainActivity.this);
            pass.setHint("Mật khẩu");
            pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            box.addView(user);
            box.addView(pass);
            new AlertDialog.Builder(MainActivity.this).setTitle("Đăng nhập").setMessage(p.message).setView(box)
                    .setPositiveButton("Đăng nhập", (d, x) -> r.complete(p.confirm(user.getText().toString(), pass.getText().toString())))
                    .setNegativeButton("Hủy", (d, x) -> r.complete(p.dismiss()))
                    .setOnCancelListener(d -> r.complete(p.dismiss())).show();
            return r;
        }

        void flatten(ChoicePrompt.Choice[] in, List<ChoicePrompt.Choice> out) {
            if (in == null) return;
            for (ChoicePrompt.Choice c : in) {
                if (c.separator) continue;
                if (c.items != null && c.items.length > 0) flatten(c.items, out);
                else out.add(c);
            }
        }

        @Override
        public GeckoResult<PromptResponse> onChoicePrompt(GeckoSession s, ChoicePrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            List<ChoicePrompt.Choice> list = new ArrayList<>();
            flatten(p.choices, list);
            String[] labels = new String[list.size()];
            boolean[] checked = new boolean[list.size()];
            int sel = -1;
            for (int i = 0; i < list.size(); i++) {
                labels[i] = list.get(i).label;
                checked[i] = list.get(i).selected;
                if (checked[i] && sel < 0) sel = i;
            }
            AlertDialog.Builder b = new AlertDialog.Builder(MainActivity.this);
            if (!TextUtils.isEmpty(p.title)) b.setTitle(p.title);
            if (p.type == ChoicePrompt.Type.MULTIPLE) {
                b.setMultiChoiceItems(labels, checked, (d, x, c) -> checked[x] = c)
                        .setPositiveButton("OK", (d, x) -> {
                            List<ChoicePrompt.Choice> res = new ArrayList<>();
                            for (int i = 0; i < checked.length; i++) if (checked[i]) res.add(list.get(i));
                            r.complete(p.confirm(res.toArray(new ChoicePrompt.Choice[0])));
                        })
                        .setNegativeButton("Hủy", (d, x) -> r.complete(p.dismiss()));
            } else {
                b.setSingleChoiceItems(labels, sel, (d, x) -> {
                    d.dismiss();
                    if (!list.get(x).disabled) r.complete(p.confirm(list.get(x)));
                    else r.complete(p.dismiss());
                });
            }
            b.setOnCancelListener(d -> { if (!p.isComplete()) r.complete(p.dismiss()); });
            b.show();
            return r;
        }

        @Override
        public GeckoResult<PromptResponse> onDateTimePrompt(GeckoSession s, DateTimePrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            Calendar c = Calendar.getInstance();
            String dv = p.defaultValue == null ? "" : p.defaultValue;
            try {
                Matcher m = Pattern.compile("(\\d{4})-(\\d{2})(?:-(\\d{2}))?").matcher(dv);
                if (m.find()) c.set(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)) - 1, m.group(3) != null ? Integer.parseInt(m.group(3)) : 1);
                Matcher tm = Pattern.compile("(\\d{2}):(\\d{2})").matcher(dv);
                if (tm.find()) { c.set(Calendar.HOUR_OF_DAY, Integer.parseInt(tm.group(1))); c.set(Calendar.MINUTE, Integer.parseInt(tm.group(2))); }
            } catch (Exception ignored) { }
            final int type = p.type;
            if (type == DateTimePrompt.Type.TIME) {
                TimePickerDialog td = new TimePickerDialog(MainActivity.this, (v, h, mi) ->
                        r.complete(p.confirm(String.format(Locale.US, "%02d:%02d", h, mi))), c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true);
                td.setOnCancelListener(d -> r.complete(p.dismiss()));
                td.show();
                return r;
            }
            DatePickerDialog dd = new DatePickerDialog(MainActivity.this, (v, y, mo, da) -> {
                if (type == DateTimePrompt.Type.MONTH) r.complete(p.confirm(String.format(Locale.US, "%04d-%02d", y, mo + 1)));
                else if (type == DateTimePrompt.Type.WEEK) {
                    Calendar k = Calendar.getInstance(Locale.FRANCE);
                    k.set(y, mo, da);
                    r.complete(p.confirm(String.format(Locale.US, "%04d-W%02d", k.get(Calendar.YEAR), k.get(Calendar.WEEK_OF_YEAR))));
                } else if (type == DateTimePrompt.Type.DATETIME_LOCAL) {
                    TimePickerDialog td = new TimePickerDialog(MainActivity.this, (tv, h, mi) ->
                            r.complete(p.confirm(String.format(Locale.US, "%04d-%02d-%02dT%02d:%02d", y, mo + 1, da, h, mi))),
                            c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true);
                    td.setOnCancelListener(d -> r.complete(p.dismiss()));
                    td.show();
                } else r.complete(p.confirm(String.format(Locale.US, "%04d-%02d-%02d", y, mo + 1, da)));
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
            dd.setOnCancelListener(d -> r.complete(p.dismiss()));
            dd.show();
            return r;
        }

        @Override
        public GeckoResult<PromptResponse> onColorPrompt(GeckoSession s, ColorPrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            String[] names = {"Đen", "Trắng", "Xám", "Đỏ", "Cam", "Vàng", "Xanh lá", "Xanh ngọc", "Xanh dương", "Tím", "Hồng", "Nâu"};
            String[] hexes = {"#000000", "#ffffff", "#808080", "#e53935", "#fb8c00", "#fdd835", "#43a047", "#00acc1", "#1e88e5", "#8e24aa", "#d81b60", "#6d4c41"};
            new AlertDialog.Builder(MainActivity.this).setTitle("Chọn màu")
                    .setItems(names, (d, x) -> r.complete(p.confirm(hexes[x])))
                    .setOnCancelListener(d -> r.complete(p.dismiss())).show();
            return r;
        }

        @Override
        public GeckoResult<PromptResponse> onFilePrompt(GeckoSession s, FilePrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            List<String> mimes = new ArrayList<>();
            if (p.mimeTypes != null) for (String m : p.mimeTypes) {
                if (m == null || m.isEmpty()) continue;
                if (m.startsWith(".")) { String mm = MimeTypeMap.getSingleton().getMimeTypeFromExtension(m.substring(1)); if (mm != null) mimes.add(mm); }
                else mimes.add(m);
            }
            i.setType(mimes.size() == 1 ? mimes.get(0) : "*/*");
            if (mimes.size() > 1) i.putExtra(Intent.EXTRA_MIME_TYPES, mimes.toArray(new String[0]));
            if (p.type == FilePrompt.Type.MULTIPLE) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try {
                filePrompt = p;
                fileResult = r;
                startActivityForResult(Intent.createChooser(i, "Chọn tệp"), REQ_FILE);
            } catch (ActivityNotFoundException e) {
                filePrompt = null; fileResult = null;
                r.complete(p.dismiss());
                toast("Không mở được trình chọn tệp");
            }
            return r;
        }

        @Override
        public GeckoResult<PromptResponse> onPopupPrompt(GeckoSession s, PopupPrompt p) {
            if (!sp.getBoolean("blockPopups", true)) return GeckoResult.fromValue(p.confirm(AllowOrDeny.ALLOW));
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            new AlertDialog.Builder(MainActivity.this).setTitle("Đã chặn cửa sổ bật lên")
                    .setMessage(hostOf(w.url) + " muốn mở:\n" + (p.targetUri == null ? "" : p.targetUri))
                    .setPositiveButton("Cho phép", (d, x) -> r.complete(p.confirm(AllowOrDeny.ALLOW)))
                    .setNegativeButton("Chặn", (d, x) -> r.complete(p.confirm(AllowOrDeny.DENY)))
                    .setOnCancelListener(d -> r.complete(p.confirm(AllowOrDeny.DENY))).show();
            return r;
        }

        @Override
        public GeckoResult<PromptResponse> onBeforeUnloadPrompt(GeckoSession s, BeforeUnloadPrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            new AlertDialog.Builder(MainActivity.this).setTitle("Rời khỏi trang?")
                    .setMessage("Những thay đổi bạn đã nhập có thể không được lưu.")
                    .setPositiveButton("Rời trang", (d, x) -> r.complete(p.confirm(AllowOrDeny.ALLOW)))
                    .setNegativeButton("Ở lại", (d, x) -> r.complete(p.confirm(AllowOrDeny.DENY)))
                    .setOnCancelListener(d -> r.complete(p.confirm(AllowOrDeny.DENY))).show();
            return r;
        }

        @Override
        public GeckoResult<PromptResponse> onRepostConfirmPrompt(GeckoSession s, RepostConfirmPrompt p) {
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            new AlertDialog.Builder(MainActivity.this).setTitle("Gửi lại biểu mẫu?")
                    .setMessage("Trang này cần gửi lại dữ liệu bạn đã nhập (ví dụ: thanh toán có thể bị lặp).")
                    .setPositiveButton("Gửi lại", (d, x) -> r.complete(p.confirm(AllowOrDeny.ALLOW)))
                    .setNegativeButton("Hủy", (d, x) -> r.complete(p.confirm(AllowOrDeny.DENY)))
                    .setOnCancelListener(d -> r.complete(p.confirm(AllowOrDeny.DENY))).show();
            return r;
        }

        @Override
        public GeckoResult<PromptResponse> onLoginSave(GeckoSession s, AutocompleteRequest<Autocomplete.LoginSaveOption> req) {
            if (t.incognito || !sp.getBoolean("savePasswords", true) || req.options == null || req.options.length == 0)
                return GeckoResult.fromValue(req.dismiss());
            Autocomplete.LoginSaveOption opt = req.options[0];
            Autocomplete.LoginEntry e = opt.value;
            if (vault.isNever(e.origin)) return GeckoResult.fromValue(req.dismiss());
            boolean update = vault.hasUser(e.origin, e.username);
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            String who = TextUtils.isEmpty(e.username) ? "(không có tên đăng nhập)" : e.username;
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle(update ? "Cập nhật mật khẩu?" : "Lưu mật khẩu?")
                    .setMessage(baseHost(hostOf(e.origin)) + "\nTài khoản: " + who + "\n\nMật khẩu được mã hóa và chỉ lưu trên máy này.")
                    .setPositiveButton(update ? "Cập nhật" : "Lưu", (d, x) -> r.complete(req.confirm(opt)))
                    .setNeutralButton("Không bao giờ", (d, x) -> { vault.addNever(e.origin); r.complete(req.dismiss()); })
                    .setNegativeButton("Lúc khác", (d, x) -> r.complete(req.dismiss()))
                    .setOnCancelListener(d -> r.complete(req.dismiss()))
                    .show();
            return r;
        }

        @Override
        public GeckoResult<PromptResponse> onLoginSelect(GeckoSession s, AutocompleteRequest<Autocomplete.LoginSelectOption> req) {
            if (req.options == null || req.options.length == 0) return GeckoResult.fromValue(req.dismiss());
            // đã đóng 1 lần (hoặc chọn "Không hỏi lại") cho trang này -> không hiện nữa
            final String site = baseHost(hostOf(w.url));
            if (selectDismissed.contains(site) || sp.getStringSet("noSelectPrompt", new HashSet<>()).contains(site))
                return GeckoResult.fromValue(req.dismiss());
            GeckoResult<PromptResponse> r = new GeckoResult<>();
            String[] names = new String[req.options.length];
            for (int i = 0; i < names.length; i++) {
                Autocomplete.LoginEntry e = req.options[i].value;
                names[i] = TextUtils.isEmpty(e.username) ? "(không có tên) · " + baseHost(hostOf(e.origin)) : e.username;
            }
            final boolean[] done = {false};
            AlertDialog dlg = new AlertDialog.Builder(MainActivity.this).setTitle("Chọn tài khoản để đăng nhập")
                    .setItems(names, (d, x) -> { done[0] = true; r.complete(req.confirm(req.options[x])); })
                    .setNegativeButton("Đóng", null)
                    .setNeutralButton("Không hỏi lại trang này", (d, x) -> {
                        Set<String> set = new HashSet<>(sp.getStringSet("noSelectPrompt", new HashSet<>()));
                        set.add(site);
                        sp.edit().putStringSet("noSelectPrompt", set).apply();
                        toast("Sẽ không hỏi chọn tài khoản ở " + site + " nữa");
                    })
                    .create();
            dlg.setOnDismissListener(d -> {
                if (done[0]) return;
                selectDismissed.add(site);   // đóng rồi thì không hiện lại cho trang này
                if (!p_isComplete(req)) r.complete(req.dismiss());
            });
            dlg.show();
            return r;
        }

        @Override
        public GeckoResult<PromptResponse> onSharePrompt(GeckoSession s, SharePrompt p) {
            String text = TextUtils.isEmpty(p.uri) ? p.text : (TextUtils.isEmpty(p.text) ? p.uri : p.text + "\n" + p.uri);
            share(text == null ? "" : text, p.title);
            return GeckoResult.fromValue(p.confirm(SharePrompt.Result.SUCCESS));
        }

        // ----- Lịch sử -----
        @Override
        public GeckoResult<Boolean> onVisited(GeckoSession s, String url, String last, int flags) {
            if ((flags & GeckoSession.HistoryDelegate.VISIT_TOP_LEVEL) != 0
                    && (flags & GeckoSession.HistoryDelegate.VISIT_REDIRECT_SOURCE) == 0
                    && (flags & GeckoSession.HistoryDelegate.VISIT_UNRECOVERABLE_ERROR) == 0
                    && !t.incognito && sp.getBoolean("saveHistory", true) && url != null && url.startsWith("http")) {
                final String title = w.title;
                new Thread(() -> db.addHistory(title, url)).start();
            }
            return GeckoResult.fromValue(true);
        }
    }

    static String emptyTo(String s, String d) { return TextUtils.isEmpty(s) ? d : s; }

    View padded(View v) {
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(20), dp(8), dp(20), 0);
        f.addView(v);
        return f;
    }

    String errorPage(String uri, WebRequestError err) {
        String title, msg;
        int code = err == null ? 0 : err.code;
        int cat = err == null ? 0 : err.category;
        if (cat == WebRequestError.ERROR_CATEGORY_SAFEBROWSING) {
            title = "⚠ Trang nguy hiểm";
            msg = "Trang này đã bị báo cáo là lừa đảo hoặc chứa phần mềm độc hại. Speed Browser đã chặn để bảo vệ bạn.";
        } else if (code == WebRequestError.ERROR_UNKNOWN_HOST) {
            title = "Không tìm thấy trang";
            msg = "Kiểm tra lại địa chỉ hoặc kết nối mạng. Nếu trang bị nhà mạng chặn, hãy bật “Chống chặn web” trong menu.";
        } else if (code == WebRequestError.ERROR_OFFLINE) {
            title = "Không có kết nối mạng";
            msg = "Hãy bật Wi-Fi hoặc dữ liệu di động rồi thử lại.";
        } else if (code == WebRequestError.ERROR_HTTPS_ONLY) {
            title = "Trang không hỗ trợ HTTPS";
            msg = "Bạn đang bật “Chỉ dùng HTTPS”. Trang này chỉ có kết nối không mã hóa. Tắt tùy chọn đó trong Cài đặt → Bảo mật nếu vẫn muốn mở.";
        } else if (cat == WebRequestError.ERROR_CATEGORY_SECURITY) {
            title = "⚠ Kết nối không an toàn";
            msg = "Chứng chỉ bảo mật của trang không hợp lệ. Kẻ gian có thể đang cố đánh cắp thông tin của bạn, nên Speed Browser đã dừng lại.";
        } else if (cat == WebRequestError.ERROR_CATEGORY_NETWORK) {
            title = "Không kết nối được";
            msg = "Máy chủ không phản hồi hoặc kết nối bị gián đoạn. Hãy thử lại sau.";
        } else {
            title = "Không mở được trang";
            msg = "Đã xảy ra lỗi (mã " + code + ").";
        }
        String bg = dark ? "#121316" : "#ffffff", tx = dark ? "#e6e7ea" : "#1f2329", mut = dark ? "#9aa0a8" : "#6b7280";
        String html = "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content=\"width=device-width,initial-scale=1\"><title>" + esc(title) + "</title>" +
                "<style>body{margin:0;background:" + bg + ";color:" + tx + ";font-family:system-ui,sans-serif;display:flex;min-height:100vh;align-items:center;justify-content:center}" +
                ".b{max-width:420px;padding:28px;text-align:center}h1{font-size:22px}p{color:" + mut + ";line-height:1.55}.u{font-size:12px;word-break:break-all;color:" + mut + "}" +
                "a.btn{display:inline-block;margin-top:18px;padding:12px 26px;border-radius:24px;color:#fff;text-decoration:none;font-weight:600;" +
                "background:linear-gradient(110deg,#00C6FF,#7B2FF7,#F107A3)}</style></head><body><div class=b><h1>" + esc(title) + "</h1><p>" + esc(msg) + "</p>" +
                "<p class=u>" + esc(uri) + "</p><a class=btn href=\"" + esc(uri) + "\">Thử lại</a></div></body></html>";
        return DATA_ERROR + b64(html);
    }

    void fetchIcon(Tab t) {
        if (t.incognito || executor == null) return;
        String u = currentUrl(t);
        if (!u.startsWith("http")) return;
        String host = hostOf(u);
        if (host.isEmpty()) return;
        Bitmap c = iconCache.get(host);
        if (c != null) { t.icon = c; return; }
        try {
            executor.fetch(new WebRequest.Builder("https://www.google.com/s2/favicons?domain=" + host + "&sz=64").build())
                    .accept(r -> {
                        if (r == null || r.statusCode != 200 || r.body == null) return;
                        InputStream in = r.body;
                        new Thread(() -> {
                            try {
                                Bitmap b = BitmapFactory.decodeStream(in);
                                in.close();
                                if (b != null && b.getWidth() >= 16) ui.post(() -> { iconCache.put(host, b); if (host.equals(hostOf(currentUrl(t)))) t.icon = b; });
                            } catch (Exception ignored) { }
                        }).start();
                    }, e -> { });
        } catch (Exception ignored) { }
    }

    // ======================================================================
    // Toàn màn hình
    // ======================================================================

    @SuppressWarnings("deprecation")
    void setFullscreen(boolean on) {
        inFullscreen = on;
        View d = getWindow().getDecorView();
        if (on) {
            topBar.setVisibility(View.GONE);
            bottomBar.setVisibility(View.GONE);
            findBar.setVisibility(View.GONE);
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            if (Build.VERSION.SDK_INT >= 30 && getWindow().getDecorView().getWindowInsetsController() != null) {
                getWindow().getDecorView().getWindowInsetsController().hide(WindowInsets.Type.systemBars());
                getWindow().getDecorView().getWindowInsetsController().setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
            root.setBackgroundColor(Color.BLACK);
            root.requestApplyInsets();
            startVideoMode();
        } else {
            topBar.setVisibility(View.VISIBLE);
            bottomBar.setVisibility(View.VISIBLE);
            d.setSystemUiVisibility(0);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            if (Build.VERSION.SDK_INT >= 30 && getWindow().getDecorView().getWindowInsetsController() != null)
                getWindow().getDecorView().getWindowInsetsController().show(WindowInsets.Type.systemBars());
            applyBarColors();
            root.requestApplyInsets();
            stopVideoMode();
        }
    }

    void exitFullscreen() {
        if (cur != null && cur.wv != null) cur.wv.s.exitFullScreen();
        setFullscreen(false);
    }

    // ======================================================================
    // Điều hướng
    // ======================================================================

    void goHome() {
        if (cur == null) return;
        clearUrlFocus();
        ensureWv(cur).loadUrl(homeUrl());
    }

    void loadInput(String s) {
        clearUrlFocus();
        String u = toUrl(s);
        if (u.startsWith("javascript:")) return;
        if (cur == null) { newTab(u, false, true); return; }
        ensureWv(cur).loadUrl(u);
    }

    void openReader() {
        if (cur == null || cur.wv == null) return;
        if (cur.wv.port == null) { toast("Trang chưa sẵn sàng, thử lại sau giây lát"); return; }
        try { cur.wv.port.postMessage(new JSONObject().put("cmd", "reader")); } catch (Exception ignored) { }
    }

    void showReader(JSONObject o) {
        if (o.optInt("n") < 200) { toast("Không tìm thấy nội dung bài viết để đọc"); return; }
        String bg = dark ? "#16171A" : "#FBF8F1", tx = dark ? "#DADCE0" : "#26231E";
        readerHtml = "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content=\"width=device-width,initial-scale=1\">" +
                "<title>" + esc(o.optString("t")) + "</title><style>body{margin:0;background:" + bg + ";color:" + tx + ";font:19px/1.7 Georgia,'Noto Serif',serif}" +
                ".w{max-width:680px;margin:auto;padding:22px 20px 60px}h1{font-size:27px;line-height:1.3}h2,h3{line-height:1.35}" +
                "img{max-width:100%;height:auto;border-radius:8px;margin:10px 0}blockquote{border-left:3px solid #888;margin:0;padding-left:14px;opacity:.85}" +
                ".src{font:13px system-ui,sans-serif;opacity:.6;word-break:break-all}a{color:inherit}</style></head><body><div class=w>" +
                "<div class=src>" + esc(displayUrl(o.optString("u"))) + "</div><h1>" + esc(o.optString("t")) + "</h1>" + o.optString("h") +
                "<p class=src><a href=\"" + esc(o.optString("u")) + "\">Xem trang gốc</a></p></div></body></html>";
        cur.wv.loadUrl(HOME + "reader");
    }

    // ======================================================================
    // Tải xuống
    // ======================================================================

    static String header(Map<String, String> h, String name) {
        if (h == null) return null;
        for (Map.Entry<String, String> e : h.entrySet()) if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) return e.getValue();
        return null;
    }

    void askDownload(String url, String ua, String cd, String mime) {
        if (url == null) return;
        if (url.startsWith("blob:")) { toast("Trang này dùng kiểu tải không được hỗ trợ (blob)"); return; }
        if (url.startsWith("data:")) { saveDataUrl(url); return; }
        boolean priv = cur != null && cur.incognito;
        toast("Đang chuẩn bị tải…");
        WebRequest.Builder rb = new WebRequest.Builder(url);
        if (cur != null && currentUrl(cur).startsWith("http")) rb.referrer(currentUrl(cur));
        executor.fetch(rb.build(), priv ? GeckoWebExecutor.FETCH_FLAGS_PRIVATE : GeckoWebExecutor.FETCH_FLAGS_NONE)
                .accept(r -> handleDownload(r, priv, url), e -> toast("Không tải được tệp"));
    }

    void handleDownload(WebResponse r, boolean priv) { handleDownload(r, priv, null); }

    /** Đọc thử phần đầu tệp để đặt đúng tên + đuôi, rồi hỏi người dùng. */
    void handleDownload(WebResponse r, boolean priv, String origUrl) {
        if (r == null || r.body == null) { toast("Không tải được tệp"); return; }
        final String referrer = cur != null && currentUrl(cur).startsWith("http") ? currentUrl(cur) : null;
        new Thread(() -> {
            java.io.BufferedInputStream in = new java.io.BufferedInputStream(r.body, 256 * 1024);
            byte[] head = new byte[64 * 1024];
            int n = 0;
            try {
                in.mark(256 * 1024);
                int k;
                while (n < head.length && (k = in.read(head, n, head.length - n)) > 0) n += k;
                in.reset();
            } catch (Exception ignored) { }
            String cd = Downloader.header(r.headers, "Content-Disposition");
            String mime = Downloader.header(r.headers, "Content-Type");
            if (mime != null) mime = mime.split(";")[0].trim().toLowerCase(Locale.ROOT);
            String name = Downloader.resolveName(cd, r.uri, origUrl, mime, head, n);
            final String fmime = mime;
            ui.post(() -> confirmDownload(r, in, origUrl, name, fmime, priv, referrer));
        }, "dl-probe").start();
    }

    void confirmDownload(WebResponse r, InputStream body, String origUrl, String name, String mime, boolean priv, String referrer) {
        long len = -1;
        try { len = Long.parseLong(Downloader.header(r.headers, "Content-Length").trim()); } catch (Exception ignored) { }
        String ar = Downloader.header(r.headers, "Accept-Ranges");
        boolean canSplit = ar != null && ar.toLowerCase(Locale.ROOT).contains("bytes") && len >= 2L * 1024 * 1024;
        boolean accel = sp.getBoolean("dlAccel", true);
        int threads = sp.getInt("dlThreads", 4);

        LinearLayout box = vbox();
        box.setPadding(dp(22), dp(6), dp(22), 0);
        EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setText(name);
        String e = Downloader.ext(name);
        et.setSelection(0, e.isEmpty() ? name.length() : name.length() - e.length() - 1);
        box.addView(et);
        String low = name.toLowerCase(Locale.ROOT);
        boolean risky = low.matches(".*\\.(apk|apks|xapk|exe|msi|bat|cmd|scr|vbs|jar|dex|sh)$");
        StringBuilder info = new StringBuilder();
        info.append(len > 0 ? Downloader.size(len) : "Không rõ dung lượng");
        if (accel) info.append(canSplit ? " · ⚡ tăng tốc " + threads + " luồng" : " · máy chủ không hỗ trợ tải đa luồng");
        info.append("\nTừ: ").append(hostOf(r.uri));
        if (risky) info.append("\n\n⚠ Loại tệp này có thể cài phần mềm độc hại lên thiết bị. Chỉ tải nếu bạn tin tưởng nguồn này.");
        TextView tv = label(info.toString(), 13, cHint, false);
        tv.setPadding(dp(4), dp(8), dp(4), 0);
        box.addView(tv);
        final boolean[] started = {false};
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(risky ? "⚠ Tải tệp có thể gây hại?" : "Tải xuống tệp?")
                .setView(box)
                .setPositiveButton("Tải xuống", (d, w) -> {
                    started[0] = true;
                    String nm = Downloader.safe(et.getText().toString().trim());
                    Runnable run = () -> {
                        Downloader.get(this).start(r, body, origUrl, nm, mime, priv, referrer, accel, threads);
                        toast("Đang tải: " + nm);
                    };
                    if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                        pendingDownload = run;
                        requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
                    } else run.run();
                })
                .setNegativeButton("Hủy", null)
                .create();
        dlg.setOnDismissListener(d -> { if (!started[0]) closeQuietly(body); });
        dlg.show();
    }

    // ---------- Màn hình Tải xuống ----------
    void showDownloads() {
        Downloader dm = Downloader.get(this);
        LinearLayout box = vbox();
        box.addView(handle());
        final Dialog[] dlg = new Dialog[1];
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(18), 0, dp(6), dp(4));
        head.addView(label("Tải xuống", 17, cText, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView folder = label("Thư mục", 13, cAccent, true);
        folder.setPadding(dp(10), dp(10), dp(10), dp(10));
        folder.setBackground(ripple(true));
        folder.setOnClickListener(v -> { try { startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)); } catch (Exception ex) { toast("Không mở được"); } });
        head.addView(folder);
        TextView clr = label("Xóa danh sách", 13, cHint, true);
        clr.setPadding(dp(10), dp(10), dp(10), dp(10));
        clr.setBackground(ripple(true));
        clr.setOnClickListener(v -> dm.clearFinished());
        head.addView(clr);
        box.addView(head);
        LinearLayout list = vbox();
        list.setPadding(0, 0, 0, dp(12));
        Runnable fill = () -> {
            list.removeAllViews();
            List<Downloader.Job> js;
            synchronized (dm.jobs) { js = new ArrayList<>(dm.jobs); }
            if (js.isEmpty()) {
                TextView e = label("Chưa có tệp nào.", 14, cHint, false);
                e.setPadding(dp(18), dp(12), dp(18), dp(24));
                list.addView(e);
            }
            for (Downloader.Job j : js) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(18), dp(10), dp(6), dp(10));
                row.setBackground(ripple(false));
                ImageView ic = new ImageView(this);
                ic.setImageResource(j.state == Downloader.RUNNING ? R.drawable.ic_download : R.drawable.ic_reader);
                ic.setColorFilter(j.state == Downloader.FAILED ? 0xFFDC2626 : j.state == Downloader.RUNNING ? cAccent : cHint);
                row.addView(ic, new LinearLayout.LayoutParams(dp(22), dp(22)));
                LinearLayout tx = vbox();
                tx.setPadding(dp(14), 0, dp(6), 0);
                TextView a = label(j.name, 14.5f, cText, false);
                a.setSingleLine(true);
                a.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                tx.addView(a);
                if (j.state == Downloader.RUNNING) {
                    ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                    pb.setMax(1000);
                    pb.setIndeterminate(j.total <= 0);
                    if (j.total > 0) pb.setProgress((int) (j.done.get() * 1000 / j.total));
                    pb.setProgressTintList(ColorStateList.valueOf(cAccent));
                    tx.addView(pb, new LinearLayout.LayoutParams(-1, dp(8)));
                }
                tx.addView(label(Downloader.status(j), 12, cHint, false));
                row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
                if (j.state == Downloader.RUNNING) {
                    ImageView x = iconBtn(R.drawable.ic_close, v -> dm.cancel(j.id));
                    tintIcons.remove(x);
                    x.setColorFilter(cHint);
                    row.addView(x, new LinearLayout.LayoutParams(dp(40), dp(40)));
                } else if (j.state == Downloader.DONE) {
                    row.setOnClickListener(v -> { try { startActivity(dm.openIntent(j)); } catch (Exception ex) { toast("Không có ứng dụng mở được tệp này"); } });
                    row.setOnLongClickListener(v -> {
                        new AlertDialog.Builder(this).setTitle(j.name).setItems(new String[]{"Mở", "Chia sẻ", "Xóa khỏi danh sách"}, (d, w) -> {
                            if (w == 0) { try { startActivity(dm.openIntent(j)); } catch (Exception ex) { toast("Không mở được"); } }
                            else if (w == 1) {
                                Intent si = new Intent(Intent.ACTION_SEND).setType(j.mime).putExtra(Intent.EXTRA_STREAM, j.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                startActivity(Intent.createChooser(si, "Chia sẻ"));
                            } else dm.remove(j);
                        }).show();
                        return true;
                    });
                } else {
                    row.setOnClickListener(v -> dm.remove(j));
                }
                list.addView(row);
            }
        };
        fill.run();
        dm.listener = () -> { if (dlg[0] != null && dlg[0].isShowing()) fill.run(); };
        box.addView(limitedScroll(list, 65));
        dlg[0] = sheet(box);
        dlg[0].setOnDismissListener(d -> dm.listener = null);
    }

    static void closeQuietly(InputStream in) { new Thread(() -> { try { in.close(); } catch (Exception ignored) { } }).start(); }

    void createChannels() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(new NotificationChannel("dl", "Tải xuống", NotificationManager.IMPORTANCE_LOW));
    }

    void saveStream(InputStream in, String name, String mime, long len) { saveStream(in, name, mime, len, null); }

    void saveStream(InputStream in, String name, String mime, long len, java.util.function.Consumer<Uri> onDone) {
        final int id = (int) (System.currentTimeMillis() & 0x7FFFFFF);
        NotificationManager nm = getSystemService(NotificationManager.class);
        toast("Đang tải: " + name);
        new Thread(() -> {
            Uri out = null;
            boolean ok = false;
            try {
                OutputStream os;
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                    if (mime != null) v.put(MediaStore.Downloads.MIME_TYPE, mime);
                    v.put(MediaStore.Downloads.IS_PENDING, 1);
                    out = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                    os = getContentResolver().openOutputStream(out);
                } else {
                    File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                    //noinspection ResultOfMethodCallIgnored
                    dir.mkdirs();
                    File f = new File(dir, name);
                    os = new FileOutputStream(f);
                }
                byte[] buf = new byte[64 * 1024];
                long done = 0, last = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    os.write(buf, 0, n);
                    done += n;
                    long now = System.currentTimeMillis();
                    if (now - last > 400 && nm != null) {
                        last = now;
                        Notification.Builder nb = new Notification.Builder(this, "dl").setSmallIcon(android.R.drawable.stat_sys_download)
                                .setContentTitle(name).setOngoing(true).setOnlyAlertOnce(true);
                        if (len > 0) nb.setProgress(100, (int) (done * 100 / len), false).setContentText((done * 100 / len) + "%");
                        else nb.setProgress(0, 0, true).setContentText(done / 1024 + " KB");
                        try { nm.notify(id, nb.build()); } catch (SecurityException ignored) { }
                    }
                }
                os.close();
                in.close();
                if (Build.VERSION.SDK_INT >= 29 && out != null) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.Downloads.IS_PENDING, 0);
                    getContentResolver().update(out, v, null, null);
                }
                ok = true;
            } catch (Exception e) {
                if (out != null) try { getContentResolver().delete(out, null, null); } catch (Exception ignored) { }
            }
            final boolean fok = ok;
            final Uri fout = out;
            ui.post(() -> {
                toast(fok ? "Đã tải xong: " + name : "Tải thất bại: " + name);
                if (fok && onDone != null && fout != null) onDone.accept(fout);
                if (nm == null) return;
                Notification.Builder nb = new Notification.Builder(this, "dl")
                        .setSmallIcon(fok ? android.R.drawable.stat_sys_download_done : android.R.drawable.stat_notify_error)
                        .setContentTitle(name).setContentText(fok ? "Đã tải xong · chạm để mở" : "Tải thất bại").setAutoCancel(true);
                if (fok && fout != null) {
                    Intent open = new Intent(Intent.ACTION_VIEW);
                    open.setDataAndType(fout, mime != null ? mime : "*/*");
                    open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                    nb.setContentIntent(PendingIntent.getActivity(this, id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
                }
                try { nm.notify(id, nb.build()); } catch (SecurityException ignored) { }
            });
        }).start();
    }

    void saveDataUrl(String url) {
        try {
            int comma = url.indexOf(',');
            String meta = url.substring(5, comma);
            String mime = meta.split(";")[0];
            byte[] data = meta.contains("base64") ? Base64.decode(url.substring(comma + 1), 0)
                    : Uri.decode(url.substring(comma + 1)).getBytes(StandardCharsets.UTF_8);
            String ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
            String name = "speed_" + System.currentTimeMillis() + "." + (ext == null ? "bin" : ext);
            saveStream(new java.io.ByteArrayInputStream(data), name, mime, data.length);
        } catch (Exception e) {
            toast("Không lưu được tệp");
        }
    }

    // ======================================================================
    // Menu: máy tính / PDF / ảnh xem trước / bảo mật trang / xóa dữ liệu
    // ======================================================================

    void toggleDesktop() {
        cur.desktop = !cur.desktop;
        Web w = ensureWv(cur);
        GeckoSessionSettings st = w.s.getSettings();
        st.setUserAgentMode(cur.desktop ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP : GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
        st.setViewportMode(cur.desktop ? GeckoSessionSettings.VIEWPORT_MODE_DESKTOP : GeckoSessionSettings.VIEWPORT_MODE_MOBILE);
        w.s.reload();
        toast(cur.desktop ? "Đã chuyển sang bản máy tính" : "Đã chuyển sang bản di động");
    }

    void printPage() {
        if (cur == null || cur.wv == null || isHome(currentUrl(cur))) return;
        String title = cur.title == null || cur.title.isEmpty() ? "Trang web" : cur.title;
        String name = title.replaceAll("[\\\\/:*?\"<>|]", " ").trim();
        if (name.length() > 60) name = name.substring(0, 60);
        final String fname = name + ".pdf";
        toast("Đang tạo PDF…");
        cur.wv.s.saveAsPdf().accept(in -> { if (in != null) saveStream(in, fname, "application/pdf", -1); }, e -> toast("Không tạo được PDF"));
    }

    void captureThumb(Tab t) {
        if (t == null || t.wv == null || geckoView == null || geckoView.getSession() != t.wv.s) return;
        try {
            geckoView.capturePixels().accept(b -> { if (b != null) t.thumb = makeThumb(b); }, e -> { });
        } catch (Exception ignored) { }
    }

    Bitmap makeThumb(Bitmap b) {
        int w = b.getWidth(), h = Math.min(b.getHeight(), Math.round(b.getWidth() * 1.3f));
        float s = Math.min(1f, dp(160) / (float) w);
        Bitmap out = Bitmap.createBitmap(Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)), Bitmap.Config.RGB_565);
        Canvas c = new Canvas(out);
        c.scale(s, s);
        c.drawBitmap(b, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG));
        b.recycle();
        return out;
    }

    static String certField(String dn, String key) {
        if (dn == null) return null;
        Matcher m = Pattern.compile("(?:^|,)\\s*" + key + "=([^,]+)").matcher(dn);
        return m.find() ? m.group(1).trim() : null;
    }

    void showSiteInfo() {
        if (cur == null) return;
        String u = currentUrl(cur);
        if (urlEdit.hasFocus() || isHome(u) || u.isEmpty()) { urlEdit.requestFocus(); return; }
        String host = hostOf(u);
        StringBuilder m = new StringBuilder();
        Web w = cur.wv;
        if (w != null && w.secure) {
            m.append("🔒 Kết nối an toàn\nThông tin bạn gửi (mật khẩu, thẻ…) được mã hóa khi truyền đến trang này.\n");
            if (w.cert != null) {
                java.text.DateFormat df = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, new Locale("vi"));
                String to = certField(w.cert.getSubjectX500Principal().getName(), "CN");
                String by = certField(w.cert.getIssuerX500Principal().getName(), "O");
                if (by == null) by = certField(w.cert.getIssuerX500Principal().getName(), "CN");
                m.append("\nChứng chỉ cấp cho: ").append(to == null ? host : to)
                        .append("\nCấp bởi: ").append(by == null ? "?" : by)
                        .append("\nHiệu lực đến: ").append(df.format(w.cert.getNotAfter()));
            }
        } else if (u.startsWith("http://") || (w != null && u.startsWith("https://") && !w.secure && !w.loading)) {
            m.append("⚠ Kết nối không an toàn\nTrang này không được mã hóa. Đừng nhập mật khẩu hay thông tin thẻ ở đây.");
        } else {
            m.append("Đang kiểm tra kết nối…");
        }
        m.append("\n\nĐã chặn trên trang: ").append(cur.blocked.get()).append(" quảng cáo / trình theo dõi");
        m.append("\nChống theo dõi: ").append(sp.getBoolean("etpStrict", false) ? "Nghiêm ngặt" : "Tiêu chuẩn");
        m.append("\nChống lừa đảo & mã độc (Safe Browsing): Bật");
        new AlertDialog.Builder(this)
                .setTitle(host)
                .setMessage(m)
                .setPositiveButton("Đóng", null)
                .setNeutralButton("Xóa dữ liệu trang này", (d, x) -> {
                    clearSiteCookies(u);
                    toast("Đã xóa cookie và dữ liệu của " + host);
                    if (cur.wv != null) cur.wv.reload();
                })
                .show();
    }

    void clearSiteCookies(String url) {
        String host = baseHost(hostOf(url));
        if (host.isEmpty()) return;
        runtime.getStorageController().clearDataFromBaseDomain(host,
                StorageController.ClearFlags.COOKIES | StorageController.ClearFlags.DOM_STORAGES | StorageController.ClearFlags.AUTH_SESSIONS);
    }

    void clearAllData(boolean history, boolean cache, boolean cookies, boolean perms) {
        if (history) db.clearHistory();
        long f = 0;
        if (cache) f |= StorageController.ClearFlags.ALL_CACHES;
        if (cookies) f |= StorageController.ClearFlags.COOKIES | StorageController.ClearFlags.DOM_STORAGES | StorageController.ClearFlags.AUTH_SESSIONS;
        if (perms) f |= StorageController.ClearFlags.PERMISSIONS;
        if (f != 0) runtime.getStorageController().clearData(f);
    }

    void showClearData() {
        String[] items = {"Lịch sử duyệt web", "Bộ nhớ đệm (ảnh, tệp)", "Cookie và dữ liệu trang web", "Quyền đã cấp cho các trang"};
        boolean[] sel = {true, true, false, false};
        new AlertDialog.Builder(this).setTitle("Xóa dữ liệu duyệt web")
                .setMultiChoiceItems(items, sel, (d, w, c) -> sel[w] = c)
                .setPositiveButton("Xóa", (d, w) -> { clearAllData(sel[0], sel[1], sel[2], sel[3]); toast("Đã xóa dữ liệu"); })
                .setNegativeButton("Hủy", null).show();
    }

    // ======================================================================
    // Kết quả từ hệ thống
    // ======================================================================

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_AUTH) {
            if (res == RESULT_OK && pendingAuth != null) pendingAuth.run();
            pendingAuth = null;
            return;
        }
        if (req == REQ_FILE && filePrompt != null && fileResult != null) {
            Uri[] result = null;
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    ClipData cd = data.getClipData();
                    result = new Uri[cd.getItemCount()];
                    for (int i = 0; i < cd.getItemCount(); i++) result[i] = cd.getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    result = new Uri[]{data.getData()};
                }
            }
            try {
                fileResult.complete(result == null ? filePrompt.dismiss() : filePrompt.confirm(this, result));
            } catch (Exception e) {
                fileResult.complete(filePrompt.dismiss());
            }
            filePrompt = null;
            fileResult = null;
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        boolean ok = res.length > 0;
        for (int r : res) if (r != PackageManager.PERMISSION_GRANTED) ok = false;
        if (req == REQ_STORAGE && pendingDownload != null) {
            if (ok) pendingDownload.run(); else toast("Cần quyền bộ nhớ để tải tệp");
            pendingDownload = null;
        } else if (req == REQ_ANDROID_PERM && androidPermCb != null) {
            if (ok) androidPermCb.grant(); else androidPermCb.reject();
            androidPermCb = null;
        }
    }

    @Override
    public void onBackPressed() { handleBack(); }

    /** Quay lại: thoát toàn màn hình → đóng bảng → lùi trang → đóng tab bật lên → nhấn 2 lần để thoát. */
    void handleBack() {
        if (inFullscreen) { exitFullscreen(); return; }
        if (tabsShown()) { hideTabs(); return; }
        if (findBar.getVisibility() == View.VISIBLE) { closeFind(); return; }
        if (urlEdit.hasFocus()) { clearUrlFocus(); return; }
        if (cur != null && cur.wv != null && cur.wv.canGoBack()) { cur.wv.goBack(); return; }
        if (cur != null && (cur.popup || cur.external) && tabs.size() > 1) { closeTab(cur); return; }
        long now = System.currentTimeMillis();
        if (now - lastBack < 2000) { saveTabs(); moveTaskToBack(true); return; }
        lastBack = now;
        toast("Nhấn Quay lại lần nữa để thoát");
    }

    // ======================================================================
    // Tự cập nhật từ GitHub Releases
    // ======================================================================

    long myVersionCode() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode(); } catch (Exception e) { return 0; }
    }

    void checkUpdate(boolean manual) {
        if (manual) toast("Đang kiểm tra cập nhật…");
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/" + BuildConfig.UPDATE_REPO + "/releases/latest").openConnection();
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                int code = c.getResponseCode();
                if (code != 200) { if (manual) ui.post(() -> toast("Chưa có bản phát hành nào")); return; }
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                InputStream in = c.getInputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                JSONObject o = new JSONObject(bo.toString("UTF-8"));
                String notes = o.optString("body");
                Matcher m = Pattern.compile("versionCode:\\s*(\\d+)").matcher(notes);
                long vc = m.find() ? Long.parseLong(m.group(1)) : 0;
                String apk = null;
                long size = -1;
                JSONArray assets = o.optJSONArray("assets");
                if (assets != null) for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.getJSONObject(i);
                    if (a.optString("name").endsWith(".apk")) { apk = a.optString("browser_download_url"); size = a.optLong("size", -1); }
                }
                sp.edit().putLong("lastUpdateCheck", System.currentTimeMillis()).apply();
                final String fapk = apk, title = o.optString("name"), page = o.optString("html_url");
                final long fsize = size;
                final String changes = notes.replaceAll("(?m)^versionCode:.*$", "").trim();
                ui.post(() -> {
                    if (vc > myVersionCode() && fapk != null) {
                        new AlertDialog.Builder(this)
                                .setTitle("Có bản cập nhật mới")
                                .setMessage(title + (fsize > 0 ? String.format(Locale.US, " · %.0f MB", fsize / 1048576f) : "") + "\n\n" + changes)
                                .setPositiveButton("Cập nhật", (d, w) -> downloadUpdate(fapk, page))
                                .setNeutralButton("Mở trang tải", (d, w) -> newTab(page, false, true))
                                .setNegativeButton("Để sau", null)
                                .show();
                    } else if (manual) toast("Bạn đang dùng bản mới nhất");
                });
            } catch (Exception e) {
                if (manual) ui.post(() -> toast("Không kiểm tra được cập nhật"));
            }
        }).start();
    }

    static final String APK_MIME = "application/vnd.android.package-archive";
    long updateDownloadId = -1;
    String updatePage;
    android.content.BroadcastReceiver updateReceiver;

    /** Tải bản cập nhật bằng trình tải xuống của Android (tự theo chuyển hướng, có thông báo tiến trình). */
    void downloadUpdate(String url, String page) {
        updatePage = page;
        try {
            DownloadManager dm = getSystemService(DownloadManager.class);
            File old = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "SpeedBrowser-update.apk");
            //noinspection ResultOfMethodCallIgnored
            old.delete();
            DownloadManager.Request rq = new DownloadManager.Request(Uri.parse(url));
            rq.setTitle("Speed Browser – bản cập nhật");
            rq.setDescription("Đang tải bản mới…");
            rq.setMimeType(APK_MIME);
            rq.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            rq.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "SpeedBrowser-update.apk");
            updateDownloadId = dm.enqueue(rq);
            listenUpdateDownload();
            toast("Đang tải bản cập nhật, xem tiến trình ở thanh thông báo");
        } catch (Exception e) {
            updateFailed();
        }
    }

    void listenUpdateDownload() {
        if (updateReceiver != null) return;
        updateReceiver = new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                long id = i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (id != updateDownloadId) return;
                DownloadManager dm = getSystemService(DownloadManager.class);
                boolean ok = false;
                try (android.database.Cursor cur = dm.query(new DownloadManager.Query().setFilterById(id))) {
                    if (cur != null && cur.moveToFirst())
                        ok = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL;
                } catch (Exception ignored) { }
                if (ok) {
                    Uri u = dm.getUriForDownloadedFile(id);
                    if (u != null) { installApk(u); return; }
                }
                updateFailed();
            }
        };
        android.content.IntentFilter f = new android.content.IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(updateReceiver, f, Context.RECEIVER_EXPORTED);
        else registerReceiver(updateReceiver, f);
    }

    void updateFailed() {
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("Không tải được bản cập nhật")
                .setMessage("Kiểm tra kết nối mạng rồi thử lại, hoặc mở trang tải về để tải thủ công.")
                .setNegativeButton("Đóng", null);
        if (updatePage != null && !updatePage.isEmpty()) b.setPositiveButton("Mở trang tải", (d, w) -> newTab(updatePage, false, true));
        b.show();
    }

    void installApk(Uri uri) {
        if (!getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this)
                    .setTitle("Cho phép cài bản cập nhật")
                    .setMessage("Hãy bật “Cho phép từ nguồn này” cho Speed Browser, rồi quay lại và chạm vào thông báo tải xong để cài.")
                    .setPositiveButton("Mở cài đặt", (d, w) -> {
                        try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); }
                        catch (Exception ignored) { }
                    })
                    .setNegativeButton("Để sau", null).show();
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, APK_MIME);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("Mở tệp cập nhật trong mục Tải xuống để cài");
        }
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
