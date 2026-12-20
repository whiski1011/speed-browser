package com.tuan.luot;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Bộ chặn quảng cáo theo tên miền (danh sách hostsVN + AdAway) và một số mẫu URL. */
final class AdBlock {

    static final String[] SOURCES = {
            "https://raw.githubusercontent.com/bigdargon/hostsVN/master/hosts",
            "https://raw.githubusercontent.com/AdAway/adaway.github.io/master/hosts.txt",
    };

    private static volatile Set<String> hosts = Collections.emptySet();

    private static final String[] URL_PATTERNS = {
            "/pagead/", "/adserver", "/ads/banner", "googleads.", "/adsbygoogle", "/doubleclick/",
            "/prebid", "/adframe", "/ad_banner", "/popunder", "/pop-under",
    };

    static int count() { return hosts.size(); }

    /** Dịch vụ Captcha / chống bot: không bao giờ chặn, để Captcha tải đủ và qua được ngay. */
    private static final String[] NEVER = {"recaptcha.net", "hcaptcha.com", "challenges.cloudflare.com", "turnstile.cloudflare.com",
            "arkoselabs.com", "funcaptcha.com", "geetest.com", "geevisit.com", "captcha-delivery.com", "friendlycaptcha.com",
            "mtcaptcha.com", "perimeterx.net", "px-cdn.net", "px-cloud.net", "awswaf.com"};

    static boolean neverBlock(String host, String url) {
        if (url != null && url.contains("/recaptcha/")) return true;
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        for (String d : NEVER) if (h.equals(d) || h.endsWith("." + d)) return true;
        return false;
    }

    static File file(Context c) { return new File(c.getFilesDir(), "adhosts.txt"); }

    static void load(final Context ctx) {
        final Context c = ctx.getApplicationContext();
        new Thread(() -> {
            Set<String> s = new HashSet<>(32768);
            try {
                File f = file(c);
                InputStream in = f.exists() && f.length() > 1000 ? new FileInputStream(f) : c.getAssets().open("adhosts.txt");
                BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"), 16384);
                String line;
                while ((line = r.readLine()) != null) {
                    line = line.trim();
                    if (!line.isEmpty() && line.charAt(0) != '#') s.add(line);
                }
                r.close();
            } catch (Exception ignored) { }
            hosts = s;
        }, "adblock-load").start();
    }

    /** true nếu host (hoặc tên miền cha) nằm trong danh sách chặn. */
    static boolean isAdHost(String host) {
        if (host == null || host.isEmpty()) return false;
        Set<String> h = hosts;
        if (h.isEmpty()) return false;
        String x = host.toLowerCase(Locale.ROOT);
        while (true) {
            if (h.contains(x)) return true;
            int i = x.indexOf('.');
            if (i < 0) return false;
            x = x.substring(i + 1);
            if (x.indexOf('.') < 0) return false;
        }
    }

    static boolean isAdUrl(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.ROOT);
        for (String p : URL_PATTERNS) if (u.contains(p)) return true;
        return false;
    }

    /** Tải danh sách mới nhất. Trả về số tên miền. Chạy trên luồng nền. */
    static int update(Context c) throws Exception {
        Set<String> s = new HashSet<>(40000);
        int ok = 0;
        for (String src : SOURCES) {
            try {
                HttpURLConnection con = (HttpURLConnection) new URL(src).openConnection();
                con.setConnectTimeout(15000);
                con.setReadTimeout(30000);
                if (con.getResponseCode() != 200) continue;
                BufferedReader r = new BufferedReader(new InputStreamReader(con.getInputStream(), "UTF-8"), 16384);
                String line;
                while ((line = r.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.charAt(0) == '#') continue;
                    String[] p = line.split("\\s+");
                    if (p.length < 2) continue;
                    if (!p[0].equals("0.0.0.0") && !p[0].equals("127.0.0.1")) continue;
                    String d = p[1].toLowerCase(Locale.ROOT);
                    if (d.equals("localhost") || d.equals("0.0.0.0") || d.indexOf('.') < 0) continue;
                    if (d.equals("t.co") || d.equals("bit.ly") || d.equals("goo.gl")) continue;
                    s.add(d);
                }
                r.close();
                ok++;
            } catch (Exception ignored) { }
        }
        if (ok == 0 || s.size() < 1000) throw new Exception("Không tải được danh sách");
        File tmp = new File(c.getFilesDir(), "adhosts.tmp");
        Writer w = new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8");
        for (String d : s) { w.write(d); w.write('\n'); }
        w.close();
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(file(c));
        hosts = s;
        return s.size();
    }

    /** CSS ẩn khung quảng cáo phổ biến. */
    static final String COSMETIC_JS =
            "(function(){try{if(document.getElementById('__luotcss'))return;var s=document.createElement('style');s.id='__luotcss';" +
            "s.textContent='ins.adsbygoogle,.adsbygoogle,[id^=\"google_ads_\"],[id^=\"div-gpt-ad\"],[data-ad-slot],[data-google-query-id]," +
            "iframe[src*=\"doubleclick.net\"],iframe[src*=\"googlesyndication\"],iframe[id^=\"google_ads_iframe\"],.ad-banner,.ads-banner," +
            ".banner-ads,.advertisement,.ad-container,.ad-slot,.adsbox,.sponsored-ad,[aria-label=\"Advertisement\"],.banner-qc,.qc-banner,.box-qc," +
            "a[href*=\"//ad.doubleclick\"],div[id^=\"adm-\"],div[class^=\"admicro\"],div[id^=\"admzone\"],.taboola,#taboola-below-article-thumbnails," +
            ".OUTBRAIN,[id^=\"outbrain\"]{display:none!important}';" +
            "(document.head||document.documentElement).appendChild(s);}catch(e){}})();";

    /** Bỏ qua quảng cáo trong video YouTube (cố gắng tối đa). */
    static final String YOUTUBE_JS =
            "(function(){if(window.__luotYT)return;window.__luotYT=1;setInterval(function(){try{" +
            "var b=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button,.ytp-ad-skip-button-container button');if(b)b.click();" +
            "var p=document.querySelector('.ad-showing');if(p){var v=p.querySelector('video');if(v&&isFinite(v.duration)&&v.duration>0)v.currentTime=v.duration;}" +
            "var o=document.querySelectorAll('ytm-promoted-sparkles-web-renderer,ytm-companion-ad-renderer,ad-slot-renderer,ytd-ad-slot-renderer,ytm-promoted-video-renderer');" +
            "for(var i=0;i<o.length;i++)o[i].style.display='none';}catch(e){}},400);})();";
}
