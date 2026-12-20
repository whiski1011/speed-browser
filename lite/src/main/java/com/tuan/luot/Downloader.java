package com.tuan.luot;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

import org.json.JSONArray;
import org.json.JSONObject;
import android.webkit.CookieManager;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Trình tải xuống tăng tốc (bản Lite): chia tệp thành nhiều đoạn (HTTP Range) và tải song song,
 * kèm cookie của WebView để tệp cần đăng nhập vẫn tải được. Máy chủ không hỗ trợ chia đoạn thì tải 1 luồng.
 */
final class Downloader {

    static final int RUNNING = 0, DONE = 1, FAILED = 2, CANCELLED = 3;
    static final String ACTION_CANCEL = "com.tuan.luot.DL_CANCEL";
    private static final long MIN_SPLIT = 2L * 1024 * 1024;   // tệp < 2 MB tải 1 luồng
    private static Downloader instance;

    static final class Job {
        int id;
        String name, mime, url, referrer, ua;
        long total = -1, time;
        final AtomicLong done = new AtomicLong();
        volatile boolean cancel;
        volatile int state = RUNNING;
        volatile double speed;      // byte/giây
        int parts = 1;
        boolean priv;
        Uri uri;
        String error = "";
    }

    interface Listener { void onDownloadsChanged(); }

    final Context ctx;
    final Handler ui = new Handler(Looper.getMainLooper());
    final List<Job> jobs = new ArrayList<>();
    Listener listener;
    private final SharedPreferences sp;

    static synchronized Downloader get(Context c) {
        if (instance == null) instance = new Downloader(c.getApplicationContext());
        return instance;
    }

    private Downloader(Context c) {
        ctx = c;
        sp = c.getSharedPreferences("luot", Context.MODE_PRIVATE);
        loadHistory();
    }

    // ======================================================================
    // Đặt tên tệp đúng (không còn ".bin")
    // ======================================================================

