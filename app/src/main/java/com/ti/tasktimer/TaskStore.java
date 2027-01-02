package com.ti.tasktimer;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 本地任务仓库：应用私有目录里的 tasks_local.json（含已删除墓碑）。
 * 这是数据层的唯一入口（对应研究报告的 TaskRepository），日后换 Room/远端只动这一层。
 *
 * 单一数据源 + 变更通知（v1.6.2）：每个 TaskStore 实例都从同一份磁盘文件读写，
 * save() 落盘后会通知所有注册的 ChangeListener（主线程回调）。主页与悬浮窗各注册
 * 一个，任意一边（或后台同步）改完数据，另一边立刻 reload 刷新，不再各存一份旧副本。
 */
public class TaskStore {
    private static final String FILE = "tasks_local.json";
    private final Context ctx;
    public final List<TaskItem> tasks = new ArrayList<>();

    /** 数据变更监听：save() 成功落盘后在主线程通知。注册方在不可见时务必反注册。 */
    public interface ChangeListener { void onTasksChanged(); }

    private static final List<ChangeListener> listeners = new ArrayList<>();
    private static final android.os.Handler MAIN =
            new android.os.Handler(android.os.Looper.getMainLooper());

    public static void addChangeListener(ChangeListener l) {
        synchronized (listeners) { if (!listeners.contains(l)) listeners.add(l); }
    }

    public static void removeChangeListener(ChangeListener l) {
        synchronized (listeners) { listeners.remove(l); }
    }

    private static void notifyChanged() {
        final List<ChangeListener> copy;
        synchronized (listeners) { copy = new ArrayList<>(listeners); }
        if (copy.isEmpty()) return;
        MAIN.post(() -> {
            for (ChangeListener l : copy) {
                try { l.onTasksChanged(); } catch (Exception ignored) { }
            }
        });
    }

    public TaskStore(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        load();
    }

    /** 写盘串行化：多个线程各持一个实例写同一个文件。 */
    private static final Object FILE_LOCK = new Object();
    /** 本进程每落一次盘 +1（文件修改时间在同一毫秒内可能不变，单靠它认不出改动）。 */
    private static volatile long generation = 0;
    private static TaskStore peeked;
    private static String peekedStamp = "";

    /**
     * 只读快照：给每秒（计时中每 250 毫秒）跑一次的展示与巡检用。文件没变就复用
     * 上一次解析好的那份，不再把全部任务从磁盘读一遍。拿到的对象是共享的——
     * 要改任务、要 save() 的地方一律照旧 new TaskStore(ctx)。
     */
    public static synchronized TaskStore peek(Context ctx) {
        File f = new File(ctx.getApplicationContext().getFilesDir(), FILE);
        String stamp = generation + "|" + f.lastModified() + "|" + f.length();
        if (peeked == null || !stamp.equals(peekedStamp)) {
            peeked = new TaskStore(ctx);
            peekedStamp = stamp;
        }
        return peeked;
    }

    private File file() { return new File(ctx.getFilesDir(), FILE); }

    public void load() {
        tasks.clear();
        try {
            File f = file();
            if (!f.exists()) return;
            String s = readAll(new FileInputStream(f));
            JSONObject root = new JSONObject(s);
            JSONArray arr = root.optJSONArray("tasks");
            if (arr != null) for (int i = 0; i < arr.length(); i++) {
                // 单条坏数据只跳过这一条，不能连累整张清单变空（今天安排页空白的嫌疑根因）
                try {
                    tasks.add(TaskItem.fromJson(arr.getJSONObject(i)));
                } catch (Exception bad) {
                    android.util.Log.w("TaskStore", "skip bad task #" + i + ": " + bad);
                }
            }
        } catch (Exception e) {
            // 整个文件解析失败：留一份备份再放空，避免后续 save() 把坏文件静默覆盖成空清单
            android.util.Log.w("TaskStore", "load failed: " + e);
            try {
                File f = file();
                if (f.exists()) {
                    File bak = new File(f.getPath() + ".corrupt");
                    if (!bak.exists()) f.renameTo(bak);
                }
            } catch (Exception ignored) { }
        }
    }

    public void save() {
        try {
            byte[] bytes = toRootJson().toString().getBytes(StandardCharsets.UTF_8);
            synchronized (FILE_LOCK) {
                // 先写临时文件再改名：直接覆盖写时，别的线程会读到半个文件
                // （load() 会当成坏文件挪走），进程中途被杀也会留下半个文件
                File tmp = new File(file().getPath() + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(bytes);
                }
                if (!tmp.renameTo(file())) return;
                generation++;
            }
            notifyChanged();
        } catch (Exception ignored) { }
    }

    public JSONObject toRootJson() throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "KnowDo");
        root.put("schemaVersion", 1);
        root.put("updatedAt", TaskItem.nowIso());
        root.put("updatedBy", "KnowDo App");
        JSONArray arr = new JSONArray();
        for (TaskItem t : tasks) arr.put(t.toJson());
        root.put("tasks", arr);
        return root;
    }

    /** 可见任务（未删除），按：未完成在前、必要在前、deadline 近在前（每日重复按今天算）。 */
    public List<TaskItem> visibleSorted() {
        List<TaskItem> v = new ArrayList<>();
        for (TaskItem t : tasks) if (!t.deleted) v.add(t);
        v.sort((a, b) -> {
            int da = a.isDoneToday() ? 1 : 0, db = b.isDoneToday() ? 1 : 0;
            if (da != db) return da - db;
            int pa = TaskItem.priorityRank(a.priority), pb = TaskItem.priorityRank(b.priority);
            if (pa != pb) return pa - pb;
            String ea = effDate(a), eb = effDate(b);
            if (ea == null && eb != null) return 1;
            if (ea != null && eb == null) return -1;
            if (ea != null && !ea.equals(eb)) return ea.compareTo(eb);
            return Long.compare(a.createdAtMs, b.createdAtMs);
        });
        return v;
    }

    private static String effDate(TaskItem t) {
        if (t.isDaily()) return TaskItem.today();
        if (t.isWeekly()) {
            String due = t.nextDueOnOrAfter(TaskItem.today());
            return due != null ? due : TaskItem.today();
        }
        return t.deadline;
    }

    public TaskItem byId(String id) {
        if (id == null) return null;
        for (TaskItem t : tasks) if (t.id.equals(id)) return t;
        return null;
    }

    public void add(TaskItem t) { tasks.add(t); save(); }

    public void remove(TaskItem t) {
        t.deleted = true;
        t.touch();
        save();
        // 任务的知关联一并解除（v1.71.0，F2）：所有删除入口（列表长按、编辑层、
        // 今天安排、聊天面板）都汇到这一个墓碑路径，在这里统一清——本地缓存
        // 先摘、解除 op 进知页同一条待同步队列，不留孤儿关联；失败不拦删除本身
        try { ZhiPage.removeAllLinksFor(ctx, ZhiPage.T_TASK, t.id); }
        catch (Exception ignored) { }
    }

    /** 全部已知情景（各任务用过的并集），给多选面板用。 */
    public List<String> allScenarios() {
        List<String> all = new ArrayList<>();
        for (TaskItem t : tasks) for (String s : t.scenarios) if (!all.contains(s)) all.add(s);
        return all;
    }

    public static String readAll(java.io.InputStream in) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line).append('\n');
        r.close();
        return sb.toString();
    }
}
