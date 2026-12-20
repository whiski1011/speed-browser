package com.tuan.luot;

import android.app.Application;
import android.content.Intent;
import android.os.Build;
import android.os.Process;

import java.io.PrintWriter;
import java.io.StringWriter;

/** Bắt lỗi không mong muốn: hiện nội dung lỗi để người dùng gửi lại, thay vì app đóng im lặng. */
public class SpeedApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        if (!isMainProcess()) return; // tiến trình nội dung của Gecko và màn hình báo lỗi không cần
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                String ver = "";
                try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
                String report = "Speed Browser Lite " + ver + "\nAndroid " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                        + Build.MANUFACTURER + " " + Build.MODEL + "\nLuồng: " + t.getName() + "\n\n" + sw;
                getSharedPreferences("luot", MODE_PRIVATE).edit().putBoolean("safeModeNext", true).commit();
                Intent i = new Intent(this, CrashActivity.class);
                i.putExtra("report", report);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(i);
            } catch (Throwable ignored) {
                if (prev != null) { prev.uncaughtException(t, e); return; }
            }
            Process.killProcess(Process.myPid());
            System.exit(10);
        });
    }

    boolean isMainProcess() {
        if (Build.VERSION.SDK_INT >= 28) return getPackageName().equals(getProcessName());
        return true;
    }
}
