package com.tuan.luot;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Lớp điều khiển khi xem video toàn màn hình (kiểu MX Player):
 * vuốt dọc bên trái = độ sáng, bên phải = âm lượng, vuốt ngang = tua, chạm 2 lần hai bên = tua nhanh,
 * giữ = xem nhanh 2×, cùng thanh công cụ nhỏ: khóa màn hình, tốc độ, kiểu hiển thị, xoay, cửa sổ nổi.
 */
final class VideoGestures {

    interface Host {
        /** Gửi lệnh tới video trong trang, ví dụ {"op":"seek","d":10}. */
        void videoCmd(String json);
        /** Hủy chạm đang gửi tới trang (khi bắt đầu một cử chỉ của trình duyệt). */
        void cancelPageTouch();
        void enterPip();
        void rotate();
        void pickSpeed();
    }

    static final String[] FIT_NAMES = {"Vừa màn hình", "Lấp đầy (cắt viền)", "Kéo giãn"};
    static final String[] FIT_CSS = {"", "cover", "fill"};

    final Activity a;
    final Host host;
    final SharedPreferences sp;
    final FrameLayout layer;
    final TextView osd;
    final LinearLayout bar;
    final TextView lockBtn, speedBtn, fitBtn;
    final AudioManager audio;
    final Handler ui = new Handler(Looper.getMainLooper());
    final int slop;

    boolean active, locked;
    int fitMode;
    float rate = 1f;

    // trạng thái một lần chạm
    static final int NONE = 0, PASS = 1, SEEK = 2, BRIGHT = 3, VOLUME = 4, DTAP = 5, LONG = 6, BLOCK = 7;
    int mode = NONE;
    float downX, downY;
    long downTime;
    float startBright;
    int startVol, seekSec;
    long lastTapUp;
    float lastTapX;
    int dtapTotal;
    boolean taken;

    final Runnable hideOsd = new Runnable() { @Override public void run() { osd.animate().alpha(0f).setDuration(200).start(); } };
    final Runnable hideBar = new Runnable() { @Override public void run() { if (!locked) bar.animate().alpha(0f).setDuration(250).withEndAction(() -> bar.setVisibility(View.GONE)).start(); } };
    final Runnable longPress = new Runnable() {
        @Override public void run() {
            if (mode != NONE || !active) return;
            mode = LONG;
            takeOver();
            host.videoCmd("{\"op\":\"boost\",\"on\":true}");
            show("▶▶  Xem nhanh 2×", 0);
        }
    };

