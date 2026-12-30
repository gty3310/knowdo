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
    /** 1：events；2：加心法积木的表（BlockSchema，XINFA-BLOCKS 5.1），events 不动。 */
    static final int VERSION = 4;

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

    /** 某条心法在某逻辑日某类事件的条数（心法积木的「每天最多几次」用）。 */
    public int countXinfaOnDay(String type, String xinfa, String day) {
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM events WHERE type=? AND xinfa=? AND day=?",
                new String[] {type, xinfa, day})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    /** 同一个库（xinfa_engine.db）的连接，只给心法积木的存储（BlockStore）用。 */
    SQLiteDatabase db() {
        return helper.getWritableDatabase();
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

    /**
     * 试运行要放的事件（第 5 步）：[from, to) 之间感知层记的那些（软件切换、亮熄屏、计时、解锁……），按时刻排好。
     * 心法自己记的（run_start、block_result 这些，xinfa 不空）不要。最多 limit 条。
     */
    public java.util.List<com.ti.tasktimer.engine.block.Replay.Event> senseEvents(long from, long to, int limit) {
        java.util.List<com.ti.tasktimer.engine.block.Replay.Event> out = new java.util.ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                "SELECT ts,type,pkg,data FROM events WHERE xinfa IS NULL AND ts>=? AND ts<? ORDER BY ts LIMIT ?",
                new String[] {String.valueOf(from), String.valueOf(to), String.valueOf(limit)})) {
            while (c.moveToNext()) {
                JSONObject d = null;
                if (!c.isNull(3)) {
                    try {
                        d = new JSONObject(c.getString(3));
                    } catch (Exception ignored) {
                        // 坏的一行当没有附带数据
                    }
                }
                out.add(new com.ti.tasktimer.engine.block.Replay.Event(c.getLong(0), c.getString(1),
                        c.isNull(2) ? null : c.getString(2), d));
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
            createBlockTables(db);
            upgradeTo3(db);
            upgradeTo4(db);
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
            // 按版本号逐级加表，不删、不改旧数据（events 原样保留）
            if (oldV < 2) createBlockTables(db);
            if (oldV < 3) upgradeTo3(db);
            if (oldV < 4) upgradeTo4(db);
        }

        /** 版本 4（4g）：云端同步的列和 spec_pending。能重复执行。种子先按 why 认不出来，留 0（推不推另有 synced 管）。 */
        private static void upgradeTo4(SQLiteDatabase db) {
            for (String[] col : com.ti.tasktimer.engine.block.BlockSchema.V4_SPECS_COLUMNS) {
                if (!hasColumn(db, "specs", col[0])) db.execSQL(col[1]);
            }
            for (String sql : com.ti.tasktimer.engine.block.BlockSchema.V4) db.execSQL(sql);
            // 升级前就有的心法：拿 updated_at 当 edited_at（两边都改过时才用得上）
            db.execSQL("UPDATE specs SET edited_at=updated_at WHERE edited_at=0");
            // 没改过的（没有历史版本、rev 还是 1 以内）多半是软件种的：先当种子，不推，云端有就听云端的。
            // 用户一改就不是种子了（BlockStore.putSpec）
            db.execSQL("UPDATE specs SET seeded=1 WHERE rev<=1 AND xinfa NOT IN (SELECT xinfa FROM spec_revs)");
        }

        /**
         * 版本 3（XINFA-BLOCKS 11.15）：建 spec_live，把当时生效的几条原样放进去；specs 加 deleted_at。
         * 每一步都能重复执行（退回旧版再升回来时，表和列已经在了）。
         */
        private static void upgradeTo3(SQLiteDatabase db) {
            for (String sql : com.ti.tasktimer.engine.block.BlockSchema.V3) db.execSQL(sql);
            if (!hasColumn(db, "specs", "deleted_at")) {
                db.execSQL(com.ti.tasktimer.engine.block.BlockSchema.V3_SPECS_DELETED_AT);
            }
            long now = System.currentTimeMillis();
            try (android.database.Cursor c = db.rawQuery("SELECT xinfa, json FROM specs WHERE deleted=0", null)) {
                while (c.moveToNext()) {
                    String json = c.getString(1);
                    if (!BlockStore.isLive(json)) continue;
                    android.content.ContentValues v = new android.content.ContentValues();
                    v.put("xinfa", c.getString(0));
                    v.put("json", json);
                    v.put("saved_at", now);
                    db.insertWithOnConflict("spec_live", null, v, SQLiteDatabase.CONFLICT_IGNORE);
                }
            }
        }

        private static boolean hasColumn(SQLiteDatabase db, String table, String col) {
            try (android.database.Cursor c = db.rawQuery("PRAGMA table_info(" + table + ")", null)) {
                int name = c.getColumnIndex("name");
                while (c.moveToNext()) if (col.equals(c.getString(name))) return true;
            }
            return false;
        }

        /**
         * 装了新版又退回旧版、再升回来时：库里已有的表和数据一概不动。
         * 新表都是 IF NOT EXISTS，之后再走 onUpgrade 也不会出错。
         */
        @Override
        public void onDowngrade(SQLiteDatabase db, int oldV, int newV) {
            // 故意不做事：不删表、不丢数据
        }

        private static void createBlockTables(SQLiteDatabase db) {
            for (String sql : com.ti.tasktimer.engine.block.BlockSchema.V2) db.execSQL(sql);
        }
    }
}
