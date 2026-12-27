package com.ti.tasktimer.engine;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.ti.tasktimer.engine.block.BlockRunner;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 心法积木的本机存储（设计 XINFA-BLOCKS 5.1）：specs（当前每条心法）、spec_revs（改动历史）、
 * runs（没跑完的运行）、vars（心法自己的数字）。和账本同一个库（Ledger 的 xinfa_engine.db 第 2 版）。
 *
 * 只存本机；云端同步是 B4 的事。读写在调用线程上，调用方（XinfaBlocks）都放在心跳线程。
 */
public final class BlockStore {

    /** spec_revs 每条心法最多留几版。 */
    public static final int KEEP_REVS = 20;

    private final Ledger ledger;

    public BlockStore(Ledger ledger) {
        this.ledger = ledger;
    }

    private SQLiteDatabase db() {
        return ledger.db();
    }

    // ---------------- specs ----------------

    /** 某条心法的 JSON；没有或已删回 null。 */
    public String spec(String xinfa) {
        try (Cursor c = db().rawQuery("SELECT json FROM specs WHERE xinfa=? AND deleted=0",
                new String[] {xinfa})) {
            return c.moveToFirst() ? c.getString(0) : null;
        }
    }

    /** 全部没删的心法 JSON。 */
    public List<String> specs() {
        List<String> out = new ArrayList<>();
        try (Cursor c = db().rawQuery("SELECT json FROM specs WHERE deleted=0 ORDER BY xinfa", null)) {
            while (c.moveToNext()) out.add(c.getString(0));
        }
        return out;
    }

    /** 存一条心法（整份替换），旧版进 spec_revs；why 记为什么改（如 "seed" / "user"）。 */
    public void putSpec(String xinfa, String json, int rev, String why) {
        SQLiteDatabase d = db();
        d.beginTransaction();
        try {
            String old = null;
            int oldRev = 0;
            try (Cursor c = d.rawQuery("SELECT json, rev FROM specs WHERE xinfa=?", new String[] {xinfa})) {
                if (c.moveToFirst()) {
                    old = c.getString(0);
                    oldRev = c.getInt(1);
                }
            }
            long now = System.currentTimeMillis();
            if (old != null && !old.equals(json)) {
                ContentValues h = new ContentValues();
                h.put("xinfa", xinfa);
                h.put("rev", oldRev);
                h.put("json", old);
                h.put("saved_at", now);
                h.put("why", why);
                d.insert("spec_revs", null, h);
                d.execSQL("DELETE FROM spec_revs WHERE xinfa=? AND id NOT IN "
                        + "(SELECT id FROM spec_revs WHERE xinfa=? ORDER BY id DESC LIMIT " + KEEP_REVS + ")",
                        new Object[] {xinfa, xinfa});
            }
            ContentValues v = new ContentValues();
            v.put("xinfa", xinfa);
            v.put("json", json);
            v.put("rev", rev);
            v.put("updated_at", now);
            v.put("deleted", 0);
            v.put("synced", 0);
            d.insertWithOnConflict("specs", null, v, SQLiteDatabase.CONFLICT_REPLACE);
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    // ---------------- runs ----------------

    /** 存一次没跑完的运行；同一条心法只能有一行（表上 UNIQUE），新的顶掉旧的。 */
    public void putRun(BlockRunner.Run r) throws org.json.JSONException {
        ContentValues v = new ContentValues();
        v.put("run", r.runId);
        v.put("xinfa", r.xinfa);
        v.put("rev", r.rev);
        v.put("step", r.waitStep());
        v.put("ctx", r.toJson().toString());
        v.put("wait_for", r.waitFor());
        v.put("wait_until", r.waitUntil());
        v.put("started_at", r.startedAt);
        SQLiteDatabase d = db();
        d.delete("runs", "xinfa=? AND run<>?", new String[] {r.xinfa, r.runId});
        d.insertWithOnConflict("runs", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void deleteRun(String runId) {
        db().delete("runs", "run=?", new String[] {runId});
    }

    /** 某条心法正在跑（等待中）的那次；没有回 null。存的 JSON 坏了也回 null 并删掉那行。 */
    public BlockRunner.Run runOf(String xinfa) {
        String ctx = null;
        String id = null;
        try (Cursor c = db().rawQuery("SELECT run, ctx FROM runs WHERE xinfa=?", new String[] {xinfa})) {
            if (c.moveToFirst()) {
                id = c.getString(0);
                ctx = c.getString(1);
            }
        }
        if (ctx == null) return null;
        try {
            return BlockRunner.Run.fromJson(new JSONObject(ctx));
        } catch (Exception e) {
            deleteRun(id);
            return null;
        }
    }

    public List<BlockRunner.Run> runs() {
        List<BlockRunner.Run> out = new ArrayList<>();
        List<String> bad = new ArrayList<>();
        try (Cursor c = db().rawQuery("SELECT run, ctx FROM runs", null)) {
            while (c.moveToNext()) {
                try {
                    out.add(BlockRunner.Run.fromJson(new JSONObject(c.getString(1))));
                } catch (Exception e) {
                    bad.add(c.getString(0));
                }
            }
        }
        for (String b : bad) deleteRun(b);
        return out;
    }

    // ---------------- vars ----------------

    /** 心法自己的数字；没有回 dflt。名字以 _ 开头的是引擎自己用的（如上次出手时刻）。 */
    public double var(String xinfa, String name, double dflt) {
        try (Cursor c = db().rawQuery("SELECT value FROM vars WHERE xinfa=? AND name=?",
                new String[] {xinfa, name})) {
            return c.moveToFirst() ? c.getDouble(0) : dflt;
        }
    }

    /** 改一个数字，同时记一笔当天的值（var_history）。 */
    public void putVar(String xinfa, String name, double value, String day) {
        long now = System.currentTimeMillis();
        SQLiteDatabase d = db();
        ContentValues v = new ContentValues();
        v.put("xinfa", xinfa);
        v.put("name", name);
        v.put("value", value);
        v.put("updated_at", now);
        d.insertWithOnConflict("vars", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        if (!name.startsWith("_")) {
            ContentValues h = new ContentValues();
            h.put("xinfa", xinfa);
            h.put("name", name);
            h.put("day", day);
            h.put("value", value);
            h.put("ts", now);
            d.insert("var_history", null, h);
        }
    }
}
