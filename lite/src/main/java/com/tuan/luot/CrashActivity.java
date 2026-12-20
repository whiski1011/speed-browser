package com.tuan.luot;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Màn hình báo lỗi, chạy ở tiến trình riêng (":crash"). */
public class CrashActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String report = getIntent().getStringExtra("report");
        if (report == null) report = "Không có thông tin lỗi.";
        final String rep = report;
        float d = getResources().getDisplayMetrics().density;
        int p = (int) (18 * d);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF121316);
        root.setPadding(p, (int) (40 * d), p, p);
        root.setFitsSystemWindows(true);

        TextView title = new TextView(this);
        title.setText("Speed Browser Lite gặp sự cố");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Hãy bấm “Sao chép lỗi” rồi gửi nội dung cho người phát triển. Bấm “Mở lại” để vào app ở chế độ an toàn.");
        sub.setTextColor(0xFFB0B4BC);
        sub.setTextSize(14);
        sub.setPadding(0, (int) (8 * d), 0, (int) (12 * d));
        root.addView(sub);

        ScrollView sv = new ScrollView(this);
        TextView log = new TextView(this);
        log.setText(rep);
        log.setTextColor(0xFFE6E7EA);
        log.setTextSize(11);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);
        log.setBackgroundColor(0xFF1E2024);
        log.setPadding(p / 2, p / 2, p / 2, p / 2);
        sv.addView(log);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout btns = new LinearLayout(this);
        btns.setGravity(Gravity.END);
        btns.setPadding(0, (int) (12 * d), 0, 0);
        Button share = new Button(this);
        share.setText("Gửi");
        share.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, rep);
            startActivity(Intent.createChooser(i, "Gửi báo lỗi"));
        });
        Button copy = new Button(this);
        copy.setText("Sao chép lỗi");
        copy.setOnClickListener(v -> {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("crash", rep));
            Toast.makeText(this, "Đã sao chép", Toast.LENGTH_SHORT).show();
        });
        Button reopen = new Button(this);
        reopen.setText("Mở lại");
        reopen.setOnClickListener(v -> {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
            finish();
        });
        btns.addView(share);
        btns.addView(copy);
        btns.addView(reopen);
        root.addView(btns);
        setContentView(root);
    }
}
