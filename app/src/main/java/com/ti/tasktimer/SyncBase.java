package com.ti.tasktimer;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.BinaryOperator;
import java.util.function.Predicate;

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
            File tmp = new File(f.getPath() + ".tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            out.write(o.toString().getBytes(StandardCharsets.UTF_8));
            out.close();
            if (!tmp.renameTo(f)) android.util.Log.w("SyncBase", "rename failed: " + name);
        } catch (Exception ignored) { }
    }

    /**
     * 合一份整份数据。
     *
     * @param local  本机现值；本机还没有这样数据传 null
     * @param remote 云端现值；那一列还空着传 null
     * @return 合并结果（本机和云端都该是它）
     */
    static synchronized JSONObject merge(Context c, String uid, String name, JSONObject local,
                                         JSONObject remote, BinaryOperator<JSONObject> union,
                                         Predicate<List<String>> counter) {
        JSONObject st = read(c, uid, name);
        JSONObject base = st.optJSONObject("base");
        JSONObject pending = st.optJSONObject("pending");
        if (pending != null && remote != null && SettingsMerge.same(pending, remote)) base = pending;
        JSONObject merged = DocMerge.merge(base, local, remote, union, counter);
        JSONObject next = new JSONObject();
        // 云端还空着就不记 base：之后谁先写上去，这台都按第一次同步走并集
        if (remote != null) SettingsMerge.put(next, "base", remote);
        write(c, uid, name, next);
        // 同步合并和写盘之间页面可能又改过盘：记下合并前的本机样子，写盘时只盖本次合出来的差别
        if (local != null && merged != local) DocMerge.rememberAs(merged, local);
        return merged;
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
