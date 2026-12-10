package com.ti.tasktimer.engine;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.ti.tasktimer.Rollover;

import org.json.JSONObject;

/**
 * 共享事实账本（设计 4.1）：全 App 一本，只追加。感知层、仲裁层、动作层都往这里写；
 * 计数与摘要都从这里查。本地 SQLite（xinfa_engine.db），只存本机；不存截图、不存整屏文字。
 * 原始事件保留 KEEP_DAYS 天。写只在心跳线程上；读（诊断）可在任意线程。
 */
public final class Ledger {

    public static final int KEEP_DAYS = 30;
    private static final String DB = "xinfa_engine.db";
    private static final int VERSION = 1;

    private final Context app;
    private final Helper helper;

    public Ledger(Context c) {
        this.app = c.getApplicationContext();
        this.helper = new Helper(app);
    }

    /** 记一件事。type 如 intent_decision / surface_show / app_session_start。 */
    public long append(String type, String pkg, String xinfa, JSONObject data) {
        ContentValues v = new ContentValues();
        long now = System.currentTimeMillis();
        v.put("ts", now);
        v.put("day", Rollover.logicalToday(app));
        v.put("type", type);
        v.put("pkg", pkg);
        v.put("xinfa", xinfa);
        v.put("data", data == null ? null : data.toString());
        return helper.getWritableDatabase().insert("events", null, v);
    }

    /** sinceMs 之后某类事件的条数；pkg 为 null 不限包名。 */
    public int count(String type, String pkg, long sinceMs) {
        String sql = pkg == null
                ? "SELECT COUNT(*) FROM events WHERE type=? AND ts>=?"
                : "SELECT COUNT(*) FROM events WHERE type=? AND ts>=? AND pkg=?";
        String[] args = pkg == null
                ? new String[] {type, String.valueOf(sinceMs)}
                : new String[] {type, String.valueOf(sinceMs), pkg};
        try (Cursor c = helper.getReadableDatabase().rawQuery(sql, args)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    /** 某逻辑日某类事件的条数。 */
    public int countOnDay(String type, String day) {
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM events WHERE type=? AND day=?", new String[] {type, day})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    /** 某条心法最近 limit 条事件，新的在前，每条一行「MM-dd HH:mm type pkg data」（诊断用）。 */
    public java.util.List<String> recent(String xinfa, int limit) {
        java.util.List<String> out = new java.util.ArrayList<>();
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US);
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                "SELECT ts,type,pkg,data FROM events WHERE xinfa=? ORDER BY id DESC LIMIT ?",
                new String[] {xinfa, String.valueOf(limit)})) {
            while (c.moveToNext()) {
                StringBuilder b = new StringBuilder(f.format(new java.util.Date(c.getLong(0))))
                        .append(' ').append(c.getString(1));
                if (!c.isNull(2)) b.append(' ').append(c.getString(2));
                if (!c.isNull(3)) b.append(' ').append(c.getString(3));
                out.add(b.toString());
            }
        }
        return out;
    }

    /** 删掉 KEEP_DAYS 天以前的原始事件，返回删了几条。 */
    public int prune() {
        long cutoff = System.currentTimeMillis() - KEEP_DAYS * 24L * 60 * 60 * 1000;
        return helper.getWritableDatabase().delete("events", "ts<?", new String[] {String.valueOf(cutoff)});
    }

    private static final class Helper extends SQLiteOpenHelper {
        Helper(Context c) {
            super(c, DB, null, VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE events ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "ts INTEGER NOT NULL,"
                    + "day TEXT NOT NULL,"
                    + "type TEXT NOT NULL,"
                    + "pkg TEXT,"
                    + "xinfa TEXT,"
                    + "data TEXT)");
            db.execSQL("CREATE INDEX idx_events_day_type ON events(day, type)");
            db.execSQL("CREATE INDEX idx_events_ts ON events(ts)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
            // v1 起步；后续版本在此按版本号逐级加表（vars、notes、specs），不删旧数据
        }
    }
}
