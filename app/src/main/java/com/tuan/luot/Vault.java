package com.tuan.luot;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import org.mozilla.geckoview.Autocomplete;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Kho mật khẩu: mỗi mật khẩu được mã hóa AES-256-GCM bằng khóa nằm trong Android Keystore
 * (khóa không rời khỏi vùng bảo mật của máy, không sao lưu được ra ngoài).
 */
final class Vault extends SQLiteOpenHelper {

    private static final String KEY_ALIAS = "speed_vault_v1";

    static final class Login {
        String guid, origin, action, realm, user, pass;
        long used;

        Autocomplete.LoginEntry toEntry() {
            return new Autocomplete.LoginEntry.Builder()
                    .guid(guid).origin(origin).formActionOrigin(action).httpRealm(realm)
                    .username(user).password(pass).build();
        }

        String host() {
            try { String h = Uri.parse(origin).getHost(); return h == null ? origin : h; } catch (Exception e) { return origin; }
        }
    }

    Vault(Context c) { super(c, "vault.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE logins(guid TEXT PRIMARY KEY, origin TEXT, action TEXT, realm TEXT, user TEXT, pass BLOB, created INTEGER, used INTEGER, uses INTEGER)");
        d.execSQL("CREATE TABLE never(origin TEXT PRIMARY KEY)");
    }

    @Override public void onUpgrade(SQLiteDatabase d, int o, int n) { }

    // ---------- mã hóa ----------
    private SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias(KEY_ALIAS)) {
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            kg.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build());
            kg.generateKey();
        }
        return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
    }

    private byte[] enc(String s) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = c.getIV();
        byte[] ct = c.doFinal((s == null ? "" : s).getBytes(StandardCharsets.UTF_8));
        byte[] out = new byte[1 + iv.length + ct.length];
        out[0] = (byte) iv.length;
        System.arraycopy(iv, 0, out, 1, iv.length);
        System.arraycopy(ct, 0, out, 1 + iv.length, ct.length);
        return out;
    }

    private String dec(byte[] b) {
        try {
            int ivLen = b[0];
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, b, 1, ivLen));
            return new String(c.doFinal(b, 1 + ivLen, b.length - 1 - ivLen), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- đọc ----------
    synchronized List<Login> all() {
        List<Login> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("logins", null, null, null, null, null, "used DESC")) {
            while (c.moveToNext()) {
                Login l = new Login();
                l.guid = c.getString(c.getColumnIndexOrThrow("guid"));
                l.origin = c.getString(c.getColumnIndexOrThrow("origin"));
                l.action = c.getString(c.getColumnIndexOrThrow("action"));
                l.realm = c.getString(c.getColumnIndexOrThrow("realm"));
                l.user = c.getString(c.getColumnIndexOrThrow("user"));
                l.pass = dec(c.getBlob(c.getColumnIndexOrThrow("pass")));
                l.used = c.getLong(c.getColumnIndexOrThrow("used"));
                if (l.pass != null) out.add(l);
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** Mật khẩu cho một tên miền (vd "example.com" khớp cả www.example.com, m.example.com). */
    synchronized Autocomplete.LoginEntry[] entriesFor(String domain) {
        List<Autocomplete.LoginEntry> out = new ArrayList<>();
        String d = domain == null ? "" : domain.toLowerCase(Locale.ROOT);
        for (Login l : all()) {
            String h = l.host().toLowerCase(Locale.ROOT);
            if (d.isEmpty() || h.equals(d) || h.endsWith("." + d) || d.endsWith("." + h)) out.add(l.toEntry());
        }
        return out.toArray(new Autocomplete.LoginEntry[0]);
    }

    synchronized Autocomplete.LoginEntry[] allEntries() {
        List<Autocomplete.LoginEntry> out = new ArrayList<>();
        for (Login l : all()) out.add(l.toEntry());
        return out.toArray(new Autocomplete.LoginEntry[0]);
    }

    synchronized boolean hasUser(String origin, String user) { return findGuid(origin, user) != null; }

    private String findGuid(String origin, String user) {
        try (Cursor c = getReadableDatabase().query("logins", new String[]{"guid"}, "origin=? AND user=?",
                new String[]{origin == null ? "" : origin, user == null ? "" : user}, null, null, null, "1")) {
            return c.moveToFirst() ? c.getString(0) : null;
        }
    }

    // ---------- ghi ----------
    synchronized void save(Autocomplete.LoginEntry e) {
        try {
            String guid = e.guid;
            if (guid == null || guid.isEmpty()) guid = findGuid(e.origin, e.username);
            if (guid == null) guid = "{" + UUID.randomUUID() + "}";
            long now = System.currentTimeMillis();
            ContentValues v = new ContentValues();
            v.put("guid", guid);
            v.put("origin", e.origin);
            v.put("action", e.formActionOrigin);
            v.put("realm", e.httpRealm);
            v.put("user", e.username == null ? "" : e.username);
            v.put("pass", enc(e.password));
            v.put("used", now);
            SQLiteDatabase d = getWritableDatabase();
            if (d.update("logins", v, "guid=?", new String[]{guid}) == 0) {
                v.put("created", now);
                v.put("uses", 1);
                d.insert("logins", null, v);
            }
        } catch (Exception ignored) { }
    }

    synchronized void used(Autocomplete.LoginEntry e) {
        if (e == null || e.guid == null) return;
        getWritableDatabase().execSQL("UPDATE logins SET used=?, uses=uses+1 WHERE guid=?", new Object[]{System.currentTimeMillis(), e.guid});
    }

    synchronized void delete(String guid) { getWritableDatabase().delete("logins", "guid=?", new String[]{guid}); }

    synchronized int count() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM logins", null)) { return c.moveToFirst() ? c.getInt(0) : 0; }
    }

    // ---------- trang không bao giờ lưu ----------
    synchronized boolean isNever(String origin) {
        try (Cursor c = getReadableDatabase().query("never", null, "origin=?", new String[]{origin == null ? "" : origin}, null, null, null)) { return c.moveToFirst(); }
    }

    synchronized void addNever(String origin) {
        ContentValues v = new ContentValues();
        v.put("origin", origin);
        getWritableDatabase().insertWithOnConflict("never", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    synchronized List<String> nevers() {
        List<String> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("never", null, null, null, null, null, "origin")) { while (c.moveToNext()) out.add(c.getString(0)); }
        return out;
    }

    synchronized void removeNever(String origin) { getWritableDatabase().delete("never", "origin=?", new String[]{origin}); }
}
