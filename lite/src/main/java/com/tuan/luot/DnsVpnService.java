package com.tuan.luot;

import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * VPN "chống chặn": chỉ áp dụng cho chính trình duyệt này.
 * Mọi truy vấn tên miền của trình duyệt được gửi qua DNS mã hóa (DNS-over-HTTPS),
 * nhờ đó vượt qua kiểu chặn web bằng DNS của nhà mạng. Dữ liệu web vẫn đi thẳng, không chậm đi.
 */
public class DnsVpnService extends VpnService implements Runnable {

    static final String ACTION_STOP = "com.tuan.luot.VPN_STOP";
    static final String EXTRA_PROVIDER = "provider";

    static final String[] PROVIDER_NAMES = {"Cloudflare (1.1.1.1)", "Google (8.8.8.8)", "Quad9 (9.9.9.9)"};
    static final String[][] PROVIDER_URLS = {
            {"https://1.1.1.1/dns-query", "https://1.0.0.1/dns-query"},
            {"https://8.8.8.8/dns-query", "https://8.8.4.4/dns-query"},
            {"https://9.9.9.9/dns-query", "https://149.112.112.112/dns-query"},
    };

    static final String TUN_IP = "10.111.222.1";
    static final String DNS_IP = "10.111.222.2";

    static volatile boolean running;
    static volatile String lastError = "";

    private ParcelFileDescriptor tun;
    private Thread thread;
    private ExecutorService pool;
    private OutputStream out;
    private volatile String[] urls = PROVIDER_URLS[0];

