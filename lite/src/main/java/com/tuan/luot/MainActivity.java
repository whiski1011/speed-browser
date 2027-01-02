package com.tuan.luot;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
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
import android.net.VpnService;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebViewDatabase;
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

import androidx.webkit.UserAgentMetadata;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
    static final int MAX_LIVE_TABS = 5;
    static final int REQ_FILE = 1, REQ_STORAGE = 2, REQ_LOC = 3, REQ_MEDIA = 4, REQ_VPN = 5, REQ_AUTH = 6;

    static final String[] ENGINE_NAMES = {"Google", "Bing", "DuckDuckGo", "Cốc Cốc"};
    static final String[] ENGINE_URLS = {
            "https://www.google.com/search?q=",
            "https://www.bing.com/search?q=",
            "https://duckduckgo.com/?q=",
            "https://coccoc.com/search?query=",
    };

    /** Một tab. WebView chỉ được tạo khi cần (tiết kiệm RAM). */
    static final class Tab {
        WebView wv;
        String url, title = "";
        String trLang, trHost, trOrig; // đang dịch sang ngôn ngữ nào, trên trang web nào
        boolean incognito, desktop, popup, external;
        String state; // trạng thái WebView (lịch sử Quay lại/Tiến tới), base64
        final AtomicInteger blocked = new AtomicInteger();
        volatile String pageHost = "";
        volatile boolean allowAds;
        Bitmap icon, thumb;
        long lastUsed;
        int navCount;
        String upgradedHost, upgradeFrom;
    }

    final ArrayList<Tab> tabs = new ArrayList<>();
    Tab cur;
    SharedPreferences sp;
    Db db;
    final Handler ui = new Handler(Looper.getMainLooper());
    final AtomicLong blockedTotal = new AtomicLong();
    volatile String readerHtml = "";
    String mobileUA, desktopUA, chromeVer = "120.0.0.0";
    final Set<String> httpAllowed = new HashSet<>();
    boolean dark;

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

    View customView;
    WebChromeClient.CustomViewCallback customCb;
    ValueCallback<Uri[]> fileCb;
    PermissionRequest pendingPerm;
    GeolocationPermissions.Callback geoCb;
    String geoOrigin;
    Runnable pendingDownload;
    long lastBack;
    Switch vpnSwitch;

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
        AdBlock.load(this);
        blockedTotal.set(sp.getLong("blockedTotal", 0));
        initUA();
        buildUi();
        CookieManager.getInstance().setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= 27) { try { WebView.startSafeBrowsing(this, null); } catch (Throwable ignored) { } }
        if (sp.getBoolean("safeModeNext", false)) {
            // vừa gặp sự cố: mở trang chủ sạch trước (tab cũ có thể là nguyên nhân), rồi hỏi khôi phục
            String backup = sp.getString("tabs", "[]");
            sp.edit().putBoolean("safeModeNext", false).putString("tabs", "[]").apply();
            offerCrashRestore(backup);
        } else restoreTabs(sp.getString("tabs", "[]"), b != null || sp.getInt("startup", 0) == 0);
        vault = new Vault(this);
        createChannels();
        if (System.currentTimeMillis() - sp.getLong("lastUpdateCheck", 0) > 20 * 3600_000L) ui.postDelayed(() -> checkUpdate(false), 6000);
        boolean opened = handleIntent(getIntent());
        if (!opened && b == null) applyStartup();
        if (tabs.isEmpty()) newTab(null, false, true);
        if (cur == null && !tabs.isEmpty()) switchTo(tabs.get(tabs.size() - 1));
        // Android 13+: xin quyền thông báo (một lần) để hiện thông báo tải xuống, chống chặn…
        if (Build.VERSION.SDK_INT >= 33 && !sp.getBoolean("askedNotif", false)
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            sp.edit().putBoolean("askedNotif", true).apply();
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 9);
        }
        if (sp.getBoolean("vpn", false) && !DnsVpnService.running) {
            if (VpnService.prepare(this) == null) startVpnService(false);
            else sp.edit().putBoolean("vpn", false).apply();
        }
    }

    // ======================================================================
    // Chống chặn (VPN DNS mã hóa, chỉ cho trình duyệt)
    // ======================================================================

    void setVpn(boolean on) {
        if (on) {
            Intent i;
            try { i = VpnService.prepare(this); } catch (Exception e) { toast("Thiết bị không hỗ trợ VPN"); syncVpnSwitch(); return; }
            if (i != null) {
                try { startActivityForResult(i, REQ_VPN); }
                catch (Exception e) { toast("Không mở được hộp thoại cấp quyền VPN"); syncVpnSwitch(); }
                return;
            }
            startVpnService(true);
        } else {
            sp.edit().putBoolean("vpn", false).apply();
            Intent i = new Intent(this, DnsVpnService.class);
            i.setAction(DnsVpnService.ACTION_STOP);
            try { startService(i); } catch (Exception ignored) { }
            DnsVpnService.running = false;
            toast("Đã tắt chống chặn");
            syncVpnSwitch();
        }
    }

    void startVpnService(boolean announce) {
        sp.edit().putBoolean("vpn", true).apply();
        Intent i = new Intent(this, DnsVpnService.class);
        i.putExtra(DnsVpnService.EXTRA_PROVIDER, sp.getInt("vpnProvider", 0));
        try {
            startService(i);
        } catch (Exception e) {
            sp.edit().putBoolean("vpn", false).apply();
            toast("Không bật được chống chặn");
            syncVpnSwitch();
            return;
        }
        if (announce) {
            toast("Đã bật chống chặn · DNS " + DnsVpnService.PROVIDER_NAMES[Math.min(sp.getInt("vpnProvider", 0), 2)]);
            ui.postDelayed(() -> { if (cur != null && cur.wv != null && !isHome(currentUrl(cur))) cur.wv.reload(); }, 900);
        }
        syncVpnSwitch();
    }

    void syncVpnSwitch() {
        if (menuRefresh != null) menuRefresh.run();
        if (cur != null && cur.wv != null && isHome(currentUrl(cur))) cur.wv.reload();
        if (vpnSwitch != null) {
            vpnSwitch.setOnCheckedChangeListener(null);
            vpnSwitch.setChecked(sp.getBoolean("vpn", false));
            vpnSwitch.setOnCheckedChangeListener((b, c) -> setVpn(c));
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handleIntent(i);
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveTabs();
        sp.edit().putLong("blockedTotal", blockedTotal.get()).apply();
        CookieManager.getInstance().flush();
        if (cur != null && cur.wv != null && !(Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode())) cur.wv.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (cur != null && cur.wv != null) cur.wv.onResume();
    }

    @Override
    protected void onDestroy() {
        if (pipReceiver != null) { try { unregisterReceiver(pipReceiver); } catch (Exception ignored) { } pipReceiver = null; }
        if (updateReceiver != null) { try { unregisterReceiver(updateReceiver); } catch (Exception ignored) { } updateReceiver = null; }
        for (Tab t : tabs) destroyWv(t);
        super.onDestroy();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            // giải phóng các tab nền, giữ lại địa chỉ để mở lại khi cần
            for (Tab t : tabs) if (t != cur) destroyWv(t);
            if (level >= TRIM_MEMORY_COMPLETE) for (Tab t : tabs) t.thumb = null;
        }
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (sp.getInt("theme", 0) == 0 && computeDark() != dark) {
            saveTabs();
            recreate();
        }
    }

    boolean computeDark() {
        int m = sp.getInt("theme", 0);
        if (m == 1) return false;
        if (m == 2) return true;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    void initColors() {
        if (dark) {
            // Tông Lite: xanh ngọc đậm
            cBg = 0xFF0C1413; cBar = 0xFF13201E; cText = 0xFFE3EEEC; cHint = 0xFF8FA6A2; cAccent = 0xFF2DD4BF;
            cUrlBg = 0xFF1C2E2B; cLine = 0xFF22332F; cSheet = 0xFF15221F; cSel = 0xFF1B3D38;
        } else {
            // Tông Lite: xanh bạc hà
            cBg = 0xFFFFFFFF; cBar = 0xFFEEF8F5; cText = 0xFF17312D; cHint = 0xFF5F7A75; cAccent = 0xFF0D9488;
            cUrlBg = 0xFFFFFFFF; cLine = 0xFFDDEDE8; cSheet = 0xFFFFFFFF; cSel = 0xFFD6F3EE;
        }
    }

    void initUA() {
        String def;
        try { def = WebSettings.getDefaultUserAgent(this); } catch (Exception e) { def = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"; }
        mobileUA = def.replace("; wv)", ")").replaceAll("Version/\\d+\\.\\d+ ", "");
        String ver = "120.0.0.0";
        Matcher m = Pattern.compile("Chrome/([\\d.]+)").matcher(def);
        if (m.find()) ver = m.group(1);
        chromeVer = ver;
        desktopUA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + ver + " Safari/537.36";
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

    /** Ô địa chỉ dạng viên thuốc có viền xanh ngọc – nét riêng của bản Lite. */
    GradientDrawable urlPill(boolean inc) {
        GradientDrawable g = round(inc ? INC_URL : cUrlBg, 19);
        g.setStroke(dp(1.2f), inc ? 0x55FFFFFF : (cAccent & 0x00FFFFFF) | (dark ? 0x66000000 : 0x55000000));
        return g;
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
        Window w = getWindow();
        w.setStatusBarColor(cBar);
        w.setNavigationBarColor(cBar);
        if (!dark) {
            int f = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            w.getDecorView().setSystemUiVisibility(f);
        }

        root = new FrameLayout(this);
        root.setBackgroundColor(cBg);
        main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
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
        urlBox.setBackground(urlPill(false));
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
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);
        root.requestFocus();
    }

    /** Đổi màu thanh công cụ khi ở tab ẩn danh. */
    void applyBarColors() {
        boolean inc = cur != null && cur.incognito;
        int bar = inc ? INC_BAR : cBar;
        int txt = inc ? Color.WHITE : cText;
        topBar.setBackgroundColor(bar);
        bottomBar.setBackgroundColor(bar);
        findBar.setBackgroundColor(bar);
        urlBox.setBackground(urlPill(inc));
        urlEdit.setTextColor(txt);
        urlEdit.setHintTextColor(inc ? 0xFFB9B3CC : cHint);
        for (ImageView iv : tintIcons) iv.setColorFilter(txt);
        getWindow().setStatusBarColor(bar);
        getWindow().setNavigationBarColor(bar);
        if (!dark) {
            int f = inc ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
            getWindow().getDecorView().setSystemUiVisibility(f);
        }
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
        WebView wv = cur.wv;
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

    void switchTo(Tab t) {
        if (t != cur) hideTrBar();
        if (t == null) return;
        if (cur != null && cur != t && cur.wv != null) {
            captureThumb(cur);
            cur.wv.onPause();
            if (findBar.getVisibility() == View.VISIBLE) closeFind();
        }
        webHolder.removeAllViews();
        cur = t;
        WebView wv = ensureWv(t);
        if (wv.getParent() != null) ((ViewGroup) wv.getParent()).removeView(wv);
        webHolder.addView(wv, new FrameLayout.LayoutParams(-1, -1));
        wv.onResume();
        t.lastUsed = System.currentTimeMillis();
        progress.setVisibility(View.GONE);
        trimLiveTabs();
        updateUi();
    }

    WebView ensureWv(Tab t) {
        if (t.wv == null) {
            t.wv = createWebView(t);
            restoreOrLoad(t);
        }
        return t.wv;
    }

    void destroyWv(Tab t) {
        if (t.wv == null) return;
        if (!t.incognito) tabState(t);
        String u = t.wv.getUrl();
        if (u != null) t.url = u;
        try {
            t.wv.stopLoading();
            if (t.wv.getParent() != null) ((ViewGroup) t.wv.getParent()).removeView(t.wv);
            t.wv.destroy();
        } catch (Exception ignored) { }
        t.wv = null;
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

    void clearIncognitoTraces() {
        WebViewDatabase.getInstance(this).clearFormData();
    }

    String currentUrl(Tab t) {
        if (t == null) return "";
        String u = t.wv != null ? t.wv.getUrl() : null;
        return u != null ? u : (t.url != null ? t.url : "");
    }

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

    String tabState(Tab t) {
        if (t.wv != null) {
            try {
                Bundle b = new Bundle();
                if (t.wv.saveState(b) != null) {
                    android.os.Parcel p = android.os.Parcel.obtain();
                    try {
                        b.writeToParcel(p, 0);
                        t.state = android.util.Base64.encodeToString(p.marshall(), android.util.Base64.NO_WRAP);
                    } finally { p.recycle(); }
                }
            } catch (Exception ignored) { }
        }
        return t.state;
    }

    void restoreOrLoad(Tab t) {
        if (t.state != null) {
            android.os.Parcel p = android.os.Parcel.obtain();
            try {
                byte[] bytes = android.util.Base64.decode(t.state, android.util.Base64.NO_WRAP);
                p.unmarshall(bytes, 0, bytes.length);
                p.setDataPosition(0);
                Bundle b = Bundle.CREATOR.createFromParcel(p);
                b.setClassLoader(getClassLoader());
                if (t.wv.restoreState(b) != null) return;
            } catch (Exception ignored) {
            } finally { p.recycle(); }
            t.state = null;
        }
        t.wv.loadUrl(t.url == null ? homeUrl() : t.url);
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

    boolean inFullscreen;
    String videoJsCache;

    String videoJs() {
        if (videoJsCache == null) {
            try (java.io.InputStream in = getAssets().open("video.js")) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                videoJsCache = bo.toString("UTF-8");
            } catch (Exception e) { videoJsCache = ""; }
        }
        return videoJsCache;
    }

    static boolean docStartScripts() {
        try { return WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT); } catch (Throwable e) { return false; }
    }

    void sendVideoCmd(String json) {
        if (cur == null || cur.wv == null) return;
        String q = JSONObject.quote("__speedVid:" + json);
        cur.wv.evaluateJavascript("window.postMessage(" + q + ",'*')", null);
    }

    /** Cầu nối từ video trong trang (mọi khung). Chỉ ảnh hưởng tab đang xem. */
    final class VidBridge {
        final Tab t;
        VidBridge(Tab t) { this.t = t; }
        @android.webkit.JavascriptInterface public void playing(boolean on) { ui.post(() -> { if (t == cur) onVideoPlaying(on); }); }
        @android.webkit.JavascriptInterface public void fs(int w, int h) { ui.post(() -> { if (t == cur) onVideoSize(w, h); }); }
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
        if (t.wv == null) return;
        final WebView v = t.wv;
        v.evaluateJavascript(trJs() + "(" + JSONObject.quote(tl) + ")", null);
        if (tl.isEmpty()) return;
        final int nav = t.navCount;
        final int[] n = {0};
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                if (t.wv != v || t.navCount != nav || t.trLang == null) return;
                v.evaluateJavascript("/\\btranslated-(ltr|rtl)\\b/.test(document.documentElement.className)", r -> {
                    if ("true".equals(r)) return;
                    if (++n[0] >= 24) onTranslateResult(t, false);
                    else ui.postDelayed(this, 500);
                });
            }
        }, 500);
    }

    void checkPageLang(Tab t, WebView v) {
        v.evaluateJavascript("(document.documentElement.lang||'')+'|'+/\\btranslated-(ltr|rtl)\\b/.test(document.documentElement.className)", r -> {
            if (r == null || t.wv != v) return;
            String s = r;
            try { s = new JSONArray("[" + r + "]").getString(0); } catch (Exception ignored) { }
            int i = s.lastIndexOf('|');
            if (i < 0) return;
            onPageLang(t, s.substring(0, i), "true".equals(s.substring(i + 1)));
        });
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

    WebView createWebView(final Tab t) {
        final WebView wv = new WebView(this);
        wv.setBackgroundColor(cBg);
        applySettings(t, wv);
        wv.setWebViewClient(new Client(t));
        wv.setWebChromeClient(new Chrome(t));
        wv.setDownloadListener((url, ua, cd, mime, len) -> askDownload(url, ua, cd, mime));
        wv.setFindListener((ord, num, done) -> findCount.setText(num == 0 ? "0/0" : (ord + 1) + "/" + num));
        wv.setOnLongClickListener(v -> onLongPress(t, wv));
        wv.addJavascriptInterface(new PwBridge(t, wv), "SpeedPw");
        wv.addJavascriptInterface(new VidBridge(t), "SpeedVid");
        if (docStartScripts()) {
            // chạy trong mọi khung (cả trình phát phim nhúng iframe) ngay khi trang bắt đầu tải
            try { androidx.webkit.WebViewCompat.addDocumentStartJavaScript(wv, videoJs(), java.util.Collections.singleton("*")); }
            catch (Throwable ignored) { }
        }
        return wv;
    }

    @SuppressWarnings("deprecation")
    void applySettings(Tab t, WebView wv) {
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(sp.getBoolean("js", true));
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(!sp.getBoolean("blockPopups", true));
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setGeolocationEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setTextZoom(sp.getInt("textZoom", 100));
        s.setSaveFormData(!t.incognito);
        s.setUserAgentString(t.desktop ? desktopUA : mobileUA);
        hardenIdentity(s, t.desktop);
        if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(true);
        boolean darkWeb = false; // trang web luôn giữ giao diện gốc, sáng/tối chỉ áp dụng cho app
        if (Build.VERSION.SDK_INT >= 33) {
            s.setAlgorithmicDarkeningAllowed(darkWeb);
        } else if (Build.VERSION.SDK_INT >= 29) {
            s.setForceDark(darkWeb ? WebSettings.FORCE_DARK_AUTO : WebSettings.FORCE_DARK_OFF);
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, !sp.getBoolean("block3p", false));
    }

    /**
     * Gỡ các dấu hiệu "WebView nhúng" (header X-Requested-With, thương hiệu "Android WebView" trong Client Hints)
     * để các trang như Google đăng nhập nhận diện đây là trình duyệt Chromium thông thường.
     */
    void hardenIdentity(WebSettings s, boolean desktop) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST))
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(s, new HashSet<String>());
        } catch (Throwable ignored) { }
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
                String major = chromeVer.split("\\.")[0];
                List<UserAgentMetadata.BrandVersion> brands = new ArrayList<>();
                brands.add(new UserAgentMetadata.BrandVersion.Builder().setBrand("Chromium").setMajorVersion(major).setFullVersion(chromeVer).build());
                brands.add(new UserAgentMetadata.BrandVersion.Builder().setBrand("Not_A Brand").setMajorVersion("24").setFullVersion("24.0.0.0").build());
                UserAgentMetadata.Builder b = new UserAgentMetadata.Builder(WebSettingsCompat.getUserAgentMetadata(s))
                        .setBrandVersionList(brands).setFullVersion(chromeVer).setMobile(!desktop);
                if (desktop) b.setPlatform("Linux").setModel("");
                WebSettingsCompat.setUserAgentMetadata(s, b.build());
            }
        } catch (Throwable ignored) { }
    }

    static boolean isLocalHost(String h) {
        return h == null || h.equals("localhost") || h.matches("^[\\d.]+$") || h.endsWith(".local") || h.indexOf('.') < 0;
    }

    /** HTTPS-First: thử HTTPS trước, nếu trang không hỗ trợ mới quay lại HTTP. */
    boolean maybeUpgrade(Tab t, WebView v, String url) {
        if (!sp.getBoolean("httpsFirst", true) || url == null || !url.startsWith("http://")) return false;
        String h = Uri.parse(url).getHost();
        if (isLocalHost(h) || httpAllowed.contains(h)) return false;
        t.upgradedHost = h;
        t.upgradeFrom = url;
        v.loadUrl("https://" + url.substring(7));
        return true;
    }

    void httpsFallback(Tab t, WebView v) {
        String from = t.upgradeFrom;
        httpAllowed.add(t.upgradedHost);
        t.upgradedHost = null;
        t.upgradeFrom = null;
        if (from != null) {
            v.loadUrl(from);
            if (t == cur) toast("Trang không hỗ trợ HTTPS – đang mở bằng HTTP (không an toàn)");
        }
    }

    void applySettingsAll() {
        for (Tab t : tabs) if (t.wv != null) applySettings(t, t.wv);
    }

    final class Client extends WebViewClient {
        final Tab t;
        Client(Tab t) { this.t = t; }

        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
            Uri u = req.getUrl();
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            if (HOME_HOST.equals(u.getHost())) {
                String p = u.getPath() == null ? "" : u.getPath();
                if (p.startsWith("/go")) { String q = u.getQueryParameter("q"); if (q != null && !q.trim().isEmpty()) loadInput(q); return true; }
                if (p.startsWith("/add")) { if (isHome(v.getUrl())) showDialAdd(null, null); return true; }
                if (p.startsWith("/shield")) { if (isHome(v.getUrl())) showShieldDialog(); return true; }
                if (p.startsWith("/vpn")) { if (isHome(v.getUrl())) setVpn(!sp.getBoolean("vpn", false)); return true; }
                return false;
            }
            if (scheme.equals("http") || scheme.equals("https")) {
                // tab bật lên dẫn tới trang quảng cáo -> đóng luôn
                if (t.popup && t.navCount == 0 && sp.getBoolean("adblock", true) && sp.getBoolean("popupGuard", true) && AdBlock.isAdHost(u.getHost())) {
                    ui.post(() -> { if (tabs.contains(t)) { closeTab(t); toast("Đã chặn cửa sổ quảng cáo"); } });
                    return true;
                }
                if (req.isForMainFrame() && !req.hasGesture() && !req.isRedirect() && t.navCount > 0
                        && sp.getBoolean("popupGuard", true) && sp.getBoolean("adblock", true) && !t.allowAds
                        && !baseHost(u.getHost()).equals(t.pageHost) && AdBlock.isAdHost(u.getHost()) && !AdBlock.neverBlock(u.getHost(), u.toString())) {
                    ui.post(() -> toast("Đã chặn chuyển hướng tới trang quảng cáo"));
                    return true;
                }
                if (req.isForMainFrame() && scheme.equals("http") && maybeUpgrade(t, v, u.toString())) return true;
                return false;
            }
            if (scheme.equals("about") || scheme.equals("data") || scheme.equals("blob") || scheme.equals("javascript")) return false;
            openExternal(u.toString(), req.hasGesture());
            return true;
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
            Uri u = req.getUrl();
            String host = u.getHost();
            if (HOME_HOST.equals(host)) {
                String p = u.getPath() == null ? "/" : u.getPath();
                String html = p.startsWith("/reader") ? readerHtml : homeHtml();
                Map<String, String> h = new HashMap<>();
                h.put("Cache-Control", "no-store");
                return new WebResourceResponse("text/html", "UTF-8", 200, "OK", h,
                        new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
            }
            if (req.isForMainFrame() || t.allowAds || !sp.getBoolean("adblock", true)) return null;
            if (AdBlock.neverBlock(host, u.toString())) return null; // không bao giờ chặn dịch vụ Captcha
            String ph = t.pageHost;
            if (host != null && !ph.isEmpty() && (host.equals(ph) || host.endsWith("." + ph))) return null;
            if (AdBlock.isAdHost(host) || AdBlock.isAdUrl(u.toString())) {
                t.blocked.incrementAndGet();
                blockedTotal.incrementAndGet();
                if (t == cur) ui.post(MainActivity.this::updateShield);
                return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
            }
            return null;
        }

        @Override
        public void onPageStarted(WebView v, String url, Bitmap fav) {
            t.url = url;
            t.blocked.set(0);
            String h = Uri.parse(url).getHost();
            t.pageHost = baseHost(h);
            t.allowAds = sp.getStringSet("allow", new HashSet<>()).contains(baseHost(h));
            t.icon = fav;
            if (t.popup && t.navCount == 0 && sp.getBoolean("adblock", true) && AdBlock.isAdHost(h)) {
                ui.post(() -> { if (tabs.contains(t)) { closeTab(t); toast("Đã chặn cửa sổ quảng cáo"); } });
                return;
            }
            if (t == cur) { progress.setVisibility(View.VISIBLE); updateUi(); }
        }

        @Override
        public void onPageCommitVisible(WebView v, String url) { inject(t, v, url); }

        @Override
        public void onPageFinished(WebView v, String url) {
            scheduleSave();
            t.navCount++;
            if (url != null && url.startsWith("https://") && t.upgradedHost != null && t.upgradedHost.equals(Uri.parse(url).getHost())) {
                t.upgradedHost = null; t.upgradeFrom = null;
            }
            inject(t, v, url);
            if (url != null && url.startsWith("http")) checkPageLang(t, v);
            if (t == cur) { progress.setVisibility(View.GONE); updateUi(); }
            if (!t.incognito && sp.getBoolean("saveHistory", true) && url != null
                    && (url.startsWith("http://") || url.startsWith("https://")) && !url.startsWith(HOME)) {
                final String title = v.getTitle();
                new Thread(() -> db.addHistory(title, url)).start();
            }
        }

        @Override
        public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
            t.url = url;
            if (t == cur) updateUi();
        }

        @Override
        public void onReceivedError(WebView v, WebResourceRequest req, android.webkit.WebResourceError err) {
            if (req.isForMainFrame() && t.upgradedHost != null && "https".equals(req.getUrl().getScheme())
                    && t.upgradedHost.equals(req.getUrl().getHost())) {
                ui.post(() -> httpsFallback(t, v));
            }
        }

        @Override
        public void onReceivedSslError(WebView v, SslErrorHandler h, SslError e) {
            String eh = Uri.parse(e.getUrl()).getHost();
            if (t.upgradedHost != null && t.upgradedHost.equals(eh)) { h.cancel(); ui.post(() -> httpsFallback(t, v)); return; }
            if (t != cur) { h.cancel(); return; }
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Kết nối không an toàn")
                    .setMessage("Chứng chỉ bảo mật của trang này không hợp lệ. Kẻ gian có thể đang cố đánh cắp thông tin của bạn.\n\n" + e.getUrl())
                    .setPositiveButton("Quay lại", (d, w) -> h.cancel())
                    .setNegativeButton("Vẫn tiếp tục", (d, w) -> h.proceed())
                    .setOnCancelListener(d -> h.cancel())
                    .show();
        }

        @Override
        public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
            // trình hiển thị bị hệ thống đóng (thiếu RAM): dựng lại tab thay vì để app crash
            for (Tab x : tabs) if (x.wv == v) {
                if (x.wv.getParent() != null) ((ViewGroup) x.wv.getParent()).removeView(x.wv);
                x.wv.destroy();
                x.wv = null;
                if (x == cur) ui.post(() -> switchTo(x));
            }
            return true;
        }
    }

    void inject(Tab t, WebView v, String url) {
        if (url == null || isHome(url) || !url.startsWith("http")) return;
        if (!docStartScripts()) v.evaluateJavascript(videoJs(), null);
        boolean ad = sp.getBoolean("adblock", true) && !t.allowAds;
        if (ad) {
            v.evaluateJavascript(AdBlock.COSMETIC_JS, null);
            String h = Uri.parse(url).getHost();
            if (h != null && h.endsWith("youtube.com")) v.evaluateJavascript(AdBlock.YOUTUBE_JS, null);
        }
        try {
            JSONObject cfg = new JSONObject();
            cfg.put("popup", ad && sp.getBoolean("popupGuard", true));
            cfg.put("cookies", !t.allowAds && sp.getBoolean("cookieBanners", true));
            cfg.put("pw", !t.incognito && sp.getBoolean("savePasswords", true));
            v.evaluateJavascript("(" + pageJs() + ")(" + cfg + ");", null);
        } catch (Exception ignored) { }
    }

    static String pageJsCache;

    String pageJs() {
        if (pageJsCache == null) {
            try (java.io.InputStream in = getAssets().open("page.js")) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[8192]; int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                String s = bo.toString("UTF-8");
                int i = s.indexOf("(function");
                pageJsCache = s.substring(i).trim();
            } catch (Exception e) { pageJsCache = "(function(){})"; }
        }
        return pageJsCache;
    }


    final class Chrome extends WebChromeClient {
        final Tab t;
        Chrome(Tab t) { this.t = t; }

        @Override public void onProgressChanged(WebView v, int p) {
            if (t != cur) return;
            progress.setProgress(p);
            progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
            if (!urlEdit.hasFocus()) refreshBtn.setImageResource(p < 100 ? R.drawable.ic_close : R.drawable.ic_refresh);
        }

        @Override public void onReceivedTitle(WebView v, String title) {
            t.title = title;
            String u = v.getUrl();
            if (!t.incognito && u != null && !isHome(u) && sp.getBoolean("saveHistory", true))
                new Thread(() -> db.setHistoryTitle(u, title)).start();
        }

        @Override public void onReceivedIcon(WebView v, Bitmap icon) { t.icon = icon; }

        @Override
        public boolean onCreateWindow(WebView v, boolean isDialog, boolean gesture, Message msg) {
            if (sp.getBoolean("blockPopups", true) && !gesture) {
                toast("Đã chặn cửa sổ bật lên");
                return false;
            }
            Tab nt = new Tab();
            nt.incognito = t.incognito;
            nt.popup = true;
            nt.desktop = t.desktop;
            nt.url = "about:blank";
            nt.wv = createWebView(nt);
            int idx = tabs.indexOf(t) + 1;
            tabs.add(Math.max(0, Math.min(idx, tabs.size())), nt);
            WebView.WebViewTransport tr = (WebView.WebViewTransport) msg.obj;
            tr.setWebView(nt.wv);
            msg.sendToTarget();
            switchTo(nt);
            return true;
        }

        @Override public void onCloseWindow(WebView w) {
            for (Tab x : new ArrayList<>(tabs)) if (x.wv == w) closeTab(x);
        }

        @Override public void onShowCustomView(View view, CustomViewCallback cb) {
            if (customView != null) { cb.onCustomViewHidden(); return; }
            customView = view;
            customCb = cb;
            fullHolder.addView(view, new FrameLayout.LayoutParams(-1, -1));
            fullHolder.setVisibility(View.VISIBLE);
            setFullscreen(true);
        }

        @Override public void onHideCustomView() { exitFullscreen(); }

        @Override public Bitmap getDefaultVideoPoster() {
            return Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
        }

        @Override
        public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Truy cập vị trí")
                    .setMessage(Uri.parse(origin).getHost() + " muốn biết vị trí của bạn.")
                    .setPositiveButton("Cho phép", (d, w) -> {
                        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                            cb.invoke(origin, true, false);
                        } else {
                            geoCb = cb; geoOrigin = origin;
                            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
                        }
                    })
                    .setNegativeButton("Chặn", (d, w) -> cb.invoke(origin, false, false))
                    .setOnCancelListener(d -> cb.invoke(origin, false, false))
                    .show();
        }

        @Override
        public void onPermissionRequest(PermissionRequest r) {
            List<String> res = new ArrayList<>();
            List<String> perms = new ArrayList<>();
            StringBuilder what = new StringBuilder();
            for (String x : r.getResources()) {
                if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(x)) res.add(x);
                else if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(x)) { res.add(x); perms.add(Manifest.permission.CAMERA); what.append(what.length() > 0 ? " và " : "").append("camera"); }
                else if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(x)) { res.add(x); perms.add(Manifest.permission.RECORD_AUDIO); what.append(what.length() > 0 ? " và " : "").append("micro"); }
            }
            if (res.isEmpty()) { r.deny(); return; }
            if (perms.isEmpty()) { r.grant(res.toArray(new String[0])); return; }
            ui.post(() -> new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Cho phép " + what + "?")
                    .setMessage(r.getOrigin().getHost() + " muốn dùng " + what + ".")
                    .setPositiveButton("Cho phép", (d, w) -> {
                        List<String> need = new ArrayList<>();
                        for (String p : perms) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
                        if (need.isEmpty()) r.grant(res.toArray(new String[0]));
                        else { pendingPerm = r; requestPermissions(need.toArray(new String[0]), REQ_MEDIA); }
                    })
                    .setNegativeButton("Chặn", (d, w) -> r.deny())
                    .setOnCancelListener(d -> r.deny())
                    .show());
        }

        @Override
        public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
            if (fileCb != null) fileCb.onReceiveValue(null);
            fileCb = cb;
            try {
                Intent i = p.createIntent();
                if (p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                startActivityForResult(Intent.createChooser(i, "Chọn tệp"), REQ_FILE);
            } catch (ActivityNotFoundException e) {
                fileCb = null;
                toast("Không mở được trình chọn tệp");
                return false;
            }
            return true;
        }
    }

    @SuppressWarnings("deprecation")
    void setFullscreen(boolean on) {
        inFullscreen = on;
        View d = getWindow().getDecorView();
        if (on) {
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            startVideoMode();
        } else {
            d.setSystemUiVisibility(0);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            applyBarColors();
            stopVideoMode();
        }
    }

    void exitFullscreen() {
        if (customView == null) return;
        fullHolder.removeAllViews();
        fullHolder.setVisibility(View.GONE);
        customView = null;
        if (customCb != null) customCb.onCustomViewHidden();
        customCb = null;
        setFullscreen(false);
    }

    // ======================================================================
    // Điều hướng
    // ======================================================================

    String homeUrl() {
        String h = sp.getString("homeUrl", "");
        return h.isEmpty() ? HOME : h;
    }

    static boolean isHome(String u) { return u != null && u.startsWith(HOME) && !u.startsWith(HOME + "reader"); }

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
        WebView wv = ensureWv(cur);
        if (!maybeUpgrade(cur, wv, u)) wv.loadUrl(u);
    }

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

    static final String READER_JS =
            "(function(){function e(s){return s.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');}" +
            "var r=document.querySelector('article')||document.querySelector('[itemprop=articleBody]')||document.querySelector('.fck_detail,.singular-content,.detail-content,.article-content,.post-content,.entry-content')||document.querySelector('main')||document.body;" +
            "var o='',n=0,els=r.querySelectorAll('h1,h2,h3,p,img,blockquote,figcaption');" +
            "for(var i=0;i<els.length;i++){var x=els[i],g=x.tagName.toLowerCase();" +
            "if(g=='img'){var s=x.currentSrc||x.src||x.getAttribute('data-src');if(s&&s.indexOf('data:')!=0&&(x.naturalWidth||x.width)>160)o+='<img src=\"'+e(s)+'\">';continue;}" +
            "var t=(x.innerText||'').trim();if(!t)continue;if(g=='p'&&t.length<(r==document.body?60:2))continue;" +
            "o+='<'+g+'>'+e(t)+'</'+g+'>';n+=t.length;}" +
            "return JSON.stringify({t:document.title,h:o,n:n,u:location.href});})()";

    void openReader() {
        if (cur == null || cur.wv == null) return;
        final WebView wv = cur.wv;
        wv.evaluateJavascript(READER_JS, res -> {
            try {
                String json = new JSONArray("[" + res + "]").getString(0);
                JSONObject o = new JSONObject(json);
                if (o.optInt("n") < 200) { toast("Không tìm thấy nội dung bài viết để đọc"); return; }
                String bg = dark ? "#16171A" : "#FBF8F1", tx = dark ? "#DADCE0" : "#26231E";
                readerHtml = "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content=\"width=device-width,initial-scale=1\">" +
                        "<title>" + esc(o.optString("t")) + "</title><style>body{margin:0;background:" + bg + ";color:" + tx + ";font:19px/1.7 Georgia,'Noto Serif',serif}" +
                        ".w{max-width:680px;margin:auto;padding:22px 20px 60px}h1{font-size:27px;line-height:1.3}h2,h3{line-height:1.35}" +
                        "img{max-width:100%;height:auto;border-radius:8px;margin:10px 0}blockquote{border-left:3px solid #888;margin:0;padding-left:14px;opacity:.85}" +
                        ".src{font:13px system-ui,sans-serif;opacity:.6;word-break:break-all}a{color:inherit}</style></head><body><div class=w>" +
                        "<div class=src>" + esc(displayUrl(o.optString("u"))) + "</div><h1>" + esc(o.optString("t")) + "</h1>" + o.optString("h") +
                        "<p class=src><a href=\"" + esc(o.optString("u")) + "\">Xem trang gốc</a></p></div></body></html>";
                wv.loadUrl(HOME + "reader?" + System.currentTimeMillis());
            } catch (Exception e) {
                toast("Không mở được chế độ đọc");
            }
        });
    }

    // ======================================================================
    // Nhấn giữ: liên kết / hình ảnh
    // ======================================================================

    boolean onLongPress(Tab t, WebView wv) {
        WebView.HitTestResult r = wv.getHitTestResult();
        int type = r.getType();
        String extra = r.getExtra();
        if (type == WebView.HitTestResult.SRC_ANCHOR_TYPE) { linkMenu(t, extra, null); return true; }
        if (type == WebView.HitTestResult.IMAGE_TYPE) { linkMenu(t, null, extra); return true; }
        if (type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
            Handler h = new Handler(Looper.getMainLooper(), m -> {
                String href = m.getData().getString("url");
                linkMenu(t, href, extra);
                return true;
            });
            wv.requestFocusNodeHref(h.obtainMessage());
            return true;
        }
        return false;
    }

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



    void saveDataUrl(String url) {
        try {
            int comma = url.indexOf(',');
            String meta = url.substring(5, comma);
            String mime = meta.split(";")[0];
            byte[] data = meta.contains("base64") ? android.util.Base64.decode(url.substring(comma + 1), 0)
                    : Uri.decode(url.substring(comma + 1)).getBytes(StandardCharsets.UTF_8);
            String ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
            String name = "speed_" + System.currentTimeMillis() + "." + (ext == null ? "bin" : ext);
            if (Build.VERSION.SDK_INT >= 29) {
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(android.provider.MediaStore.Downloads.MIME_TYPE, mime);
                Uri u = getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                java.io.OutputStream os = getContentResolver().openOutputStream(u);
                os.write(data);
                os.close();
            } else {
                java.io.File f = new java.io.File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), name);
                java.io.FileOutputStream os = new java.io.FileOutputStream(f);
                os.write(data);
                os.close();
            }
            toast("Đã lưu vào Tải xuống: " + name);
        } catch (Exception e) {
            toast("Không lưu được tệp");
        }
    }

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
            styleQuick(vpnCard[0], R.drawable.ic_vpn, "Chống chặn (VPN)", vpn ? "Đang bật · DNS mã hóa" : "Đang tắt", vpn, 0xFF7C3AED);
        };
        adCard[0] = quickCard(v -> {
            boolean on = !sp.getBoolean("adblock", true);
            sp.edit().putBoolean("adblock", on).apply();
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
                        db.clearHistory();
                        if (cur != null && cur.wv != null) cur.wv.clearCache(true);
                        CookieManager.getInstance().removeAllCookies(null);
                        CookieManager.getInstance().flush();
                        WebStorage.getInstance().deleteAllData();
                        wipeOnExit = true;
                        sp.edit().putString("tabs", "[]").apply();
                    }
                    if (DnsVpnService.running) { Intent si = new Intent(this, DnsVpnService.class); si.setAction(DnsVpnService.ACTION_STOP); startService(si); }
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

    void toggleDesktop() {
        cur.desktop = !cur.desktop;
        WebView wv = ensureWv(cur);
        wv.getSettings().setUserAgentString(cur.desktop ? desktopUA : mobileUA);
        hardenIdentity(wv.getSettings(), cur.desktop);
        wv.reload();
        toast(cur.desktop ? "Đã chuyển sang bản máy tính" : "Đã chuyển sang bản di động");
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
                for (Tab x : tabs) if (x.wv != null) x.wv.getSettings().setTextZoom(v);
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        box.addView(sb);
        sheet(box);
    }

    void printPage() {
        if (cur == null || cur.wv == null || isHome(currentUrl(cur))) return;
        PrintManager pm = (PrintManager) getSystemService(PRINT_SERVICE);
        String name = cur.title == null || cur.title.isEmpty() ? "Trang web" : cur.title;
        pm.print(name, cur.wv.createPrintDocumentAdapter(name), new PrintAttributes.Builder().build());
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

    /** Chụp ảnh xem trước (thu nhỏ, RGB_565 để tiết kiệm RAM) của tab. */
    void captureThumb(Tab t) {
        if (t == null || t.wv == null) return;
        WebView wv = t.wv;
        int w = wv.getWidth(), h = wv.getHeight();
        if (w <= 0 || h <= 0) return;
        int ch = Math.min(h, Math.round(w * 1.3f));
        float s = Math.min(1f, dp(160) / (float) w);
        int bw = Math.max(1, Math.round(w * s)), bh = Math.max(1, Math.round(ch * s));
        if (Build.VERSION.SDK_INT >= 26 && wv.isAttachedToWindow() && wv.isShown()) {
            try {
                int[] loc = new int[2];
                wv.getLocationInWindow(loc);
                android.graphics.Rect r = new android.graphics.Rect(loc[0], loc[1], loc[0] + w, loc[1] + ch);
                Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                android.view.PixelCopy.request(getWindow(), r, b, res -> {
                    if (res == android.view.PixelCopy.SUCCESS) {
                        t.thumb = b.copy(Bitmap.Config.RGB_565, false);
                        b.recycle();
                    } else drawThumb(t, wv, s, bw, bh);
                }, ui);
                return;
            } catch (Throwable ignored) { }
        }
        drawThumb(t, wv, s, bw, bh);
    }

    void drawThumb(Tab t, WebView wv, float s, int bw, int bh) {
        try {
            Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565);
            Canvas c = new Canvas(b);
            c.drawColor(cBg);
            c.scale(s, s);
            c.translate(-wv.getScrollX(), -wv.getScrollY());
            wv.draw(c);
            t.thumb = b;
        } catch (Throwable ignored) { }
    }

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
        Window win = getWindow();
        win.setStatusBarColor(screenBg);
        win.setNavigationBarColor(screenBg);
        if (!dark) win.getDecorView().setSystemUiVisibility(inc ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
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
    void showSiteInfo() {
        if (cur == null) return;
        String u = currentUrl(cur);
        if (urlEdit.hasFocus() || isHome(u) || u.isEmpty()) { urlEdit.requestFocus(); return; }
        String host = Uri.parse(u).getHost();
        StringBuilder m = new StringBuilder();
        if (u.startsWith("https://")) {
            m.append("🔒 Kết nối an toàn\nThông tin bạn gửi (mật khẩu, thẻ…) được mã hóa khi truyền đến trang này.\n");
            android.net.http.SslCertificate c = cur.wv != null ? cur.wv.getCertificate() : null;
            if (c != null) {
                java.text.DateFormat df = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, new Locale("vi"));
                String by = c.getIssuedBy().getOName();
                if (by == null || by.isEmpty()) by = c.getIssuedBy().getCName();
                m.append("\nChứng chỉ cấp cho: ").append(c.getIssuedTo().getCName())
                        .append("\nCấp bởi: ").append(by);
                if (c.getValidNotAfterDate() != null) m.append("\nHiệu lực đến: ").append(df.format(c.getValidNotAfterDate()));
            }
        } else if (u.startsWith("http://")) {
            m.append("⚠ Kết nối không an toàn\nTrang này không dùng HTTPS. Đừng nhập mật khẩu hay thông tin thẻ ở đây.");
        } else {
            m.append("Trang nội bộ.");
        }
        m.append("\n\nĐã chặn trên trang: ").append(cur.blocked.get()).append(" quảng cáo / trình theo dõi");
        m.append("\nDuyệt web an toàn (Google Safe Browsing): Bật");
        new AlertDialog.Builder(this)
                .setTitle(host)
                .setMessage(m)
                .setPositiveButton("Đóng", null)
                .setNeutralButton("Xóa cookie trang này", (d, w) -> {
                    clearSiteCookies(u);
                    toast("Đã xóa cookie của " + host);
                    if (cur.wv != null) cur.wv.reload();
                })
                .show();
    }

    void clearSiteCookies(String url) {
        CookieManager cm = CookieManager.getInstance();
        Uri uri = Uri.parse(url);
        String host = uri.getHost();
        if (host == null) return;
        String[] hosts = {host, baseHost(host)};
        for (String h : hosts) {
            String base = "https://" + h;
            String all = cm.getCookie(base);
            if (all == null) continue;
            for (String part : all.split(";")) {
                String name = part.split("=")[0].trim();
                if (name.isEmpty()) continue;
                for (String dom : new String[]{"", "; Domain=" + h, "; Domain=." + h}) {
                    cm.setCookie(base, name + "=; Max-Age=0; Path=/" + dom);
                }
            }
        }
        cm.flush();
    }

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
                .append("\nDanh sách chặn: ").append(String.format(Locale.US, "%,d", AdBlock.count()).replace(',', '.')).append(" tên miền");
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("🛡 Chặn quảng cáo").setMessage(msg);
        if (!on) {
            b.setPositiveButton("Bật chặn", (d, w) -> { sp.edit().putBoolean("adblock", true).apply(); if (cur.wv != null) cur.wv.reload(); });
        } else if (!host.isEmpty() && !isHome(u)) {
            b.setPositiveButton(cur.allowAds ? "Chặn lại trên trang này" : "Tắt chặn trên trang này", (d, w) -> {
                Set<String> s = new HashSet<>(sp.getStringSet("allow", new HashSet<>()));
                if (cur.allowAds) s.remove(host); else s.add(host);
                sp.edit().putStringSet("allow", s).apply();
                if (cur.wv != null) cur.wv.reload();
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

        section(list, "Chống chặn web (VPN)");
        {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(20), dp(9), dp(14), dp(9));
            row.setBackground(ripple(false));
            LinearLayout tx = vbox();
            tx.addView(label("Bật chống chặn", 15.5f, cText, false));
            tx.addView(label("Truy cập trang bị nhà mạng chặn bằng DNS mã hóa. Chỉ áp dụng cho Speed Browser, không làm chậm mạng.", 12.5f, cHint, false));
            row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            vpnSwitch = new Switch(this);
            row.addView(vpnSwitch);
            syncVpnSwitch();
            row.setOnClickListener(v -> vpnSwitch.toggle());
            list.addView(row);
        }
        TextView[] dnsV = new TextView[1];
        dnsV[0] = clickRow(list, "Máy chủ DNS mã hóa", DnsVpnService.PROVIDER_NAMES[Math.min(sp.getInt("vpnProvider", 0), 2)], () ->
                new AlertDialog.Builder(this).setTitle("Máy chủ DNS mã hóa")
                        .setSingleChoiceItems(DnsVpnService.PROVIDER_NAMES, sp.getInt("vpnProvider", 0), (d, w) -> {
                            sp.edit().putInt("vpnProvider", w).apply();
                            dnsV[0].setText(DnsVpnService.PROVIDER_NAMES[w]);
                            d.dismiss();
                            if (sp.getBoolean("vpn", false)) startVpnService(true);
                        }).show());

        section(list, "Bảo mật");
        switchRow(list, "Luôn dùng HTTPS", "Tự chuyển trang sang kết nối mã hóa; báo khi trang chỉ có HTTP", "httpsFirst", true, null);
        clickRow(list, "Duyệt web an toàn", "Google Safe Browsing: cảnh báo trang lừa đảo, mã độc (luôn bật)", null);
        switchRow(list, "Xóa dữ liệu khi thoát", "Xóa lịch sử, bộ nhớ đệm, cookie khi bấm Thoát trong menu", "clearOnExit", false, null);

        section(list, "Mật khẩu");
        switchRow(list, "Lưu và tự điền mật khẩu", "Hỏi lưu khi bạn đăng nhập, tự điền lần sau (mã hóa trên máy)", "savePasswords", true, null);
        clickRow(list, "Mật khẩu đã lưu", vault.count() + " tài khoản · cần vân tay / mã khóa để xem", this::showPasswords);
        clickRow(list, "Trang không bao giờ lưu", vault.nevers().size() + " trang", this::showNeverList);
        clickRow(list, "Trang không hỏi chọn tài khoản", sp.getStringSet("noSelectPrompt", new HashSet<>()).size() + " trang", this::showNoSelectList);

        section(list, "Chặn quảng cáo & quyền riêng tư");
        switchRow(list, "Chặn pop-up & chuyển hướng quảng cáo", "Đóng tab quảng cáo tự bật, chặn trang tự chuyển sang quảng cáo, ẩn khung quảng cáo che màn hình", "popupGuard", true, null);
        switchRow(list, "Ẩn thông báo cookie", "Ẩn các bảng hỏi chấp nhận cookie che nội dung trang", "cookieBanners", true, null);
        clickRow(list, "Giảm số lần gặp Captcha", "Dịch vụ Captcha luôn được cho phép", this::showCaptchaHelp);
        switchRow(list, "Chặn quảng cáo", "Chặn quảng cáo, trình theo dõi, mã độc", "adblock", true, v -> { if (cur != null && cur.wv != null) cur.wv.reload(); updateShield(); });
        TextView[] listV = new TextView[1];
        listV[0] = clickRow(list, "Cập nhật danh sách chặn", String.format(Locale.US, "%,d", AdBlock.count()).replace(',', '.') + " tên miền (hostsVN + AdAway)", () -> {
            listV[0].setText("Đang tải…");
            new Thread(() -> {
                try {
                    int n = AdBlock.update(this);
                    ui.post(() -> { listV[0].setText(String.format(Locale.US, "%,d", n).replace(',', '.') + " tên miền · vừa cập nhật"); toast("Đã cập nhật danh sách chặn"); });
                } catch (Exception e) {
                    ui.post(() -> { listV[0].setText("Lỗi – kiểm tra kết nối mạng"); toast("Không tải được danh sách"); });
                }
            }).start();
        });
        clickRow(list, "Trang được phép hiện quảng cáo", sp.getStringSet("allow", new HashSet<>()).size() + " trang", this::showAllowList);
        switchRow(list, "Chặn cửa sổ bật lên", "Chặn tab/cửa sổ tự mở và chuyển hướng sang ứng dụng khác", "blockPopups", true, v -> applySettingsAll());
        switchRow(list, "Chặn cookie bên thứ ba", "Hạn chế theo dõi giữa các trang (có thể làm lỗi đăng nhập ở vài trang)", "block3p", false, v -> applySettingsAll());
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
        String ver = "1.0";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        clickRow(list, "Kiểm tra cập nhật", "Phiên bản " + ver + " · tự kiểm tra mỗi ngày", () -> checkUpdate(true));
        clickRow(list, "Giới thiệu", "Speed Browser Lite · bản nhẹ dùng WebView hệ thống · chặn quảng cáo, chống chặn web", null);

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
                    sp.edit().putStringSet("allow", s).apply();
                })
                .setNegativeButton("Hủy", null).show();
    }

    void showClearData() {
        String[] items = {"Lịch sử duyệt web", "Bộ nhớ đệm (ảnh, tệp)", "Cookie và dữ liệu trang web", "Dữ liệu biểu mẫu đã lưu"};
        boolean[] sel = {true, true, false, false};
        new AlertDialog.Builder(this).setTitle("Xóa dữ liệu duyệt web")
                .setMultiChoiceItems(items, sel, (d, w, c) -> sel[w] = c)
                .setPositiveButton("Xóa", (d, w) -> {
                    if (sel[0]) db.clearHistory();
                    if (sel[1]) {
                        WebView tmp = cur != null && cur.wv != null ? cur.wv : new WebView(this);
                        tmp.clearCache(true);
                        if (tmp != (cur != null ? cur.wv : null)) tmp.destroy();
                    }
                    if (sel[2]) {
                        CookieManager.getInstance().removeAllCookies(null);
                        CookieManager.getInstance().flush();
                        WebStorage.getInstance().deleteAllData();
                        GeolocationPermissions.getInstance().clearAll();
                    }
                    if (sel[3]) WebViewDatabase.getInstance(this).clearFormData();
                    toast("Đã xóa dữ liệu");
                })
                .setNegativeButton("Hủy", null).show();
    }

    // ======================================================================
    // Kết quả từ hệ thống
    // ======================================================================


    // ======================================================================
    // Kho mật khẩu (bản Lite: bắt / điền mật khẩu qua script trong trang)
    // ======================================================================

    Vault vault;
    static final Set<String> selectDismissed = new HashSet<>();
    Runnable pendingAuth;
    boolean pwPromptOpen;

    /** Cầu nối từ trang web. Nguồn gốc (trang nào) luôn lấy từ WebView, không tin dữ liệu trang gửi lên. */
    final class PwBridge {
        final Tab t;
        final WebView wv;
        PwBridge(Tab t, WebView wv) { this.t = t; this.wv = wv; }
        @android.webkit.JavascriptInterface public void save(String user, String pass) { ui.post(() -> onPwCaptured(t, wv, user, pass)); }
        @android.webkit.JavascriptInterface public void ready() { ui.post(() -> onPwReady(t, wv)); }
    }

    static String originOf(String url) {
        try {
            Uri u = Uri.parse(url);
            return u.getScheme() + "://" + u.getHost() + (u.getPort() > 0 ? ":" + u.getPort() : "");
        } catch (Exception e) { return null; }
    }

    void onPwCaptured(Tab t, WebView wv, String user, String pass) {
        if (t.incognito || !sp.getBoolean("savePasswords", true) || pass == null || pass.isEmpty() || pwPromptOpen) return;
        String url = wv.getUrl();
        if (url == null || !url.startsWith("http")) return;
        String origin = originOf(url);
        if (origin == null || vault.isNever(origin)) return;
        String old = vault.passwordFor(origin, user);
        if (pass.equals(old)) return;
        boolean update = old != null;
        String who = TextUtils.isEmpty(user) ? "(không có tên đăng nhập)" : user;
        pwPromptOpen = true;
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(update ? "Cập nhật mật khẩu?" : "Lưu mật khẩu?")
                .setMessage(baseHost(Uri.parse(url).getHost()) + "\nTài khoản: " + who + "\n\nMật khẩu được mã hóa và chỉ lưu trên máy này.")
                .setPositiveButton(update ? "Cập nhật" : "Lưu", (x, w) -> { vault.save(origin, user, pass); toast("Đã lưu mật khẩu"); })
                .setNeutralButton("Không bao giờ", (x, w) -> vault.addNever(origin))
                .setNegativeButton("Lúc khác", null)
                .create();
        d.setOnDismissListener(x -> pwPromptOpen = false);
        d.show();
    }

    void onPwReady(Tab t, WebView wv) {
        if (t.incognito || !sp.getBoolean("savePasswords", true)) return;
        String url = wv.getUrl();
        if (url == null || !url.startsWith("http")) return;
        String host = Uri.parse(url).getHost();
        List<Vault.Login> ls = vault.forHost(host);
        if (ls.isEmpty()) return;
        if (ls.size() == 1) { fillLogin(wv, ls.get(0)); return; }
        final String site = baseHost(host);
        if (selectDismissed.contains(site) || sp.getStringSet("noSelectPrompt", new HashSet<>()).contains(site)) return;
        String[] names = new String[ls.size()];
        for (int i = 0; i < names.length; i++) names[i] = ls.get(i).user.isEmpty() ? "(không có tên) · " + baseHost(ls.get(i).host()) : ls.get(i).user;
        final boolean[] done = {false};
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Chọn tài khoản để đăng nhập")
                .setItems(names, (d, x) -> { done[0] = true; fillLogin(wv, ls.get(x)); })
                .setNegativeButton("Đóng", null)
                .setNeutralButton("Không hỏi lại trang này", (d, x) -> {
                    Set<String> set = new HashSet<>(sp.getStringSet("noSelectPrompt", new HashSet<>()));
                    set.add(site);
                    sp.edit().putStringSet("noSelectPrompt", set).apply();
                    toast("Sẽ không hỏi chọn tài khoản ở " + site + " nữa");
                })
                .create();
        dlg.setOnDismissListener(d -> { if (!done[0]) selectDismissed.add(site); });
        dlg.show();
    }

    void fillLogin(WebView wv, Vault.Login l) {
        wv.evaluateJavascript("window.__speedFill&&window.__speedFill(" + JSONObject.quote(l.user) + "," + JSONObject.quote(l.pass) + ")", null);
        vault.used(l.guid);
    }

    void showCaptchaHelp() {
        new AlertDialog.Builder(this).setTitle("Giảm số lần gặp Captcha")
                .setMessage("Speed Browser Lite không tự giải Captcha (đó là lớp bảo vệ chống bot của trang web), nhưng giúp bạn ít bị hỏi hơn:\n\n"
                        + "• Không bao giờ chặn các dịch vụ Captcha (reCAPTCHA, hCaptcha, Cloudflare Turnstile…) và không can thiệp trang xác minh, nên Captcha luôn tải đủ và qua được ngay.\n"
                        + "• Giữ cookie “đã xác minh” của trang để không phải làm lại mỗi lần mở.\n\n"
                        + "Mẹo: tránh bật “Chặn cookie bên thứ ba” nếu một trang cứ hỏi Captcha lặp lại.")
                .setPositiveButton("Đóng", null).show();
    }

    // ======================================================================
    // Tải xuống tăng tốc (bản Lite)
    // ======================================================================

    void askDownload(String url, String ua, String cd, String mime) {
        if (url == null) return;
        if (url.startsWith("blob:")) { toast("Trang này dùng kiểu tải không được hỗ trợ (blob)"); return; }
        if (url.startsWith("data:")) { saveDataUrl(url); return; }
        final boolean priv = cur != null && cur.incognito;
        final String referrer = cur != null && currentUrl(cur).startsWith("http") ? currentUrl(cur) : null;
        final String fua = ua != null ? ua : mobileUA;
        toast("Đang chuẩn bị tải…");
        new Thread(() -> {
            try {
                java.net.HttpURLConnection c = Downloader.open(url, fua, referrer, -1, -1);
                int code = c.getResponseCode();
                if (code >= 400) throw new Exception("máy chủ báo lỗi " + code);
                java.io.BufferedInputStream in = new java.io.BufferedInputStream(c.getInputStream(), 256 * 1024);
                byte[] head = new byte[64 * 1024];
                int n = 0;
                try {
                    in.mark(256 * 1024);
                    int k;
                    while (n < head.length && (k = in.read(head, n, head.length - n)) > 0) n += k;
                    in.reset();
                } catch (Exception ignored) { }
                Map<String, String> h = Downloader.headers(c);
                String cd2 = Downloader.header(h, "Content-Disposition");
                if (cd2 == null) cd2 = cd;
                String m = Downloader.header(h, "Content-Type");
                if (m == null) m = mime;
                if (m != null) m = m.split(";")[0].trim().toLowerCase(Locale.ROOT);
                String name = Downloader.resolveName(cd2, c.getURL().toString(), url, m, head, n);
                final String fm = m;
                ui.post(() -> confirmDownload(c, in, h, name, fm, priv, referrer, fua));
            } catch (Exception e) {
                ui.post(() -> toast("Không tải được tệp: " + e.getMessage()));
            }
        }, "dl-probe").start();
    }

    void confirmDownload(java.net.HttpURLConnection c, java.io.InputStream body, Map<String, String> h, String name, String mime,
                         boolean priv, String referrer, String ua) {
        long len = -1;
        try { len = Long.parseLong(Downloader.header(h, "Content-Length").trim()); } catch (Exception ignored) { }
        String ar = Downloader.header(h, "Accept-Ranges");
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
        info.append("\nTừ: ").append(c.getURL().getHost());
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
                        Downloader.get(this).start(c, body, nm, mime, priv, referrer, ua, accel, threads);
                        toast("Đang tải: " + nm);
                    };
                    if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                        pendingDownload = run;
                        requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
                    } else run.run();
                })
                .setNegativeButton("Hủy", null)
                .create();
        dlg.setOnDismissListener(d -> { if (!started[0]) new Thread(() -> { try { body.close(); } catch (Exception ignored) { } c.disconnect(); }).start(); });
        dlg.show();
    }

    // ======================================================================
    // Tự cập nhật (chỉ lấy bản phát hành Speed Browser Lite)
    // ======================================================================

    static final String APK_MIME = "application/vnd.android.package-archive";
    long updateDownloadId = -1;
    String updatePage;
    android.content.BroadcastReceiver updateReceiver;

    void checkUpdate(boolean manual) {
        if (manual) toast("Đang kiểm tra cập nhật…");
        new Thread(() -> {
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("https://api.github.com/repos/" + BuildConfig.UPDATE_REPO + "/releases?per_page=30").openConnection();
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                if (c.getResponseCode() != 200) { if (manual) ui.post(() -> toast("Không kiểm tra được cập nhật")); return; }
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                java.io.InputStream in = c.getInputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                JSONArray arr = new JSONArray(bo.toString("UTF-8"));
                JSONObject rel = null;
                String apk = null;
                long size = -1;
                for (int i = 0; i < arr.length() && rel == null; i++) {
                    JSONObject o = arr.getJSONObject(i);
                    if (o.optBoolean("draft")) continue;
                    JSONArray assets = o.optJSONArray("assets");
                    if (assets == null) continue;
                    for (int k = 0; k < assets.length(); k++) {
                        JSONObject a = assets.getJSONObject(k);
                        if (a.optString("name").startsWith("SpeedBrowserLite") && a.optString("name").endsWith(".apk")) {
                            rel = o; apk = a.optString("browser_download_url"); size = a.optLong("size", -1); break;
                        }
                    }
                }
                sp.edit().putLong("lastUpdateCheck", System.currentTimeMillis()).apply();
                if (rel == null) { if (manual) ui.post(() -> toast("Chưa có bản phát hành nào")); return; }
                String notes = rel.optString("body");
                Matcher m = Pattern.compile("versionCode:\\s*(\\d+)").matcher(notes);
                long vc = m.find() ? Long.parseLong(m.group(1)) : 0;
                final String fapk = apk, title = rel.optString("name"), page = rel.optString("html_url");
                final long fsize = size;
                final String changes = notes.replaceAll("(?m)^versionCode:.*$", "").trim();
                ui.post(() -> {
                    if (vc > myVersionCode() && fapk != null) {
                        new AlertDialog.Builder(this)
                                .setTitle("Có bản cập nhật mới")
                                .setMessage(title + (fsize > 0 ? String.format(Locale.US, " · %.1f MB", fsize / 1048576f) : "") + "\n\n" + changes)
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

    void downloadUpdate(String url, String page) {
        updatePage = page;
        try {
            DownloadManager dm = getSystemService(DownloadManager.class);
            java.io.File old = new java.io.File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "SpeedBrowserLite-update.apk");
            //noinspection ResultOfMethodCallIgnored
            old.delete();
            DownloadManager.Request rq = new DownloadManager.Request(Uri.parse(url));
            rq.setTitle("Speed Browser Lite – bản cập nhật");
            rq.setDescription("Đang tải bản mới…");
            rq.setMimeType(APK_MIME);
            rq.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            rq.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "SpeedBrowserLite-update.apk");
            updateDownloadId = dm.enqueue(rq);
            listenUpdateDownload();
            toast("Đang tải bản cập nhật, xem tiến trình ở thanh thông báo");
        } catch (Exception e) {
            updateFailed();
        }
    }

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
                LinearLayout row = listRow(R.drawable.ic_lock, null, baseHost(l.host()), l.user.isEmpty() ? "(không có tên đăng nhập)" : l.user);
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
    long myVersionCode() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode(); } catch (Exception e) { return 0; }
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
    void createChannels() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(new NotificationChannel("dl", "Tải xuống", NotificationManager.IMPORTANCE_LOW));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_AUTH) {
            if (res == RESULT_OK && pendingAuth != null) pendingAuth.run();
            pendingAuth = null;
            return;
        }
        if (req == REQ_VPN) {
            if (res == RESULT_OK) startVpnService(true);
            else { sp.edit().putBoolean("vpn", false).apply(); toast("Cần cho phép VPN để bật chống chặn"); syncVpnSwitch(); }
            return;
        }
        if (req == REQ_FILE && fileCb != null) {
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
            fileCb.onReceiveValue(result);
            fileCb = null;
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        boolean ok = res.length > 0;
        for (int r : res) if (r != PackageManager.PERMISSION_GRANTED) ok = false;
        if (req == REQ_STORAGE && pendingDownload != null) {
            if (ok) pendingDownload.run(); else toast("Cần quyền bộ nhớ để tải tệp");
            pendingDownload = null;
        } else if (req == REQ_LOC && geoCb != null) {
            boolean any = false;
            for (int r : res) if (r == PackageManager.PERMISSION_GRANTED) any = true;
            geoCb.invoke(geoOrigin, any, false);
            geoCb = null;
        } else if (req == REQ_MEDIA && pendingPerm != null) {
            if (ok) pendingPerm.grant(pendingPerm.getResources()); else pendingPerm.deny();
            pendingPerm = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (customView != null) { exitFullscreen(); return; }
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

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
