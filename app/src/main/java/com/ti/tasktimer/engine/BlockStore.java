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
        // 本机改的：记下按保存的时刻、等着推；软件自己种的标种子，不推（11.17）
        write(xinfa, json, rev, why, System.currentTimeMillis(), false, "seed".equals(why), null, false);
    }

    /**
     * 云端拉来的这版换上（4g）：旧版照样进历史；记成已经和云端对上了，edited_at、cloud_at 用云端的。
     */
    public void applyRemote(String xinfa, String json, int rev, long editedAt, String cloudAt, String why) {
        write(xinfa, json, rev, why, editedAt, true, false, cloudAt, true);
    }

    private void write(String xinfa, String json, int rev, String why, long editedAt, boolean synced,
                       boolean seeded, String cloudAt, boolean setCloudAt) {
        SQLiteDatabase d = db();
        d.beginTransaction();
        try {
            String old = null;
            int oldRev = 0;
            String oldCloudAt = null;
            try (Cursor c = d.rawQuery("SELECT json, rev, cloud_at FROM specs WHERE xinfa=?", new String[] {xinfa})) {
                if (c.moveToFirst()) {
                    old = c.getString(0);
                    oldRev = c.getInt(1);
                    oldCloudAt = c.isNull(2) ? null : c.getString(2);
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
            v.putNull("deleted_at");
            v.put("synced", synced ? 1 : 0);
            v.put("edited_at", editedAt);
            v.put("seeded", seeded ? 1 : 0);
            // 整行替换会清掉没给的列：上次见到的云端时刻要带过去，推的时候当条件用
            String ca = setCloudAt ? cloudAt : oldCloudAt;
            if (ca == null) v.putNull("cloud_at");
            else v.put("cloud_at", ca);
            d.insertWithOnConflict("specs", null, v, SQLiteDatabase.CONFLICT_REPLACE);
            // 生效时每次保存都更新「最后一次生效的那版」；关掉、草稿、只记录不动它（11.15）
            if (isLive(json)) putLive(d, xinfa, json, now);
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    /** 这份 JSON 是不是「生效」。 */
    public static boolean isLive(String json) {
        try {
            return com.ti.tasktimer.engine.block.XinfaSpec.MODE_LIVE.equals(
                    com.ti.tasktimer.engine.block.XinfaSpec.parse(json).mode());
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------- spec_live：最后一次生效的那版（11.15） ----------------

    /** 这条心法最后一次生效时的 JSON；从没生效过回 null。删掉、关掉都不清。 */
    public String liveSpec(String xinfa) {
        try (Cursor c = db().rawQuery("SELECT json FROM spec_live WHERE xinfa=?", new String[] {xinfa})) {
            return c.moveToFirst() ? c.getString(0) : null;
        }
    }

    private static void putLive(SQLiteDatabase d, String xinfa, String json, long now) {
        ContentValues v = new ContentValues();
        v.put("xinfa", xinfa);
        v.put("json", json);
        v.put("saved_at", now);
        d.insertWithOnConflict("spec_live", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    // ---------------- 删除与恢复（11.14：留 30 天，到期只清 JSON，墓碑留着） ----------------

    public static final long KEEP_DELETED_MS = 30L * 24 * 60 * 60_000L;

    /** 删掉：现版进 spec_revs，标删除和时刻。找不到或已删返回 false。 */
    public boolean deleteSpec(String xinfa, String why) {
        SQLiteDatabase d = db();
        d.beginTransaction();
        try {
            String json = null;
            int rev = 0;
            try (Cursor c = d.rawQuery("SELECT json, rev FROM specs WHERE xinfa=? AND deleted=0",
                    new String[] {xinfa})) {
                if (c.moveToFirst()) {
                    json = c.getString(0);
                    rev = c.getInt(1);
                }
            }
            if (json == null) return false;
            long now = System.currentTimeMillis();
            ContentValues h = new ContentValues();
            h.put("xinfa", xinfa);
            h.put("rev", rev);
            h.put("json", json);
            h.put("saved_at", now);
            h.put("why", why);
            d.insert("spec_revs", null, h);
            d.execSQL("DELETE FROM spec_revs WHERE xinfa=? AND id NOT IN "
                    + "(SELECT id FROM spec_revs WHERE xinfa=? ORDER BY id DESC LIMIT " + KEEP_REVS + ")",
                    new Object[] {xinfa, xinfa});
            ContentValues v = new ContentValues();
            v.put("deleted", 1);
            v.put("deleted_at", now);
            v.put("updated_at", now);
            v.put("synced", 0);
            v.put("edited_at", now);
            v.put("seeded", 0);
            d.update("specs", v, "xinfa=?", new String[] {xinfa});
            d.setTransactionSuccessful();
            return true;
        } finally {
            d.endTransaction();
        }
    }

    /** 最近删除：还能恢复的（30 天内、JSON 还在），新删的在前。每项 {xinfa, json, deleted_at}。 */
    public List<String[]> recentlyDeleted() {
        List<String[]> out = new ArrayList<>();
        long cutoff = System.currentTimeMillis() - KEEP_DELETED_MS;
        try (Cursor c = db().rawQuery("SELECT xinfa, json, deleted_at FROM specs "
                + "WHERE deleted=1 AND json<>'' AND deleted_at>? ORDER BY deleted_at DESC",
                new String[] {String.valueOf(cutoff)})) {
            while (c.moveToNext()) out.add(new String[] {c.getString(0), c.getString(1), String.valueOf(c.getLong(2))});
        }
        return out;
    }

    /** 恢复出来是关着的，rev 加一。restoredJson 由调用方改好 mode 再传进来。 */
    public boolean restoreSpec(String xinfa, String restoredJson, int rev) {
        try (Cursor c = db().rawQuery("SELECT 1 FROM specs WHERE xinfa=? AND deleted=1 AND json<>''",
                new String[] {xinfa})) {
            if (!c.moveToFirst()) return false;
        }
        putSpec(xinfa, restoredJson, rev, "restore");
        return true;
    }

    /** 删掉超过 30 天的：只清 JSON，墓碑（deleted=1 那一行）留着，免得从云端活回来。返回清了几条。 */
    public int purgeDeleted() {
        long cutoff = System.currentTimeMillis() - KEEP_DELETED_MS;
        ContentValues v = new ContentValues();
        v.put("json", "");
        return db().update("specs", v, "deleted=1 AND json<>'' AND deleted_at<=?",
                new String[] {String.valueOf(cutoff)});
    }

    /** 把一版没存成现行的改动直接放进历史（两边都改了、用户选了另一版时，11.14）。 */
    public void addRev(String xinfa, int rev, String json, String why) {
        SQLiteDatabase d = db();
        ContentValues h = new ContentValues();
        h.put("xinfa", xinfa);
        h.put("rev", rev);
        h.put("json", json);
        h.put("saved_at", System.currentTimeMillis());
        h.put("why", why);
        d.insert("spec_revs", null, h);
        d.execSQL("DELETE FROM spec_revs WHERE xinfa=? AND id NOT IN "
                + "(SELECT id FROM spec_revs WHERE xinfa=? ORDER BY id DESC LIMIT " + KEEP_REVS + ")",
                new Object[] {xinfa, xinfa});
    }

    /** 历史：最近 20 版，新的在前。每项 {rev, json, saved_at, why}。 */
    public List<String[]> revs(String xinfa) {
        List<String[]> out = new ArrayList<>();
        try (Cursor c = db().rawQuery("SELECT rev, json, saved_at, why FROM spec_revs WHERE xinfa=? "
                + "ORDER BY id DESC LIMIT " + KEEP_REVS, new String[] {xinfa})) {
            while (c.moveToNext()) {
                out.add(new String[] {String.valueOf(c.getInt(0)), c.getString(1),
                        String.valueOf(c.getLong(2)), c.getString(3)});
            }
        }
        return out;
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

    /** 心法自己的数字有没有记过（读不到和读到 0 是两回事，4d）。 */
    public boolean hasVar(String xinfa, String name) {
        try (Cursor c = db().rawQuery("SELECT 1 FROM vars WHERE xinfa=? AND name=?", new String[] {xinfa, name})) {
            return c.moveToFirst();
        }
    }

    /** 某个逻辑日最后记下的值（var_history）；那天没记过回 null。 */
    public Double varOnDay(String xinfa, String name, String day) {
        try (Cursor c = db().rawQuery("SELECT value FROM var_history WHERE xinfa=? AND name=? AND day=? "
                + "ORDER BY ts DESC LIMIT 1", new String[] {xinfa, name, day})) {
            return c.moveToFirst() ? c.getDouble(0) : null;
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

    // ---------------- 云端同步（4g，11.17） ----------------

    /** specs 里一行同步要看的东西。 */
    public static final class SyncRow {
        public String xinfa;
        public String json;
        public int rev;
        public long editedAt;
        public boolean deleted;
        public long deletedAt;
        public boolean synced;
        public boolean seeded;
        public String cloudAt;
    }

    /** 全部行，墓碑也在（json 可能已清空）。 */
    public List<SyncRow> syncRows() {
        List<SyncRow> out = new ArrayList<>();
        try (Cursor c = db().rawQuery("SELECT xinfa, json, rev, edited_at, deleted, deleted_at, synced, seeded, cloud_at "
                + "FROM specs", null)) {
            while (c.moveToNext()) out.add(row(c));
        }
        return out;
    }

    /** 一行；没有回 null。 */
    public SyncRow syncRow(String xinfa) {
        try (Cursor c = db().rawQuery("SELECT xinfa, json, rev, edited_at, deleted, deleted_at, synced, seeded, cloud_at "
                + "FROM specs WHERE xinfa=?", new String[] {xinfa})) {
            return c.moveToFirst() ? row(c) : null;
        }
    }

    private static SyncRow row(Cursor c) {
        SyncRow r = new SyncRow();
        r.xinfa = c.getString(0);
        r.json = c.getString(1);
        r.rev = c.getInt(2);
        r.editedAt = c.getLong(3);
        r.deleted = c.getInt(4) != 0;
        r.deletedAt = c.isNull(5) ? 0 : c.getLong(5);
        r.synced = c.getInt(6) != 0;
        r.seeded = c.getInt(7) != 0;
        r.cloudAt = c.isNull(8) ? null : c.getString(8);
        return r;
    }

    /** 推上去了（或云端和本机一样）：记成已对上，记下云端这次的 updated_at。本机在这期间又改了（edited_at 变了）就不记。 */
    public void markSynced(String xinfa, long editedAt, String cloudAt) {
        ContentValues v = new ContentValues();
        v.put("synced", 1);
        if (cloudAt != null) v.put("cloud_at", cloudAt);
        db().update("specs", v, "xinfa=? AND edited_at=?", new String[] {xinfa, String.valueOf(editedAt)});
    }

    /** 云端来了墓碑：本机删掉（现版进历史），记成已对上。 */
    public void applyRemoteDelete(String xinfa, long deletedAt, String cloudAt) {
        if (deleteSpec(xinfa, "cloud_delete")) {
            ContentValues v = new ContentValues();
            v.put("synced", 1);
            v.put("edited_at", deletedAt);
            v.put("deleted_at", deletedAt);
            if (cloudAt != null) v.put("cloud_at", cloudAt);
            db().update("specs", v, "xinfa=?", new String[] {xinfa});
        }
    }

    /** 换了账号：本机已有的都记成已对上、忘掉云端时刻，不把上一个人的心法推到这个账号上（11.17）。 */
    public void resetSyncForNewAccount() {
        ContentValues v = new ContentValues();
        v.put("synced", 1);
        v.putNull("cloud_at");
        db().update("specs", v, null, null);
        db().delete("spec_pending", null, null);
    }

    /** 锁着时云端来的新版先存着（deleted＝云端是墓碑）。 */
    public void putPending(String xinfa, String json, int rev, long editedAt, String cloudAt, boolean deleted) {
        ContentValues v = new ContentValues();
        v.put("xinfa", xinfa);
        v.put("json", json == null ? "" : json);
        v.put("rev", rev);
        v.put("edited_at", editedAt);
        if (cloudAt == null) v.putNull("cloud_at");
        else v.put("cloud_at", cloudAt);
        v.put("deleted", deleted ? 1 : 0);
        db().insertWithOnConflict("spec_pending", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** 存着的那些：每项 {xinfa, json, rev, edited_at, cloud_at, deleted}。 */
    public List<String[]> pending() {
        List<String[]> out = new ArrayList<>();
        try (Cursor c = db().rawQuery("SELECT xinfa, json, rev, edited_at, cloud_at, deleted FROM spec_pending", null)) {
            while (c.moveToNext()) {
                out.add(new String[] {c.getString(0), c.getString(1), String.valueOf(c.getInt(2)),
                        String.valueOf(c.getLong(3)), c.isNull(4) ? null : c.getString(4), String.valueOf(c.getInt(5))});
            }
        }
        return out;
    }

    /** 只记下云端这一行现在的 updated_at（推的时候当条件），不动别的。 */
    public void setCloudAt(String xinfa, String cloudAt) {
        ContentValues v = new ContentValues();
        if (cloudAt == null) v.putNull("cloud_at");
        else v.put("cloud_at", cloudAt);
        db().update("specs", v, "xinfa=?", new String[] {xinfa});
    }

    public void clearPending(String xinfa) {
        db().delete("spec_pending", "xinfa=?", new String[] {xinfa});
    }
}
