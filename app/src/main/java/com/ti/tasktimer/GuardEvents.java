package com.ti.tasktimer;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 屏幕内容守卫的判定事件记录：本地存应用私有文件 guard_events.json，
 * 同步时并入云端 user_state 的 guard_events（只含时间/类别/置信度/证据文字，
 * 绝不含截图原图——原图从不落盘，见 KnowDoAccessibilityService）。
 * 上限 200 条，超出丢最旧的。
 */
public final class GuardEvents {
    private static final String FILE = "guard_events.json";
    private static final int MAX = 200;

    private GuardEvents() {}

    private static File file(Context c) { return new File(c.getFilesDir(), FILE); }

    public static synchronized void add(Context c, TaskItem task, String category, float confidence, String detail) {
        addInternal(c, task, category, confidence, detail, false, null, null, null, null);
    }

    /**
     * 备注事件（v1.21.4）：不是一次触发，只是一条可审计的记录（如语义降级
     * 放行），带 note=true 标记。知行指数的分神计数会跳过备注事件，
     * 备注绝不当成一次分神扣分。
     */
    public static synchronized void addNote(Context c, TaskItem task, String category, float confidence, String detail) {
        addInternal(c, task, category, confidence, detail, true, null, null, null, null);
    }

    /**
     * 带判定留痕的触发事件（v1.69.0）：在既有字段之外只增三个可选字段——
     * src＝判定来源（rules 粗判／embed 本地／cloud 云端／offline 离线裁决／
     * degraded 云端降级后本地裁决）、score＝本地向量分数、cloud＝云端结果
     * （ok／fallback:&lt;错误类别&gt;）。既有字段的取值与统计口径一律不动，
     * 三个新字段为 null 时整条事件与旧版逐字节一致。
     */
    public static synchronized void addTraced(Context c, TaskItem task, String category, float confidence,
                                              String detail, String src, Float score, String cloud) {
        addInternal(c, task, category, confidence, detail, false, src, score, cloud, null);
    }

    /** 带判定留痕的备注事件（v1.69.0）：同 addNote，只多 src/score/cloud 三个可选字段。 */
    public static synchronized void addNoteTraced(Context c, TaskItem task, String category, float confidence,
                                                  String detail, String src, Float score, String cloud) {
        addInternal(c, task, category, confidence, detail, true, src, score, cloud, null);
    }

    /**
     * 带宽松档的触发事件（v1.98.0）：同 addTraced，只多一个可选字段 leniency
     * （0–3，云端判定的宽松程度）；为 null 时整条事件与旧版逐字节一致。
     * 既有字段（category/detail/src/score/cloud）的取值与语义一律不动。
     */
    public static synchronized void addTraced(Context c, TaskItem task, String category, float confidence,
                                              String detail, String src, Float score, String cloud,
                                              Integer leniency) {
        addInternal(c, task, category, confidence, detail, false, src, score, cloud, leniency);
    }

    /**
     * 带宽松档的备注事件（v1.98.0）：L2/L3 假分神放行与 L0 反思留痕用——
     * 备注事件不计分神（ZhixingCalc 既有口径），正合「假分神不记分神」。
     */
    public static synchronized void addNoteTraced(Context c, TaskItem task, String category, float confidence,
                                                  String detail, String src, Float score, String cloud,
                                                  Integer leniency) {
        addInternal(c, task, category, confidence, detail, true, src, score, cloud, leniency);
    }

    private static synchronized long addInternal(Context c, TaskItem task, String category,
                                                   float confidence, String detail, boolean note,
                                                   String src, Float score, String cloud, Integer leniency) {
        long now = System.currentTimeMillis();
        try {
            JSONArray arr = loadArray(c);
            JSONObject e = new JSONObject();
            e.put("ts", now);
            e.put("time", TaskItem.nowIso());
            e.put("taskId", task == null ? "" : task.id);
            e.put("taskTitle", task == null ? "" : task.title);
            e.put("category", category);
            e.put("confidence", Math.round(confidence * 100.0) / 100.0);
            e.put("detail", detail == null ? "" : detail);
            if (note) e.put("note", true);
            if (src != null) e.put("src", src);
            if (score != null) e.put("score", Math.round(score * 100.0) / 100.0);
            if (cloud != null) e.put("cloud", cloud);
            if (leniency != null) e.put("leniency", leniency.intValue());
            arr.put(e);
            saveArray(c, trim(arr));
            // 心法积木「被判分神」旁听（XINFA 11.16）：记进去的那一条才算，备注不算；不带标题和细节
            if (!note) {
                com.ti.tasktimer.engine.Engine.event(c, com.ti.tasktimer.engine.EngineEvents.DRIFT, null,
                        new JSONObject().put("task", task == null ? "" : task.id)
                                .put("category", category == null ? "" : category));
            }
        } catch (Exception ignored) { }
        return now;
    }

    public static synchronized JSONArray loadArray(Context c) {
        try {
            File f = file(c);
            if (!f.exists()) return new JSONArray();
            String s = TaskStore.readAll(new FileInputStream(f));
            return new JSONArray(s);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    /** 与桥上的 guardEvents 合并（按 ts+类别+任务去重），结果写回本地并返回（供回写桥）。 */
    public static synchronized JSONArray merge(Context c, JSONArray remote) {
        try {
            List<JSONObject> all = new ArrayList<>();
            java.util.Map<String, JSONObject> byKey = new java.util.HashMap<>();
            collect(loadArray(c), all, byKey);
            if (remote != null) collect(remote, all, byKey);
            all.sort(Comparator.comparingLong(o -> o.optLong("ts", 0)));
            JSONArray out = new JSONArray();
            int from = Math.max(0, all.size() - MAX);
            for (int i = from; i < all.size(); i++) out.put(all.get(i));
            saveArray(c, out);
            return out;
        } catch (Exception e) {
            return loadArray(c);
        }
    }

    private static void collect(JSONArray arr, List<JSONObject> all,
                                java.util.Map<String, JSONObject> byKey) throws Exception {
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            String key = o.optLong("ts", 0) + "|" + o.optString("category", "") + "|" + o.optString("taskId", "");
            JSONObject cur = byKey.get(key);
            if (cur == null) {
                byKey.put(key, o);
                all.add(o);
            } else if (o.optBoolean("overturned", false) && !cur.optBoolean("overturned", false)) {
                // 误报标记单向收敛（v1.24.3）：任一侧标了误报，合并结果就是误报，
                // 防一端标了、另一端旧副本把标记冲掉
                cur.put("overturned", true);
            }
        }
    }

    private static JSONArray trim(JSONArray arr) throws Exception {
        if (arr.length() <= MAX) return arr;
        JSONArray out = new JSONArray();
        for (int i = arr.length() - MAX; i < arr.length(); i++) out.put(arr.get(i));
        return out;
    }

    private static void saveArray(Context c, JSONArray arr) {
        try {
            FileOutputStream out = new FileOutputStream(file(c));
            out.write(arr.toString().getBytes(StandardCharsets.UTF_8));
            out.close();
        } catch (Exception ignored) { }
    }
}