    static String header(Map<String, String> h, String name) {
        if (h == null) return null;
        for (Map.Entry<String, String> e : h.entrySet()) if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) return e.getValue();
        return null;
    }

    static String decode(String s) {
        try { return URLDecoder.decode(s.replace("+", "%2B"), "UTF-8"); } catch (Exception e) { return s; }
    }

    static String fromContentDisposition(String cd) {
        if (cd == null) return null;
        Matcher m = Pattern.compile("filename\\*\\s*=\\s*([^']*)'[^']*'([^;]+)", Pattern.CASE_INSENSITIVE).matcher(cd);
        if (m.find()) {
            String enc = m.group(1).isEmpty() ? "UTF-8" : m.group(1);
            try { return URLDecoder.decode(m.group(2).trim().replace("+", "%2B"), enc); } catch (Exception ignored) { return decode(m.group(2).trim()); }
        }
        m = Pattern.compile("filename\\s*=\\s*\"([^\"]+)\"", Pattern.CASE_INSENSITIVE).matcher(cd);
        if (m.find()) return fixMojibake(m.group(1));
        m = Pattern.compile("filename\\s*=\\s*([^;]+)", Pattern.CASE_INSENSITIVE).matcher(cd);
        if (m.find()) return fixMojibake(m.group(1).trim());
        return null;
    }

    /** Máy chủ hay gửi tên UTF-8 nhưng bị đọc thành Latin-1 ("TÃ i liá»‡u") → sửa lại. */
    static String fixMojibake(String s) {
        try {
            byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
            String u = new String(b, StandardCharsets.UTF_8);
            if (!u.contains("\uFFFD") && !u.equals(s)) return u;
        } catch (Exception ignored) { }
        return s;
    }

    static String ext(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return dot > 0 && dot >= name.length() - 6 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    }

    static String fromUrl(String url) {
        if (url == null) return null;
        try {
            Uri u = Uri.parse(url);
            for (String k : new String[]{"filename", "file", "name", "fn", "f", "response-content-disposition"}) {
                String v = u.getQueryParameter(k);
                if (v == null) continue;
                String cd = v.contains("filename") ? fromContentDisposition(v) : v;
                if (cd != null && !ext(cd).isEmpty()) return cd.substring(cd.lastIndexOf('/') + 1);
            }
            String seg = u.getLastPathSegment();
            if (seg != null && !ext(seg).isEmpty()) return seg;
        } catch (Exception ignored) { }
        return null;
    }

    static boolean contains(byte[] h, int n, String s) {
        byte[] t = s.getBytes(StandardCharsets.US_ASCII);
        outer:
        for (int i = 0; i + t.length <= n; i++) {
            for (int j = 0; j < t.length; j++) if (h[i + j] != t[j]) continue outer;
            return true;
        }
        return false;
    }

    /** Nhận diện loại tệp từ vài KB đầu. */
    static String sniff(byte[] h, int n) {
        if (n < 4) return null;
        if (h[0] == 'P' && h[1] == 'K' && h[2] == 3 && h[3] == 4) {
            if (contains(h, n, "AndroidManifest.xml") || contains(h, n, "classes.dex") || contains(h, n, "resources.arsc")) return "apk";
            if (contains(h, n, "word/")) return "docx";
            if (contains(h, n, "xl/")) return "xlsx";
            if (contains(h, n, "ppt/")) return "pptx";
            if (contains(h, n, "mimetypeapplication/epub")) return "epub";
            return "zip";
        }
        if (h[0] == '%' && h[1] == 'P' && h[2] == 'D' && h[3] == 'F') return "pdf";
        if ((h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') return "png";
        if ((h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8) return "jpg";
        if (h[0] == 'G' && h[1] == 'I' && h[2] == 'F') return "gif";
        if (n >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F' && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') return "webp";
        if (n >= 8 && h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p') return "mp4";
        if (h[0] == 'I' && h[1] == 'D' && h[2] == '3') return "mp3";
        if (h[0] == 'R' && h[1] == 'a' && h[2] == 'r' && h[3] == '!') return "rar";
        if (h[0] == '7' && h[1] == 'z' && (h[2] & 0xFF) == 0xBC) return "7z";
        if ((h[0] & 0xFF) == 0x1F && (h[1] & 0xFF) == 0x8B) return "gz";
        if (h[0] == 'O' && h[1] == 'g' && h[2] == 'g' && h[3] == 'S') return "ogg";
        if (h[0] == 0x1A && (h[1] & 0xFF) == 0x45 && (h[2] & 0xFF) == 0xDF && (h[3] & 0xFF) == 0xA3) return "mkv";
        return null;
    }

    static String safe(String s) {
        s = s.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1F]", "_").trim();
        if (s.startsWith(".")) s = "_" + s;
        if (s.length() > 120) { String e = ext(s); s = s.substring(0, 110) + (e.isEmpty() ? "" : "." + e); }
        return s.isEmpty() ? "tep_tai_ve" : s;
    }

    /** Ghép tất cả gợi ý để ra tên tệp có đuôi đúng. */
    static String resolveName(String cd, String finalUrl, String origUrl, String mime, byte[] head, int n) {
        String name = fromContentDisposition(cd);
        if (name == null) name = fromUrl(finalUrl);
        if (name == null) name = fromUrl(origUrl);
        if (name == null) {
            try { String seg = Uri.parse(origUrl != null ? origUrl : finalUrl).getLastPathSegment(); name = seg; } catch (Exception ignored) { }
        }
        if (name == null || name.isEmpty()) name = "tep_tai_ve";
        name = name.substring(name.lastIndexOf('/') + 1);
        String e = ext(name);
        String sniffed = sniff(head, n);
        String fromMime = mime == null || mime.contains("octet-stream") || mime.contains("binary") ? null
                : MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
        if ("application/vnd.android.package-archive".equals(mime)) fromMime = "apk";
        boolean weakExt = e.isEmpty() || e.equals("bin") || e.equals("dat") || e.equals("tmp") || e.equals("php") || e.equals("aspx") || e.equals("cgi");
        if (weakExt) {
            String good = sniffed != null ? sniffed : fromMime;
            if (good != null) {
                if (!e.isEmpty()) name = name.substring(0, name.length() - e.length() - 1);
                name = name + "." + good;
            }
        } else if ("zip".equals(e) && "apk".equals(sniffed) && origUrl != null && origUrl.toLowerCase(Locale.ROOT).contains(".apk")) {
            name = name.substring(0, name.length() - 3) + "apk";
        }
        return safe(name);
    }

    static String mimeFor(String name, String fallback) {
        String e = ext(name);
        if (e.equals("apk")) return "application/vnd.android.package-archive";
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        return m != null ? m : (fallback != null ? fallback : "application/octet-stream");
    }

    // ======================================================================
    // Kết nối HTTP (kèm cookie WebView)
    // ======================================================================

    /** Mở kết nối, tự theo chuyển hướng (kể cả http↔https), gửi cookie / User-Agent / Referer như trang đang xem. */
    static HttpURLConnection open(String url, String ua, String referrer, long from, long to) throws Exception {
        String u = url;
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            if (ua != null) c.setRequestProperty("User-Agent", ua);
            if (referrer != null && referrer.startsWith("http")) c.setRequestProperty("Referer", referrer);
            String cookie = CookieManager.getInstance().getCookie(u);
            if (cookie != null) c.setRequestProperty("Cookie", cookie);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (from >= 0) c.setRequestProperty("Range", "bytes=" + from + "-" + (to >= 0 ? to : ""));
            int code = c.getResponseCode();
            if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                u = new URL(new URL(u), c.getHeaderField("Location")).toString();
                c.disconnect();
                continue;
            }
            return c;
        }
        throw new Exception("Chuyển hướng quá nhiều lần");
    }

    static Map<String, String> headers(HttpURLConnection c) {
        Map<String, String> m = new HashMap<>();
        for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet())
            if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) m.put(e.getKey(), e.getValue().get(0));
        return m;
    }

    // ======================================================================
    // Tải
    // ======================================================================

    /** Bắt đầu tải từ kết nối đầu tiên. body là BufferedInputStream đã đọc thử phần đầu (mark/reset). */
    Job start(HttpURLConnection first, InputStream body, String name, String mime, boolean priv, String referrer, String ua, boolean accel, int threads) {
        Job j = new Job();
        j.id = (int) (System.currentTimeMillis() & 0x7FFFFFF);
        j.name = name;
        j.mime = mimeFor(name, mime);
        j.url = first.getURL().toString();
        j.referrer = referrer;
        j.ua = ua;
        j.priv = priv;
        j.time = System.currentTimeMillis();
        Map<String, String> h = headers(first);
        try { j.total = Long.parseLong(header(h, "Content-Length").trim()); } catch (Exception ignored) { }
        String ar = header(h, "Accept-Ranges");
        int code = 0;
        try { code = first.getResponseCode(); } catch (Exception ignored) { }
        boolean ranges = ar != null && ar.toLowerCase(Locale.ROOT).contains("bytes") && code == 200;
        j.parts = accel && ranges && j.total >= MIN_SPLIT ? Math.max(2, Math.min(threads, 8)) : 1;
        synchronized (jobs) { jobs.add(0, j); }
        changed();
        new Thread(() -> run(j, body), "dl-" + j.id).start();
        return j;
    }

    private void run(Job j, InputStream firstBody) {
        ParcelFileDescriptor pfd = null;
        FileChannel ch = null;
        File legacy = null;
        Thread ticker = new Thread(() -> tick(j), "dl-tick");
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, j.name);
                v.put(MediaStore.Downloads.MIME_TYPE, j.mime);
                v.put(MediaStore.Downloads.IS_PENDING, 1);
                j.uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (j.uri == null) throw new Exception("Không tạo được tệp");
                pfd = ctx.getContentResolver().openFileDescriptor(j.uri, "rw");
                ch = new FileOutputStream(pfd.getFileDescriptor()).getChannel();
            } else {
                File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
                legacy = uniqueFile(dir, j.name);
                j.name = legacy.getName();
                ch = new FileOutputStream(legacy).getChannel();
            }
            ticker.start();
            if (j.parts > 1) {
                closeQuietly(firstBody);
                if (!multi(j, ch)) {          // máy chủ không thật sự hỗ trợ chia đoạn → tải lại 1 luồng
                    j.parts = 1;
                    j.done.set(0);
                    ch.truncate(0);
                    InputStream in = fetchBody(j, -1, -1);
                    if (in == null) throw new Exception("Không tải lại được");
                    pump(j, in, ch, 0, -1);
                }
            } else {
                pump(j, firstBody, ch, 0, -1);
            }
            if (j.cancel) throw new InterruptedException();
            if (j.total > 0 && j.done.get() < j.total) throw new Exception("Tải chưa đủ dữ liệu");
            ch.force(true);
            ch.close();
            ch = null;
            if (pfd != null) { pfd.close(); pfd = null; }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.IS_PENDING, 0);
                ctx.getContentResolver().update(j.uri, v, null, null);
            } else if (legacy != null) {
                j.uri = Uri.fromFile(legacy);
            }
            if (j.total <= 0) j.total = j.done.get();
            j.state = DONE;
        } catch (Throwable e) {
            j.state = j.cancel ? CANCELLED : FAILED;
            j.error = e.getMessage() == null ? "" : e.getMessage();
            try { if (ch != null) ch.close(); } catch (Exception ignored) { }
            try { if (pfd != null) pfd.close(); } catch (Exception ignored) { }
            if (Build.VERSION.SDK_INT >= 29 && j.uri != null) { try { ctx.getContentResolver().delete(j.uri, null, null); } catch (Exception ignored) { } j.uri = null; }
            if (legacy != null) //noinspection ResultOfMethodCallIgnored
                legacy.delete();
        }
        ticker.interrupt();
        finished(j);
    }

    static File uniqueFile(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        String e = ext(name), base = e.isEmpty() ? name : name.substring(0, name.length() - e.length() - 1);
        for (int i = 1; i < 1000; i++) {
            f = new File(dir, base + " (" + i + ")" + (e.isEmpty() ? "" : "." + e));
            if (!f.exists()) return f;
        }
        return f;
    }

    /** Tải song song nhiều đoạn. Trả false nếu máy chủ không trả 206 (không hỗ trợ chia đoạn). */
    private boolean multi(Job j, FileChannel ch) throws Exception {
        long size = j.total;
        int n = j.parts;
        long chunk = size / n;
        final boolean[] noRange = {false};
        final Throwable[] fail = {null};
        Thread[] th = new Thread[n];
        for (int i = 0; i < n; i++) {
            final long a = i * chunk;
            final long b = i == n - 1 ? size - 1 : (i + 1) * chunk - 1;
            th[i] = new Thread(() -> {
                long pos = a;
                int tries = 0;
                while (pos <= b && !j.cancel && !noRange[0] && fail[0] == null) {
                    try {
                        InputStream in = fetchBody(j, pos, b);
                        if (in == null) throw new Exception("Lỗi kết nối");
                        if (in == NO_RANGE) { noRange[0] = true; return; }
                        pos = pump(j, in, ch, pos, b);
                        tries = 0;
                    } catch (Throwable e) {
                        if (j.cancel) return;
                        if (++tries > 6) { fail[0] = e; return; }
                        try { Thread.sleep(800L * tries); } catch (InterruptedException ie) { return; }
                    }
                }
            }, "dl-part-" + i);
            th[i].start();
        }
        for (Thread t : th) t.join();
        if (noRange[0]) return false;
        if (fail[0] != null) throw new Exception(fail[0].getMessage());
        return true;
    }

    private static final InputStream NO_RANGE = new java.io.ByteArrayInputStream(new byte[0]);

    /** Mở 1 đoạn (hoặc cả tệp nếu from < 0). */
    private InputStream fetchBody(Job j, long from, long to) throws Exception {
        HttpURLConnection c = open(j.url, j.ua, j.referrer, from, to);
        int code = c.getResponseCode();
        if (from >= 0 && code != 206) { c.disconnect(); return NO_RANGE; }
        if (code >= 400) { c.disconnect(); throw new Exception("Máy chủ báo lỗi " + code); }
        return c.getInputStream();
    }

    /** Đọc luồng và ghi vào đúng vị trí trong tệp. Trả về vị trí tiếp theo. */
    private long pump(Job j, InputStream in, FileChannel ch, long pos, long end) throws Exception {
        byte[] buf = new byte[128 * 1024];
        try {
            int n;
            while (!j.cancel && (n = in.read(buf)) > 0) {
                if (end >= 0 && pos + n > end + 1) n = (int) (end + 1 - pos);
                ByteBuffer bb = ByteBuffer.wrap(buf, 0, n);
                long p = pos;
                while (bb.hasRemaining()) p += ch.write(bb, p);
                pos += n;
                j.done.addAndGet(n);
                if (end >= 0 && pos > end) break;
            }
        } finally {
            closeQuietly(in);
        }
        return pos;
    }

    static void closeQuietly(InputStream in) {
        if (in == null) return;
        new Thread(() -> { try { in.close(); } catch (Exception ignored) { } }).start();
    }

    // ======================================================================
    // Tiến trình, thông báo, lịch sử
    // ======================================================================

    private void tick(Job j) {
        long lastBytes = j.done.get(), lastT = System.currentTimeMillis();
        while (j.state == RUNNING && !Thread.currentThread().isInterrupted()) {
            try { Thread.sleep(700); } catch (InterruptedException e) { return; }
            long now = System.currentTimeMillis(), d = j.done.get();
            double inst = (d - lastBytes) * 1000.0 / Math.max(1, now - lastT);
            j.speed = j.speed == 0 ? inst : j.speed * 0.6 + inst * 0.4;
            lastBytes = d;
            lastT = now;
            notifyProgress(j);
            changed();
        }
    }

    static String size(long b) {
        if (b < 0) return "?";
        if (b >= 1L << 30) return String.format(Locale.US, "%.2f GB", b / 1073741824.0);
        if (b >= 1L << 20) return String.format(Locale.US, "%.1f MB", b / 1048576.0);
        return Math.max(1, b / 1024) + " KB";
    }

    static String status(Job j) {
        switch (j.state) {
            case DONE: return size(j.total) + " · Đã xong";
            case FAILED: return "Thất bại" + (j.error.isEmpty() ? "" : ": " + j.error);
            case CANCELLED: return "Đã hủy";
        }
        long d = j.done.get();
        StringBuilder s = new StringBuilder();
        if (j.total > 0) s.append(d * 100 / j.total).append("% · ").append(size(d)).append(" / ").append(size(j.total));
        else s.append(size(d));
        if (j.speed > 1) {
            s.append(" · ").append(size((long) j.speed)).append("/s");
            if (j.total > 0) {
                long eta = (long) ((j.total - d) / j.speed);
                s.append(" · còn ").append(eta >= 3600 ? eta / 3600 + " giờ " + (eta % 3600) / 60 + " phút" : eta >= 60 ? eta / 60 + " phút " + eta % 60 + " giây" : eta + " giây");
            }
        }
        if (j.parts > 1) s.append(" · ⚡").append(j.parts).append(" luồng");
        return s.toString();
    }

    private void notifyProgress(Job j) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        Intent ci = new Intent(ctx, CancelReceiver.class).setAction(ACTION_CANCEL).putExtra("id", j.id);
        PendingIntent cancel = PendingIntent.getBroadcast(ctx, j.id, ci, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder nb = new Notification.Builder(ctx, "dl")
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(j.name).setContentText(status(j))
                .setOngoing(true).setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(null, "Hủy", cancel).build());
        if (j.total > 0) nb.setProgress(1000, (int) (j.done.get() * 1000 / j.total), false); else nb.setProgress(0, 0, true);
        try { nm.notify(j.id, nb.build()); } catch (SecurityException ignored) { }
    }

    private void finished(Job j) {
        changed();
        saveHistory();
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (j.state == CANCELLED) { nm.cancel(j.id); return; }
        Notification.Builder nb = new Notification.Builder(ctx, "dl")
                .setSmallIcon(j.state == DONE ? android.R.drawable.stat_sys_download_done : android.R.drawable.stat_notify_error)
                .setContentTitle(j.name)
                .setContentText(j.state == DONE ? size(j.total) + " · Đã tải xong · chạm để mở" : "Tải thất bại" + (j.error.isEmpty() ? "" : ": " + j.error))
                .setAutoCancel(true);
        if (j.state == DONE && j.uri != null) nb.setContentIntent(PendingIntent.getActivity(ctx, j.id, openIntent(j), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        try { nm.notify(j.id, nb.build()); } catch (SecurityException ignored) { }
    }

    Intent openIntent(Job j) {
        Intent open = new Intent(Intent.ACTION_VIEW);
        open.setDataAndType(j.uri, j.mime);
        open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        return open;
    }

    void cancel(int id) {
        synchronized (jobs) { for (Job j : jobs) if (j.id == id) j.cancel = true; }
    }

    void remove(Job j) {
        synchronized (jobs) { jobs.remove(j); }
        saveHistory();
        changed();
    }

    void clearFinished() {
        synchronized (jobs) { jobs.removeIf(j -> j.state != RUNNING); }
        saveHistory();
        changed();
    }

    private void changed() { ui.post(() -> { if (listener != null) listener.onDownloadsChanged(); }); }

    private void saveHistory() {
        try {
            JSONArray a = new JSONArray();
            synchronized (jobs) {
                for (Job j : jobs) {
                    if (j.state != DONE || j.priv || j.uri == null) continue;
                    a.put(new JSONObject().put("n", j.name).put("m", j.mime).put("u", j.uri.toString()).put("s", j.total).put("t", j.time));
                    if (a.length() >= 60) break;
                }
            }
            sp.edit().putString("dlHistory", a.toString()).apply();
        } catch (Exception ignored) { }
    }

    private void loadHistory() {
        try {
            JSONArray a = new JSONArray(sp.getString("dlHistory", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Job j = new Job();
                j.id = (int) (o.optLong("t") & 0x7FFFFFF);
                j.name = o.optString("n");
                j.mime = o.optString("m");
                j.uri = Uri.parse(o.optString("u"));
                j.total = o.optLong("s");
                j.done.set(j.total);
                j.time = o.optLong("t");
                j.state = DONE;
                jobs.add(j);
            }
        } catch (Exception ignored) { }
    }

    /** Nút "Hủy" trên thông báo tải xuống. */
    public static class CancelReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (ACTION_CANCEL.equals(i.getAction())) get(c).cancel(i.getIntExtra("id", -1));
        }
    }
}
