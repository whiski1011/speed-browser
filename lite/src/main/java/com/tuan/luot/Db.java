package com.tuan.luot;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** Lưu dấu trang, lịch sử và ô truy cập nhanh. */
final class Db extends SQLiteOpenHelper {

    Db(Context c) { super(c, "luot.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE bm(id INTEGER PRIMARY KEY, title TEXT, url TEXT UNIQUE, t INTEGER)");
        d.execSQL("CREATE TABLE hist(id INTEGER PRIMARY KEY, title TEXT, url TEXT UNIQUE, t INTEGER)");
        d.execSQL("CREATE TABLE dial(id INTEGER PRIMARY KEY, title TEXT, url TEXT UNIQUE, pos INTEGER)");
        String[][] def = {
                {"Google", "https://www.google.com/"},
                {"YouTube", "https://m.youtube.com/"},
                {"Facebook", "https://m.facebook.com/"},
                {"VnExpress", "https://vnexpress.net/"},
                {"Dân Trí", "https://dantri.com.vn/"},
                {"Shopee", "https://shopee.vn/"},
                {"Wikipedia", "https://vi.wikipedia.org/"},
        };
        for (int i = 0; i < def.length; i++) {
            ContentValues v = new ContentValues();
            v.put("title", def[i][0]); v.put("url", def[i][1]); v.put("pos", i);
            d.insert("dial", null, v);
        }
    }

    @Override public void onUpgrade(SQLiteDatabase d, int o, int n) { }

    // ---------- Lịch sử ----------
    synchronized void addHistory(String title, String url) {
        SQLiteDatabase d = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("title", title == null ? "" : title); v.put("url", url); v.put("t", System.currentTimeMillis());
        d.insertWithOnConflict("hist", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        if (Math.random() < 0.02)
            d.execSQL("DELETE FROM hist WHERE id NOT IN (SELECT id FROM hist ORDER BY t DESC LIMIT 3000)");
    }

    synchronized void setHistoryTitle(String url, String title) {
        ContentValues v = new ContentValues(); v.put("title", title);
        getWritableDatabase().update("hist", v, "url=?", new String[]{url});
    }

    synchronized List<String[]> history(String q, int limit) {
        return query("hist", "t DESC", q, limit);
    }

    synchronized void deleteHistory(String url) { getWritableDatabase().delete("hist", "url=?", new String[]{url}); }
    synchronized void clearHistory() { getWritableDatabase().delete("hist", null, null); }

    // ---------- Dấu trang ----------
    synchronized List<String[]> bookmarks() { return query("bm", "t DESC", null, 1000); }
    synchronized boolean isBookmarked(String url) { return exists("bm", url); }
    synchronized void addBookmark(String title, String url) {
        ContentValues v = new ContentValues();
        v.put("title", title); v.put("url", url); v.put("t", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("bm", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }
    synchronized void updateBookmark(String oldUrl, String title, String url) {
        ContentValues v = new ContentValues(); v.put("title", title); v.put("url", url);
        getWritableDatabase().update("bm", v, "url=?", new String[]{oldUrl});
    }
    synchronized void deleteBookmark(String url) { getWritableDatabase().delete("bm", "url=?", new String[]{url}); }

    // ---------- Truy cập nhanh ----------
    synchronized List<String[]> dials() { return query("dial", "pos ASC, id ASC", null, 40); }
    synchronized boolean isDial(String url) { return exists("dial", url); }
    synchronized void addDial(String title, String url) {
        ContentValues v = new ContentValues();
        v.put("title", title); v.put("url", url); v.put("pos", 1000 + (int) (System.currentTimeMillis() / 1000 % 100000));
        getWritableDatabase().insertWithOnConflict("dial", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }
    synchronized void updateDial(String oldUrl, String title, String url) {
        ContentValues v = new ContentValues(); v.put("title", title); v.put("url", url);
        getWritableDatabase().update("dial", v, "url=?", new String[]{oldUrl});
    }
    synchronized void deleteDial(String url) { getWritableDatabase().delete("dial", "url=?", new String[]{url}); }

    // ---------- Gợi ý ----------
    synchronized List<String[]> suggest(String q) {
        List<String[]> out = new ArrayList<>();
        if (q == null || q.trim().isEmpty()) return out;
        String like = "%" + q.trim() + "%";
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT title,url FROM (SELECT title,url,t+9000000000000 AS s FROM bm WHERE url LIKE ? OR title LIKE ? " +
                "UNION ALL SELECT title,url,t AS s FROM hist WHERE url LIKE ? OR title LIKE ?) GROUP BY url ORDER BY MAX(s) DESC LIMIT 6",
                new String[]{like, like, like, like});
        while (c.moveToNext()) out.add(new String[]{c.getString(0), c.getString(1)});
        c.close();
        return out;
    }

    private List<String[]> query(String table, String order, String q, int limit) {
        List<String[]> out = new ArrayList<>();
        String where = null; String[] args = null;
        if (q != null && !q.trim().isEmpty()) {
            where = "title LIKE ? OR url LIKE ?";
            String l = "%" + q.trim() + "%";
            args = new String[]{l, l};
        }
        Cursor c = getReadableDatabase().query(table, new String[]{"title", "url"}, where, args, null, null, order, String.valueOf(limit));
        while (c.moveToNext()) out.add(new String[]{c.getString(0), c.getString(1)});
        c.close();
        return out;
    }

    private boolean exists(String table, String url) {
        if (url == null) return false;
        Cursor c = getReadableDatabase().query(table, new String[]{"id"}, "url=?", new String[]{url}, null, null, null, "1");
        boolean r = c.moveToFirst();
        c.close();
        return r;
    }
}
