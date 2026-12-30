package com.ti.tasktimer;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/**
 * 任务软件名单跟账号走。名单整列有几百 KB，不能每次同步都拉：update_prefs 里记一个
 * app_lists_at，和上次看到的一样就用本机留的云端副本，变了才拉一次。
 * 只在 SbSync 的 user_state 合并里用，写回并进同一次带版本号的写入。
 */
final class AppListsSync {

    static final String COLUMN = "app_lists";
    static final String MARK = "app_lists_at";

    private AppListsSync() {}

    private static File file(Context c, String uid) {
        return new File(c.getFilesDir(), "sync_applists_" + uid.replaceAll("[^A-Za-z0-9_-]", "") + ".json");
    }

    private static JSONObject state(Context c, String uid) {
        try {
            File f = file(c, uid);
            if (f.exists()) return new JSONObject(TaskStore.readAll(new FileInputStream(f)));
        } catch (Exception ignored) { }
        return null;
    }

    private static void save(Context c, String uid, long seen, JSONObject cloud) {
        try {
            JSONObject o = new JSONObject();
            o.put("seen", seen);
            o.put("cloud", cloud);
            FileOutputStream out = new FileOutputStream(file(c, uid));
            out.write(o.toString().getBytes(StandardCharsets.UTF_8));
            out.close();
        } catch (Exception ignored) { }
    }

    static void forget(Context c, String uid) {
        File f = file(c, uid);
        if (f.exists() && !f.delete()) android.util.Log.w("AppListsSync", "reset failed");
    }

    /**
     * @param updColumn 云端 update_prefs 现值，没有传 null
     * @return 要传上云的整份名单；不用写回 null
     */
    static JSONObject merge(Context c, String uid, JSONObject updColumn) throws Exception {
        long mark = updColumn == null ? 0 : updColumn.optLong(MARK, 0);
        JSONObject st = state(c, uid);
        JSONObject remote;
        if (st == null || st.optLong("seen", -1) != mark) {
            JSONArray rows = Supa.restGet(c, "user_state?select=" + COLUMN);
            remote = rows.length() > 0 ? rows.getJSONObject(0).optJSONObject(COLUMN) : null;
        } else {
            remote = st.optJSONObject("cloud");
        }
        if (remote == null) remote = new JSONObject();
        JSONObject merged = AppLists.mergeFromCloud(c, remote);
        save(c, uid, mark, remote);
        JSONObject out = AppListsMerge.forCloud(merged, deletedTasks(c));
        return SettingsMerge.same(out, remote) ? null : out;
    }

    /** 这次写入带上名单和新记号。 */
    static void putInto(JSONObject write, JSONObject updColumn, JSONObject lists) {
        try {
            JSONObject upd = write.optJSONObject("update_prefs");
            if (upd == null) upd = updColumn == null ? new JSONObject() : new JSONObject(updColumn.toString());
            upd.put(MARK, System.currentTimeMillis());
            write.put("update_prefs", upd);
            write.put(COLUMN, lists);
        } catch (Exception e) {
            android.util.Log.w("AppListsSync", "build write failed", e);
        }
    }

    /** 写成功了：记下新记号和云端现在的样子。 */
    static void pushed(Context c, String uid, JSONObject write) {
        JSONObject upd = write.optJSONObject("update_prefs");
        JSONObject lists = write.optJSONObject(COLUMN);
        if (upd != null && lists != null) save(c, uid, upd.optLong(MARK, 0), lists);
    }

    private static Set<String> deletedTasks(Context c) {
        Set<String> out = new HashSet<>();
        TaskStore store = new TaskStore(c);
        store.load();
        for (TaskItem t : store.tasks) if (t.deleted) out.add(t.id);
        return out;
    }
}