    private static final class CacheItem { byte[] data; long expire; }
    private final Map<String, CacheItem> cache = new LinkedHashMap<String, CacheItem>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, CacheItem> e) { return size() > 600; }
    };

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopVpn();
            stopSelf();
            return START_NOT_STICKY;
        }
        int p = intent == null ? 0 : intent.getIntExtra(EXTRA_PROVIDER, 0);
        p = Math.max(0, Math.min(p, PROVIDER_URLS.length - 1));
        // thứ tự thử: nhà cung cấp đã chọn trước, rồi tới các nhà cung cấp còn lại (dự phòng)
        String[] list = new String[PROVIDER_URLS.length * 2];
        int k = 0;
        for (String u : PROVIDER_URLS[p]) list[k++] = u;
        for (int i = 0; i < PROVIDER_URLS.length; i++) if (i != p) for (String u : PROVIDER_URLS[i]) list[k++] = u;
        urls = list;
        synchronized (cache) { cache.clear(); }
        if (!running) startVpn();
        return START_STICKY;
    }

    private void startVpn() {
        try {
            Builder b = new Builder()
                    .setSession("Speed Browser – Chống chặn")
                    .setMtu(1500)
                    .addAddress(TUN_IP, 32)
                    .addDnsServer(DNS_IP)
                    .addRoute(DNS_IP, 32);
            b.addAllowedApplication(getPackageName()); // chỉ trình duyệt đi qua VPN này
            if (Build.VERSION.SDK_INT >= 29) { b.setBlocking(true); b.setMetered(false); }
            tun = b.establish();
            if (tun == null) { lastError = "Chưa được cấp quyền VPN"; stopSelf(); return; }
            out = new FileOutputStream(tun.getFileDescriptor());
            pool = Executors.newFixedThreadPool(4);
            running = true;
            lastError = "";
            thread = new Thread(this, "dns-vpn");
            thread.start();
        } catch (Exception e) {
            lastError = String.valueOf(e.getMessage());
            running = false;
            stopSelf();
        }
    }

    private void stopVpn() {
        running = false;
        if (thread != null) thread.interrupt();
        if (pool != null) pool.shutdownNow();
        try { if (tun != null) tun.close(); } catch (Exception ignored) { }
        tun = null;
        thread = null;
        pool = null;
    }

    @Override public void onRevoke() { stopVpn(); stopSelf(); }

    @Override public void onDestroy() { stopVpn(); super.onDestroy(); }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        stopVpn();
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    // ------------------------------------------------------------------
    // Đọc gói tin từ giao diện ảo
    // ------------------------------------------------------------------

    @Override
    public void run() {
        ParcelFileDescriptor fd = tun;
        if (fd == null) return;
        FileInputStream in = new FileInputStream(fd.getFileDescriptor());
        byte[] buf = new byte[32767];
        while (running) {
            int n;
            try {
                n = in.read(buf);
            } catch (Exception e) {
                if (!running) break;
                sleep(15); // giao diện không chặn (Android < 10)
                continue;
            }
            if (n <= 0) { sleep(15); continue; }
            try { handle(Arrays.copyOf(buf, n), n); } catch (Exception ignored) { }
        }
    }

    private static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) { } }

    private static int u16(byte[] b, int o) { return ((b[o] & 0xFF) << 8) | (b[o + 1] & 0xFF); }

    private void handle(byte[] p, int len) {
        if (len < 28 || ((p[0] >> 4) & 0xF) != 4) return;      // chỉ IPv4
        int ihl = (p[0] & 0xF) * 4;
        if (p[9] != 17 || len < ihl + 8) return;               // chỉ UDP
        int sport = u16(p, ihl), dport = u16(p, ihl + 2);
        if (dport != 53) return;
        int udpLen = Math.min(u16(p, ihl + 4), len - ihl);
        if (udpLen <= 8 + 12) return;
        final byte[] query = Arrays.copyOfRange(p, ihl + 8, ihl + udpLen);
        final byte[] src = Arrays.copyOfRange(p, 12, 16);
        final byte[] dst = Arrays.copyOfRange(p, 16, 20);
        ExecutorService ex = pool;
        if (ex == null) return;
        ex.execute(() -> {
            byte[] ans = resolve(query);
            if (ans == null) ans = servfail(query);
            writePacket(build(dst, src, 53, sport, ans));
        });
    }

    // ------------------------------------------------------------------
    // DNS-over-HTTPS
    // ------------------------------------------------------------------

    private byte[] resolve(byte[] q) {
        String key = android.util.Base64.encodeToString(Arrays.copyOfRange(q, 2, q.length), android.util.Base64.NO_WRAP);
        long now = System.currentTimeMillis();
        synchronized (cache) {
            CacheItem e = cache.get(key);
            if (e != null && e.expire > now) {
                byte[] r = e.data.clone();
                r[0] = q[0]; r[1] = q[1];
                return r;
            }
        }
        for (String u : urls) {
            if (u == null) continue;
            byte[] r = doh(u, q);
            if (r != null && r.length >= 12) {
                r[0] = q[0]; r[1] = q[1];
                CacheItem e = new CacheItem();
                e.data = r.clone();
                e.expire = now + 120_000;
                synchronized (cache) { cache.put(key, e); }
                return r;
            }
        }
        return null;
    }

    private static byte[] doh(String url, byte[] q) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(4000);
            c.setDoOutput(true);
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/dns-message");
            c.setRequestProperty("Accept", "application/dns-message");
            c.setFixedLengthStreamingMode(q.length);
            OutputStream os = c.getOutputStream();
            os.write(q);
            os.close();
            if (c.getResponseCode() != 200) return null;
            InputStream is = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream(512);
            byte[] b = new byte[2048];
            int n;
            while ((n = is.read(b)) > 0) bo.write(b, 0, n);
            is.close();
            return bo.toByteArray();
        } catch (Exception e) {
            if (c != null) c.disconnect();
            return null;
        }
    }

    private static byte[] servfail(byte[] q) {
        byte[] r = q.clone();
        r[2] = (byte) (0x80 | (q[2] & 0x79));   // QR=1, giữ opcode & RD
        r[3] = (byte) 0x82;                      // RA=1, RCODE=SERVFAIL
        return r;
    }

    // ------------------------------------------------------------------
    // Dựng gói IPv4/UDP trả lời
    // ------------------------------------------------------------------

    private static byte[] build(byte[] srcIp, byte[] dstIp, int sport, int dport, byte[] data) {
        int total = 20 + 8 + data.length;
        byte[] p = new byte[total];
        p[0] = 0x45;
        p[2] = (byte) (total >> 8); p[3] = (byte) total;
        p[6] = 0x40;               // không phân mảnh
        p[8] = 64;                 // TTL
        p[9] = 17;                 // UDP
        System.arraycopy(srcIp, 0, p, 12, 4);
        System.arraycopy(dstIp, 0, p, 16, 4);
        int sum = 0;
        for (int i = 0; i < 20; i += 2) sum += u16(p, i);
        while ((sum >> 16) != 0) sum = (sum & 0xFFFF) + (sum >> 16);
        sum = ~sum & 0xFFFF;
        p[10] = (byte) (sum >> 8); p[11] = (byte) sum;
        int ulen = 8 + data.length;
        p[20] = (byte) (sport >> 8); p[21] = (byte) sport;
        p[22] = (byte) (dport >> 8); p[23] = (byte) dport;
        p[24] = (byte) (ulen >> 8); p[25] = (byte) ulen;
        // checksum UDP = 0 (được phép với IPv4)
        System.arraycopy(data, 0, p, 28, data.length);
        return p;
    }

    private void writePacket(byte[] p) {
        OutputStream o = out;
        if (o == null || !running) return;
        synchronized (this) {
            try { o.write(p); } catch (Exception ignored) { }
        }
    }
}