    VideoGestures(Activity a, Host host, SharedPreferences sp, FrameLayout root) {
        this.a = a;
        this.host = host;
        this.sp = sp;
        audio = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        slop = Math.max(ViewConfiguration.get(a).getScaledTouchSlop(), dp(14));

        layer = new FrameLayout(a);
        layer.setVisibility(View.GONE);
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));

        osd = new TextView(a);
        osd.setTextColor(Color.WHITE);
        osd.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        osd.setTypeface(Typeface.DEFAULT_BOLD);
        osd.setGravity(Gravity.CENTER);
        osd.setPadding(dp(18), dp(10), dp(18), dp(10));
        osd.setBackground(round(0xAA000000, 14));
        osd.setAlpha(0f);
        layer.addView(osd, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(round(0x99000000, 22));
        bar.setPadding(dp(4), dp(2), dp(4), dp(2));
        bar.setVisibility(View.GONE);
        lockBtn = barBtn("🔓", v -> setLocked(!locked));
        speedBtn = barBtn("1×", v -> host.pickSpeed());
        fitBtn = barBtn("⤢", v -> cycleFit());
        barBtn("⟳", v -> { host.rotate(); poke(); });
        barBtn("⧉", v -> host.enterPip());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, dp(44), Gravity.TOP | Gravity.END);
        lp.setMargins(0, dp(14), dp(18), 0);
        layer.addView(bar, lp);
    }

    TextView barBtn(String label, View.OnClickListener l) {
        TextView b = new TextView(a);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setMinWidth(dp(44));
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setOnClickListener(v -> { l.onClick(v); poke(); });
        bar.addView(b, new LinearLayout.LayoutParams(-2, -1));
        return b;
    }

    // ------------------------------------------------------------------

    void start() {
        active = true;
        locked = false;
        fitMode = Math.min(Math.max(sp.getInt("vidFit", 0), 0), 2);
        rate = 1f;
        speedBtn.setText("1×");
        lockBtn.setText("🔓");
        layer.setVisibility(View.VISIBLE);
        layer.bringToFront();
        if (fitMode != 0) ui.postDelayed(() -> sendFit(false), 800);
        poke();
    }

    void stop() {
        active = false;
        locked = false;
        mode = NONE;
        ui.removeCallbacks(longPress);
        ui.removeCallbacks(hideBar);
        layer.setVisibility(View.GONE);
        bar.setVisibility(View.GONE);
        osd.setAlpha(0f);
        // trả độ sáng về theo hệ thống
        WindowManager.LayoutParams p = a.getWindow().getAttributes();
        if (p.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
            p.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
            a.getWindow().setAttributes(p);
        }
    }

    /** Ẩn mọi thứ khi vào cửa sổ nổi (PiP). */
    void setPip(boolean pip) {
        layer.setVisibility(pip || !active ? View.GONE : View.VISIBLE);
    }

    void setRate(float r) {
        rate = r;
        speedBtn.setText(fmtRate(r));
        host.videoCmd("{\"op\":\"rate\",\"r\":" + r + "}");
        show("Tốc độ " + fmtRate(r), 900);
    }

    static String fmtRate(float r) {
        return (r == (int) r ? String.valueOf((int) r) : String.valueOf(r)).replace('.', ',') + "×";
    }

    void cycleFit() {
        fitMode = (fitMode + 1) % 3;
        sendFit(true);
    }

    void sendFit(boolean announce) {
        host.videoCmd("{\"op\":\"fit\",\"m\":\"" + FIT_CSS[fitMode] + "\"}");
        if (announce) show(FIT_NAMES[fitMode], 900);
    }

    void setLocked(boolean on) {
        locked = on;
        lockBtn.setText(on ? "🔒" : "🔓");
        for (int i = 0; i < bar.getChildCount(); i++) {
            View c = bar.getChildAt(i);
            if (c != lockBtn) c.setVisibility(on ? View.GONE : View.VISIBLE);
        }
        show(on ? "Đã khóa màn hình\nChạm 🔒 để mở" : "Đã mở khóa", 1000);
        poke();
    }

    void poke() {
        if (!active) return;
        ui.removeCallbacks(hideBar);
        bar.animate().cancel();
        bar.setAlpha(1f);
        bar.setVisibility(View.VISIBLE);
        ui.postDelayed(hideBar, locked ? 2500 : 3500);
    }

    void show(String s, long ms) {
        osd.setText(s);
        osd.animate().cancel();
        osd.setAlpha(1f);
        ui.removeCallbacks(hideOsd);
        if (ms > 0) ui.postDelayed(hideOsd, ms);
    }

    // ------------------------------------------------------------------

    /** @return true nếu trình duyệt đã nhận chạm này (không gửi cho trang). */
    boolean onTouch(MotionEvent e) {
        if (!active) return false;
        // chạm vào thanh công cụ nhỏ: để nút tự xử lý
        if (bar.getVisibility() == View.VISIBLE && bar.getAlpha() > 0.1f && e.getActionMasked() == MotionEvent.ACTION_DOWN && hit(bar, e)) {
            mode = PASS;
            return false;
        }
        if (mode == PASS && e.getActionMasked() != MotionEvent.ACTION_DOWN) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) mode = NONE;
            return false;
        }
        int w = layer.getWidth(), h = layer.getHeight();
        if (w == 0 || h == 0) return false;
        boolean gestures = sp.getBoolean("vidGestures", true);

        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = e.getX(); downY = e.getY();
                downTime = SystemClock.uptimeMillis();
                taken = false;
                poke();
                if (locked) { mode = BLOCK; return true; }
                if (!gestures) { mode = PASS; return false; }
                // vùng mép (cử chỉ hệ thống, thanh tua của trình phát): để trang xử lý
                if (downY < h * 0.08f || downY > h * 0.84f || downX < w * 0.04f || downX > w * 0.96f) { mode = PASS; return false; }
                boolean side = downX < w * 0.38f || downX > w * 0.62f;
                if (side && downTime - lastTapUp < 320 && Math.abs(downX - lastTapX) < w * 0.25f) {
                    mode = DTAP;
                    return true;
                }
                mode = NONE;
                startBright = currentBrightness();
                startVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                ui.postDelayed(longPress, 420);
                return false;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                if (mode == NONE) { ui.removeCallbacks(longPress); mode = PASS; }
                return taken;
            case MotionEvent.ACTION_MOVE: {
                if (mode == BLOCK || mode == DTAP || mode == LONG) return true;
                if (mode == PASS) return false;
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (mode == NONE) {
                    if (Math.abs(dx) < slop && Math.abs(dy) < slop) return false;
                    ui.removeCallbacks(longPress);
                    if (Math.abs(dx) > Math.abs(dy) * 1.3f) mode = SEEK;
                    else if (Math.abs(dy) > Math.abs(dx) * 1.3f) mode = downX < w / 2f ? BRIGHT : VOLUME;
                    else { mode = PASS; return false; }
                    takeOver();
                }
                if (mode == SEEK) {
                    seekSec = Math.round(dx / w * 150f);
                    show((seekSec >= 0 ? "⏩  +" : "⏪  −") + fmtTime(Math.abs(seekSec)), 0);
                } else if (mode == BRIGHT) {
                    float b = Math.max(0.01f, Math.min(1f, startBright - dy / (h * 0.8f)));
                    WindowManager.LayoutParams p = a.getWindow().getAttributes();
                    p.screenBrightness = b;
                    a.getWindow().setAttributes(p);
                    show("☀  " + Math.round(b * 100) + "%", 0);
                } else if (mode == VOLUME) {
                    int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    int v = Math.max(0, Math.min(max, startVol + Math.round(-dy / (h * 0.8f) * max)));
                    if (v != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                    show((v == 0 ? "🔇  " : "🔊  ") + Math.round(v * 100f / max) + "%", 0);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                ui.removeCallbacks(longPress);
                boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                int m = mode;
                mode = NONE;
                switch (m) {
                    case BLOCK:
                        if (up) show("Màn hình đang khóa\nChạm 🔒 để mở", 1000);
                        return true;
                    case DTAP: {
                        if (!up) return true;
                        int step = sp.getInt("seekStep", 10);
                        boolean fwd = e.getX() > w / 2f;
                        dtapTotal = (downTime - lastTapUp < 900 ? dtapTotal : 0) + step;
                        host.videoCmd("{\"op\":\"seek\",\"d\":" + (fwd ? step : -step) + "}");
                        show((fwd ? "⏩  +" : "⏪  −") + dtapTotal + " giây", 700);
                        lastTapUp = SystemClock.uptimeMillis();
                        lastTapX = e.getX();
                        return true;
                    }
                    case LONG:
                        host.videoCmd("{\"op\":\"boost\",\"on\":false}");
                        show("▶  " + fmtRate(rate), 500);
                        return true;
                    case SEEK:
                        if (up && seekSec != 0) host.videoCmd("{\"op\":\"seek\",\"d\":" + seekSec + "}");
                        ui.postDelayed(hideOsd, 500);
                        return true;
                    case BRIGHT:
                    case VOLUME:
                        ui.postDelayed(hideOsd, 600);
                        return true;
                    case NONE:
                        // chạm nhanh: trang vẫn nhận, ghi lại để nhận biết chạm 2 lần
                        if (up && SystemClock.uptimeMillis() - downTime < 250) {
                            lastTapUp = SystemClock.uptimeMillis();
                            lastTapX = e.getX();
                            dtapTotal = 0;
                        }
                        return false;
                    default:
                        return false;
                }
            }
        }
        return taken;
    }

    void takeOver() {
        if (taken) return;
        taken = true;
        host.cancelPageTouch();
    }

    float currentBrightness() {
        float b = a.getWindow().getAttributes().screenBrightness;
        if (b >= 0) return b;
        try {
            int s = android.provider.Settings.System.getInt(a.getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS);
            return Math.max(0.05f, s / 255f);
        } catch (Exception ex) { return 0.5f; }
    }

    static boolean hit(View v, MotionEvent e) {
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        float x = e.getRawX(), y = e.getRawY();
        return x >= loc[0] && x <= loc[0] + v.getWidth() && y >= loc[1] && y <= loc[1] + v.getHeight();
    }

    static String fmtTime(int s) {
        if (s < 60) return s + " giây";
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    int dp(float v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }

    GradientDrawable round(int c, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c);
        g.setCornerRadius(dp(r));
        return g;
    }
}
