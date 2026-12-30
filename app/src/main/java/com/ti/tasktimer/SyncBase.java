package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.util.List;
import java.util.function.BinaryOperator;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * 每样数据记一份「上次同步时云端的样子」，三方合并才分得清谁改过什么。
 *
 * 记法：合并时 base＝这次看到的云端、本机＝合并结果，这样「本机比 base 多出来的」永远
 * 就是这台还没传上去的改动，写失败了下次照样补传、不会算两遍。写之前另记一份
 * pending：写成功了但没收到回话时，下次看到云端就是它，当 base 用。
 */
final class SyncBase {

    private SyncBase() {}

    private static File file(Context c, String uid, String name) {
        String safe = uid.replaceAll("[^A-Za-z0-9_-]", "");
        return new File(c.getFilesDir(), "sync_base_" + safe + "_" + name + ".json");
    }

    private static JSONObject read(Context c, String uid, String name) {
        try {
            File f = file(c, uid, name);
            if (f.exists()) return new JSONObject(TaskStore.readAll(new FileInputStream(f)));
        } catch (Exception ignored) { }
        return new JSONObject();
    }

    private static void write(Context c, String uid, String name, JSONObject o) {
        try {
            File f = file(c, uid, name);
            DocMerge.writeWhole(f, o.toString());
        } catch (Exception ignored) { }
    }

    /**
     * 合一份整份数据：读本机 → 合 → 落本机 → 记 base，整段一把锁（全量同步和
     * Realtime 在两个线程上）。base 放在本机落盘之后记：中途进程没了，下次顶多按旧
     * base 再合一遍，不会把云端的新东西当成「本机撤掉的」传回去。
     *
     * @param readLocal 读本机现值；本机还没有这样数据回 null
     * @param remote    云端现值；那一列还空着传 null
     * @param saveLocal (合并结果, 本机原样或 null) → 落盘后的最终结果
     * @return 本机和云端都该是的那份
     */
    static synchronized JSONObject merge(Context c, String uid, String name, Supplier<JSONObject> readLocal,
                                         JSONObject remote, BinaryOperator<JSONObject> union,
                                         BinaryOperator<JSONObject> saveLocal) {
        JSONObject local = readLocal.get(); // 读坏了会顺手清掉 base，所以要在读 base 之前
        JSONObject st = read(c, uid, name);
        JSONObject base = st.optJSONObject("base");
        JSONObject pending = st.optJSONObject("pending");
        if (pending != null && remote != null && SettingsMerge.same(pending, remote)) base = pending;
        Predicate<List<String>> counter = "habit_data".equals(name) ? DocMerge.habitCounter(local, remote) : null;
        JSONObject merged = DocMerge.merge(base, local, remote, union, counter);
        if (merged != null) {
            try {
                merged = new JSONObject(merged.toString()); // 给一份新的，免得后面改它时连本机原样一起改了
            } catch (Exception ignored) { }
            // 合并和写盘之间页面可能又改过盘：记下合并前的本机样子，写盘时只盖本次合出来的差别
            if (local != null) DocMerge.rememberAs(merged, local);
        }
        JSONObject done = saveLocal.apply(merged, local);
        JSONObject next = new JSONObject();
        // 云端还空着就不记 base：之后谁先写上去，这台都按第一次同步走并集
        if (remote != null) SettingsMerge.put(next, "base", remote);
        write(c, uid, name, next);
        return done;
    }

    /** 本机那份读坏了：忘掉 base，下次按第一次同步走并集，不拿残缺的去删云端。 */
    static void forget(Context c, String name) {
        File f = file(c, Supa.userId(c), name);
        if (f.exists() && !f.delete()) android.util.Log.w("SyncBase", "forget failed: " + name);
    }

    /** 这台手机换了账号（或换回来）：旧的 base 不作数了，按第一次同步走。 */
    static synchronized void checkAccount(Context c, String uid) {
        SharedPreferences p = c.getSharedPreferences("sbsync", Context.MODE_PRIVATE);
        String last = p.getString("last_uid", "");
        if (last.equals(uid)) return;
        if (!last.isEmpty()) {
            for (String name : new String[]{"habit_data", "weekly_data", "diary_titles", "health_data", "tasks"}) {
                File f = file(c, uid, name);
                if (f.exists() && !f.delete()) android.util.Log.w("SyncBase", "reset failed: " + name);
            }
            SettingsSync.forget(c, uid);
            AppListsSync.forget(c, uid);
        }
        p.edit().putString("last_uid", uid).apply();
    }

    // ---------------- 任务：逐条记云端最后的样子 ----------------

    static synchronized JSONObject taskBases(Context c, String uid) {
        return read(c, uid, "tasks");
    }

    /** 只改给到的这几条。 */
    static synchronized void putTaskBases(Context c, String uid, java.util.Collection<TaskItem> tasks) {
        if (tasks.isEmpty()) return;
        JSONObject all = read(c, uid, "tasks");
        boolean changed = false;
        for (TaskItem t : tasks) {
            try {
                JSONObject now = t.toJson();
                if (!SettingsMerge.same(all.optJSONObject(t.id), now)) {
                    all.put(t.id, now);
                    changed = true;
                }
            } catch (Exception ignored) { }
        }
        if (changed) write(c, uid, "tasks", all);
    }

    /** 两边都改过就逐项合出一条；否则回 null，照原来的整行比较走。 */
    static TaskItem mergeTask(JSONObject base, TaskItem local, TaskItem remote) {
        try {
            if (base == null || local == null || remote == null) return null;
            JSONObject out = TaskMerge.fields(base, local.toJson(), remote.toJson());
            return out == null ? null : TaskItem.fromJson(out);
        } catch (Exception e) {
            return null;
        }
    }

    /** 要写上云了。 */
    static synchronized void pending(Context c, String uid, String name, Object value) {
        JSONObject st = read(c, uid, name);
        SettingsMerge.put(st, "pending", value);
        write(c, uid, name, st);
    }

    /** 写成功了。 */
    static synchronized void pushed(Context c, String uid, String name, Object value) {
        JSONObject st = new JSONObject();
        SettingsMerge.put(st, "base", value);
        write(c, uid, name, st);
    }
}
